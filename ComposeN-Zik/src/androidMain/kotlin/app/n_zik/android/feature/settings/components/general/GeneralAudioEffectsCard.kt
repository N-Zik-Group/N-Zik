package app.n_zik.android.feature.settings.components.general

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.glass.controls.PageTextButton as TextButton
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.core.media.options.PresetsReverb
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.DEFAULT_LOUDNESS_BASE_GAIN
import app.n_zik.android.data.settings.audioReverbPresetKey
import app.n_zik.android.core.formatting.bassBoostStrengthLabel
import app.n_zik.android.data.settings.bassboostEnabledKey
import app.n_zik.android.data.settings.bassboostLevelKey
import app.n_zik.android.data.settings.handleAudioFocusEnabledKey
import app.n_zik.android.data.settings.loudnessBaseGainKey
import app.n_zik.android.data.settings.minimumSilenceDurationKey
import app.n_zik.android.playback.controls.rememberEqualizerLauncher
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.skipSilenceKey
import app.n_zik.android.data.settings.volumeBoostLevelKey
import app.n_zik.android.data.settings.volumeNormalizationKey

/** Owns the player binder and equalizer controls for audio effects. */
@OptIn(UnstableApi::class)
@Composable
fun GeneralAudioEffectsCard(
    visible: Boolean,
    onRestartServiceSet: () -> Unit,
) {
    val binder = LocalPlayerServiceBinder.current
    val launchEqualizer by rememberEqualizerLauncher(audioSessionId = { binder?.player?.audioSessionId })

    var skipSilence by rememberPreference(skipSilenceKey, false)
    var minimumSilenceDuration by rememberPreference(minimumSilenceDurationKey, 2_000_000L)
    var volumeNormalization by rememberPreference(volumeNormalizationKey, false)
    var loudnessBaseGain by rememberPreference(loudnessBaseGainKey, DEFAULT_LOUDNESS_BASE_GAIN)
    var volumeBoostLevel by rememberPreference(volumeBoostLevelKey, 0f)
    var bassboostEnabled by rememberPreference(bassboostEnabledKey, false)
    var bassboostLevel by rememberPreference(bassboostLevelKey, 0f)
    var audioReverb by rememberPreference(audioReverbPresetKey, PresetsReverb.NONE)
    var audioFocusEnabled by rememberPreference(handleAudioFocusEnabledKey, true)

    var showAudioReverbDialog by remember { mutableStateOf(false) }

    SettingsSectionCard(
        title = stringResource(R.string.audio_effects),
        icon = R.drawable.sound_effect,
        visible = visible,
        content = {
            SearchableSettingsSectionHeading(R.string.settings_group_focus_and_silence, "general.audio_effects.section.focus_and_silence", showDivider = false)
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.settings_audio_focus"),
                title = stringResource(R.string.settings_audio_focus),
                text = stringResource(R.string.settings_audio_focus_info),
                isChecked = audioFocusEnabled,
                onCheckedChange = {
                    audioFocusEnabled = it
                    onRestartServiceSet()
                },
                icon = R.drawable.focus_audio
            )

            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.skip_silence"),
                title = stringResource(R.string.settings_audio_skip_silence_label),
                text = stringResource(R.string.settings_audio_skip_silence_description),
                isChecked = skipSilence,
                onCheckedChange = { skipSilence = it },
                icon = R.drawable.pause
            )

            SettingsEntryVisibility(visible = skipSilence) {
                val initialValue by remember { derivedStateOf { minimumSilenceDuration.toFloat() / 1000L } }
                var newValue by remember(initialValue) { mutableFloatStateOf(initialValue) }

                Column(
                    modifier = Modifier.padding(start = 25.dp)
                ) {
                    SliderSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("general.audio_effects.minimum_silence_length"),
                        title = stringResource(R.string.settings_audio_minimum_silence_duration_label),
                        text = stringResource(R.string.settings_audio_minimum_silence_duration_description),
                        state = newValue,
                        onSlide = { newValue = it },
                        onSlideComplete = {
                            minimumSilenceDuration = newValue.toLong() * 1000L
                            onRestartServiceSet()
                        },
                        isIntegerOnly = true,
                        toDisplay = { stringResource(R.string.common_duration_milliseconds_format, it.toLong()) },
                        range = 1.00f..2000.000f,
                        stepSize = 0f,
                        defaultValue = 2000f,
                        drawValuePoints = true,
                        icon = R.drawable.time
                    )

                }
            }

            SearchableSettingsSectionHeading(R.string.settings_group_audio_levels, "general.audio_effects.section.audio_levels")

            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.loudness_normalization"),
                title = stringResource(R.string.settings_audio_loudness_normalization_label),
                text = stringResource(R.string.settings_audio_loudness_normalization_description),
                isChecked = volumeNormalization,
                onCheckedChange = { volumeNormalization = it },
                icon = R.drawable.volume_up
            )
            SettingsEntryVisibility(visible = volumeNormalization) {
                val initialValue by remember { derivedStateOf { loudnessBaseGain } }
                var newValue by remember(initialValue) { mutableFloatStateOf(initialValue) }

                val initialValueVolume by remember { derivedStateOf { volumeBoostLevel } }
                var newValueVolume by remember(initialValueVolume) { mutableFloatStateOf(initialValueVolume) }

                Column(
                    modifier = Modifier.padding(start = 25.dp)
                ) {
                    SliderSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("general.audio_effects.settings_loudness_base_gain"),
                        title = stringResource(R.string.settings_loudness_base_gain),
                        text = stringResource(R.string.settings_target_gain_loudness_info),
                        state = newValue,
                        onSlide = { newValue = kotlin.math.round(it * 100f) / 100f },
                        onSlideComplete = {
                            loudnessBaseGain = newValue
                        },
                        toDisplay = { stringResource(R.string.player_decibels_value, it) },
                        inputFractionDigits = 2,
                        range = -20f..20f,
                        stepSize = 0f,
                        defaultValue = DEFAULT_LOUDNESS_BASE_GAIN,
                        drawValuePoints = true,
                        icon = R.drawable.volume_up
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf(-20f to "-20", -10f to "-10", 0f to "0", 10f to "10", 20f to "20").forEach { (v, label) ->
                            val isSelected = loudnessBaseGain == v
                            TextButton(
                                onClick = { loudnessBaseGain = v; newValue = v },
                                shape = uiRoundnessShape(),
                                colors = ButtonDefaults.textButtonColors(containerColor = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else Color.Transparent)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = if (isSelected) colorPalette().accent else colorPalette().text,
                                    fontWeight = if (isSelected) FontWeight.Bold else null
                                )
                            }
                        }
                    }

                    SliderSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("general.audio_effects.loudness_boost_level"),
                        title = stringResource(R.string.audio_loudness_boost_level),
                        text = stringResource(R.string.settings_audio_loudness_boost_warning),
                        state = newValueVolume,
                        onSlide = { newValueVolume = kotlin.math.round(it * 100f) / 100f },
                        onSlideComplete = {
                            volumeBoostLevel = newValueVolume
                        },
                        toDisplay = { stringResource(R.string.player_decibels_value, it) },
                        inputFractionDigits = 2,
                        range = -30f..30f,
                        stepSize = 0f,
                        defaultValue = 0f,
                        drawValuePoints = true,
                        icon = R.drawable.volume_up
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf(-30f to "-30", -15f to "-15", 0f to "0", 15f to "15", 30f to "30").forEach { (v, label) ->
                            val isSelected = volumeBoostLevel == v
                            TextButton(
                                onClick = { volumeBoostLevel = v; newValueVolume = v },
                                shape = uiRoundnessShape(),
                                colors = ButtonDefaults.textButtonColors(containerColor = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else Color.Transparent)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = if (isSelected) colorPalette().accent else colorPalette().text,
                                    fontWeight = if (isSelected) FontWeight.Bold else null
                                )
                            }
                        }
                    }
                }
            }

            SearchableSettingsSectionHeading(R.string.settings_group_sound_effects, "general.audio_effects.section.sound_effects")

            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.equalizer"),
                title = stringResource(R.string.settings_audio_equalizer_label),
                text = stringResource(R.string.settings_audio_equalizer_description),
                onClick = launchEqualizer,
                icon = R.drawable.equalizer
            )

            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.settings_audio_bass_boost"),
                title = stringResource(R.string.settings_audio_bass_boost),
                text = stringResource(R.string.audio_bass_boost_description),
                isChecked = bassboostEnabled,
                onCheckedChange = { bassboostEnabled = it },
                icon = R.drawable.equalizer
            )
            SettingsEntryVisibility(visible = bassboostEnabled) {
                val initialValue by remember { derivedStateOf { bassboostLevel } }
                var newValue by remember(initialValue) { mutableFloatStateOf(initialValue) }
                val inputValue = bassBoostStrengthLabel(newValue, includePercentSign = false)

                Column(
                    modifier = Modifier.padding(start = 25.dp)
                ) {
                    SliderSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("general.audio_effects.settings_bass_boost_level"),
                        title = stringResource(R.string.settings_bass_boost_level),
                        text = stringResource(R.string.audio_bass_boost_level_description),
                        state = newValue,
                        onSlide = { newValue = kotlin.math.round(it * 10000f) / 10000f },
                        onSlideComplete = {
                            bassboostLevel = newValue
                        },
                        toDisplay = { bassBoostStrengthLabel(it) },
                        inputValueText = { inputValue },
                        inputScale = 100f,
                        range = 0f..1f,
                        stepSize = 0f,
                        defaultValue = 0f,
                        drawValuePoints = true,
                        icon = R.drawable.equalizer
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf(0f, 4f / 15f, 8f / 15f, 11f / 15f, 1f).forEach { v ->
                            val isSelected = bassboostLevel == v
                            TextButton(
                                onClick = { bassboostLevel = v; newValue = v },
                                shape = uiRoundnessShape(),
                                colors = ButtonDefaults.textButtonColors(containerColor = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else Color.Transparent)
                            ) {
                                Text(
                                    text = bassBoostStrengthLabel(v),
                                    fontSize = 12.sp,
                                    color = if (isSelected) colorPalette().accent else colorPalette().text,
                                    fontWeight = if (isSelected) FontWeight.Bold else null
                                )
                            }
                        }
                    }
                }
            }

            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("general.audio_effects.settings_audio_reverb"),
                title = stringResource(R.string.settings_audio_reverb),
                text = stringResource(R.string.audio_reverb_description),
                selectedValueText = stringResource(audioReverb.textRes),
                onClick = { showAudioReverbDialog = true },
                icon = R.drawable.reverb
            )

            DialogPresence(visible = showAudioReverbDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.settings_audio_reverb_info_apply_a_depth_effect_to_the_audio),
                    selectedValue = audioReverb,
                    onValueSelected = {
                        audioReverb = it
                        onRestartServiceSet()
                    },
                    valueText = { stringResource(it.textRes) },
                    values = PresetsReverb.values().toList(),
                    onDismiss = { showAudioReverbDialog = false }
                )
            }
        }
    )
}
