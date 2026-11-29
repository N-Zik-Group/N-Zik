package app.n_zik.android.extensions.audiobar.utils

import android.content.ContentUris
import android.provider.MediaStore
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaDataSource
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import app.n_zik.android.playback.services.StreamingCacheReaders
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import app.n_zik.android.core.profiles.waveformsDir
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.isCurrentProcessStorageProfile
import app.n_zik.android.core.profiles.ProfileDataItem
import app.n_zik.android.core.profiles.isLegacyStorageShared
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.media3.common.C
import java.io.File
import java.io.FileOutputStream
import timber.log.Timber
import kotlin.math.abs
import java.io.IOException
import java.util.UUID

object WaveformExtractor {

    val refreshSignal = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    private val gson = Gson()
    private const val TARGET_SAMPLES = 150 // We want roughly 150 amplitude values for the UI
    private const val TAG = "NZik_AudioBar"

    // 40 x 500ms = 20s. A manual "Update waveform" click always races the terminal-state
    // deleteWaveform + refreshSignal (MyDownloadService's TerminalStateNotificationHelper),
//
    // which can take seconds to settle (merging, temp files finalizing). The previous 3s
    // budget (copied from the seekbar's per-round count without its outer retry loop) gave
//
    // up before the cache stabilized; this now runs on requestUpdateWaveform's own persistent
    // scope — no lifecycle reason to keep the budget short.
    private const val DEFAULT_RETRY_ATTEMPTS = 40
    private const val DEFAULT_RETRY_DELAY_MS = 500L

    // Owned scope for the manual "Update waveform" menu action (SupervisorJob via
    // NzikDispatchers.fireAndForget: one failed request must never cancel another in-flight
//
    // one). Deliberately NOT the caller's rememberCoroutineScope: menuState.hide() decomposes
    // the menu within ~300ms, but the bounded retry + native extraction can take seconds.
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

    /**
     * Classifies an extraction exception as [WaveformResult.NotReady] (transient — the download
     * cache had a hole at read time, expected to resolve once the download finishes) or
     * [WaveformResult.Failed] (a real, non-transient extraction error). Extracted as a pure
     * function so the classification logic is unit-testable without mocking media3 internals.
     */
    internal fun classifyExtractionFailure(e: Exception): WaveformResult {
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
    ): WaveformResult = extractWaveform(context, mediaId, caches, refreshFor = null)

    private suspend fun extractWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        refreshFor: ProfileStorageIdentity?,
    ): WaveformResult {
        Timber.tag(TAG).d("EXTRACT [$mediaId] getOrExtractWaveform called, caches=${caches.size}")
        return withContext(NzikDispatchers.DATA) {
            // We use filesDir instead of cacheDir so it survives a "Clear Cache" by the user —
            // the ACTIVE profile's waveforms folder (spec-profile-data-separation).
            if (refreshFor != null && !isCurrentProcessStorageProfile(context, refreshFor)) {
                return@withContext WaveformResult.Failed("Profile changed during extraction")
            }
            val profileId = refreshFor?.id ?: getActiveProfile(context)
            val target = refreshFor ?: profileStorageIdentity(context, profileId)
            val waveformDir = waveformsDir(context, profileId)

            val savedFile = File(waveformDir, "$mediaId.json")

            // A manual refresh must read the audio even when the last waveform is valid.
            if (refreshFor == null && savedFile.exists()) {
                Timber.tag(TAG).d("EXTRACT [$mediaId] Found existing JSON (${savedFile.length()} bytes)")
                try {
                    val type = object : TypeToken<List<Int>>() {}.type
                    val amplitudes: List<Int> = gson.fromJson(savedFile.readText(), type)
                    if (amplitudes.size >= TARGET_SAMPLES - 2) {
                        Timber.tag(TAG).d("EXTRACT [$mediaId] Loaded ${amplitudes.size} samples from JSON -> returning cached")
                        return@withContext WaveformResult.Success(amplitudes)
                    } else {
                        Timber.tag(TAG).w("EXTRACT [$mediaId] JSON had only ${amplitudes.size} samples (need ${TARGET_SAMPLES - 2}), will re-extract")
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e("EXTRACT [$mediaId] Failed to parse JSON: ${e.message}")
                }
            } else {
                Timber.tag(TAG).d("EXTRACT [$mediaId] No JSON file found, will extract from cache")
            }

            fun publish(amplitudes: List<Int>): WaveformResult {
                if (amplitudes.size < TARGET_SAMPLES - 2) {
                    return WaveformResult.Failed("Only ${amplitudes.size} samples extracted")
                }
                val saved = target != null && DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    if (target == profileStorageIdentity(context, profileId) &&
                        (refreshFor == null || isCurrentProcessStorageProfile(context, refreshFor)) &&
                        !isLegacyStorageShared(context, profileId, ProfileDataItem.WAVEFORMS)
                    ) {
                        waveformDir.mkdirs()
                        val staging = File.createTempFile("waveform-", ".tmp", waveformDir)
                        try {
                            staging.writeText(gson.toJson(amplitudes))
                            if (!staging.renameTo(savedFile)) throw IOException("Could not replace waveform")
                        } finally {
                            staging.delete()
                        }
                        true
                    } else false
                }
                if (!saved && refreshFor != null) return WaveformResult.Failed("Waveform storage is unavailable")
                return WaveformResult.Success(amplitudes)
            }

            if (mediaId.startsWith(LOCAL_KEY_PREFIX)) {
                val id = mediaId.removePrefix(LOCAL_KEY_PREFIX).toLongOrNull()
                    ?: return@withContext WaveformResult.Failed("Invalid local audio ID")
                return@withContext try {
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    publish(extractAmplitudesNative { setDataSource(context, uri, null) })
                } catch (error: Exception) {
                    classifyExtractionFailure(error)
                }
            }

            // Check if the audio file is fully cached
            var validCache: Cache? = null
            for ((index, cache) in caches.withIndex()) {
                val spans = cache.getCachedSpans(mediaId)
                Timber.tag(TAG).d("EXTRACT [$mediaId] Cache[$index] has ${spans.size} spans")
                if (spans.isNotEmpty()) {
                    validCache = cache
                    break
                }
            }

            if (validCache == null) {
                Timber.tag(TAG).w("EXTRACT [$mediaId] No valid cache found -> NoCache")
                return@withContext WaveformResult.NoCache
            }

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
                    .setKey(mediaId)
                    .build()

                val size = ds.open(spec)
                Timber.tag(TAG).d("EXTRACT [$mediaId] DataSource opened, size=$size bytes")
                if (size == 0L) {
                    Timber.tag(TAG).w("EXTRACT [$mediaId] DataSource size is 0 -> NotReady")
                    return@withContext WaveformResult.NotReady
                }

                val startTime = System.currentTimeMillis()
                val buffer = ByteArray(64 * 1024)
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val read = ds.read(buffer, 0, buffer.size)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
                ds.close()
                val copyTime = System.currentTimeMillis() - startTime
                Timber.tag(TAG).d("EXTRACT [$mediaId] Copied ${tempFile.length()} bytes to temp file in ${copyTime}ms")

                return@withContext publish(extractAmplitudesNative { setDataSource(tempFile.absolutePath) })
            } catch (e: Exception) {
                return@withContext classifyExtractionFailure(e)
            } finally {
                runCatching(ds::close)
                if (tempFile.exists()) {
                    tempFile.delete()
                    Timber.tag(TAG).d("EXTRACT [$mediaId] Cleaned up temp file")
                }
            }
        }
    }

    /**
     * Replaces the saved waveform only after decoding succeeds. Retries while the result is [WaveformResult.NotReady]
     * (transient cache state — spans still merging as a download completes). Mirrors the
     * seekbar's own retry semantics (6 attempts / 500ms) so both call sites treat a transient
     * cache state as "keep trying", not "fatal error". [maxAttempts]/[retryDelayMs] are
     * injectable so tests don't have to wait on real delays.
     */
    suspend fun updateWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        maxAttempts: Int = DEFAULT_RETRY_ATTEMPTS,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): WaveformResult {
        val profileId = getActiveProfile(context)
        val target = profileStorageIdentity(context, profileId) ?: return WaveformResult.Failed("Profile unavailable")
        val result = retryUntilReady(maxAttempts, retryDelayMs) {
            extractWaveform(context, mediaId, caches, refreshFor = target)
        }
        if (result is WaveformResult.Success) refreshSignal.tryEmit(System.currentTimeMillis())
        return result
    }

    /**
     * Fire-and-forget entry point for the manual "Update waveform" menu action: runs
     * [updateWaveform] on [scope] (object-owned, outlives the calling composable) and delivers
     * [onResult] on the main thread. Callers must not launch [updateWaveform] on their own
     * `rememberCoroutineScope` -- see the [scope] doc comment for why that silently swallows the
     * result once the menu closes.
     */
    fun requestUpdateWaveform(
        context: Context,
        mediaId: String,
        caches: List<Cache>,
        onResult: (WaveformResult) -> Unit
    ) {
        scope.launch {
            val result = updateWaveform(context, mediaId, caches)
            withContext(NzikDispatchers.UI) {
                onResult(result)
            }
        }
    }

    /** Retry loop extracted as a pure helper (dependency-injected [attempt]) so it is unit-testable without waiting on real delays or mocking the extractor itself. */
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

    private fun extractAmplitudesNative(setSource: MediaExtractor.() -> Unit): MutableList<Int> {
        val amplitudes = mutableListOf<Int>()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setSource()

            var format: MediaFormat? = null
            var mime: String? = null
            var audioTrackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val trackMime = trackFormat.getString(MediaFormat.KEY_MIME)
                if (trackMime != null && trackMime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    mime = trackMime
                    break
                }
            }

            if (audioTrackIndex == -1 || mime == null) return mutableListOf()

            extractor.selectTrack(audioTrackIndex)
            val durationUs = format?.getLong(MediaFormat.KEY_DURATION) ?: 0L
            if (durationUs <= 0) return mutableListOf()

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val windowDurationUs = durationUs / TARGET_SAMPLES
            val bufferInfo = MediaCodec.BufferInfo()

            for (step in 0 until TARGET_SAMPLES) {
                // Seek to the target point
                val targetTimeUs = step * windowDurationUs
                extractor.seekTo(targetTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                var maxAmplitude = 0
                var foundFrame = false
                var tries = 0

                // Decode a few frames around the seek point to get a reading
                while (!foundFrame && tries < 10) {
                    val inIndex = codec.dequeueInputBuffer(5000L)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        val sampleSize = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }

                    var outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                    while (outIndex >= 0) {
                        if (bufferInfo.size > 0) {
                            val outBuffer = codec.getOutputBuffer(outIndex)
                            if (outBuffer != null) {
                                outBuffer.position(bufferInfo.offset)
                                outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                
                                var sumSquares = 0.0
                                var count = 0
                                while (outBuffer.remaining() >= 2) {
                                    val low = outBuffer.get().toInt() and 0xFF
                                    val high = outBuffer.get().toInt()
                                    val sample = (high shl 8) or low
                                    val shortSample = sample.toShort().toFloat()
                                    sumSquares += (shortSample * shortSample)
                                    count++
                                }
                                
                                if (count > 0) {
                                    // Gnome Decibels uses Linear RMS. It gets dB from GStreamer and converts it BACK
                                    // to linear amplitude (10^(dB/20)). So we just calculate the Linear RMS directly!
                                    val rms = kotlin.math.sqrt(sumSquares / count)
                                    val scaledAmp = rms.toInt()
                                    
                                    if (scaledAmp > maxAmplitude) maxAmplitude = scaledAmp
                                }
                                foundFrame = true
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (foundFrame) break
                        outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                    }
                    tries++
                }
                
                // Flush codec to clear buffers for the next seek
                codec.flush()
                
                amplitudes.add(maxAmplitude)
            }
        } catch (e: Exception) {
            Timber.tag("NZik_AudioBar").e(e, "Error during native waveform extraction")
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (error: Exception) {
                Timber.tag("WaveformExtractor").d("Unable to release waveform codec (%s)", error.javaClass.simpleName)
            }
            extractor.release()
        }

        return amplitudes
    }

    private class ExoMediaDataSource(
        private val dataSourceFactory: DataSource.Factory,
        private val cacheKey: String
    ) : MediaDataSource() {

        private var dataSource: DataSource? = null
        private var currentPosition: Long = -1
        private var size: Long = -1

        init {
            val ds = dataSourceFactory.createDataSource()
            try {
                val spec = DataSpec.Builder()
                    .setUri(Uri.parse("https://fake.uri"))
                    .setKey(cacheKey)
                    .build()
                size = ds.open(spec)
            } catch (e: Exception) {
                Timber.tag("NZik_AudioBar").e(e, "ExoMediaDataSource init failed for $cacheKey")
            } finally {
                ds.close()
            }
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, readSize: Int): Int {
            return try {
                var ds = this.dataSource
                if (ds == null || position != currentPosition) {
                    ds?.close()
                    ds = dataSourceFactory.createDataSource()
                    this.dataSource = ds
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse("https://fake.uri"))
                        .setKey(cacheKey)
                        .setPosition(position)
                        .build()
                    val bytesToRead = ds.open(spec)
                    if (bytesToRead == 0L) {
                        return -1
                    }
                    currentPosition = position
                }
                
                var totalRead = 0
                while (totalRead < readSize) {
                    val bytesRead = ds.read(buffer, offset + totalRead, readSize - totalRead)
                    if (bytesRead <= 0) {
                        break
                    }
                    totalRead += bytesRead
                    currentPosition += bytesRead
                }
                return if (totalRead == 0) -1 else totalRead
            } catch (e: Exception) {
                Timber.tag("NZik_AudioBar").e("ExoMediaDataSource readAt failed at $position for $cacheKey: ${e.message}")
                return -1
            }
        }

        override fun getSize(): Long = size

        override fun close() {
            try {
                dataSource?.close()
            } catch (error: Exception) {
                Timber.tag("WaveformExtractor").d("Unable to close waveform data source (%s)", error.javaClass.simpleName)
            }
            dataSource = null
        }
    }
}
