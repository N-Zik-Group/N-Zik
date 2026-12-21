package app.n_zik.android.feature.settings.components.other

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.R
import app.n_zik.android.data.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.data.settings.isProxyEnabledKey
import app.n_zik.android.data.settings.logDebugEnabledKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.proxyHostnameKey
import app.n_zik.android.data.settings.proxyModeKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.proxyUsernameKey
import app.n_zik.android.data.settings.regionOverrideKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.readProxyPort
import app.n_zik.innertube.Innertube
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OtherSettingsPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var originalRegion = ""
    private var originalRegionActive = false
    private val expected = mapOf<String, Any>(
        isProxyEnabledKey to false,
        proxyHostnameKey to "",
        proxyPortKey to 1080,
        proxyModeKey to Proxy.Type.HTTP.name,
        regionOverrideKey to "",
        isKeepScreenOnEnabledKey to false,
        logDebugEnabledKey to false,
    )

    @Before fun setUp() {
        originalRegion = Innertube.regionOverride
        originalRegionActive = Innertube.regionOverrideActive
        setActiveProfile("other-settings-test", context)
        context.preferences.edit().clear().commit()
    }

    @After fun tearDown() {
        Innertube.regionOverrideActive = false
        Innertube.regionOverride = originalRegion
        Innertube.regionOverrideActive = originalRegionActive
        context.preferences.edit().clear().commit()
        setActiveProfile("default", context)
    }

    @Test fun `reset restores region and preserves retired preferences and proxy credentials`() {
        val retained = mapOf(proxyUsernameKey to "retained-user", "proxyPasswordEncrypted" to "retained-encrypted", "unrelated" to "keep")
        context.preferences.edit().apply {
            retained.forEach { (key, value) -> putString(key, value) }
            putString(regionOverrideKey, "FR")
            putBoolean("extraspace", true)
            putBoolean(isProxyEnabledKey, true)
            putInt(proxyPortKey, 9999)
            putBoolean(showFoldersOnDeviceKey, false)
            putBoolean(parentalControlEnabledKey, true)
        }.commit()
        Innertube.regionOverride = "FR"
        Innertube.regionOverrideActive = true
        applyOtherDefaults(context)
        assertEquals("FR", Innertube.regionOverride)
        applyProxyDefaults(context)
        assertEquals("", Innertube.regionOverride)
        assertFalse(Innertube.regionOverrideActive)
        val outsideScope = mapOf("extraspace" to true, showFoldersOnDeviceKey to false, parentalControlEnabledKey to true)
        assertEquals(expected + retained + outsideScope, context.preferences.all)
        context.preferences.edit().putInt(proxyPortKey, 42).commit()
        Innertube.regionOverride = "FR"
        Innertube.regionOverrideActive = true
        applyOtherDefaults(context)
        assertEquals("FR", Innertube.regionOverride)
        applyProxyDefaults(context)
        assertEquals("", Innertube.regionOverride)
        assertFalse(Innertube.regionOverrideActive)
        assertEquals(expected + retained + outsideScope, context.preferences.all)
    }

    @Test fun `reset is scoped to the active profile`() {
        setActiveProfile("other-settings-untouched", context)
        context.preferences.edit().clear().putInt(proxyPortKey, 8123).commit()
        setActiveProfile("other-settings-test", context)
        applyOtherDefaults(context)
        assertEquals(expected - setOf(isProxyEnabledKey, proxyHostnameKey, proxyPortKey, proxyModeKey, regionOverrideKey), context.preferences.all)
        setActiveProfile("other-settings-untouched", context)
        assertEquals(mapOf(proxyPortKey to 8123), context.preferences.all)
        context.preferences.edit().clear().commit()
        setActiveProfile("other-settings-test", context)
    }

    @Test fun `proxy activated without editing the displayed port uses the same port as reset`() {
        context.preferences.edit().putString(proxyHostnameKey, "127.0.0.1")
            .putBoolean(isProxyEnabledKey, true).commit()
        assertFalse(context.preferences.contains(proxyPortKey))
        assertEquals(1080, context.preferences.readProxyPort())

        context.preferences.edit().putInt(proxyPortKey, 8123).commit()
        assertEquals(8123, context.preferences.readProxyPort())
        applyProxyDefaults(context)
        assertEquals(1080, context.preferences.readProxyPort())
    }

    @Test fun `other settings resolve registered cards and destinations`() {
        val cards = SettingsCards.filter { it.tab == 7 }
        fun destination(focus: String) = cards.single { it.focusId == otherSettingsFocus(focus) }.titleRes
        assertEquals(R.string.maintenance_title, destination("debug"))
        assertEquals(R.string.maintenance_title, destination("maintenance"))
        assertEquals(R.string.modules_title, destination("extensions"))
        assertEquals(R.string.recovery_center, destination("rescue"))
        assertNull(otherSettingsFocus("unknown"))
    }
}
