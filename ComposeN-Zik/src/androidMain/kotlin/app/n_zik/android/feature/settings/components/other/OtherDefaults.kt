package app.n_zik.android.feature.settings.components.other

import java.net.Proxy
import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.data.settings.defaultProxyPort
import app.n_zik.android.data.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.data.settings.isProxyEnabledKey
import app.n_zik.android.data.settings.logDebugEnabledKey
import app.n_zik.android.data.settings.otherLanguageAppAlbumKey
import app.n_zik.android.data.settings.otherLanguageAppArtistKey
import app.n_zik.android.data.settings.otherLanguageAppPlaylistKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.proxyHostnameKey
import app.n_zik.android.data.settings.proxyModeKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.regionOverrideKey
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
