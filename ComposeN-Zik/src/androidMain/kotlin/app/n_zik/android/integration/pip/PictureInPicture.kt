package app.n_zik.android.integration.pip

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.configuration.isAtLeastAndroid12
import timber.log.Timber

private fun logError(throwable: Throwable) = Timber.tag("PictureInPicture").e(throwable, "An error occurred")

val isPipSupported: Boolean by lazy { supportsPictureInPicture(appContext()) }

internal fun supportsPictureInPicture(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Enters picture-in-picture only when the device advertises support. */
fun Activity.maybeEnterPip(): Boolean {
    if (!supportsPictureInPicture(this)) return false
    return runCatching {
        enterPictureInPictureMode(PictureInPictureParams.Builder().build())
    }.onFailure(::logError).getOrDefault(false)
}

fun Activity.setAutoEnterPip(autoEnterIfPossible: Boolean) = if (isAtLeastAndroid12) setPictureInPictureParams(
    PictureInPictureParams.Builder()
        .setAutoEnterEnabled(autoEnterIfPossible)
        .build()
) else Unit

@Composable
fun rememberPipHandler(key: Any = Unit): PipHandler {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityNullable() }
    return remember(activity, key) {
        PipHandler(enterPip = { activity?.maybeEnterPip() })
    }
}

@Immutable
data class PipHandler(
    private val enterPip: () -> Boolean?,
) {
    fun enterPictureInPictureMode() = enterPip() == true
}
