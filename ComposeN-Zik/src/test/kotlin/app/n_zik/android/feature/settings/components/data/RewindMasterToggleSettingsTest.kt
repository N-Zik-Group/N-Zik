package app.n_zik.android.feature.settings.components.data

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.ai.AIRecommendationSettings
import app.n_zik.android.feature.rewind.data.scheduleRewindWork
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

/** Checks independent playlist choices and the Statistics destination on the legacy screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class RewindMasterToggleSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val navController = mockk<NavController>()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    @Before
    fun setUp() {
        // AiDataCard reads the database through the application locator.
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
        resetRewindKeys()
        mockkStatic("app.n_zik.android.feature.rewind.data.RewindWorkSchedulingKt")
        every { scheduleRewindWork(any(), any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkStatic("app.n_zik.android.feature.rewind.data.RewindWorkSchedulingKt")
        resetRewindKeys()
    }

    private fun resetRewindKeys() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
    }

    @OptIn(UnstableApi::class)
    private fun showScreen(focus: String = "") {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                AIRecommendationSettings(navController = navController, focus = focus)
            }
        }
    }

    @Test
    fun theMasterSwitchOffPreservesPlaylistChoices() {
        showScreen()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_enabled)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertFalse(
            "the master off must persist the master key off",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
        )
        assertTrue(
            "disabling Rewind must preserve the monthly playlist preference",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
        )
        assertTrue(
            "disabling Rewind must preserve the yearly playlist preference",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)
        )
    }

    @Test
    fun theMasterSwitchOnPreservesPlaylistChoices() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)
        showScreen()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_enabled)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(
            "the master on must re-enable the master key",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, false)
        )
        assertFalse(
            "enabling Rewind must preserve the monthly playlist preference",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
        )
        assertFalse(
            "enabling Rewind must preserve the yearly playlist preference",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
        )
    }

    @Test
    fun theStatisticsOpenRowNavigatesToTheStatisticsScreen() {
        every { navController.navigate(any<String>()) } just runs
        showScreen()
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.statistics_open_desc))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        verify { navController.navigate(NavRoutes.statistics.name) }
    }
}
