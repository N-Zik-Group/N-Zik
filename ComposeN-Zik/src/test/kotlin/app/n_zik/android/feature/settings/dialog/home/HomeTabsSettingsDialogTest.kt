package app.n_zik.android.feature.settings.dialog.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.homeTabsOrderKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeTabsSettingsDialogTest {
    @Test
    fun `stored order keeps the first known occurrence with its own preference`() {
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("tabs_order_test", Context.MODE_PRIVATE)
        prefs.edit().clear()
            .putString(homeTabsOrderKey, """["albums","unknown","songs","albums"]""")
            .putBoolean("hometab_albums_enabled", false)
            .putBoolean(enableQuickPicksPageKey, false)
            .commit()

        val (order, checks) = HomeTabsSettingsDialog.loadPrefs(prefs)
        assertEquals(listOf("albums", "songs", "quickpicks", "artists", "playlists"), order)
        assertEquals(listOf(false, true, false, true, true), checks)
        checks[0] = true
        order.removeAt(0)
        val fresh = HomeTabsSettingsDialog.loadPrefs(prefs)
        assertEquals("albums", fresh.first.first())
        assertEquals(false, fresh.second.first())
    }

    @Test
    fun `missing empty invalid and obsolete tabs use defaults`() {
        for (raw in listOf("", "[]", "[", """["unknown"]""")) {
            assertEquals(defaultHomeTabsOrder, HomeTabsSettingsDialog.parseOrder(raw))
        }
    }
}
