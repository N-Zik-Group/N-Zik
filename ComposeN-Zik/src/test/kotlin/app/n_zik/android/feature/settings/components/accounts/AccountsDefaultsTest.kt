package app.n_zik.android.feature.settings.components.accounts

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.integration.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.youtubelogin.putYouTubeSession
import app.n_zik.android.integration.youtubelogin.readYouTubeSession
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.isDiscordPresenceEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.settings.components.accounts.github.GITHUB_BACKGROUND_CHECKS_KEY
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AccountsDefaultsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val secure: SharedPreferences = context.getSharedPreferences("accounts-test-secure", Context.MODE_PRIVATE)

    @Before fun setUp() {
        setActiveProfile("accounts-test", context)
        context.preferences.edit().clear().commit()
        DataStoreUtils.prefs(context).edit().clear().commit()
        secure.edit().clear().commit()
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns secure
    }

    @After fun tearDown() {
        unmockkAll()
        setActiveProfile("default", context)
    }

    @Test fun resetWritesOnlyAccountUsageSwitches() {
        val usageKeys = listOf(
            enableYouTubeLoginKey,
            enableYouTubeSyncKey,
            isDiscordPresenceEnabledKey,
            isLastfmScrobblingEnabledKey,
        )
        secure.edit().apply { usageKeys.forEach { putBoolean(it, true) } }.commit()
        context.preferences.edit()
            .putBoolean("restartActivity", true)
            .putBoolean("playlist_refresh_on_open_17", true)
            .commit()

        applyAccountsDefaults(context)

        assertEquals(usageKeys.associateWith { false }, secure.all)
        assertEquals(
            mapOf(
                "restartActivity" to true,
                "playlist_refresh_on_open_17" to true,
                "githubAccountUsageEnabled" to false,
            ),
            context.preferences.all,
        )
    }

    @Test fun accountsResetPausesGitHubChecksAndKeepsTheOptionReversible() {
        GitHubAccount.restoreIdentity(context, """{"id":123,"login":"saved-creator"}""")
        assertTrue(GitHubAccount.backgroundChecksEnabled(context))
        context.preferences.edit().putBoolean(GITHUB_BACKGROUND_CHECKS_KEY, false).commit()
        applyAccountsDefaults(context)
        assertNull(GitHubAccount.accountLogin(context))
        assertFalse(GitHubAccount.backgroundChecksEnabled(context))
        assertTrue(GitHubAccount.resumeSavedAccount(context))
        assertEquals("saved-creator", GitHubAccount.accountLogin(context))
        assertFalse(GitHubAccount.backgroundChecksEnabled(context))
    }

    @Test fun resetDisablesTheLiveYouTubeSessionAndRetainsCredentialsForReactivation() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val session = YouTubeSession("SAPISID=fixture", "visitor", "channel", "2")
        secure.edit().apply {
            putYouTubeSession(session)
            putBoolean(enableYouTubeLoginKey, true)
            putBoolean(enableYouTubeSyncKey, true)
        }.commit()
        val previous = Innertube.youtubeSessionSnapshot()
        val previousBrowse = Innertube.useLoginForBrowse
        val previousSearch = Innertube.useLoginForSearch
        val previousStatus = MainApplication.cookieStatus
        try {
            Store.setSession(session)
            Innertube.useLoginForBrowse = true
            Innertube.useLoginForSearch = true
            MainApplication.cookieStatus = MainApplication.CookieStatus.VALID

            applyAccountsDefaults(context)

            assertNull(Innertube.cookie)
            assertFalse(Innertube.useLoginForBrowse)
            assertFalse(Innertube.useLoginForSearch)
            assertEquals(MainApplication.CookieStatus.NOT_LOGGED_IN, MainApplication.cookieStatus)
            assertFalse(secure.getBoolean(enableYouTubeLoginKey, true))
            assertFalse(secure.getBoolean(enableYouTubeSyncKey, true))
            assertEquals(session, secure.readYouTubeSession())
            Store.initSession(context)
            assertEquals(session, Innertube.youtubeSessionSnapshot())
        } finally {
            Store.setSession(previous)
            Innertube.useLoginForBrowse = previousBrowse
            Innertube.useLoginForSearch = previousSearch
            MainApplication.cookieStatus = previousStatus
        }
    }

    @Test fun resetPreservesDeviceWideListenTogetherChoicesAndSession() {
        val enabledChoices = listOf(
            ListenTogetherClient.PREF_AUTO_APPROVAL,
            ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS,
            ListenTogetherClient.PREF_HISTORY,
        )
        val prefs = DataStoreUtils.prefs(context)
        prefs.edit().apply {
            enabledChoices.forEach { putBoolean(it, true) }
            putBoolean(ListenTogetherManager.PREF_SYNC_HOST_VOLUME, false)
            putString(ListenTogetherClient.PREF_SESSION_TOKEN, "saved-token")
            putString(ListenTogetherClient.PREF_SERVER_URL, "https://room.example")
            putString(ListenTogetherClient.PREF_BLOCKED_USERS, "saved-blocklist")
        }.commit()
        val manager = ListenTogetherManager(mockk(relaxed = true), context)
        assertFalse(manager.syncHostVolumeEnabled.value)

        applyAccountsDefaults(context)

        enabledChoices.forEach { assertTrue(prefs.getBoolean(it, false)) }
        assertFalse(prefs.getBoolean(ListenTogetherManager.PREF_SYNC_HOST_VOLUME, true))
        assertFalse(manager.syncHostVolumeEnabled.value)
        assertEquals("saved-token", prefs.getString(ListenTogetherClient.PREF_SESSION_TOKEN, null))
        assertEquals("https://room.example", prefs.getString(ListenTogetherClient.PREF_SERVER_URL, null))
        assertEquals("saved-blocklist", prefs.getString(ListenTogetherClient.PREF_BLOCKED_USERS, null))
    }

    @Test fun resetPreservesAdvancedDiscordLastFmAndSyncSettingsAlongWithIdentity() {
        secure.edit()
            .putString("ytCookie", "test-cookie")
            .putString("ytDataSyncId", "saved-sync-id")
            .putString("ytAccountName", "saved-account")
            .putString(discordPersonalAccessTokenKey, "test-token")
            .putString(discordUsernameKey, "saved-discord")
            .putBoolean("discordAdvancedShowArtwork", false)
            .putBoolean("discordAdvancedIdleCloseEnabled", false)
            .putInt("discordAdvancedRefreshIntervalMs", 17000)
            .putString("discordAdvancedLargeImageText", "custom")
            .putBoolean("isLastfmScrobblingEnabled", true)
            .putBoolean("isLastfmNowPlayingEnabled", false)
            .putInt("lastfmMinTrackDurationSeconds", 60)
            .putString("lastfmSessionKey", "saved-session")
            .putString("lastfmUsername", "saved-lastfm")
            .putString("apiKey", "saved-key")
            .commit()
        val profile = context.preferences
        profile.edit()
            .putString("syncDirection", "PUSH_ONLY")
            .putInt("syncCooldown", 90)
            .putBoolean("syncShowDetails", false)
            .putBoolean("syncBackgroundGuard", false)
            .putBoolean("syncPushSongLike", true)
            .putBoolean("syncImportEpisodes", true)
            .putBoolean("useLoginForSearch", false)
            .putBoolean(useLoginForBrowseKey, true)
            .putString("syncSessionCursor", "saved-cursor")
            .commit()
        val discordSettings = DiscordAdvancedSettings.read(secure)

        applyAccountsDefaults(context)
        applyAccountsDefaults(context)

        assertEquals(discordSettings, DiscordAdvancedSettings.read(secure))
        assertFalse(secure.getBoolean(isLastfmScrobblingEnabledKey, true))
        assertFalse(secure.getBoolean("isLastfmNowPlayingEnabled", true))
        assertEquals(60, secure.getInt("lastfmMinTrackDurationSeconds", 30))
        assertEquals("PUSH_ONLY", profile.getString("syncDirection", null))
        assertEquals(90, profile.getInt("syncCooldown", 30))
        assertFalse(profile.getBoolean("syncShowDetails", true))
        assertFalse(profile.getBoolean("syncBackgroundGuard", true))
        assertTrue(profile.getBoolean("syncPushSongLike", false))
        assertTrue(profile.getBoolean("syncImportEpisodes", false))
        assertFalse(profile.getBoolean(useLoginForSearchKey, true))
        assertTrue(profile.getBoolean(useLoginForBrowseKey, false))
        assertEquals("saved-cursor", profile.getString("syncSessionCursor", null))
        assertEquals("test-cookie", secure.getString("ytCookie", null))
        assertEquals("saved-sync-id", secure.getString("ytDataSyncId", null))
        assertEquals("saved-account", secure.getString("ytAccountName", null))
        assertEquals("test-token", secure.getString(discordPersonalAccessTokenKey, null))
        assertEquals("saved-discord", secure.getString(discordUsernameKey, null))
        assertEquals("saved-session", secure.getString("lastfmSessionKey", null))
        assertEquals("saved-lastfm", secure.getString("lastfmUsername", null))
        assertEquals("saved-key", secure.getString("apiKey", null))
    }
}
