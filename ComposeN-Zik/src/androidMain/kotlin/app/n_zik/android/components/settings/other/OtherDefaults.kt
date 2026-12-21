package app.n_zik.android.components.settings.other

import java.net.Proxy
import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.core.settings.defaultProxyPort
import app.n_zik.android.core.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.core.settings.isProxyEnabledKey
import app.n_zik.android.core.settings.logDebugEnabledKey
import app.n_zik.android.core.settings.otherLanguageAppAlbumKey
import app.n_zik.android.core.settings.otherLanguageAppArtistKey
import app.n_zik.android.core.settings.otherLanguageAppPlaylistKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.proxyHostnameKey
import app.n_zik.android.core.settings.proxyModeKey
import app.n_zik.android.core.settings.proxyPortKey
import app.n_zik.android.core.settings.putEnum
import app.n_zik.android.core.settings.regionOverrideKey
import app.n_zik.innertube.Innertube

internal fun applyProxyDefaults(context: Context) {
    context.preferences.edit {
        putBoolean(isProxyEnabledKey, false)
        putString(proxyHostnameKey, "")
        putInt(proxyPortKey, defaultProxyPort)
        putEnum(proxyModeKey, Proxy.Type.HTTP)
        putString(regionOverrideKey, "")
    }
    Innertube.regionOverride = ""
    Innertube.regionOverrideActive = false
}

internal fun applyOtherDefaults(context: Context) {
    context.preferences.edit {
        putBoolean(isKeepScreenOnEnabledKey, false)
        putBoolean(logDebugEnabledKey, false)
        remove(otherLanguageAppAlbumKey)
        remove(otherLanguageAppArtistKey)
        remove(otherLanguageAppPlaylistKey)
    }
}
