package app.n_zik.android.feature.settings.components.accounts

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.app.Application
import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.innertube.Innertube
import io.mockk.every
import io.mockk.just
import io.mockk.runs
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.settings.components.accounts.discord.AccountsDiscordCard
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.feature.settings.components.accounts.youtube.YtSearchAccountToggle
import app.n_zik.android.feature.settings.components.accounts.youtube.YouTubeSettingsEmbeddingScenarios

/**

 * Wiring test for the EMBEDDING call site: the "Use account for searches" row must be

 * reachable through the real legacy [AccountsSettings] screen (the

 * [YtSearchAccountToggle] call right after the "Login for Browse" block) and must

 * behave through it exactly like standalone:

 *

 * - YouTube login enabled + logged in (SAPISID cookie): the row title is present;

 * - YouTube login enabled + logged out (no cookie): the connect-first hint is shown and a

 *   click on the greyed-out row writes nothing;

 * - logged in: a click on the row persists `useLoginForSearchKey = false` AND sets the

 *   in-memory [Innertube.useLoginForSearch] flag.

 *

 * The host supplies the authenticated state independently of the asynchronous library startup.
 * Its keystore-backed preferences are stubbed because this wiring test exercises the real
 * Accounts screen without the device keystore.
 *
 */

@RunWith(RobolectricTestRunner::class)

@Config(sdk = [33], application = Application::class)

class AccountsSettingsEmbeddingWiringTest {

    private val youTubeSettingsEmbeddingScenarios by lazy {
        YouTubeSettingsEmbeddingScenarios(
            composeRule,
            context,
            navController,
            title,
            appearance,
        )
    }

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    // The screen navigates through it on the "Open" rows (the Profiles / Listen Together
    // tests below stub and verify it); a bare mock is enough for the render assertions
    private val navController = mockk<NavController>()

    private val title = context.getString(R.string.settings_youtube_authenticated_search_label)

    private val connectFirst = context.getString(R.string.settings_youtube_connection_required_description)

    private val appearance = Appearance(

        colorPalette = DefaultDarkColorPalette,

        typography = typographyOf(Color.White, true, false, FontType.Rubik),

        thumbnailShape = CircleShape,

        uiRoundnessShape = CircleShape,

        artistThumbnailShape = CircleShape,

    )

    @After

    fun tearDown() {

        unmockkAll()

        Innertube.useLoginForSearch = true

        MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN

    }

    @Test
    fun openingYouTubeCardsDoesNotRewriteSavedSync() =
        youTubeSettingsEmbeddingScenarios.openingYouTubeCardsDoesNotRewriteSavedSync()

    @Test
    fun disablingTheSyncMasterCancelsQueuedAndRunningSync() =
        youTubeSettingsEmbeddingScenarios.disablingTheSyncMasterCancelsQueuedAndRunningSync()

    @Test
    fun disablingTheLoginMasterCancelsSyncButKeepsTheAccount() =
        youTubeSettingsEmbeddingScenarios.disablingTheLoginMasterCancelsSyncButKeepsTheAccount()

    @Test
    fun togglingTheLoginMasterKeepsAnExpiredAccountInRecovery() =
        youTubeSettingsEmbeddingScenarios.togglingTheLoginMasterKeepsAnExpiredAccountInRecovery()

    @Test
    fun disablingAuthenticatedBrowsingCancelsSyncButKeepsTheAccount() =
        youTubeSettingsEmbeddingScenarios.disablingAuthenticatedBrowsingCancelsSyncButKeepsTheAccount()

    @Test
    fun `searching for the disabled sync master points to the login switch`() =
        youTubeSettingsEmbeddingScenarios.`searching for the disabled sync master points to the login switch`()

    @Test
    fun `searching for a sync detail while logged out points to sign in`() =
        youTubeSettingsEmbeddingScenarios.`searching for a sync detail while logged out points to sign in`()

    @Test
    fun `searching for a sync detail with an incomplete saved session points to change account`() =
        youTubeSettingsEmbeddingScenarios.`searching for a sync detail with an incomplete saved session points to change account`()

    @Test
    fun `searching for a sync detail with an expired session points to change account`() =
        youTubeSettingsEmbeddingScenarios.`searching for a sync detail with an expired session points to change account`()

    @Test
    fun `searching for a sync detail without authenticated browsing points to browse settings`() =
        youTubeSettingsEmbeddingScenarios.`searching for a sync detail without authenticated browsing points to browse settings`()

    @Test
    fun `searching for a sync detail when sync alone is off points to the sync master`() =
        youTubeSettingsEmbeddingScenarios.`searching for a sync detail when sync alone is off points to the sync master`()

    @Test
    fun `searching for authenticated browsing while signed out highlights sign in`() =
        youTubeSettingsEmbeddingScenarios.`searching for authenticated browsing while signed out highlights sign in`()

    // AccountsSettings is @ExperimentalAnimationApi (its section fades).

    @OptIn(ExperimentalAnimationApi::class)

    private fun showScreen() {
        val manager = mockk<ListenTogetherManager>()
        mockkObject(ListenTogetherManager.Companion)
        every { ListenTogetherManager.getInstance() } returns manager
        every { manager.roomState } returns MutableStateFlow(null)
        every { manager.role } returns MutableStateFlow(RoomRole.NONE)
        every { manager.logs } returns MutableStateFlow(emptyList())
        every { manager.blockedUsernames } returns MutableStateFlow(emptySet())
        every { manager.syncHostVolumeEnabled } returns MutableStateFlow(true)

        composeRule.setContent {

            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {

                AccountsSettings(navController = navController)

            }

        }

    }

    @Test

    fun `Discord card presents its beta label as a separate badge`() {
        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "", loginEnabled = false)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                AccountsDiscordCard(search = Search(initialVisible = false))
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_discord_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings.discord.beta", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test

    fun `the row is present when YouTube login is enabled and the user is logged in`() {

        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "SAPISID=test", loginEnabled = true)

        showScreen()

        composeRule.waitForIdle()

        composeRule.onNodeWithText(title).assertExists()

    }

    @Test
    fun `an incomplete YouTube cookie keeps recovery actions and disables authenticated settings`() {
        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "VISITOR_INFO1_LIVE=fixture", loginEnabled = true)
        showScreen()

        composeRule.onNodeWithText(context.getString(R.string.settings_account_information_label)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.account_youtube_cookie_invalid)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.account_youtube_change_account)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.account_action_logout)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.settings_youtube_authenticated_browsing_label)).assertIsNotEnabled()
        composeRule.onNodeWithText(title).assertIsNotEnabled()
    }

    @Test

    fun `a logged-out row shows the connect-first hint and a click writes nothing`() {

        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "", loginEnabled = true)

        showScreen()

        composeRule.waitForIdle()

        // The "Login for Browse" row above shows the SAME connect-first hint when

        // logged out, so a bare text match is ambiguous: select MY row by its exact

        // merged text content — title + connect-first (the greyed-out state).

        val greyedOutRow = SemanticsMatcher.expectValue(

            SemanticsProperties.Text,

            listOf(AnnotatedString(title), AnnotatedString(connectFirst)),

        )

        composeRule.onNode(greyedOutRow).performScrollTo()

        composeRule.onNode(greyedOutRow).assertIsDisplayed()

        composeRule.onNodeWithText(title).performClick()

        composeRule.waitForIdle()

        assertFalse(

            "a click on the greyed-out row must not write the preference",

            context.preferences.contains(useLoginForSearchKey)

        )

    }

    @Test

    fun `clicking the row while logged in persists guest searches and sets the flag`() {

        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "SAPISID=test", loginEnabled = true)

        showScreen()

        composeRule.waitForIdle()

        composeRule

            .onNodeWithText(title)

            .performScrollTo()

            .performClick()

        composeRule.waitForIdle()

        assertFalse(
            "the toggle must persist OFF through the real screen",
            context.preferences.getBoolean(useLoginForSearchKey, true)
        )
        assertFalse("the in-memory flag must follow the toggle", Innertube.useLoginForSearch)
    }

    // The Accounts screen carries two "Open" rows (the burger deep links' target cards);
    // they are disambiguated by their unique description texts, not by the shared
    // "Open" title.
    @Test
    fun theProfilesOpenRowNavigatesToTheProfilesScreen() {
        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "SAPISID=test", loginEnabled = true)
        showScreen()
        composeRule.waitForIdle()

        every { navController.navigate(any<String>()) } just runs
        composeRule
            .onNodeWithText(context.getString(R.string.profile_open_desc))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        verify { navController.navigate(NavRoutes.profiles.name) }
    }

    @Test
    fun theListenTogetherOpenRowNavigatesToTheListenTogetherScreen() {
        youTubeSettingsEmbeddingScenarios.mockEncryptedPrefs(cookie = "SAPISID=test", loginEnabled = true)
        showScreen()
        composeRule.waitForIdle()

        every { navController.navigate(any<String>()) } just runs
        composeRule
            .onNodeWithText(context.getString(R.string.listen_together_open_description))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        verify { navController.navigate(NavRoutes.listenTogether.name) }
    }
}
