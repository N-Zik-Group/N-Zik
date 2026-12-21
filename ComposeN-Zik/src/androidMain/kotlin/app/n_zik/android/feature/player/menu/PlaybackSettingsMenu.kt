package app.n_zik.android.feature.player.menu

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.components.background.PLAYER_BLUR_STRENGTH_RANGE
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.settings.DEFAULT_LOUDNESS_BASE_GAIN
import app.n_zik.android.core.formatting.bassBoostStrengthLabel
import app.n_zik.android.data.settings.bassboostEnabledKey
import app.n_zik.android.data.settings.bassboostLevelKey
import app.n_zik.android.data.settings.blurStrengthKey
import app.n_zik.android.playback.utils.getDeviceVolume
import app.n_zik.android.data.settings.loudnessBaseGainKey
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.data.settings.playbackDurationKey
import app.n_zik.android.data.settings.playbackPitchKey
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.playbackVolumeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.playback.utils.setDeviceVolume
import app.n_zik.android.playback.utils.setGlobalVolume
import app.n_zik.android.data.settings.volumeBoostLevelKey
import app.n_zik.android.data.settings.volumeNormalizationKey

@UnstableApi
class PlaybackSettingsMenu private constructor(
    private val binder: PlayerServiceModern.Binder,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>,
    private val onDismiss: () -> Unit,
    private val onBlurScaleChange: (Float) -> Unit
) : Menu {

    companion object {
        fun create(
            binder: PlayerServiceModern.Binder,
            menuState: MenuState,
            styleState: MutableState<MenuStyle>,
            onDismiss: () -> Unit,
            onBlurScaleChange: (Float) -> Unit
        ): PlaybackSettingsMenu =
            PlaybackSettingsMenu(
                binder = binder,
                menuState = menuState,
                styleState = styleState,
                onDismiss = onDismiss,
                onBlurScaleChange = onBlurScaleChange
            )
    }

    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() {
        val context = LocalContext.current
        val canAdjustPlaybackParameters = !rememberListenTogetherGuestLock()

        var playbackSpeed by rememberPreference(playbackSpeedKey, 1f)
        var playbackPitch by rememberPreference(playbackPitchKey, 1f)
        var playbackVolume by rememberPreference(playbackVolumeKey, 1f)
        var playbackDeviceVolume by rememberDeviceVolume(context)
        var playbackDuration by rememberPreference(playbackDurationKey, 0f)

        var blurStrength by rememberPreference(blurStrengthKey, 25f)
        var bassBoost by rememberPreference(bassboostLevelKey, 0f)
        val bassBoostEnabled by rememberPreference(bassboostEnabledKey, false)
        val volumeNormalization by rememberPreference(volumeNormalizationKey, false)
        var loudnessBaseGain by rememberPreference(loudnessBaseGainKey, DEFAULT_LOUDNESS_BASE_GAIN)
        var volumeBoostLevel by rememberPreference(volumeBoostLevelKey, 0f)

        ListMenu.Menu(title = stringResource(R.string.player_controls_action_customize)) {
            // Section: Playback
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))

            // Speed
            ListSliderMenuItem(
                icon = R.drawable.slow_motion,
                title = stringResource(R.string.player_controls_speed_title),
                value = playbackSpeed,
                onValueChange = {
                    val rounded = roundPlaybackParameter(it)
                    updatePlaybackParameters(rounded, playbackPitch) { playbackSpeed = rounded }
                },
                valueRange = 0.1f..10f,
                displayValue = { stringResource(R.string.player_playback_speed_value, it) },
                stepSize = 0f,
                defaultValue = 1f,
                drawValuePoints = true,
                isEnabled = canAdjustPlaybackParameters,
                onReset = { updatePlaybackParameters(1f, playbackPitch) { playbackSpeed = 1f } },
            )

            // Pitch
            ListSliderMenuItem(
                icon = R.drawable.equalizer,
                title = stringResource(R.string.player_controls_pitch_title),
                value = playbackPitch,
                onValueChange = {
                    val rounded = roundPlaybackParameter(it)
                    updatePlaybackParameters(playbackSpeed, rounded) { playbackPitch = rounded }
                },
                valueRange = 0.1f..5f,
                displayValue = { stringResource(R.string.player_playback_speed_value, it) },
                stepSize = 0f,
                defaultValue = 1f,
                drawValuePoints = true,
                isEnabled = canAdjustPlaybackParameters,
                onReset = { updatePlaybackParameters(playbackSpeed, 1f) { playbackPitch = 1f } },
            )

            // Medley Duration
            ListSliderMenuItem(
                icon = R.drawable.playbackduration,
                title = stringResource(R.string.player_controls_medley_duration_title),
                value = playbackDuration,
                onValueChange = { playbackDuration = kotlin.math.round(it) },
                valueRange = 0f..60f,
                displayValue = { "%.0f".format(it) },
                stepSize = 0f,
                defaultValue = 0f,
                drawValuePoints = true,
                onReset = { playbackDuration = 0f }
            )

            // Section: Volume
            MenuSectionTitle(stringResource(R.string.player_statistics_volume_label))

            // Playback Volume
            ListSliderMenuItem(
                icon = R.drawable.volume_up,
                title = stringResource(R.string.player_controls_playback_volume_title),
                value = playbackVolume,
                onValueChange = {
                    playbackVolume = roundPlaybackVolume(it)
                    applyPlaybackVolume(playbackVolume)
                },
                valueRange = 0f..1f,
                displayValue = { percentLabel((it * 100).toInt()) },
                stepSize = 0f,
                defaultValue = 1f,
                drawValuePoints = true,
                onReset = {
                    playbackVolume = 1f
                    applyPlaybackVolume(playbackVolume)
                }
            )

            // Device Volume
            ListSliderMenuItem(
                icon = R.drawable.master_volume,
                title = stringResource(R.string.player_controls_device_volume_title),
                value = playbackDeviceVolume,
                onValueChange = {
                    setDeviceVolume(context, it)
                    playbackDeviceVolume = getDeviceVolume(context)
                },
                valueRange = 0f..1f,
                displayValue = { percentLabel((it * 100).toInt()) },
                stepSize = 0f,
            )

            // Section: Player Effects
            MenuSectionTitle(stringResource(R.string.player_effects))

            // Blur Effect
            ListSliderMenuItem(
                icon = R.drawable.droplet,
                title = stringResource(R.string.player_controls_blur_effect_title),
                value = blurStrength,
                onValueChange = {
                    blurStrength = kotlin.math.round(it)
                    onBlurScaleChange(blurStrength)
                },
                valueRange = PLAYER_BLUR_STRENGTH_RANGE,
                displayValue = { "${it.toInt()}" },
                stepSize = 0f,
                defaultValue = 25f,
                drawValuePoints = true,
                onReset = { blurStrength = 25f }
            )

            // Section: Effects
            MenuSectionTitle(stringResource(R.string.audio_effects))

            // Bass Boost
            ListSliderMenuItem(
                icon = R.drawable.musical_notes,
                title = stringResource(R.string.settings_bass_boost_level),
                value = bassBoost,
                onValueChange = { bassBoost = kotlin.math.round(it * 10000f) / 10000f },
                valueRange = 0f..1f,
                displayValue = { bassBoostStrengthLabel(it) },
                stepSize = 0f,
                defaultValue = 0f,
                drawValuePoints = true,
                onReset = { bassBoost = 0f },
                isEnabled = bassBoostEnabled
            )

            // Loudness Base Gain
            var tempLoudnessGain by remember { mutableFloatStateOf(loudnessBaseGain) }
            ListSliderMenuItem(
                icon = R.drawable.volume_up,
                title = stringResource(R.string.settings_loudness_base_gain),
                value = tempLoudnessGain,
                onValueChange = { tempLoudnessGain = it },
                onSlideComplete = { loudnessBaseGain = tempLoudnessGain },
                valueRange = -20f..20f,
                displayValue = { stringResource(R.string.player_decibels_value, it) },
                onReset = {
                    tempLoudnessGain = DEFAULT_LOUDNESS_BASE_GAIN
                    loudnessBaseGain = DEFAULT_LOUDNESS_BASE_GAIN
                },
                isEnabled = volumeNormalization,
                stepSize = 0f,
                defaultValue = DEFAULT_LOUDNESS_BASE_GAIN,
                drawValuePoints = true
            )

            // Volume Boost Level
            var tempVolumeBoost by remember { mutableFloatStateOf(volumeBoostLevel) }
            ListSliderMenuItem(
                icon = R.drawable.volume_up,
                title = stringResource(R.string.audio_loudness_boost_level),
                value = tempVolumeBoost,
                onValueChange = { tempVolumeBoost = it },
                onSlideComplete = { volumeBoostLevel = tempVolumeBoost },
                valueRange = -30f..30f,
                displayValue = { stringResource(R.string.player_decibels_value, it) },
                onReset = {
                    tempVolumeBoost = 0f
                    volumeBoostLevel = 0f
                },
                isEnabled = volumeNormalization,
                stepSize = 0f,
                defaultValue = 0f,
                drawValuePoints = true
            )
        }
    }

    @Composable
    override fun GridMenu() {
        val context = LocalContext.current
        val canAdjustPlaybackParameters = !rememberListenTogetherGuestLock()

        var playbackSpeed by rememberPreference(playbackSpeedKey, 1f)
        var playbackPitch by rememberPreference(playbackPitchKey, 1f)
        var playbackVolume by rememberPreference(playbackVolumeKey, 1f)
        var playbackDeviceVolume by rememberDeviceVolume(context)
        var playbackDuration by rememberPreference(playbackDurationKey, 0f)
        var blurStrength by rememberPreference(blurStrengthKey, 25f)
        var bassBoost by rememberPreference(bassboostLevelKey, 0f)
        val bassBoostEnabled by rememberPreference(bassboostEnabledKey, false)
        val volumeNormalization by rememberPreference(volumeNormalizationKey, false)
        var loudnessBaseGain by rememberPreference(loudnessBaseGainKey, DEFAULT_LOUDNESS_BASE_GAIN)
        var volumeBoostLevel by rememberPreference(volumeBoostLevelKey, 0f)


        var tempLoudnessGain by remember { mutableFloatStateOf(loudnessBaseGain) }
        var tempVolumeBoost by remember { mutableFloatStateOf(volumeBoostLevel) }

        GridMenu.Menu(title = stringResource(R.string.player_controls_action_customize), showDragHandle = true) {
            // Section: Playback
            item(span = { GridItemSpan(maxLineSpan) }) { MenuSectionTitle(stringResource(R.string.common_playback_section_title)) }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_speed_title),
                    icon = R.drawable.slow_motion,
                    value = playbackSpeed,
                    toDisplay = { stringResource(R.string.player_playback_speed_value, it) },
                    onPreviewValue = { updatePlaybackParameters(roundPlaybackParameter(it), playbackPitch) },
                    onValueChange = {
                        val rounded = roundPlaybackParameter(it)
                        updatePlaybackParameters(rounded, playbackPitch) { playbackSpeed = rounded }
                    },
                    valueRange = 0.1f..10f,
                    stepSize = 0f,
                    defaultValue = 1f,
                    drawValuePoints = true,
                    isEnabled = canAdjustPlaybackParameters,
                    onReset = { updatePlaybackParameters(1f, playbackPitch) { playbackSpeed = 1f } },
                )
            }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_pitch_title),
                    icon = R.drawable.equalizer,
                    value = playbackPitch,
                    toDisplay = { stringResource(R.string.player_playback_speed_value, it) },
                    onPreviewValue = { updatePlaybackParameters(playbackSpeed, roundPlaybackParameter(it)) },
                    onValueChange = {
                        val rounded = roundPlaybackParameter(it)
                        updatePlaybackParameters(playbackSpeed, rounded) { playbackPitch = rounded }
                    },
                    valueRange = 0.1f..5f,
                    stepSize = 0f,
                    defaultValue = 1f,
                    drawValuePoints = true,
                    isEnabled = canAdjustPlaybackParameters,
                    onReset = { updatePlaybackParameters(playbackSpeed, 1f) { playbackPitch = 1f } },
                )
            }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_medley_duration_title),
                    icon = R.drawable.playbackduration,
                    value = playbackDuration,
                    toDisplay = { "${it.toInt()}" },
                    onValueChange = { playbackDuration = kotlin.math.round(it) },
                    valueRange = 0f..60f,
                    stepSize = 0f,
                    defaultValue = 0f,
                    drawValuePoints = true,
                    onReset = { playbackDuration = 0f }
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) { MenuSectionTitle(stringResource(R.string.player_statistics_volume_label)) }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_playback_volume_title),
                    icon = R.drawable.volume_up,
                    value = playbackVolume,
                    toDisplay = { percentLabel((it * 100).toInt()) },
                    onPreviewValue = { applyPlaybackVolume(roundPlaybackVolume(it)) },
                    onValueChange = {
                        playbackVolume = roundPlaybackVolume(it)
                        applyPlaybackVolume(playbackVolume)
                    },
                    valueRange = 0f..1f,
                    stepSize = 0f,
                    defaultValue = 1f,
                    drawValuePoints = true,
                    onReset = {
                        playbackVolume = 1f
                        applyPlaybackVolume(playbackVolume)
                    }
                )
            }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_device_volume_title),
                    icon = R.drawable.master_volume,
                    value = playbackDeviceVolume,
                    syncExternalValue = true,
                    applyWhileDragging = true,
                    toDisplay = { percentLabel((it * 100).toInt()) },
                    onValueChange = {
                        setDeviceVolume(context, it)
                        playbackDeviceVolume = getDeviceVolume(context)
                    },
                    valueRange = 0f..1f,
                    stepSize = 0f,
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) { MenuSectionTitle(stringResource(R.string.player_effects)) }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.player_controls_blur_effect_title),
                    icon = R.drawable.droplet,
                    value = blurStrength,
                    toDisplay = { "${it.toInt()}" },
                    onValueChange = {
                        blurStrength = kotlin.math.round(it)
                        onBlurScaleChange(blurStrength)
                    },
                    valueRange = PLAYER_BLUR_STRENGTH_RANGE,
                    stepSize = 0f,
                    defaultValue = 25f,
                    drawValuePoints = true,
                    onReset = { blurStrength = 25f }
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) { MenuSectionTitle(stringResource(R.string.audio_effects)) }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.settings_bass_boost_level),
                    icon = R.drawable.musical_notes,
                    value = bassBoost,
                    toDisplay = { bassBoostStrengthLabel(it) },
                    onValueChange = { bassBoost = kotlin.math.round(it * 10000f) / 10000f },
                    valueRange = 0f..1f,
                    stepSize = 0f,
                    defaultValue = 0f,
                    drawValuePoints = true,
                    onReset = { bassBoost = 0f },
                    isEnabled = bassBoostEnabled
                )
            }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.settings_loudness_base_gain),
                    icon = R.drawable.volume_up,
                    value = tempLoudnessGain,
                    toDisplay = { stringResource(R.string.player_decibels_value, it) },
                    onValueChange = { tempLoudnessGain = it },
                    onSlideComplete = { loudnessBaseGain = tempLoudnessGain },
                    valueRange = -20f..20f,
                    onReset = {
                        tempLoudnessGain = DEFAULT_LOUDNESS_BASE_GAIN
                        loudnessBaseGain = DEFAULT_LOUDNESS_BASE_GAIN
                    },
                    isEnabled = volumeNormalization,
                    stepSize = 0f,
                    defaultValue = DEFAULT_LOUDNESS_BASE_GAIN,
                    drawValuePoints = true
                )
            }

            item {
                SliderGridEntry(
                    title = stringResource(R.string.audio_loudness_boost_level),
                    icon = R.drawable.volume_up,
                    value = tempVolumeBoost,
                    toDisplay = { stringResource(R.string.player_decibels_value, it) },
                    onValueChange = { tempVolumeBoost = it },
                    onSlideComplete = { volumeBoostLevel = tempVolumeBoost },
                    valueRange = -30f..30f,
                    onReset = {
                        tempVolumeBoost = 0f
                        volumeBoostLevel = 0f
                    },
                    isEnabled = volumeNormalization,
                    stepSize = 0f,
                    defaultValue = 0f,
                    drawValuePoints = true
                )
            }
        }
    }

    private fun roundPlaybackParameter(value: Float): Float = kotlin.math.round(value * 10f) / 10f

    private fun roundPlaybackVolume(value: Float): Float = kotlin.math.round(value * 100f) / 100f

    private fun applyPlaybackVolume(value: Float) {
        binder.player.volume = value
        binder.player.setGlobalVolume(value)
    }

    private fun updatePlaybackParameters(speed: Float, pitch: Float, save: () -> Unit = {}) {
        if (listenTogetherGuestLock.value) return
        binder.player.playbackParameters = PlaybackParameters(speed, pitch)
        save()
    }

    @Composable
    override fun MenuComponent() {
        if (menuStyle == MenuStyle.List)
            ListMenu()
        else
            GridMenu()
    }
}
