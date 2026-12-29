package app.n_zik.android.integration.audiobar.waveform

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.profiles.storage.waveformsDir
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.completeStreamingLength
import app.n_zik.android.playback.services.streaming.completedDownload
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile

object WaveformExtractor {
    private data class CachedAudio(val cache: Cache, val key: String, val length: Long)

    val refreshSignal = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    private val gson = Gson()
    private const val TARGET_SAMPLES = 150
    private const val TAG = "NZik_AudioBar"

    // A manual refresh can race download finalization, so retries allow the cache to settle.
    private const val DEFAULT_RETRY_ATTEMPTS = 40
    private const val DEFAULT_RETRY_DELAY_MS = 500L

    // A manual refresh must continue after the calling menu leaves composition.
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

    fun deleteWaveform(context: Context, mediaId: String) =
        deleteWaveformForProfile(context, mediaId, getActiveProfile(context))

    internal fun deleteWaveformForProfile(context: Context, mediaId: String, profileId: String) =
        deleteWaveform(context, mediaId, profileId, requireDeletion = false)

    /** Explicit cache resets must report a waveform file that could not be removed. */
    internal fun deleteWaveformOrThrow(context: Context, mediaId: String) =
        deleteWaveformOrThrow(context, mediaId, getActiveProfile(context))

    internal fun deleteWaveformOrThrow(context: Context, mediaId: String, profileId: String) =
        deleteWaveform(context, mediaId, profileId, requireDeletion = true)

    private fun deleteWaveform(context: Context, mediaId: String, profileId: String, requireDeletion: Boolean) {
        Timber.tag(TAG).d("DELETE [$mediaId] Start deleteWaveform")
        if (isLegacyStorageShared(context, profileId, ProfileDataItem.WAVEFORMS)) {
            if (requireDeletion) throw IOException("Legacy shared waveforms are protected")
            return
        }
        val waveformDir = waveformsDir(context, profileId)
        val savedFile = File(waveformDir, "$mediaId.json")
        if (savedFile.exists()) {
            val deleted = savedFile.delete()
            Timber.tag(TAG).d("DELETE [$mediaId] JSON file existed, delete result=$deleted")
            if (!deleted && requireDeletion) throw IOException("Could not remove song waveform")
        } else {
            Timber.tag(TAG).d("DELETE [$mediaId] JSON file did NOT exist, nothing to delete")
        }
        val emitted = refreshSignal.tryEmit(System.currentTimeMillis())
        Timber.tag(TAG).d("DELETE [$mediaId] Emitted refreshSignal, accepted=$emitted")
    }

    /** Separates a transient cache hole from a terminal extraction error. */
    internal fun classifyExtractionFailure(e: Exception): WaveformResult {
        if (e is CancellationException) throw e
        return if (e is IOException && e.message?.contains("PlaceholderDataSource") == true) {
            Timber.tag(TAG).d("EXTRACT [classifier] PlaceholderDataSource -> NotReady")
            WaveformResult.NotReady
        } else {
            Timber.tag(TAG).e(e, "EXTRACT [classifier] Extraction FAILED: ${e.message}")
            WaveformResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun getOrExtractWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        durationHintMs: Long = 0L,
    ): WaveformResult = extractWaveform(context, mediaId, caches, refreshFor = null, durationHintMs = durationHintMs)

    private suspend fun extractWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        refreshFor: ProfileStorageIdentity?,
        durationHintMs: Long = 0L,
    ): WaveformResult {
        Timber.tag(TAG).d("EXTRACT [$mediaId] getOrExtractWaveform called, caches=${caches.size}")
        return withContext(NzikDispatchers.DATA) {
            val extractionContext = currentCoroutineContext()
            // Per-profile waveforms survive Android clearing the cache directory.
            if (refreshFor != null && !isCurrentProcessStorageProfile(context, refreshFor)) {
                return@withContext WaveformResult.Failed("Profile changed during extraction")
            }
            val source = WaveformSource(context, mediaId, refreshFor, durationHintMs, extractionContext)
            source.readSaved() ?: if (mediaId.startsWith(LOCAL_KEY_PREFIX)) {
                source.extractLocal()
            } else {
                source.extractCached(caches)
            }
        }
    }

    private class WaveformSource(
        private val context: Context,
        private val mediaId: String,
        private val refreshFor: ProfileStorageIdentity?,
        private val durationHintMs: Long,
        private val extractionContext: CoroutineContext,
    ) {
        private val profileId = refreshFor?.id ?: getActiveProfile(context)
        private val target = refreshFor ?: profileStorageIdentity(context, profileId)
        private val waveformDir = waveformsDir(context, profileId)

        private val savedFile = File(waveformDir, "$mediaId.json")

        fun readSaved(): WaveformResult? {
            // A manual refresh must read the audio even when the last waveform is valid.
            if (refreshFor == null && savedFile.exists()) {
                Timber.tag(TAG).d("EXTRACT [$mediaId] Found existing JSON (${savedFile.length()} bytes)")
                try {
                    val type = object : TypeToken<List<Int>>() {}.type
                    val amplitudes: List<Int> = gson.fromJson(savedFile.readText(), type)
                    if (amplitudes.size >= TARGET_SAMPLES - 2) {
                        Timber.tag(TAG).d("EXTRACT [$mediaId] Loaded ${amplitudes.size} samples from JSON -> returning cached")
                        return WaveformResult.Success(amplitudes)
                    } else {
                        Timber.tag(TAG).w("EXTRACT [$mediaId] JSON had only ${amplitudes.size} samples (need ${TARGET_SAMPLES - 2}), will re-extract")
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e("EXTRACT [$mediaId] Failed to parse JSON: ${e.message}")
                }
            } else {
                Timber.tag(TAG).d("EXTRACT [$mediaId] No JSON file found, will extract from cache")
            }
            return null
        }

        private fun publish(amplitudes: List<Int>, isCurrentAudio: () -> Boolean = { true }): WaveformResult {
            extractionContext.ensureActive()
            if (!isCurrentAudio()) return WaveformResult.NotReady
            if (amplitudes.size < TARGET_SAMPLES - 2) {
                return WaveformResult.Failed("Only ${amplitudes.size} samples extracted")
            }
            val saved = target != null && DatabaseRestoreJournal.withProfileStorageMutation(context) {
                if (!isCurrentAudio()) return@withProfileStorageMutation false
                if (target == profileStorageIdentity(context, profileId) &&
                    (refreshFor == null || isCurrentProcessStorageProfile(context, refreshFor)) &&
                    !isLegacyStorageShared(context, profileId, ProfileDataItem.WAVEFORMS)
                ) {
                    save(amplitudes)
                    true
                } else false
            }
            if (!saved && !isCurrentAudio()) return WaveformResult.NotReady
            if (!saved && refreshFor != null) return WaveformResult.Failed("Waveform storage is unavailable")
            return WaveformResult.Success(amplitudes)
        }

        private fun save(amplitudes: List<Int>) {
            waveformDir.mkdirs()
            val staging = File.createTempFile("waveform-", ".tmp", waveformDir)
            try {
                staging.writeText(gson.toJson(amplitudes))
                if (!staging.renameTo(savedFile)) throw IOException("Could not replace waveform")
            } finally {
                staging.delete()
            }
        }

        suspend fun extractLocal(): WaveformResult {
            val id = mediaId.removePrefix(LOCAL_KEY_PREFIX).toLongOrNull()
                ?: return WaveformResult.Failed("Invalid local audio ID")
            return try {
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                publish(extractAmplitudesNative(durationHintMs, sampleCount = TARGET_SAMPLES) { setDataSource(context, uri, null) })
            } catch (error: Exception) {
                classifyExtractionFailure(error)
            }
        }

        suspend fun extractCached(caches: List<Cache>): WaveformResult {
            val download = completedDownload(mediaId)
            val downloaded = download?.let { item ->
                caches.firstNotNullOfOrNull { cache ->
                    cache.playbackDownloadLength(item)?.let { CachedAudio(cache, item.request.cacheKey, it) }
                }
            }
            var hasPartialCache = download != null
            val source = downloaded ?: caches.firstNotNullOfOrNull { cache ->
                if (cache.getCachedSpans(mediaId).isEmpty()) return@firstNotNullOfOrNull null
                hasPartialCache = true
                cache.completeStreamingLength(mediaId)?.let { CachedAudio(cache, mediaId, it) }
            }
            if (source == null) {
                if (hasPartialCache) return WaveformResult.NotReady
                Timber.tag(TAG).w("EXTRACT [$mediaId] No valid cache found -> NoCache")
                return WaveformResult.NoCache
            }
            return decodeCached(source) {
                completedDownload(mediaId)?.request?.cacheKey == download?.request?.cacheKey
            }
        }

        private suspend fun decodeCached(source: CachedAudio, isCurrentAudio: () -> Boolean): WaveformResult {
            val (validCache, cacheKey, contentLength) = source

            Timber.tag(TAG).d("EXTRACT [$mediaId] Found valid cache, starting extraction...")
            // Unique per-attempt filename: two near-simultaneous extractions for the same
            // mediaId (menu update + seekbar retry) must not share one temp file.
            val tempDirectory = context.cacheDir.resolve("waveform_temp_$profileId").apply { mkdirs() }
            val tempFile = File(tempDirectory, "${UUID.randomUUID()}.tmp")
            val cacheDataSourceFactory = CacheDataSource.Factory()
                .setCache(validCache)
                .setUpstreamDataSourceFactory(null) // Only read from cache
            val ds = StreamingCacheReaders.factory(validCache, cacheDataSourceFactory).createDataSource()
            try {
                // Copy cached stream to a single temp file for fast native access
                val spec = DataSpec.Builder()
                    .setUri(Uri.parse("https://fake.uri"))
                    .setKey(cacheKey)
                    .setLength(contentLength)
                    .build()

                val size = ds.open(spec)
                Timber.tag(TAG).d("EXTRACT [$mediaId] DataSource opened, size=$size bytes")
                if (size == 0L) {
                    Timber.tag(TAG).w("EXTRACT [$mediaId] DataSource size is 0 -> NotReady")
                    return WaveformResult.NotReady
                }

                val startTime = System.currentTimeMillis()
                val buffer = ByteArray(64 * 1024)
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        extractionContext.ensureActive()
                        val read = ds.read(buffer, 0, buffer.size)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
                ds.close()
                val copyTime = System.currentTimeMillis() - startTime
                Timber.tag(TAG).d("EXTRACT [$mediaId] Copied ${tempFile.length()} bytes to temp file in ${copyTime}ms")

                val amplitudes = extractAmplitudesNative(durationHintMs, sampleCount = TARGET_SAMPLES) {
                    setDataSource(tempFile.absolutePath)
                }
                return publish(amplitudes, isCurrentAudio)
            } catch (e: Exception) {
                return classifyExtractionFailure(e)
            } finally {
                runCatching(ds::close)
                if (tempFile.exists()) {
                    tempFile.delete()
                    Timber.tag(TAG).d("EXTRACT [$mediaId] Cleaned up temp file")
                }
            }
        }
    }

    /** Replaces the saved waveform after decoding succeeds, retrying transient cache gaps. */
    suspend fun updateWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        maxAttempts: Int = DEFAULT_RETRY_ATTEMPTS,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
        durationHintMs: Long = 0L,
    ): WaveformResult {
        val profileId = getActiveProfile(context)
        val target = profileStorageIdentity(context, profileId) ?: return WaveformResult.Failed("Profile unavailable")
        val result = retryUntilReady(maxAttempts, retryDelayMs) {
            extractWaveform(context, mediaId, caches, refreshFor = target, durationHintMs = durationHintMs)
        }
        if (result is WaveformResult.Success) refreshSignal.tryEmit(System.currentTimeMillis())
        return result
    }

    /** Outlives the calling menu and delivers the result on the UI dispatcher. */
    fun requestUpdateWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        durationHintMs: Long = 0L,
        onResult: (WaveformResult) -> Unit
    ) {
        scope.launch {
            val result = updateWaveform(context, mediaId, caches, durationHintMs = durationHintMs)
            withContext(NzikDispatchers.UI) {
                onResult(result)
            }
        }
    }

    /** After bounded startup retries, wait for the playing stream instead of polling an empty cache. */
    internal suspend fun staticWaveform(
        revisions: Flow<*>?,
        isComplete: suspend () -> Boolean,
        extract: suspend () -> WaveformResult,
    ): WaveformResult {
        val first = retryUntilReady(maxAttempts = 6, retryDelayMs = 500L, attempt = extract)
        if (revisions == null || (first !is WaveformResult.NoCache && first !is WaveformResult.NotReady)) return first
        // StateFlow replays the latest revision, including completion during the initial extraction.
        revisions.firstOrNull { it != null && isComplete() } ?: return first
        currentCoroutineContext().ensureActive()
        return extract()
    }

    /** Retries the attempt while the audio cache is incomplete. */
    internal suspend fun retryUntilReady(
        maxAttempts: Int,
        retryDelayMs: Long,
        attempt: suspend () -> WaveformResult
    ): WaveformResult {
        for (i in 1..maxAttempts) {
            val result = attempt()
            if (result !is WaveformResult.NotReady) {
                return result
            }
            Timber.tag(TAG).d("EXTRACT [retryUntilReady] NotReady, attempt $i/$maxAttempts")
            if (i < maxAttempts) {
                delay(retryDelayMs)
            }
        }
        return WaveformResult.NotReady
    }
}

internal fun Player.waveformDurationHint(mediaId: String): Long =
    if (currentMediaItem?.mediaId == mediaId && duration > 0) duration else 0L
