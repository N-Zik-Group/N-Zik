package app.n_zik.android.feature.lyrics.menu

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsSettingsMenuTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val previousProfile = getActiveProfile(context)
    private val actualLyricsType = mutableStateOf<LyricsType?>(null)

    @Before
    fun setUp() {
        setActiveProfile("lyrics_settings_menu_test", context)
        context.preferences.edit().clear()
            .putBoolean(glassEnabledKey, false)
            .putBoolean(disableScrollingTextKey, true)
            .commit()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
    }

    @After
    fun tearDown() {
        context.preferences.edit().clear().commit()
        setActiveProfile(previousProfile, context)
    }

    @Test
    fun `list exposes lyrics mode and persists the selected option`() {
        verifyLyricsModeSelector(MenuStyle.List)
    }

    @Test
    fun `grid exposes lyrics mode and persists the selected option`() {
        verifyLyricsModeSelector(MenuStyle.Grid)
    }

    @Test
    fun `touch exploration immediately replaces the current lyrics type in the list`() {
        verifyCurrentTypeWithTouchExploration(MenuStyle.List)
    }

    @Test
    fun `touch exploration immediately replaces the current lyrics type in the grid`() {
        verifyCurrentTypeWithTouchExploration(MenuStyle.Grid)
    }

    private fun verifyCurrentTypeWithTouchExploration(style: MenuStyle) {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val previous = manager.isTouchExplorationEnabled
        fun stateLabel(labelId: Int) = hasText(
            context.getString(R.string.lyrics_current_state_format, context.getString(labelId)),
        )
        try {
            shadowOf(manager).setTouchExplorationEnabled(true)
            actualLyricsType.value = LyricsType.Synced
            showMenu(style, menuContext = context)
            val synced = compose.onNode(stateLabel(R.string.lyrics_mode_synchronized_label))
            synced.assertExists()
            compose.mainClock.autoAdvance = false
            compose.runOnIdle {
                actualLyricsType.value = LyricsType.Karaoke
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeBy(48)
            compose.onNode(stateLabel(R.string.lyrics_mode_karaoke_label)).assertExists()
            synced.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
            shadowOf(manager).setTouchExplorationEnabled(previous)
        }
    }

    @Test
    fun `list keeps lyrics dimming intensity editable outside the cover`() {
        verifyCoverDimming(MenuStyle.List)
    }

    @Test
    fun `grid keeps lyrics dimming intensity editable outside the cover`() {
        verifyCoverDimming(MenuStyle.Grid)
    }

    @Test
    fun `list shows landscape transport controls when lyrics render outside the cover`() {
        verifyStandaloneLandscapeOptions(MenuStyle.List)
    }

    @Test
    fun `grid shows landscape transport controls when lyrics render outside the cover`() {
        verifyStandaloneLandscapeOptions(MenuStyle.Grid)
    }

    private fun verifyStandaloneLandscapeOptions(style: MenuStyle) {
        context.preferences.edit().putBoolean(showlyricsthumbnailKey, true).commit()
        showMenu(style, isLandscape = true, isOnCover = false)

        compose.onNode(hasText(context.getString(R.string.settings_lyrics_artwork_visible_label)) and hasClickAction())
            .assertIsOn()
        compose.onNode(hasText(context.getString(R.string.lyrics_action_toggle_landscape_controls)) and hasClickAction())
            .assertExists()
    }

    private fun verifyCoverDimming(style: MenuStyle) {
        context.preferences.edit().putBoolean(showlyricsthumbnailKey, true).commit()
        showMenu(style)

        val toggle = compose.onNode(hasText(context.getString(R.string.lyrics_cover_dimming_title)) and hasClickAction())
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        toggle.assertIsOn()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        toggle.performClick()
        toggle.assertIsOff()
        slider.assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(context.preferences.getBoolean(lyricsCoverDimmingEnabledKey, true))
            assertEquals(0f, context.preferences.getFloat(lyricsCoverDimmingOpacityKey, -1f), 0f)
        }

        toggle.performClick().assertIsOn()
        slider.assertExists()
        compose.runOnIdle {
            assertEquals(0f, context.preferences.getFloat(lyricsCoverDimmingOpacityKey, -1f), 0f)
        }
        val artwork = compose.onNode(hasText(context.getString(R.string.settings_lyrics_artwork_visible_label)) and hasClickAction())
        artwork.performClick().assertIsOff()
        toggle.assertDoesNotExist()
        slider.assertDoesNotExist()
        artwork.performClick().assertIsOn()
        toggle.assertIsOn()
        slider.assertExists()
    }

    private fun showMenu(
        style: MenuStyle,
        isLandscape: Boolean = false,
        isOnCover: Boolean = false,
        menuContext: Context? = null,
    ) {
        context.preferences.edit().apply {
            putEnum(menuStyleKey, style)
            putEnum(lyricsTypeKey, LyricsType.Synced)
        }.commit()
        val shape = RoundedCornerShape(16.dp)
        val appearance = Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape)
        val translateEnabled = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalContext provides (menuContext ?: LocalContext.current),
            ) {
                LyricsSettingsMenu(
                    isLandscape = isLandscape,
                    isOnCover = { isOnCover },
                    translateEnabled = translateEnabled,
                    canRefetchLyrics = { false },
                    actualLyricsType = { actualLyricsType.value },
                    onShowLyricsSizeDialog = {},
                    onEditLyrics = {},
                    canCopyLyrics = { false },
                    onCopyLyrics = {},
                    onSearchLyricsOnline = {},
                    onFetchLyricsAgain = {},
                    onPickFromLrcLib = {},
                    onShowProviders = {},
                    onShowOffsetDialog = {},
                ).MenuComponent()
            }
        }
    }

    private fun verifyLyricsModeSelector(style: MenuStyle) {
        showMenu(style)
        val title = hasText("Lyrics mode")
        val inDialog = hasAnyAncestor(isDialog())
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val synced = hasText(context.getString(R.string.lyrics_mode_synchronized_label))
        val karaoke = hasText(context.getString(R.string.lyrics_mode_karaoke_label))
        compose.onNode(title and synced and hasClickAction()).performClick()
        compose.onNode(title and inDialog).assertExists()
        compose.onAllNodes(radio and inDialog).assertCountEquals(4)
        compose.onNode(synced and radio and inDialog).assertIsSelected()
        compose.onNode(karaoke and radio and inDialog).performClick()
        compose.runOnIdle {
            assertEquals(LyricsType.Karaoke, context.preferences.getEnum(lyricsTypeKey, LyricsType.Auto))
        }
        compose.onNode(title and karaoke and hasClickAction()).performClick()
        compose.onNode(karaoke and radio and inDialog).assertIsSelected()
    }
}
