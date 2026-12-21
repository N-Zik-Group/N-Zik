package app.n_zik.android.integration.bridge.audio

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.bridge.AudioQuality
import app.n_zik.android.integration.bridge.state.TrackMapping
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.core.network.datasource.okHttpDataSourceFactory
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.audioQualityToInnerTubeX
import app.n_zik.android.playback.services.streaming.completedDownload
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.playback.services.streaming.isInnerTubeSessionChangeCancellation
import app.n_zik.android.core.coroutines.NzikDispatchers

private const val TAG = "BridgeAudio"
private const val OCTET_STREAM = "application/octet-stream"
internal const val SNIFF_BYTES = 12
private const val YOUTUBE_VIDEO_ID_LENGTH = 11

/** Pause before retrying a resolution cancelled by an InnerTube session change (as the player). */
private const val SESSION_CHANGE_RETRY_DELAY_MS = 200L

/** What the forge needs to know about a library track (contract §8.1). */
internal class AudioTrackInfo(val durationMs: Long?)

/** Bytes of one audio answer, read off the main thread. */
internal interface AudioStream : Closeable {
    /** Up to [length] bytes into [buffer]; `-1` once every byte asked for was delivered. */
    suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int
}

/** Every remaining byte of this stream (small reads only: a file head). */
internal suspend fun AudioStream.readFully(): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(SNIFF_BYTES)
    while (true) {
        val read = read(buffer, 0, buffer.size)
        if (read < 0) return out.toByteArray()
        out.write(buffer, 0, read)
    }
}

/** A blocking [InputStream] as an [AudioStream]; the caller runs it on [NzikDispatchers.DATA]. */
internal fun InputStream.asAudioStream(): AudioStream = object : AudioStream {
    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int = this@asAudioStream.read(buffer, offset, length)

    override fun close() = this@asAudioStream.close()
}

/** The file behind a source vanished (local file deleted): `404`, not an upstream failure. */
internal class AudioSourceGoneException(message: String) : IOException(message)

/** The bytes of one track, with their total length and real type (contract §8.2). */
internal interface AudioByteSource {
    val length: Long

    /** Real type without parameters (`audio/webm`, `audio/mp4`…). */
    val contentType: String

    /** Opens the range before headers are sent, so a vanished file can return 404. */
    suspend fun openStream(position: Long, length: Long): AudioStream
}

internal sealed interface AudioOpenResult {
    class Ready(val source: AudioByteSource) : AudioOpenResult

    /** Unknown or restricted track, or local file gone: `404`. */
    data object NotFound : AudioOpenResult

    /** The stream could not be obtained upstream: `502 AUDIO_UPSTREAM_FAILED`. */
    data object UpstreamFailed : AudioOpenResult
}

/** Audio side of the phone for the PC bridge (contract §8). */
internal interface AudioLibrary {
    /** A track the phone can expose to the paired client, or `null` (forge `404`). */
    suspend fun track(trackId: String): AudioTrackInfo?

    /** Resolves the track to its bytes at [quality] (ignored for local and downloaded tracks). */
    suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult

    companion object {
        /** No phone behind the server (tests): nothing to serve. */
        val EMPTY: AudioLibrary = object : AudioLibrary {
            override suspend fun track(trackId: String): AudioTrackInfo? = null
            override suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult = AudioOpenResult.NotFound
        }
    }
}

/** Real audio type of contract §8.2: declared type without its parameters, else sniffed. */
internal object AudioTypes {

    /** `audio/webm; codecs="opus"` → `audio/webm`; `null` when blank or not a type. */
    fun normalize(declared: String?): String? =
        declared?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.contains('/') && it != OCTET_STREAM }

    /** Type from the first bytes of a file; `null` when not recognised. */
    fun sniff(bytes: ByteArray): String? {
        fun ascii(offset: Int, text: String) =
            bytes.size >= offset + text.length && String(bytes, offset, text.length, Charsets.US_ASCII) == text
        return when {
            ascii(0, "fLaC") -> "audio/flac"
            ascii(0, "OggS") -> "audio/ogg"
            bytes.size >= 4 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte() -> "audio/webm"
            ascii(4, "ftyp") -> "audio/mp4"
            ascii(0, "RIFF") && ascii(8, "WAVE") -> "audio/wav"
            ascii(0, "ID3") -> "audio/mpeg"
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0 -> "audio/mpeg"
            else -> null
        }
    }

    fun resolve(declared: String?, head: ByteArray?): String =
        normalize(declared) ?: head?.let(::sniff) ?: OCTET_STREAM
}

/** `low`/`high` → the phone's equivalent setting, `auto` → the phone's own [phoneSetting] (contract §1.1). */
internal fun AudioQuality.toQualityFormat(phoneSetting: AudioQualityFormat): AudioQualityFormat = when (this) {
    AudioQuality.LOW -> AudioQualityFormat.Low
    AudioQuality.HIGH -> AudioQualityFormat.High
    AudioQuality.AUTO -> phoneSetting
}

/** Reads at most [remaining] bytes of [input]; ending early is an [IOException]. */
internal class BoundedInputStream(private val input: InputStream, private var remaining: Long) : InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (remaining <= 0) return -1
        val read = input.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (read < 0) throw IOException("Source ended $remaining bytes early")
        remaining -= read
        return read
    }

    override fun close() = input.close()
}

/** Reads successive bounded requests across a range and treats an empty request as premature EOF. */
internal class SequentialStream(
    private var position: Long,
    private var remaining: Long,
    private val openAt: (position: Long, remaining: Long) -> UpstreamConnection,
) : AudioStream {
    private var current: UpstreamConnection? = if (remaining > 0) openAt(position, remaining) else null
    private var readSinceOpen = 0L

    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return -1
        while (true) {
            val connection = current ?: openAt(position, remaining).also {
                current = it
                readSinceOpen = 0
            }
            val read = connection.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
            if (read < 0) {
                if (readSinceOpen == 0L) throw IOException("Source ended $remaining bytes early")
                closeCurrent()
                continue
            }
            position += read
            remaining -= read
            readSinceOpen += read
            return read
        }
    }

    private fun closeCurrent() {
        val connection = current ?: return
        current = null
        runCatching { connection.close() }.onFailure { Timber.tag(TAG).w(it, "Could not close an audio source") }
    }

    override fun close() = closeCurrent()
}

/** Read-only phone audio relay with a pinned source per track and quality. */
@OptIn(UnstableApi::class)
internal class PhoneAudioLibrary(
    context: Context,
    private val memo: AudioSourceMemo = AudioSourceMemo(),
) : AudioLibrary {
    private val appContext = context.applicationContext
    private val resolver = OnlineAudioResolver(
        resolveUpstream = ::resolveFromInnerTube,
        refreshAfterRejection = { InnerTubeXPlayer.refreshAfterStreamRejection() },
    )

    /** Upstream requests with the player's HTTP stack (same client and cookie), without any cache. */
    private val upstream = UpstreamOpener { stream, position, length ->
        val spec = DataSpec.Builder()
            .setUri(stream.url.toUri())
            .setHttpRequestHeaders(stream.headers)
            .setPosition(position)
            .setLength(length)
            .build()
        appContext.okHttpDataSourceFactory.createDataSource().openConnection(spec)
    }

    override suspend fun track(trackId: String): AudioTrackInfo? = withContext(NzikDispatchers.DATA) {
        val song = Database.songTable.findByIdDirect(trackId) ?: return@withContext null
        if (parentalControlEnabled() && song.title.isExplicitPlaybackTitle()) return@withContext null
        AudioTrackInfo(TrackMapping.durationTextToMs(song.durationText))
    }

    override suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult =
        withContext(NzikDispatchers.DATA) {
            try {
                if (isRestricted(trackId)) return@withContext AudioOpenResult.NotFound
                memo.getOrOpen(trackId, quality) {
                    if (trackId.startsWith(LOCAL_KEY_PREFIX)) return@getOrOpen openLocal(trackId)
                    downloaded(trackId)?.let { return@getOrOpen AudioOpenResult.Ready(it) }
                    openOnline(trackId, quality)
                }
            } catch (_: ExplicitContentException) {
                AudioOpenResult.NotFound
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Could not open the audio of $trackId")
                AudioOpenResult.UpstreamFailed
            }
        }

    private fun parentalControlEnabled(): Boolean =
        appContext.preferences.getBoolean(parentalControlEnabledKey, false)

    private suspend fun isRestricted(trackId: String): Boolean =
        parentalControlEnabled() &&
            Database.songTable.findByIdDirect(trackId)?.title?.isExplicitPlaybackTitle() == true

    // --- Local file (contract §1.1: quality ignored) ---

    private fun openLocal(trackId: String): AudioOpenResult {
        val mediaStoreId = trackId.removePrefix(LOCAL_KEY_PREFIX).toLongOrNull() ?: return AudioOpenResult.NotFound
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId)
        val resolver = appContext.contentResolver
        val length = try {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        } catch (e: FileNotFoundException) {
            null
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Local file of $trackId not readable")
            null
        } catch (e: IllegalArgumentException) {
            // Provider rejecting the id (no such media): the file is not there
            Timber.tag(TAG).w(e, "Local file of $trackId unknown to its provider")
            null
        } catch (e: IllegalStateException) {
            Timber.tag(TAG).w(e, "Local file of $trackId unavailable from its provider")
            null
        }
        if (length == null || length < 0) return AudioOpenResult.NotFound
        val head = runCatching { readLocalHead(resolver, uri, length) }.getOrNull()
        return AudioOpenResult.Ready(LocalAudioSource(resolver, uri, length, AudioTypes.resolve(resolver.getType(uri), head)))
    }

    private fun readLocalHead(resolver: ContentResolver, uri: Uri, length: Long): ByteArray =
        openLocalStream(resolver, uri, 0, minOf(SNIFF_BYTES.toLong(), length)).use { it.readBytes() }

    private class LocalAudioSource(
        private val resolver: ContentResolver,
        private val uri: Uri,
        override val length: Long,
        override val contentType: String,
    ) : AudioByteSource {
        override suspend fun openStream(position: Long, length: Long): AudioStream =
            openLocalStream(resolver, uri, position, length).asAudioStream()
    }

    // --- Completed download (served as is, whatever the quality) ---

    /** The completed download of [videoId], `null` when there is none or it cannot be read (upstream then). */
    private suspend fun downloaded(videoId: String): AudioByteSource? = try {
        openDownload(videoId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag(TAG).w(e, "Download of $videoId unreadable, relaying it from upstream")
        null
    }

    private suspend fun openDownload(videoId: String): DownloadAudioSource? {
        // The downloads map is only filled once the download manager exists
        MyDownloadHelper.getDownloadManager(appContext)
        val download = completedDownload(videoId) ?: return null
        val cache = MyDownloadHelper.getDownloadCache(appContext)
        val uri = "$DOWNLOAD_URI_PREFIX$videoId".toUri()
        return DownloadAudioSource.open(cache, download, uri, declaredMimeType = {
            Database.formatTable.findBySongIdDirect(videoId)?.mimeType
        })
    }

    // --- Online track, relayed at the requested quality ---

    private suspend fun openOnline(videoId: String, quality: AudioQuality): AudioOpenResult {
        val phoneSetting = appContext.preferences.getEnum(audioQualityFormatKey, AudioQualityFormat.Auto)
        // Same mapping and metered-network rule as the phone's own playback
        val innerTubeQuality = audioQualityToInnerTubeX(quality.toQualityFormat(phoneSetting), appContext.isConnectionMetered())
        val pinned = resolver.resolve(videoId, innerTubeQuality)
        return AudioOpenResult.Ready(OnlineAudioSource(videoId, innerTubeQuality, pinned, resolver, upstream))
    }

    /** InnerTubeX resolution for the bridge only: nothing of the result is stored for the player. */
    private suspend fun resolveFromInnerTube(videoId: String, quality: InnerTubeXAudioQuality): ResolvedStream {
        if (videoId.length != YOUTUBE_VIDEO_ID_LENGTH) throw UnmatchedSongException()
        if (isRestricted(videoId)) throw ExplicitContentException()
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
        val data = playbackData(videoId, quality, connectivity)
        val length = data.format.contentLength?.takeIf { it > 0 }
            ?: throw IOException("Upstream size of $videoId unknown")
        val boundedRequests = (data.requireBoundedRange || data.useRangeChunks) && data.rangeChunkSizeBytes > 0
        return ResolvedStream(
            // As the player: the whole format as a URL range, bytes asked for by the Range header
            url = "${data.streamUrl}&range=0-$length",
            headers = data.streamHeaders,
            itag = data.format.itag,
            contentLength = length,
            mimeType = data.format.mimeType,
            chunkSizeBytes = if (boundedRequests) data.rangeChunkSizeBytes else 0L,
            expiresAtMs = System.currentTimeMillis() + data.streamExpiresInSeconds.coerceAtLeast(0) * 1_000L,
        )
    }

    /** [InnerTubeXPlayer.playerResponseForPlayback], retried once after an InnerTube session change. */
    private suspend fun playbackData(
        videoId: String,
        quality: InnerTubeXAudioQuality,
        connectivity: ConnectivityManager,
    ): InnerTubeXPlayer.PlaybackData {
        try {
            return requestPlaybackData(videoId, quality, connectivity)
        } catch (e: CancellationException) {
            if (!isInnerTubeSessionChangeCancellation(e)) throw e
        }
        delay(SESSION_CHANGE_RETRY_DELAY_MS)
        return try {
            requestPlaybackData(videoId, quality, connectivity)
        } catch (e: CancellationException) {
            if (isInnerTubeSessionChangeCancellation(e)) throw IOException("InnerTube session kept changing", e)
            throw e
        }
    }

    private suspend fun requestPlaybackData(videoId: String, quality: InnerTubeXAudioQuality, connectivity: ConnectivityManager) =
        InnerTubeXPlayer.playerResponseForPlayback(
            videoId = videoId,
            audioQuality = quality,
            connectivityManager = connectivity,
        ).getOrThrow()

    private companion object {
        const val DOWNLOAD_URI_PREFIX = "nzik-download://"
    }
}

/** Bytes [position]..[position] + [length] − 1 of a local file; a vanished file is [AudioSourceGoneException]. */
private fun openLocalStream(resolver: ContentResolver, uri: Uri, position: Long, length: Long): InputStream {
    val descriptor = try {
        resolver.openFileDescriptor(uri, "r")
    } catch (e: FileNotFoundException) {
        throw AudioSourceGoneException("Local file gone")
    } catch (e: SecurityException) {
        throw AudioSourceGoneException("Local file no longer readable")
    } catch (e: IllegalArgumentException) {
        throw AudioSourceGoneException("Local file unknown to its provider")
    } catch (e: IllegalStateException) {
        throw AudioSourceGoneException("Local file unavailable from its provider")
    } ?: throw AudioSourceGoneException("Local file gone")
    val input = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
    try {
        input.channel.position(position)
    } catch (e: IOException) {
        input.close()
        throw e
    }
    return BoundedInputStream(input, length)
}
