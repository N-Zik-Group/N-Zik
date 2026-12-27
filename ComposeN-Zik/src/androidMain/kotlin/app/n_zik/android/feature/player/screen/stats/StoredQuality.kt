package app.n_zik.android.feature.player.screen.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.metadata.numericRepresentation
import app.n_zik.android.playback.services.metadata.withMissingPlaybackFields
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.audioQualityToInnerTubeX
import app.n_zik.android.playback.services.streaming.completedDownload
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.streamingRendition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

/** A song can have several encodings. Never copy a previous stream's bitrate to another file. */
internal fun Format.withStoredQuality(row: Format?): Format {
    val identity = numericRepresentation() ?: return this
    if (row == null || row.songId != songId || row.numericRepresentation() != identity) return this
    return withMissingPlaybackFields(row)
}

/** A read-only hint for an idle player. No network request or full-file digest on the UI path. */
@Composable
@UnstableApi
internal fun storedQuality(mediaId: String): PlaybackAudioSourceInfo? {
    val binder = LocalPlayerServiceBinder.current ?: return null
    val id = mediaId.substringAfterLast('/')
    if (id.isBlank() || id.startsWith(LOCAL_KEY_PREFIX)) return null
    val context = LocalContext.current.applicationContext
    return key(binder, id) {
        val hint by produceState<PlaybackAudioSourceInfo?>(null) {
            if (binder.player.currentMediaItem?.mediaId?.substringAfterLast('/') != id) return@produceState
            val result = withContext(NzikDispatchers.DATA) {
                try {
                    val owner = binder.service.storedPlaybackMetadata ?: return@withContext null
                    if (!owner.ownsStorage()) return@withContext null
                    val download = completedDownload(id)
                    val type: PlaybackSourceType
                    val format: Format
                    if (download != null) {
                        val cacheKey = download.request.cacheKey
                        val length = download.contentLength
                        if (length <= 0 || !binder.downloadCache.isCached(cacheKey, 0, length)) return@withContext null
                        format = binder.downloadCache.playbackDownloadFormat(id, cacheKey, length) ?: return@withContext null
                        type = PlaybackSourceType.Downloaded
                    } else {
                        val saved = binder.cache.streamingRendition(id) ?: return@withContext null
                        val length = saved.format.contentLength ?: return@withContext null
                        if (length <= 0 || !binder.cache.isCached(id, 0, length)) return@withContext null
                        val preference = context.preferences.getEnum(audioQualityFormatKey, AudioQualityFormat.Auto)
                        val target = audioQualityToInnerTubeX(preference, context.isConnectionMetered()).name
                        if (saved.quality != target && NetworkQualityHelper.isNetworkConnected(context)) return@withContext null
                        format = saved.format
                        type = PlaybackSourceType.Cached
                    }
                    val row = Database.formatTable.findBySongIdDirect(id)
                    if (!owner.ownsStorage() || completedDownload(id)?.request != download?.request) return@withContext null
                    PlaybackAudioSourceInfo(id, type, format.withStoredQuality(row))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Timber.tag("StoredQuality").d(failure, "Stored audio details unavailable")
                    null
                }
            }
            if (binder.player.currentMediaItem?.mediaId?.substringAfterLast('/') == id) value = result
        }
        hint
    }
}
