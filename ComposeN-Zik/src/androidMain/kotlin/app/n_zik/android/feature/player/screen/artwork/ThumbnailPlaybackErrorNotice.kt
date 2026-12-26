package app.n_zik.android.feature.player.screen.artwork

import app.n_zik.android.playback.exceptions.mediaErrorMessage

import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import app.n_zik.android.R
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnknownException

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
        else -> mediaErrorMessage(cause) ?: when (cause) {
            is ExplicitContentException -> R.string.parental_control_is_enabled
            is UnknownException -> R.string.common_error_unknown
            else -> R.string.player_error_unknown
        }
    }
    return ThumbnailPlaybackErrorNotice(message, warning = cause is ExplicitContentException)
}
