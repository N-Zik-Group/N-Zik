package app.n_zik.android.extensions.pip

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.compose.persist.findActivityNullable
import app.n_zik.android.appContext
import app.n_zik.android.utils.isAtLeastAndroid12
import app.n_zik.android.utils.isAtLeastAndroid7
import app.n_zik.android.utils.isAtLeastAndroid8
import timber.log.Timber


private fun logError(throwable: Throwable) = Timber.tag("PictureInPicture").e(throwable, "An error occurred")

val isPipSupported: Boolean by lazy { isAtLeastAndroid8 && supportsPictureInPicture(appContext()) }

internal fun supportsPictureInPicture(context: Context): Boolean =
    isAtLeastAndroid8 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

@Suppress("DEPRECATION")
fun Activity.maybeEnterPip() = when {
    !isAtLeastAndroid7 -> false
    !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) -> false
    else -> runCatching {
        if (isAtLeastAndroid8) enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        else {
            enterPictureInPictureMode()
            true
        }
    }.onFailure(::logError).getOrDefault(false)
}

fun Activity.setAutoEnterPip(autoEnterIfPossible: Boolean) = if (isAtLeastAndroid12) setPictureInPictureParams(
    PictureInPictureParams.Builder()
        .setAutoEnterEnabled(autoEnterIfPossible)
        .build()
) else Unit

fun Activity.maybeExitPip() = when {
    !isAtLeastAndroid7 -> false
    !isInPictureInPictureMode -> false
    else -> runCatching {
        moveTaskToBack(false)
        application.startActivity(
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }.onFailure(::logError).isSuccess
}

@Composable
fun rememberPipHandler(key: Any = Unit): PipHandler {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityNullable() }
    return remember(activity, key) {
        PipHandler(
            enterPip = { activity?.maybeEnterPip() },
            exitPip = { activity?.maybeExitPip() }
        )
    }
}

@Immutable
data class PipHandler (
    private val enterPip: () -> Boolean?,
    private val exitPip: () -> Boolean?
) {
    fun enterPictureInPictureMode() = enterPip() == true
    fun exitPictureInPictureMode() = exitPip() == true
}
