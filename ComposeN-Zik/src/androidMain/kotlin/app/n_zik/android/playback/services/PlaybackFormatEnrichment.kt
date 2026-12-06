package app.n_zik.android.playback.services

import java.util.Collections

import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.Request
import timber.log.Timber

import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.models.Format
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.models.PlayerResponse

private val PARTIAL_CONTENT_RANGE = Regex("""bytes\s+0-0/(\d+)""", RegexOption.IGNORE_CASE)
private val UNSATISFIED_CONTENT_RANGE = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)

/** Deduplicates requests per video until a hard failure or an explicit stream reset. */
internal class FormatFetchGate {
    private val marked = Collections.synchronizedSet(mutableSetOf<String>())

    /** Claims [videoId] for a single fetch. */
    fun tryMark(videoId: String): Boolean = marked.add(videoId)

    /** Releases a previously marked id so the next open may retry (hard failures only). */
    fun release(videoId: String) {
        marked.remove(videoId)
    }

    /** Allows new fetches after stream settings change. */
    fun clear() {
        marked.clear()
    }
}

private val formatFetchGate = FormatFetchGate()

internal fun clearFormatFetchGate() {
    formatFetchGate.clear()
}

internal fun enrichPlaybackFormat(
    videoId: String,
    isNetworkConnected: () -> Boolean,
    fetchMetadata: suspend (String) -> Result<PlayerResponse>,
) {
    if (videoId.startsWith(LOCAL_KEY_PREFIX)) return
    if (videoId.length != 11) return
    if (!isNetworkConnected()) {
        Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing skipped for $videoId: no network")
        return
    }
    // Mark before dispatch so repeated opens cannot queue another fetch.
    if (!formatFetchGate.tryMark(videoId)) return
    val generation = streamUrlCache.generation(videoId)
    val owner = boundProcessStorageIdentity()
    scope.launch(NzikDispatchers.PLAYBACK) {
        try {
            val existing = Database.formatTable.findBySongIdDirect(videoId)
            if (existing?.downloadQuality != null && completedDownload(videoId) != null) return@launch
            if (existing != null) {
                Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: re-fetch $videoId (existing in DB)")
            } else {
                Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: new $videoId (no format in DB)")
            }

            val response = fetchMetadata(videoId).getOrNull() ?: run {
                // Request-level failure (network / session): release the gate so the next
                // re-open may retry; log the exit so the field log shows why it happened.
                formatFetchGate.release(videoId)
                Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no metadata response for $videoId (gate released, will retry)")
                return@launch
            }
            val api = response.streamingData?.adaptiveFormats
                ?.filter { it.isAudio && (it.url != null || it.signatureCipher != null) }
                ?.maxByOrNull { scoreCodec(it.mimeType) * 10000 + (it.bitrate ?: 0) }
                ?: run {
                    // Missing streaming data is transient. A response without selectable audio is stable.
                    if (response.streamingData == null) {
                        formatFetchGate.release(videoId)
                        Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no streamingData in response for $videoId (gate released, will retry)")
                    } else {
                        // Stable for this client (WEB_REMIX): keep the gate marked, no retry.
                        Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no adaptive audio format for $videoId (gate kept, no retry)")
                    }
                    return@launch
                }
            if (existing?.itag != null &&
                (existing.itag != api.itag || existing.mimeType != api.mimeType ||
                    existing.lastModified != api.lastModified)
            ) return@launch
            val apiPerceptual = response.playerConfig?.audioConfig?.perceptualLoudnessDb
            val apiLoudness = response.playerConfig?.audioConfig?.loudnessDb
            val codecs = api.mimeType.substringAfter("codecs=", "").removeSurrounding("\"").takeIf { it.isNotEmpty() }

            // Consult the Range response only when Room and the API have no length.
            val finalSize = existing?.contentLength?.takeIf { it > 0 }
                ?: api.contentLength?.takeIf { it > 0 }
                ?: runCatching {
                    val streamUri = resolveFormatUrl(api, "WEB_REMIX") ?: return@runCatching null
                    val rangeRequest = Request.Builder()
                        .header("Range", "bytes=0-0")
                        .url(streamUri.toString())
                        .build()
                    NetworkClientFactory.getCachelessClient().newCall(rangeRequest).execute().use { resp ->
                        val statusCode = resp.code
                        val contentRange = resp.header("Content-Range")
                        val contentLength = resp.header("Content-Length")
                        when (statusCode) {
                            206 -> contentRange?.let { PARTIAL_CONTENT_RANGE.find(it) }?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
                            416 -> contentRange?.let { UNSATISFIED_CONTENT_RANGE.find(it) }?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
                            200 -> contentLength?.toLongOrNull()?.takeIf { it > 0L }
                            else -> null
                        }
                    }
                }.onFailure { Timber.tag(STREAM_RESOLVER_TAG).w(it, "HEAD content-length failed for $videoId") }.getOrNull()
            val finalLoudness = existing?.loudnessDb ?: api.loudnessDb?.toFloat() ?: apiLoudness
            val finalPerceptual = existing?.perceptualLoudnessDb ?: apiPerceptual
            val finalBitrate = existing?.bitrate?.takeIf { it > 0 } ?: api.bitrate.toLong()
            val finalCodecs = existing?.codecs?.takeIf { it.isNotEmpty() } ?: codecs
            val finalSampleRate = existing?.sampleRate ?: api.audioSampleRate
            val finalChannels = existing?.audioChannels ?: api.audioChannels

            val formatToSave = Format(
                songId = videoId,
                itag = existing?.itag ?: api.itag,
                mimeType = existing?.mimeType ?: api.mimeType,
                bitrate = finalBitrate,
                contentLength = finalSize,
                lastModified = existing?.lastModified ?: api.lastModified,
                loudnessDb = finalLoudness,
                codecs = finalCodecs,
                sampleRate = finalSampleRate,
                perceptualLoudnessDb = finalPerceptual,
                audioChannels = finalChannels,
                playbackUrl = existing?.playbackUrl,
                downloadQuality = null
            )
            saveFormatSafe(
                formatToSave,
                isCurrent = { streamUrlCache.generation(videoId) == generation && boundProcessStorageIdentity() == owner },
                acceptsPrevious = { it == existing },
            )
            Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: videoId=$videoId" +
                " existing=${existing != null}" +
                " apiSize=${api.contentLength}" +
                " finalSize=$finalSize" +
                " loudness=$finalLoudness" +
                " perceptual=$finalPerceptual" +
                " bitrate=$finalBitrate" +
                " sampleRate=$finalSampleRate" +
                " channels=$finalChannels" +
                " codecs=$finalCodecs")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Timber.tag(STREAM_RESOLVER_TAG).w(e, "Failed to fetch missing format for $videoId")
            // Hard failure: release the gate so the next re-open may retry.
            formatFetchGate.release(videoId)
        }
    }
}

private fun scoreCodec(mimeType: String): Int = when {
    mimeType.contains("opus", ignoreCase = true) -> 2
    mimeType.contains("mp4a", ignoreCase = true) -> 1
    else -> 0
}

/** Uses the available direct URL without the legacy cipher pipeline. */
private fun resolveFormatUrl(
    format: PlayerResponse.StreamingData.Format,
    clientName: String
): Uri? {
    // Direct URL clients (no signature cipher, no n-transform)
    val webClients = setOf("WEB", "WEB_REMIX", "WEB_CREATOR", "TVHTML5", "TVHTML5_SIMPLY", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
    if (clientName !in webClients) {
        val directUrl = format.url ?: return null
        Timber.tag(STREAM_RESOLVER_TAG).d("Direct URL for $clientName: ${directUrl.take(80)}...")
        return directUrl.toUri()
    }

    val formatUrl = format.url
    val resolvedUri = if (formatUrl != null) {
        Uri.parse(formatUrl)
    } else {
        Timber.tag(STREAM_RESOLVER_TAG).w("No direct URL for web client $clientName (signatureCipher requires legacy cipher)")
        null
    }

    return resolvedUri
}
