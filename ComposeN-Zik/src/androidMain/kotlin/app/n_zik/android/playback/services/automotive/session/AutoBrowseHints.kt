package app.n_zik.android.playback.services.automotive.session

import android.os.Bundle
import android.service.media.MediaBrowserService.BrowserRoot
import androidx.media3.session.MediaConstants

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
