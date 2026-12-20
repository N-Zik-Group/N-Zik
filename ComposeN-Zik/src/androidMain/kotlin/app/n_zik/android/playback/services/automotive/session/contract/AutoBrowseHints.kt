package app.n_zik.android.playback.services.automotive.session.contract

import android.os.Bundle
import android.service.media.MediaBrowserService.BrowserRoot
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import timber.log.Timber

import app.n_zik.android.BuildConfig

internal fun standardBrowseHints(hints: Bundle?): List<String> = listOf(
    BrowserRoot.EXTRA_SUGGESTED, BrowserRoot.EXTRA_RECENT, BrowserRoot.EXTRA_OFFLINE,
    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
    MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT,
    MediaConstants.EXTRA_KEY_ROOT_CHILDREN_BROWSABLE_ONLY,
    "androidx.media.MediaBrowserCompat.Extras.KEY_ROOT_CHILDREN_SUPPORTED_FLAGS",
    "android.media.browse.CONTENT_STYLE_SUPPORTED",
).mapNotNull { key ->
    @Suppress("DEPRECATION")
    val value = hints?.get(key)
    if (value is Boolean || value is Int) "$key=$value" else null
}

internal fun logAutoConnection(controller: MediaSession.ControllerInfo) {
    if (BuildConfig.DEBUG && Timber.treeCount > 0) {
        runCatching {
            val hints = controller.connectionHints
            val keys = hints.keySet().sorted().take(32)
            Timber.tag("AutoConnection").d(
                "client=%s uid=%d version=%d interface=%d trusted=%s verified=%s maxItemCommands=%d hintKeys=%s standardHints=%s",
                controller.packageName, controller.uid, controller.controllerVersion, controller.interfaceVersion,
                controller.isTrusted, controller.isPackageNameVerified, controller.maxCommandsForMediaItems,
                keys, standardBrowseHints(hints),
            )
        }.onFailure { Timber.tag("AutoConnection").d("Connection diagnostics unavailable") }
    }
}
