package app.n_zik.android.feature.settings.components.network

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.R
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper.Restriction
import app.n_zik.android.data.settings.isConnectionMeteredEnabled
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.saveDataWhileRoamingKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NetworkSettingsPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun store(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Before fun setUp() {
        listOf("preferences", "preferences_network-test", "preferences_untouched", "app_settings").forEach {
            store(it).edit().clear().commit()
        }
        setActiveProfile("network-test", context)
    }
    @After fun tearDown() { setActiveProfile("default", context) }

    private val clients = listOf("web_remix", "android_vr", "visionos", "tv_embedded", "tv_simply", "tv_html5", "android_creator", "android", "ios", "ipados", "web", "web_creator", "mobile")
    private val defaults: Map<String, Any> = mapOf(
        "isConnectionMeteredEnabled" to false,
        followAndroidDataSaverKey to true,
        saveDataWhileRoamingKey to true,
        allowMobileDownloadsKey to false,
        "autoDownloadSong" to false,
        "autoDownloadSongWhenLiked" to false,
        "autoDownloadSongWhenAlbumBookmarked" to false,
        "autoDownloadSongWhenPlaylistBookmarked" to false,
        "audioQualityFormat" to "Auto",
        "downloadQualityFormat" to "Auto",
        "imageQualityFormat" to "Auto",
        "fullOfflineModeEnabled" to false,
        "stream_client_restart_needed" to false,
        "stream_client_web_remix" to true,
        "stream_client_android_vr" to true,
    )

    @Test fun `automatic restrictions follow independent opt outs and ignore ordinary mobile data`() {
        val states = listOf(false, true)
        for (roaming in states) for (saver in states) {
            for (saveRoaming in states) for (followSaver in states) {
                val expected = when {
                    roaming && saveRoaming -> Restriction.ROAMING
                    saver && followSaver -> Restriction.DATA_SAVER
                    else -> Restriction.NONE
                }
                assertEquals(expected, NetworkQualityHelper.automaticRestriction(roaming, saver, saveRoaming, followSaver))
            }
        }
        context.preferences.edit().putBoolean("isConnectionMeteredEnabled", true)
            .putBoolean(followAndroidDataSaverKey, false).putBoolean(saveDataWhileRoamingKey, false).commit()
        assertEquals(Restriction.MANUAL, NetworkQualityHelper.restriction(context))
    }

    @Test fun `metered connection getter agrees before and after network reset`() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val firstRun = isConnectionMeteredEnabled()
        assertEquals(false, firstRun)
        context.preferences.edit().putBoolean("isConnectionMeteredEnabled", true).commit()
        assertTrue(isConnectionMeteredEnabled())

        applyNetworkDefaults(context)

        assertEquals(firstRun, isConnectionMeteredEnabled())
    }

    @Test fun `reset preserves the original profile and legacy client store split`() {
        val editor = context.preferences.edit()
        defaults.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, !value)
                is String -> editor.putString(key, "changed")
            }
        }
        editor.putString("navigationBarPosition", "Left").putString("unrelated", "keep").commit()
        store("preferences_untouched").edit().putString("audioQualityFormat", "High").commit()
        val legacyEditor = store("preferences").edit()
        clients.forEach { legacyEditor.putBoolean("stream_client_$it", false) }
        legacyEditor.putString("streamClientsOrder", "[]")
            .putString("preferred_stream_client", "changed")
            .putString("legacy-unrelated", "keep").commit()
        val globalBefore = store("app_settings").all.toMap()
        applyNetworkDefaults(context)
        assertTrue(context.preferences.getBoolean(allowMobileDownloadsKey, false))
        assertTrue(context.preferences.getBoolean(followAndroidDataSaverKey, false))
        assertTrue(context.preferences.getBoolean(saveDataWhileRoamingKey, false))
        assertTrue(context.preferences.getBoolean("autoDownloadSongWhenLiked", false))
        assertEquals("changed", context.preferences.getString("downloadQualityFormat", null))
        applyDownloadDefaults(context)
        defaults.forEach { (key, expected) -> assertEquals(key, expected, context.preferences.all[key]) }
        clients.forEach { assertEquals(it, true, store("preferences").all["stream_client_$it"]) }
        assertEquals(clients.joinToString(prefix = "[", postfix = "]", separator = ",") { "\"$it\"" }, store("preferences").getString("streamClientsOrder", null))
        assertEquals(false, context.preferences.getBoolean("fullOfflineModeEnabled", true))
        assertEquals("Left", context.preferences.getString("navigationBarPosition", null))
        assertEquals("keep", context.preferences.getString("unrelated", null))
        assertEquals("High", store("preferences_untouched").getString("audioQualityFormat", null))
        assertEquals(globalBefore, store("app_settings").all)
        assertEquals("WEB_REMIX", store("preferences").getString("preferred_stream_client", null))
        assertEquals("keep", store("preferences").getString("legacy-unrelated", null))
        assertTrue(!context.preferences.contains("streamClientsOrder"))
        assertTrue(!context.preferences.contains("preferred_stream_client"))
        val legacyFirst = store("preferences").all.toMap()
        val first = context.preferences.all.toMap()
        applyNetworkDefaults(context)
        assertEquals(first, context.preferences.all)
        assertEquals(legacyFirst, store("preferences").all)
    }

    @Test fun `network settings resolve registered cards and destinations`() {
        val cards = SettingsCards.filter { it.tab == 6 }
        assertEquals(R.string.bridge_server, cards.single { it.focusId == "pcserver" }.titleRes)
        assertEquals(R.string.settings_network_offline_mode_label, cards.single { it.focusId == "offline" }.titleRes)
        val entries = AllSettingsEntryTargets.filter { it.tab == 6 }
        assertEquals(R.string.settings_network_offline_mode_label, entries.single { it.id == "embedded.offline.offline_mode" }.cardTitleRes)
        assertEquals(R.string.downloads_title, entries.single {
            it.id == "network.download.settings_enable_autodownload_song_when_playlist_bookmarked"
        }.cardTitleRes)
    }
}
