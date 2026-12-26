package app.n_zik.android.feature.settings.components.common.reset

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.feature.rewind.data.scheduleRewindWork
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.defaultGlassQuality
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassFilmKey
import app.n_zik.android.design.glass.policy.glassProfileDefaults
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.search.parentCard
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.general.applyPlaybackDefaults
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.just
import io.mockk.Runs
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class AllSettingsDefaultsTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun store(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val secure get() = store("all-settings-secure")

    @Test fun `Playback reset touches only Playback queue and parental settings`() {
        val other = store("preferences_untouched")
        context.preferences.edit()
            .putBoolean(parentalControlEnabledKey, true)
            .putBoolean(persistentQueueKey, true)
            .putBoolean("skipSilence", true)
            .commit()
        other.edit().putBoolean(persistentQueueKey, true).commit()
        context.preferences.edit().putString("playbackFadeAudioDuration", "400ms").commit()
        applyPlaybackDefaults(context)
        assertEquals("Disabled", context.preferences.getString("playbackFadeAudioDuration", null))
        assertFalse(context.preferences.getBoolean(parentalControlEnabledKey, true))
        assertFalse(context.preferences.getBoolean(persistentQueueKey, true))
        assertTrue(context.preferences.getBoolean("pauseOnHeadphoneDisconnect", false))
        assertTrue(context.preferences.getBoolean("skipSilence", false))
        assertTrue(other.getBoolean(persistentQueueKey, false))
    }

    @Before fun setUp() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        check(context.writeProfileEntries(listOf("all-settings" to "All settings", "untouched" to "Untouched")))
        setActiveProfile("all-settings", context)
        context.preferences.edit().clear().putBoolean("pauseOnHeadphoneDisconnect", false)
            .putString("navigationBarPosition", "Left").putString("colorPaletteMode", "Light")
            .putBoolean("fullOfflineModeEnabled", true).putBoolean(glassEnabledKey, true)
            .putString("queue", "saved queue").putString("playlist-data", "saved playlists")
            .putString("syncDirection", "PUSH_ONLY").putBoolean("useLoginForBrowse", true)
            .putBoolean("onboarding_completed", true).commit()
        store("app_settings").edit().putString("profile-records", "saved profiles").commit()
        store("preferences_untouched").edit().clear().putString("navigationBarPosition", "Left").commit()
        secure.edit().clear().putBoolean("enableYoutubeLogin", true).putBoolean("enableYoutubeSync", true)
            .putString("ytCookie", "cookie").putString(discordPersonalAccessTokenKey, "token")
            .putString("discordAdvancedName", "custom status")
            .putString(lastfmSessionKey, "session").putString("proxyPassword", "password").commit()
        GlassStore(context).apply { setProfile(GlassQuality.Quality); setFloat(glassFilmKey, .263f) }
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns secure
        mockkObject(BackupManager)
        every { BackupManager.scheduleBackup(any(), BackupManager.INTERVAL_NONE) } just Runs
        every { BackupManager.scheduleBackup(any(), BackupManager.INTERVAL_NONE, any()) } just Runs
        mockkStatic(::scheduleRewindWork)
        every { scheduleRewindWork(any(), any()) } just Runs
    }

    @After fun tearDown() {
        unmockkAll()
        setActiveProfile("default", context)
    }

    @Test fun `all defaults are applied before one callback while user content and secrets survive repeatedly`() = runTest {
        val file = context.filesDir.resolve("all-settings-test-download").apply { writeText("download content") }
        val database = context.getDatabasePath("all-settings-test.db").apply { parentFile?.mkdirs(); writeText("database content") }
        var callbacks = 0
        try {
            repeat(2) {
                context.preferences.edit().putBoolean(parentalControlEnabledKey, true)
                    .putBoolean(actionspacedevenlyKey, false).commit()
                applyAllSettingsDefaults(context) {
                    callbacks++
                    assertEquals(Looper.getMainLooper(), Looper.myLooper())
                    assertEquals(true, context.preferences.getBoolean("pauseOnHeadphoneDisconnect", false))
                    assertFalse(context.preferences.getBoolean(parentalControlEnabledKey, true))
                    assertTrue(context.preferences.getBoolean(actionspacedevenlyKey, false))
                    assertEquals("BottomFloating", context.preferences.getString("navigationBarPosition", null))
                    assertEquals("System", context.preferences.getString("colorPaletteMode", null))
                    assertFalse(context.preferences.getBoolean("fullOfflineModeEnabled", true))
                    assertFalse(context.preferences.getBoolean(glassEnabledKey, true))
                    val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
                    assertEquals(glassProfileDefaults(defaultGlassQuality(Build.VERSION.SDK_INT, lowRam)), GlassStore(context).read())
                }
                assertEquals("cookie", secure.getString("ytCookie", null))
                assertFalse(secure.getBoolean("enableYoutubeLogin", true))
                assertEquals(false, secure.getBoolean("enableYoutubeSync", true))
                assertEquals("token", secure.getString(discordPersonalAccessTokenKey, null))
                assertEquals("custom status", secure.getString("discordAdvancedName", null))
                assertEquals("session", secure.getString(lastfmSessionKey, null))
                assertEquals("password", secure.getString("proxyPassword", null))
                assertEquals("PUSH_ONLY", context.preferences.getString("syncDirection", null))
                assertTrue(context.preferences.getBoolean("useLoginForBrowse", false))
                assertEquals("saved queue", context.preferences.getString("queue", null))
                assertEquals("saved playlists", context.preferences.getString("playlist-data", null))
                assertEquals(true, context.preferences.getBoolean("onboarding_completed", false))
                assertEquals("saved profiles", store("app_settings").getString("profile-records", null))
                assertEquals(mapOf("navigationBarPosition" to "Left"), store("preferences_untouched").all)
                assertEquals("download content", file.readText())
                assertEquals("database content", database.readText())
            }
            assertEquals(2, callbacks)
        } finally { file.delete(); database.delete() }
    }

    @Test fun `reset captured for a profile that was switched out leaves both profiles untouched`() = runTest {
        val original = context.preferences
        val replacement = store("preferences_untouched")
        original.edit().putBoolean("pauseSearchHistory", true).commit()
        replacement.edit().putBoolean("pauseOnHeadphoneDisconnect", false).commit()
        val originalBefore = original.all.toMap()
        val replacementBefore = replacement.all.toMap()
        val sharedBefore = store("app_settings").all.toMap()
        val secureBefore = secure.all.toMap()

        setActiveProfile("untouched", context)
        val resetApplied = applyAllSettingsDefaults(
            context,
            profileId = "all-settings",
            onDownloadLimitRetained = { error("A stale reset must not inspect download limits") },
            onSettingsApplied = { error("A stale reset must not request a restart") },
        )

        assertFalse(resetApplied)
        assertEquals(originalBefore, original.all)
        assertEquals(replacementBefore, replacement.all)
        assertEquals(sharedBefore, store("app_settings").all)
        assertEquals(secureBefore, secure.all)
    }

    private fun renderReset(target: String = "") {
        compose.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) { SettingsResetCard((0..7).toList(), target, resetContent = {}) }
        }
    }

    @Test fun `selecting all then cancelling confirmation does not apply settings`() {
        renderReset()
        val before = context.preferences.all.toMap()
        val secureBefore = secure.all.toMap()
        compose.onNodeWithTag("settings.reset.open").performClick()
        compose.onNodeWithTag("settings.reset.all.open").performClick()
        compose.onNodeWithTag("settings.reset.all.confirmation").assertExists()
        val textLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("settings.reset.all.confirmation").performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { it(textLayouts) }
        assertEquals(DefaultDarkColorPalette.text, textLayouts.single().layoutInput.style.color)
        assertEquals(before, context.preferences.all)
        compose.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        compose.waitForIdle()
        assertEquals(before, context.preferences.all)
        assertEquals(secureBefore, secure.all)
    }

    @Test fun `search opens Glass reset action without applying it`() {
        val query = context.getString(R.string.settings_reset_glass)
        val target = searchSettingsEntries(context, query).single { it.id == SettingsResetGlassTarget }
        assertEquals("system", target.parentCard().categoryId())
        val before = GlassStore(context).read()
        renderReset(target.id)
        compose.onNodeWithTag("settings.reset.glass.action").assertExists()
        assertEquals(before, GlassStore(context).read())
    }

    @Test fun `search for reset all opens confirmation without applying defaults`() {
        val query = context.getString(R.string.settings_reset_all)
        val target = searchSettingsEntries(context, query).single { it.id == SettingsResetAllTarget }
        assertEquals("system", target.parentCard().categoryId())
        val before = context.preferences.all.toMap()
        renderReset(target.id)
        compose.onNodeWithTag("settings.reset.all.confirmation").assertExists()
        assertEquals(before, context.preferences.all)
    }

    @Test fun `confirming all waits for storage without blocking UI and preserves credentials`() {
        renderReset()
        compose.onNodeWithTag("settings.reset.open").performClick()
        compose.onNodeWithTag("settings.reset.all.open").performClick()
        assertEquals(false, context.preferences.getBoolean("pauseOnHeadphoneDisconnect", true))
        val lockHeld = CountDownLatch(1)
        val releaseLock = CountDownLatch(1)
        val storageWorker = thread {
            DatabaseRestoreJournal.withProfileStorageMutation(context) {
                lockHeld.countDown()
                releaseLock.await(10, TimeUnit.SECONDS)
            }
        }
        try {
            assertTrue(lockHeld.await(5, TimeUnit.SECONDS))
            compose.onNodeWithText(context.getString(R.string.settings_reset_all_confirm)).performClick()
            compose.onNodeWithTag("settings.reset.open").assertExists()
            assertFalse(context.preferences.getBoolean("pauseOnHeadphoneDisconnect", true))
        } finally {
            releaseLock.countDown()
            storageWorker.join()
        }
        compose.waitUntil(10_000) {
            context.preferences.getBoolean("pauseOnHeadphoneDisconnect", false) &&
                !secure.getBoolean("enableYoutubeSync", true)
        }
        compose.waitForIdle()
        assertEquals("cookie", secure.getString("ytCookie", null))
        assertEquals("token", secure.getString(discordPersonalAccessTokenKey, null))
    }

    @Test fun `data reset reports the streaming restart after its subdialog is closed`() {
        mockkObject(Toaster)
        every { Toaster.done() } just Runs
        val restartRequests = AtomicInteger()
        context.preferences.edit()
            .putString(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`1GB`.name)
            .commit()
        compose.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) {
                SettingsResetCard(
                    scopes = (0..7).toList(),
                    target = "data.settings_reset.settings_reset",
                    onRestartRequired = { restartRequests.incrementAndGet() },
                    resetContent = {},
                )
            }
        }
        val lockHeld = CountDownLatch(1)
        val releaseLock = CountDownLatch(1)
        val storageWorker = thread {
            DatabaseRestoreJournal.withProfileStorageMutation(context) {
                lockHeld.countDown()
                releaseLock.await(10, TimeUnit.SECONDS)
            }
        }
        try {
            assertTrue(lockHeld.await(5, TimeUnit.SECONDS))
            compose.onNodeWithTag("settings.reset.data.action").performClick()
            compose.onNode(
                hasText(context.getString(R.string.common_action_reset)) and hasClickAction() and
                    hasAnyAncestor(hasTestTag("dialogFrameFooter")),
            ).performClick()
            compose.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
            compose.onNodeWithTag("settings.reset.data.action").assertDoesNotExist()
            assertEquals(ExoPlayerDiskCacheMaxSize.`1GB`.name, context.preferences.getString(exoPlayerDiskCacheMaxSizeKey, null))
        } finally {
            releaseLock.countDown()
            storageWorker.join()
        }
        compose.waitUntil(10_000) {
            context.preferences.getString(exoPlayerDiskCacheMaxSizeKey, null) == ExoPlayerDiskCacheMaxSize.`2GB`.name
        }
        compose.waitUntil(10_000) { restartRequests.get() == 1 }
    }

    @Test fun `global reset covers every concrete reverse audited control and scoped playlist pattern`() = runTest {
        val resetKeys = listOf(
            "AristItemSizeEnum",
            "AlbumItemSizeEnum",
            "LibraryItemSizeEnum",
            "HomeSongsTopPlaylistPeriod",
            "HomeSongsSortBy",
            "HomeSongsFavoritesSortBy",
            "HomeSongsOfflineSortBy",
            "HomeSongsDownloadedSortBy",
            "HomeSongsTopSortBy",
            "HomeSongsDislikedSortBy",
            "HomeOnDeviceSongsSortBy",
            "HomeArtistsFavoritesSortBy",
            "HomeArtistsLibrarySortBy",
            "HomeArtistsDislikedSortBy",
            "HomeAlbumsFavoritesSortBy",
            "HomeAlbumsLibrarySortBy",
            "HomeAlbumsDislikedSortBy",
            "HomeLibraryPlaylistSortBy",
            "HomeLibraryYTPlaylistSortBy",
            "HomeLibraryPinnedPlaylistSortBy",
            "HomeLibraryMonthlyPlaylistSortBy",
            "HistorySortBy",
            "HomeSongsSortOrder",
            "HomeSongsFavoritesSortOrder",
            "HomeSongsOfflineSortOrder",
            "HomeSongsDownloadedSortOrder",
            "HomeSongsTopSortOrder",
            "HomeSongsDislikedSortOrder",
            "HomeOnDeviceSongsSortOrder",
            "HomeArtistsFavoritesSortOrder",
            "HomeArtistsLibrarySortOrder",
            "HomeArtistsDislikedSortOrder",
            "HomeAlbumsFavoritesSortOrder",
            "HomeAlbumsLibrarySortOrder",
            "HomeAlbumsDislikedSortOrder",
            "HomeLibraryPlaylistSortOrder",
            "HomeLibraryYTPlaylistSortOrder",
            "HomeLibraryPinnedPlaylistSortOrder",
            "HomeLibraryMonthlyPlaylistSortOrder",
            "HistorySortOrder",
            "searchResultGridStates",
            "currentVisualizer",
            "otherLanguageAppAlbum",
            "otherLanguageAppArtist",
            "otherLanguageAppPlaylist",
            "selectedCountryCode",
            "filterContentType",
            "bridgeAutoStopNoClientMinutes",
            "bridgeAutoStopInactivityMinutes",
            "searchHistoryEnabled_history",
            "searchHistoryEnabled_local",
            "searchHistoryEnabled_online",
            "searchHistoryEnabled_settings_global",
            "searchHistoryEnabled_settings_general",
            "searchHistoryEnabled_settings_ui",
            "searchHistoryEnabled_settings_appearance",
            "searchHistoryEnabled_settings_ai",
            "searchHistoryEnabled_settings_data",
            "searchHistoryEnabled_settings_accounts",
            "searchHistoryEnabled_settings_network",
            "searchHistoryEnabled_settings_other",
            "searchHistoryEnabled_settings_category_about",
            "searchHistoryEnabled_settings_category_playback",
            "searchHistoryEnabled_settings_category_audio",
            "searchHistoryEnabled_settings_category_behavior",
            "searchHistoryEnabled_settings_category_interface",
            "searchHistoryEnabled_settings_category_player",
            "searchHistoryEnabled_settings_category_privacy",
            "searchHistoryEnabled_settings_category_data",
            "searchHistoryEnabled_settings_category_downloads",
            "searchHistoryEnabled_settings_category_network",
            "searchHistoryEnabled_settings_category_youtube",
            "searchHistoryEnabled_settings_category_profiles",
            "searchHistoryEnabled_settings_category_services",
            "searchHistoryEnabled_settings_category_ai",
            "searchHistoryEnabled_settings_category_rewind",
            "searchHistoryEnabled_settings_category_maintenance",
            "searchHistoryEnabled_settings_category_system",
            "floatActionIconOffsetX",
            "floatActionIconOffsetY",
            "multiFloatActionIconOffsetX",
            "multiFloatActionIconOffsetY",
        )
        val editor = context.preferences.edit()
        resetKeys.filterNot { it.startsWith("bridgeAutoStop") }.forEach { editor.putString(it, "changed") }
        editor.putInt("bridgeAutoStopNoClientMinutes", 60).putInt("bridgeAutoStopInactivityMinutes", 30)
        listOf("PlaylistSongsSortBy_17", "PlaylistSongsSortOrder_17", "playlist_insertion_position_17")
            .forEach { editor.putString(it, "changed") }
        editor.putBoolean("playlist_refresh_on_open_17", true)
            .putString("searchHistory_settings_general", "[\"saved query\"]")
            .putString("playlist_refresh_on_open_17_notes", "keep notes")
            .putString("HomeArtistsSortBy", "retired preference").commit()
        repeat(2) {
            applyAllSettingsDefaults(context)
            resetKeys.filterNot { it.startsWith("bridgeAutoStop") }.forEach {
                assertFalse(it, context.preferences.contains(it))
            }
            assertEquals(15, context.preferences.getInt("bridgeAutoStopNoClientMinutes", -1))
            assertEquals(0, context.preferences.getInt("bridgeAutoStopInactivityMinutes", -1))
            listOf("PlaylistSongsSortBy_17", "PlaylistSongsSortOrder_17", "playlist_insertion_position_17", "playlist_refresh_on_open_17")
                .forEach { assertFalse(it, context.preferences.contains(it)) }
            assertEquals("[\"saved query\"]", context.preferences.getString("searchHistory_settings_general", null))
            assertEquals("keep notes", context.preferences.getString("playlist_refresh_on_open_17_notes", null))
            assertEquals("retired preference", context.preferences.getString("HomeArtistsSortBy", null))
            assertEquals("saved queue", context.preferences.getString("queue", null))
            assertEquals("saved playlists", context.preferences.getString("playlist-data", null))
            assertEquals("cookie", secure.getString("ytCookie", null))
            assertEquals("token", secure.getString(discordPersonalAccessTokenKey, null))
            assertEquals("session", secure.getString(lastfmSessionKey, null))
        }
    }
}
