package app.n_zik.android.playback.exceptions

import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import app.n_zik.android.R

internal fun mediaErrorMessage(cause: Throwable?): Int? = when (cause) {
    is UnresolvedAddressException, is UnknownHostException -> R.string.downloads_error_network
    is PlayableFormatNotFoundException -> R.string.player_error_no_playable_format
    is UnplayableException -> R.string.player_error_source_deleted
    is LoginRequiredException -> R.string.downloads_error_server_restriction
    is VideoIdMismatchException -> R.string.player_error_video_id_mismatch
    is PlayableFormatNonSupported -> R.string.player_error_unsupported_format
    is NoInternetException -> R.string.common_error_no_internet
    is TimeoutException -> R.string.common_error_connection_timeout
    else -> null
}
