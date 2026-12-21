package app.n_zik.android.feature.player.screen.artwork

import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import app.n_zik.android.R
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.LoginRequiredException
import app.n_zik.android.playback.exceptions.NoInternetException
import app.n_zik.android.playback.exceptions.PlayableFormatNonSupported
import app.n_zik.android.playback.exceptions.PlayableFormatNotFoundException
import app.n_zik.android.playback.exceptions.TimeoutException
import app.n_zik.android.playback.exceptions.UnknownException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.exceptions.VideoIdMismatchException

internal data class ThumbnailPlaybackErrorNotice(@StringRes val message: Int, val warning: Boolean)

@OptIn(UnstableApi::class)
internal fun thumbnailPlaybackErrorNotice(error: Throwable, isLocal: Boolean): ThumbnailPlaybackErrorNotice {
    val cause = error.cause?.cause
    val httpFailure = generateSequence(error.cause) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()
    val message = when {
        isLocal -> R.string.player_error_local_file_not_found
        httpFailure?.responseCode == 403 -> R.string.downloads_error_server_restriction
        else -> when (cause) {
            is UnresolvedAddressException, is UnknownHostException -> R.string.downloads_error_network
            is PlayableFormatNotFoundException -> R.string.player_error_no_playable_format
            is UnplayableException -> R.string.player_error_source_deleted
            is LoginRequiredException -> R.string.downloads_error_server_restriction
            is VideoIdMismatchException -> R.string.player_error_video_id_mismatch
            is PlayableFormatNonSupported -> R.string.player_error_unsupported_format
            is NoInternetException -> R.string.common_error_no_internet
            is TimeoutException -> R.string.common_error_connection_timeout
            is ExplicitContentException -> R.string.parental_control_is_enabled
            is UnknownException -> R.string.common_error_unknown
            else -> R.string.player_error_unknown
        }
    }
    return ThumbnailPlaybackErrorNotice(message, warning = cause is ExplicitContentException)
}
