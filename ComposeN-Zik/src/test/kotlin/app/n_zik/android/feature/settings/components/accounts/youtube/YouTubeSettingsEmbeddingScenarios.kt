package app.n_zik.android.feature.settings.components.accounts.youtube

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavController
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncImportHistoryKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.sync.cancelAllSyncs
import app.n_zik.android.data.sync.isYouTubeSyncBuild
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.feature.settings.components.common.categories.SettingsCategoryPage
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.innertube.Innertube

internal class YouTubeSettingsEmbeddingScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val navController: NavController,
    private val title: String,
    private val appearance: Appearance,
) {

    private fun seedEnabledYouTubeSync(): SharedPreferences {
        mockEncryptedPrefs(cookie = "SAPISID=test", loginEnabled = true)
        val secure = context.getSharedPreferences("youtube-sync-wiring", Context.MODE_PRIVATE)
        secure.edit().putString(ytCookieKey, "SAPISID=test")
            .putBoolean(enableYouTubeLoginKey, true)
            .putBoolean(enableYouTubeSyncKey, true)
            .apply()
        context.preferences.edit().putBoolean(useLoginForBrowseKey, true)
            .putBoolean(syncImportHistoryKey, true)
            .apply()
        every { any<Context>().encryptedPreferences } returns secure
        mockkStatic(::cancelAllSyncs)
        every { cancelAllSyncs() } answers {
            assertFalse(secure.getBoolean(enableYouTubeSyncKey, true))
            assertFalse(context.preferences.getBoolean(syncImportHistoryKey, true))
        }
        return secure
    }

    fun openingYouTubeCardsDoesNotRewriteSavedSync() {
        val secure = seedEnabledYouTubeSync()
        secure.edit().putBoolean(enableYouTubeLoginKey, false).apply()
        context.preferences.edit().putBoolean(useLoginForBrowseKey, false).apply()
        mockkStatic(::isYouTubeSyncBuild)
        every { isYouTubeSyncBuild(any()) } returns true
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column {
                    AccountsYouTubeCard(search = Search(initialVisible = false))
                    AccountsSyncCards(selectedCards = setOf(R.string.sync_data_with_ytm_account))
                }
            }
        }

        composeRule.waitForIdle()

        assertTrue(secure.getBoolean(enableYouTubeSyncKey, false))
        assertTrue(context.preferences.getBoolean(syncImportHistoryKey, false))
        verify(exactly = 0) { cancelAllSyncs() }
    }

    fun disablingTheSyncMasterCancelsQueuedAndRunningSync() {
        val secure = seedEnabledYouTubeSync()
        mockkStatic(::isYouTubeSyncBuild)
        every { isYouTubeSyncBuild(any()) } returns true
        val registry = SettingsTargetRegistry()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsTargets provides registry) {
                AccountsSyncCards(selectedCards = setOf(R.string.sync_data_with_ytm_account))
            }
        }

        composeRule.onNodeWithTag("settings.target.accounts.sync_data_with_ytm_account.sync_data_with_ytm_account")
            .performClick()

        verify(exactly = 1) { cancelAllSyncs() }
        assertTrue(secure.getBoolean(enableYouTubeLoginKey, false))
        assertEquals("SAPISID=test", secure.getString(ytCookieKey, null))
    }

    fun disablingTheLoginMasterCancelsSyncButKeepsTheAccount() {
        val secure = seedEnabledYouTubeSync()
        val registry = SettingsTargetRegistry()
        val previousSession = Innertube.youtubeSessionSnapshot()
        val previousBrowse = Innertube.useLoginForBrowse
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsTargets provides registry) {
                    AccountsYouTubeCard(search = Search(initialVisible = false))
                }
            }

            composeRule.onNodeWithTag("settings.target.accounts.youtube_music.enable_youtube_music_login")
                .performClick()

            verify(exactly = 1) { cancelAllSyncs() }
            assertFalse(secure.getBoolean(enableYouTubeLoginKey, true))
            assertEquals("SAPISID=test", secure.getString(ytCookieKey, null))
        } finally {
            Innertube.replaceYouTubeSession(previousSession)
            Innertube.useLoginForBrowse = previousBrowse
        }
    }

    fun togglingTheLoginMasterKeepsAnExpiredAccountInRecovery() {
        val secure = seedEnabledYouTubeSync()
        context.preferences.edit().putBoolean(ytCookieExpiredKey, true).apply()
        val registry = SettingsTargetRegistry()
        val previousSession = Innertube.youtubeSessionSnapshot()
        val previousBrowse = Innertube.useLoginForBrowse
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsTargets provides registry) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        AccountsYouTubeCard(search = Search(initialVisible = false))
                    }
                }
            }

            val loginSwitch = composeRule.onNodeWithTag("settings.target.accounts.youtube_music.enable_youtube_music_login")
            loginSwitch.performClick()
            loginSwitch.performClick()
            composeRule.waitForIdle()

            assertTrue(secure.getBoolean(enableYouTubeLoginKey, false))
            assertEquals("SAPISID=test", secure.getString(ytCookieKey, null))
            assertTrue(context.preferences.getBoolean(ytCookieExpiredKey, false))
            assertTrue(context.preferences.getBoolean(useLoginForBrowseKey, false))
            assertEquals(MainApplication.CookieStatus.EXPIRED, MainApplication.cookieStatus)
            assertFalse(Innertube.useLoginForBrowse)
            assertFalse(Innertube.useLoginForSearch)
            composeRule.onNodeWithText(context.getString(R.string.account_youtube_change_account)).assertExists()
            composeRule.onNodeWithText(context.getString(R.string.settings_youtube_authenticated_browsing_label)).assertIsNotEnabled()
            composeRule.onNodeWithText(title).assertIsNotEnabled()
        } finally {
            context.preferences.edit().remove(ytCookieExpiredKey).apply()
            Innertube.replaceYouTubeSession(previousSession)
            Innertube.useLoginForBrowse = previousBrowse
        }
    }

    fun disablingAuthenticatedBrowsingCancelsSyncButKeepsTheAccount() {
        val secure = seedEnabledYouTubeSync()
        val registry = SettingsTargetRegistry()
        val previousBrowse = Innertube.useLoginForBrowse
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsTargets provides registry) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        AccountsYouTubeCard(search = Search(initialVisible = false))
                    }
                }
            }

            composeRule.onNodeWithTag("settings.target.accounts.youtube_music.login_for_browse")
                .performScrollTo()
                .assertIsOn()
                .assertIsEnabled()
                .performClick()
            composeRule.waitForIdle()

            verify(exactly = 1) { cancelAllSyncs() }
            assertFalse(context.preferences.getBoolean(useLoginForBrowseKey, true))
            assertTrue(secure.getBoolean(enableYouTubeLoginKey, false))
            assertEquals("SAPISID=test", secure.getString(ytCookieKey, null))
        } finally {
            Innertube.useLoginForBrowse = previousBrowse
        }
    }

    /** Stubs the keystore-backed prefs: [cookie] under [ytCookieKey] ("" = logged out), [loginEnabled] under [enableYouTubeLoginKey], everything else absent (visitorData, dataSyncId, sync toggle, …). */
    fun mockEncryptedPrefs(cookie: String, loginEnabled: Boolean) {

        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        MainApplication.cookieStatus = if (cookie.isBlank()) MainApplication.CookieStatus.NOT_LOGGED_IN
            else MainApplication.CookieStatus.VALID
        val secure = mockk<SharedPreferences>(relaxed = true)

        every { secure.getString(any(), any()) } answers {

            if (firstArg<String>() == ytCookieKey && cookie.isNotEmpty()) cookie else null

        }

        every { secure.getBoolean(any(), any()) } answers {

            firstArg<String>() == enableYouTubeLoginKey && loginEnabled

        }

        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")

        every { any<Context>().encryptedPreferences } returns secure

    }

    fun `searching for the disabled sync master points to the login switch`() {
        assertSyncSearchPrerequisite(
            target = "accounts.sync_data_with_ytm_account.sync_data_with_ytm_account",
            loginEnabled = false,
            expectedTarget = "accounts.youtube_music.enable_youtube_music_login",
            expectedLabel = R.string.settings_youtube_login_enabled_label,
        )
    }

    fun `searching for a sync detail while logged out points to sign in`() {
        assertSyncSearchPrerequisite(
            expectedTarget = "accounts.youtube_music.account_login",
            expectedLabel = R.string.account_action_login,
            requiresOn = false,
        )
    }

    fun `searching for a sync detail with an incomplete saved session points to change account`() {
        assertSyncSearchPrerequisite(
            cookie = "VISITOR_INFO1_LIVE=fixture",
            expectedTarget = "accounts.youtube_music.change_account",
            expectedLabel = R.string.account_youtube_change_account,
            requiresOn = false,
        )
    }

    fun `searching for a sync detail with an expired session points to change account`() {
        assertSyncSearchPrerequisite(
            cookie = "SAPISID=fixture",
            expired = true,
            expectedTarget = "accounts.youtube_music.change_account",
            expectedLabel = R.string.account_youtube_change_account,
            requiresOn = false,
        )
    }

    fun `searching for a sync detail without authenticated browsing points to browse settings`() {
        assertSyncSearchPrerequisite(
            cookie = "SAPISID=fixture",
            browseEnabled = false,
            expectedTarget = "accounts.youtube_music.login_for_browse",
            expectedLabel = R.string.settings_youtube_authenticated_browsing_label,
        )
    }

    fun `searching for a sync detail when sync alone is off points to the sync master`() {
        assertSyncSearchPrerequisite(
            cookie = "SAPISID=fixture",
            expectedTarget = "accounts.sync_data_with_ytm_account.sync_data_with_ytm_account",
            expectedLabel = R.string.sync_data_with_ytm_account,
        )
    }

    fun `searching for authenticated browsing while signed out highlights sign in`() {
        assertSyncSearchPrerequisite(
            target = "accounts.youtube_music.login_for_browse",
            expectedTarget = "accounts.youtube_music.account_login",
            expectedLabel = R.string.account_action_login,
            requiresOn = false,
        )
    }

    private fun assertSyncSearchPrerequisite(
        expectedTarget: String,
        expectedLabel: Int,
        target: String = "accounts.sync_data_with_ytm_account.sync_direction",
        cookie: String = "",
        loginEnabled: Boolean = true,
        browseEnabled: Boolean = true,
        requiresOn: Boolean = true,
        expired: Boolean = false,
    ) {
        assumeTrue(isYouTubeSyncBuild())
        mockEncryptedPrefs(cookie, loginEnabled)
        context.preferences.edit().putBoolean(useLoginForBrowseKey, browseEnabled)
            .putBoolean(ytCookieExpiredKey, expired).commit()
        val messages = mutableListOf<String>()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { messages.add(it) },
            ) {
                SettingsCategoryPage(categoryId = "youtube", navController = navController, target = target)
            }
        }

        val targetLabel = context.getString(expectedLabel)
        val requirement = if (requiresOn) {
            "$targetLabel › ${context.getString(R.string.common_state_on)}"
        } else targetLabel
        composeRule.waitUntil(timeoutMillis = 5_000) { messages.isNotEmpty() }
        composeRule.onNodeWithTag("settings.target.$expectedTarget", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, requirement)), messages)
        assertEquals(loginEnabled, context.encryptedPreferences.getBoolean(enableYouTubeLoginKey, false))
        assertEquals(cookie.ifBlank { null }, context.encryptedPreferences.getString(ytCookieKey, null))
        assertEquals(browseEnabled, context.preferences.getBoolean(useLoginForBrowseKey, true))
    }
}
