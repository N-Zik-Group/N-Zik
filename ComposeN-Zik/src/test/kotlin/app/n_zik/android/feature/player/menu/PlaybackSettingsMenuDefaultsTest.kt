package app.n_zik.android.feature.player.menu

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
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
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.core.formatting.bassBoostStrengthLabel
import app.n_zik.android.core.formatting.bassBoostStrengthUnits
import app.n_zik.android.data.settings.bassboostLevelKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.utils.getGlobalVolume
import app.n_zik.android.data.settings.loudnessBaseGainKey
import app.n_zik.android.data.settings.playbackPitchKey
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.playbackVolumeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.playback.utils.setGlobalVolume
import app.n_zik.android.data.settings.volumeBoostLevelKey
import app.n_zik.android.data.settings.volumeNormalizationKey

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackSettingsMenuDefaultsTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var previousProfile: String? = null
    private val title get() = context.getString(R.string.settings_loudness_base_gain)

    @Before
    fun setUp() {
        previousProfile = context.profilePreferences.getString(activeProfileKey, null)
        setActiveProfile("playback_menu_defaults_test", context)
        context.preferences.edit().clear()
            .putBoolean(glassEnabledKey, false)
            .putBoolean(disableScrollingTextKey, true)
            .putBoolean(volumeNormalizationKey, true)
            .putFloat(bassboostLevelKey, .2f)
            .putFloat(volumeBoostLevelKey, .2f)
            .commit()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
    }

    @After
    fun tearDown() {
        listenTogetherGuestLock.value = false
        context.preferences.edit().clear().commit()
        context.profilePreferences.edit().putString(activeProfileKey, previousProfile).commit()
    }

    @Test
    fun `bass strength label and numeric input show the strength sent to Android`() {
        val level = mutableStateOf(0f)
        compose.setContent {
            BasicText(bassBoostStrengthLabel(level.value))
            BasicText(bassBoostStrengthLabel(level.value, includePercentSign = false))
        }
        fun checkStrength(saved: Float, units: Int, percent: String) {
            compose.runOnIdle { level.value = saved }
            assertEquals(units, bassBoostStrengthUnits(saved).toInt())
            compose.onNodeWithText("$percent%").assertExists()
            compose.onNodeWithText(percent).assertExists()
        }
        checkStrength(0f, 0, "0")
        checkStrength(.0009f, 0, "0")
        checkStrength(.001f, 1, "0.1")
        checkStrength(4f / 15f, 266, "26.6")
        checkStrength(.3725f, 372, "37.2")
        checkStrength(1f, 1000, "100")
    }

    @Test
    fun `list shows stored bass strength as a percentage`() {
        context.preferences.edit().putFloat(bassboostLevelKey, .3725f).commit()
        show(MenuStyle.List)
        compose.onNodeWithText(context.getString(R.string.settings_bass_boost_level)).performScrollTo()
        compose.onNodeWithText("37.2%").assertExists()
    }

    @Test
    fun `grid shows stored bass strength as a percentage`() {
        context.preferences.edit().putFloat(bassboostLevelKey, .3725f).commit()
        show(MenuStyle.Grid)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(context.getString(R.string.settings_bass_boost_level)))
        compose.onNodeWithText("37.2%").assertExists()
    }

    @Test
    fun `list missing gain displays the runtime default without persisting it`() {
        show(MenuStyle.List)
        compose.onNodeWithText(title).performScrollTo()
        compose.onNodeWithText("0.00 dB").assertExists()
        assertFalse(context.preferences.contains(loudnessBaseGainKey))
    }

    @Test
    fun `grid missing gain displays the runtime default without persisting it`() {
        show(MenuStyle.Grid)
        scrollGridToGain()
        compose.onNodeWithText("0.00 dB").assertExists()
        assertFalse(context.preferences.contains(loudnessBaseGainKey))
    }

    @Test
    fun `list slider tracks align across labels and value lengths`() {
        context.preferences.edit().putFloat(playbackSpeedKey, 10f).putFloat(playbackVolumeKey, .2f).commit()
        show(MenuStyle.List)

        fun sliderBounds(label: Int) = compose.onNode(
            hasContentDescription(context.getString(label)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true,
        ).performScrollTo().fetchSemanticsNode().boundsInRoot

        val speed = sliderBounds(R.string.player_controls_speed_title)
        val pitch = sliderBounds(R.string.player_controls_pitch_title)
        val volume = sliderBounds(R.string.player_controls_playback_volume_title)
        assertTrue(speed.width > 0f)
        assertEquals(speed.left, pitch.left, .5f)
        assertEquals(speed.left, volume.left, .5f)
        assertEquals(speed.right, pitch.right, .5f)
        assertEquals(speed.right, volume.right, .5f)
    }

    @Test
    fun `list long press resets gain to five and preserves volume boost`() {
        seedCustomGain()
        show(MenuStyle.List)
        compose.onNode(
            hasContentDescription(title) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick),
        ).performScrollTo().performTouchInput { longClick() }
        assertReset()
    }

    @Test
    fun `grid dialog reset restores gain to five and preserves volume boost`() {
        seedCustomGain()
        show(MenuStyle.Grid)
        scrollGridToGain()
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).performClick()
        assertReset()
    }

    @Test
    fun `grid speed pitch and volume preview before saving at the end of the gesture`() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val player = mockk<Player>(relaxed = true)
        every { binder.player } returns player
        var parameters = PlaybackParameters.DEFAULT
        var volume = 1f
        every { player.playbackParameters = any() } answers { parameters = firstArg() }
        every { player.volume = any() } answers { volume = firstArg() }
        val originalGlobalVolume = player.getGlobalVolume()
        show(MenuStyle.Grid, binder)

        try {
            assertGridLivePreview(R.string.player_controls_speed_title, playbackSpeedKey) { parameters.speed }
            assertGridLivePreview(R.string.player_controls_pitch_title, playbackPitchKey) { parameters.pitch }
            assertGridLivePreview(R.string.player_controls_playback_volume_title, playbackVolumeKey) { volume }
        } finally {
            player.setGlobalVolume(originalGlobalVolume)
        }
    }

    private fun assertGridLivePreview(label: Int, key: String, engineValue: () -> Float) {
        val title = context.getString(label)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performClick()
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.performTouchInput {
            down(center)
            moveTo(Offset(width * .65f, center.y))
            moveTo(Offset(width * .8f, center.y))
        }
        compose.runOnIdle {
            assertTrue(engineValue() != 1f)
            assertFalse(context.preferences.contains(key))
        }
        slider.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(engineValue(), context.preferences.getFloat(key, Float.NaN), 0f)
        }
        compose.onNodeWithText(context.getString(R.string.common_action_close)).performClick()
    }

    @Test
    fun `open grid device volume dialog follows external volume changes`() {
        val label = context.getString(R.string.player_controls_device_volume_title)
        val audioManager = context.getSystemService(AudioManager::class.java)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val initial = max / 4
        val updated = max * 3 / 4
        val initialLabel = "${(initial.toFloat() / max * 100).toInt()}%"
        val updatedLabel = "${(updated.toFloat() / max * 100).toInt()}%"
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, initial, 0)
        show(MenuStyle.Grid)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        val inDialog = hasAnyAncestor(hasTestTag("dialogFrameCard"))
        compose.onNode(hasText(initialLabel) and inDialog, useUnmergedTree = true).assertExists()

        compose.runOnIdle {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, updated, 0)
            context.sendBroadcast(Intent("android.media.VOLUME_CHANGED_ACTION"))
        }

        compose.onNode(hasText(initialLabel) and inDialog, useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasText(updatedLabel) and inDialog, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `disabled list gain ignores a long press on reset`() {
        seedCustomGain()
        context.preferences.edit().putBoolean(volumeNormalizationKey, false).commit()
        show(MenuStyle.List)
        compose.onNode(
            hasContentDescription(title) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick),
        ).performScrollTo().assertIsNotEnabled().performTouchInput { longClick() }
        assertEquals(-8f, context.preferences.getFloat(loudnessBaseGainKey, Float.NaN), 0f)
    }

    @Test
    fun `disabled grid gain does not open editing or reset`() {
        seedCustomGain()
        context.preferences.edit().putBoolean(volumeNormalizationKey, false).commit()
        show(MenuStyle.Grid)
        scrollGridToGain()
        compose.onNodeWithText(title).assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).assertDoesNotExist()
        assertEquals(-8f, context.preferences.getFloat(loudnessBaseGainKey, Float.NaN), 0f)
    }

    @Test
    fun `locked guest cannot edit playback parameters in list menu`() {
        seedLockedGuestPlaybackParameters()
        show(MenuStyle.List)
        for (resourceId in listOf(R.string.player_controls_speed_title, R.string.player_controls_pitch_title)) {
            val parameter = context.getString(resourceId)
            compose.onNode(
                hasContentDescription(parameter) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
                useUnmergedTree = true,
            ).performScrollTo().assertIsNotEnabled().performTouchInput { click() }
        }
        assertGuestPlaybackParametersUnchanged()
    }

    @Test
    fun `locked guest cannot open playback parameter dialogs in grid menu`() {
        seedLockedGuestPlaybackParameters()
        show(MenuStyle.Grid)
        for (resourceId in listOf(R.string.player_controls_speed_title, R.string.player_controls_pitch_title)) {
            val parameter = context.getString(resourceId)
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(parameter))
            compose.onNodeWithText(parameter).assertIsNotEnabled().performTouchInput { click() }
        }
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).assertDoesNotExist()
        assertGuestPlaybackParametersUnchanged()
    }

    private fun seedLockedGuestPlaybackParameters() {
        context.preferences.edit().putFloat(playbackSpeedKey, 1.5f)
            .putFloat(playbackPitchKey, 1.2f).commit()
        listenTogetherGuestLock.value = true
    }

    private fun assertGuestPlaybackParametersUnchanged() {
        assertEquals(1.5f, context.preferences.getFloat(playbackSpeedKey, Float.NaN), 0f)
        assertEquals(1.2f, context.preferences.getFloat(playbackPitchKey, Float.NaN), 0f)
    }

    private fun seedCustomGain() {
        context.preferences.edit().putFloat(loudnessBaseGainKey, -8f)
            .putFloat(volumeBoostLevelKey, 3f).commit()
    }

    private fun assertReset() {
        compose.runOnIdle {
            assertEquals(0f, context.preferences.getFloat(loudnessBaseGainKey, Float.NaN), 0f)
            assertEquals(3f, context.preferences.getFloat(volumeBoostLevelKey, Float.NaN), 0f)
        }
        compose.onNodeWithText("0.00 dB").assertExists()
    }

    private fun scrollGridToGain() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
    }

    private fun show(
        style: MenuStyle,
        binder: PlayerServiceModern.Binder = mockk(relaxed = true),
    ) {
        val menu = PlaybackSettingsMenu.create(
            binder = binder,
            menuState = MenuState(),
            styleState = mutableStateOf(style),
            onDismiss = {},
            onBlurScaleChange = {},
        )
        val shape = RoundedCornerShape(16.dp)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                menu.MenuComponent()
            }
        }
    }
}
