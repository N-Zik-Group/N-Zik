package app.n_zik.android.feature.settings.components.appearance.cards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext

import app.n_zik.android.nextvisualizer.options.VisualizerWhiteColorOption
import app.n_zik.android.data.settings.effectRotationDefault
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.R
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.data.settings.playerSwipeSensitivityKey
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showVisualizerStateKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.showVisualizerButtonsKey
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.visualizerWhiteColorOptionKey
import app.n_zik.android.data.settings.visualizerLineThicknessKey
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.settings.visualizerLineThicknessRange
import app.n_zik.android.data.settings.visualizerSupportsLineThickness
import app.n_zik.android.data.settings.visualizerCustomColorKey
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.ImportantSettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.ColorSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.CoverDimmingSlider
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.feature.settings.components.common.controls.AutoHideLyricsButtonsTarget
import app.n_zik.android.feature.settings.components.common.controls.AutoHideVideoButtonsTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesHeading
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesTarget
import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex

private const val PlayerBehaviorTarget = "appearance.player_behavior_and_visuals"
private const val BackgroundProgressTarget = "$PlayerBehaviorTarget.background_progress_bar"

internal enum class PlayerSongSwipeSetting(val target: String, val labelRes: Int, val descriptionRes: Int) {
    Horizontal(
        "$PlayerBehaviorTarget.disable_horizontal_swipe",
        R.string.settings_player_disable_horizontal_swipe_label,
        R.string.settings_player_disable_song_swipe_label,
    ),
    Vertical(
        "$PlayerBehaviorTarget.disable_vertical_swipe",
        R.string.settings_player_disable_vertical_song_swipe_label,
        R.string.settings_player_vertical_swipe_expansion_description,
    );

    companion object {
        fun forLayout(playerType: PlayerType, isLandscape: Boolean): PlayerSongSwipeSetting =
            if (playerType == PlayerType.Modern && !isLandscape) Vertical else Horizontal
    }
}

internal fun appearanceBehaviorSearchFallback(target: String, hasTarget: (String) -> Boolean): String? {
    val candidates = when (target) {
        "$PlayerBehaviorTarget.disable_vertical_swipe" -> listOf("$PlayerBehaviorTarget.disable_horizontal_swipe")
        "$PlayerBehaviorTarget.disable_horizontal_swipe" -> listOf("$PlayerBehaviorTarget.disable_vertical_swipe")
        "$PlayerBehaviorTarget.player_swipe_sensitivity" -> listOf(
            "$PlayerBehaviorTarget.disable_vertical_swipe", "$PlayerBehaviorTarget.disable_horizontal_swipe",
        )
        "$PlayerBehaviorTarget.color_custom" -> listOf(
            "$PlayerBehaviorTarget.visualizer_white_color_option", "$PlayerBehaviorTarget.visualizer",
        )
        "$PlayerBehaviorTarget.black_background_for_visualizer" -> listOf(
            "$PlayerBehaviorTarget.showvisthumbnail", "$PlayerBehaviorTarget.visualizer",
        )
        "$PlayerBehaviorTarget.save_visualizer_state", "$PlayerBehaviorTarget.visualizer_white_color_option",
        "$PlayerBehaviorTarget.visualizer_line_thickness", "$PlayerBehaviorTarget.showvisthumbnail",
        "$PlayerBehaviorTarget.show_visualizer_buttons" -> listOf("$PlayerBehaviorTarget.visualizer")
        else -> return null
    }
    return candidates.firstOrNull(hasTarget)
}

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceBehaviorCard(search: Search) {
    var disablePlayerHorizontalSwipe by rememberPreference(disablePlayerHorizontalSwipeKey, false)
    var playerSwipeSensitivity by rememberPreference(playerSwipeSensitivityKey, PlayerSwipeSensitivity.Medium)
    var disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    var visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
    var visualizerWhiteColorOption by rememberPreference(
        visualizerWhiteColorOptionKey,
        VisualizerWhiteColorOption.White
    )
    var visualizerCustomColor by rememberPreference(
        visualizerCustomColorKey,
        android.graphics.Color.WHITE
    )
    val currentVisualizer by rememberPreference(currentVisualizerKey, 0)
    var visualizerLineThickness by rememberPreference(
        visualizerLineThicknessKey,
        6f
    )
    var effectRotationEnabled by rememberPreference(effectRotationKey, effectRotationDefault)
    var backgroundProgress by rememberPreference(
        backgroundProgressKey,
        BackgroundProgress.MiniPlayer
    )
    var showvisthumbnail by rememberPreference(showvisthumbnailKey, true)
    var blackBackgroundForVisThumbnail by rememberPreference(blackBackgroundForVisThumbnailKey, true)
    var coverDimmingOpacity by rememberPreference(visualizerCoverDimmingOpacityKey, defaultVisualizerCoverDimmingOpacity)
    var showVisualizerButtons by rememberPreference(showVisualizerButtonsKey, true)
    val playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    val swipeSetting = PlayerSongSwipeSetting.forLayout(playerType, isLandscape)
    var showVisualizerStateKey by rememberPreference(showVisualizerStateKey, false)
    val showDimmingToggle = search.inputValue.isBlank() ||
        stringResource(R.string.visualizer_dark_background_title).contains(search.inputValue, true)
    val showDimmingSlider = search.inputValue.isBlank() ||
        stringResource(R.string.visualizer_cover_dimming_opacity).contains(search.inputValue, true)
    var autoHideVideoButtons by rememberPreference(autoHideVideoButtonsKey, true)
    var autoHideLyricsButtons by rememberPreference(autoHideLyricsButtonsKey, true)
    val controlMatches = if (search.inputValue.isBlank()) null else {
        settingsEntrySearchIndex(LocalContext.current.resources).search(search.inputValue)
            .map { it.id }
            .filter {
                it.startsWith(VideoSubtitlesTarget) || it == VideoSubtitlesHeading ||
                    it == AutoHideVideoButtonsTarget || it == AutoHideLyricsButtonsTarget || it == BackgroundProgressTarget
            }
            .toSet()
    }
    val searchCtx_0_5 = showDimmingToggle || showDimmingSlider || search.inputValue.isBlank() || stringResource(R.string.player_behavior_and_visuals).contains(search.inputValue, true) || stringResource(R.string.settings_player_disable_text_marquee_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_disable_text_marquee_description).contains(search.inputValue, true) || stringResource(R.string.player_rotating_buttons).contains(search.inputValue, true) || stringResource(R.string.player_enable_rotation_buttons).contains(search.inputValue, true) || stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_description).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_seek_on_line_press_label).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_remember_state_label).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_remember_state_description).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_match_player_background_label).contains(search.inputValue, true) || stringResource(R.string.player_enable_lyrics_popup_message).contains(search.inputValue, true) || stringResource(R.string.settings_player_background_progress_label).contains(search.inputValue, true) || stringResource(R.string.visualizer_title).contains(search.inputValue, true) || stringResource(R.string.settings_visualizer_remember_state_label).contains(search.inputValue, true) || stringResource(R.string.settings_visualizer_remember_state_description).contains(search.inputValue, true) || stringResource(R.string.visualizer_microphone_permission_message).contains(search.inputValue, true)
    AnimatedVisibility(
                visible = searchCtx_0_5 || !controlMatches.isNullOrEmpty(),
                enter = settingsCardEnter,
                exit = settingsCardExit
            ) {
        SettingsSectionCard(
                    modifier = Modifier.testTag("appearance.card.behavior"),
            title = stringResource(R.string.player_behavior_and_visuals),
            icon = R.drawable.equalizer,
            content = {
                if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_player_gestures, "appearance.player_behavior_and_visuals.section.gestures", showDivider = false)
                if (search.inputValue.isBlank() || stringResource(swipeSetting.labelRes).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget(swipeSetting.target),
                        icon = R.drawable.sync,
                        title = stringResource(swipeSetting.labelRes),
                        text = stringResource(swipeSetting.descriptionRes),
                        isChecked = disablePlayerHorizontalSwipe,
                        onCheckedChange = { disablePlayerHorizontalSwipe = it }
                    )
                }

            SettingsEntryVisibility(visible = !disablePlayerHorizontalSwipe) {
                if (search.inputValue.isBlank() || stringResource(R.string.player_swipe_sensitivity).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_track_swipe_sensitivity_description), playerSwipeSensitivity.text),
                        icon = R.drawable.gesture,
                        title = stringResource(R.string.player_swipe_sensitivity),
                        selectedValue = playerSwipeSensitivity,
                        onValueSelected = { playerSwipeSensitivity = it },
                        valueText = { it.text },
                        modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.player_swipe_sensitivity")
                    )
                }
            }

            if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_text_and_visualizer, "appearance.player_behavior_and_visuals.section.visualizer")

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_disable_text_marquee_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_disable_text_marquee_label).contains(search.inputValue, true) || (stringResource(R.string.settings_player_disable_text_marquee_description)).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.disable_scrolling_text"),
                        icon = R.drawable.text,
                        title = stringResource(R.string.settings_player_disable_text_marquee_label),
                        text = stringResource(R.string.settings_player_disable_text_marquee_description),
                        isChecked = disableScrollingText,
                        onCheckedChange = { disableScrollingText = it }
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.player_rotating_buttons).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.player_rotating_buttons).contains(search.inputValue, true) || (stringResource(R.string.player_enable_rotation_buttons)).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.player_rotating_buttons"),
                        icon = R.drawable.refresh,
                        title = stringResource(R.string.player_rotating_buttons),
                        text = stringResource(R.string.player_enable_rotation_buttons),
                        isChecked = effectRotationEnabled,
                        onCheckedChange = { effectRotationEnabled = it }
                    )
                }

            if (controlMatches == null || BackgroundProgressTarget in controlMatches) {
                OtherEnumValueSelectorSettingsEntry(
                    text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_progress_description), backgroundProgress.text),
                    modifier = Modifier.settingsSearchTarget(BackgroundProgressTarget),
                    icon = R.drawable.horizontal_straight_line,
                    title = stringResource(R.string.settings_player_background_progress_label),
                    selectedValue = backgroundProgress,
                    onValueSelected = {
                        backgroundProgress = it
                    },
                    valueText = { it.text },
                )
            }

            if (showDimmingToggle || showDimmingSlider || search.inputValue.isBlank() || stringResource(R.string.visualizer_title).contains(
                    search.inputValue,
                    true
                )
            ) {
                if (showDimmingToggle || showDimmingSlider || search.inputValue.isBlank() || stringResource(R.string.visualizer_title).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer"),
                        icon = R.drawable.sound_effect,
                        title = stringResource(R.string.visualizer_title),
                        text = stringResource(R.string.visualizer_enabled_description),
                        isChecked = visualizerEnabled,
                        onCheckedChange = { visualizerEnabled = it }
                    )
                }


                SettingsEntryVisibility(visible = visualizerEnabled) {
                    Column {
                        if (search.inputValue.isBlank() || stringResource(R.string.settings_visualizer_remember_state_label).contains(search.inputValue, true) || (stringResource(R.string.settings_visualizer_remember_state_description)).contains(search.inputValue, true)) {
                            OtherSwitchSettingEntry(
                        icon = R.drawable.bookmark,
                                title = stringResource(R.string.settings_visualizer_remember_state_label),
                                text = stringResource(R.string.settings_visualizer_remember_state_description),
                                isChecked = showVisualizerStateKey,
                                onCheckedChange = { showVisualizerStateKey = it },
                                modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.save_visualizer_state")
                            )
                        }

                        if (search.inputValue.isBlank() || stringResource(R.string.visualizer_color_source).contains(search.inputValue, true)) {
                            OtherEnumValueSelectorSettingsEntry(
                                text = stringResource(R.string.settings_description_with_value, stringResource(R.string.visualizer_color_source_description), stringResource(when(visualizerWhiteColorOption) { VisualizerWhiteColorOption.White -> R.string.common_color_white; VisualizerWhiteColorOption.Theme -> R.string.common_color_source_theme; VisualizerWhiteColorOption.Cover -> R.string.common_color_source_artwork; VisualizerWhiteColorOption.Custom -> R.string.common_color_custom })),
                                title = stringResource(R.string.visualizer_color_source),
                                selectedValue = visualizerWhiteColorOption,
                                onValueSelected = { visualizerWhiteColorOption = it },
                                valueText = { stringResource(when(it) { VisualizerWhiteColorOption.White -> R.string.common_color_white; VisualizerWhiteColorOption.Theme -> R.string.common_color_source_theme; VisualizerWhiteColorOption.Cover -> R.string.common_color_source_artwork; VisualizerWhiteColorOption.Custom -> R.string.common_color_custom }) },
                                modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer_white_color_option"),
                                icon = R.drawable.color_palette
                            )
                        }

                        if (search.inputValue.isBlank() || stringResource(R.string.visualizer_line_thickness).contains(search.inputValue, true)) {
                            SliderSettingsEntry(
                                icon = R.drawable.settings,
                                title = stringResource(R.string.visualizer_line_thickness),
                                text = stringResource(
                                    if (visualizerSupportsLineThickness(currentVisualizer)) R.string.visualizer_line_thickness_description
                                    else R.string.visualizer_line_thickness_requires_style,
                                ),
                                state = visualizerLineThickness,
                                onSlide = { visualizerLineThickness = kotlin.math.round(it) },
                                range = visualizerLineThicknessRange,
                                stepSize = 0f,
                                defaultValue = 6f,
                                drawValuePoints = true,
                                isEnabled = visualizerSupportsLineThickness(currentVisualizer),
                                isIntegerOnly = true,
                                toDisplay = { it.toInt().toString() },
                                modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer_line_thickness")
                            )
                        }

                        SettingsEntryVisibility(visible = visualizerWhiteColorOption == VisualizerWhiteColorOption.Custom) {
                            ColorSettingEntry(
                                title = stringResource(R.string.common_color_custom),
                                text = stringResource(R.string.visualizer_custom_color_description),
                                color = androidx.compose.ui.graphics.Color(visualizerCustomColor),
                                onColorSelected = { visualizerCustomColor = it.toArgb() },
                                modifier = Modifier.padding(start = 40.dp)
                                    .settingsSearchTarget("appearance.player_behavior_and_visuals.color_custom"),
                            )
                        }

                        if (search.inputValue.isBlank() || stringResource(R.string.settings_visualizer_artwork_visible_label).contains(search.inputValue, true)) {
                            OtherSwitchSettingEntry(
                                icon = R.drawable.equalizer,
                                title = stringResource(R.string.settings_visualizer_artwork_visible_label),
                                text = stringResource(R.string.visualizer_artwork_visible_description),
                                isChecked = showvisthumbnail,
                                onCheckedChange = { showvisthumbnail = it },
                                modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.showvisthumbnail")
                            )
                        }
                        if (search.inputValue.isBlank() || stringResource(R.string.visualizer_auto_hide_buttons_title).contains(search.inputValue, true)) {
                            OtherSwitchSettingEntry(
                                icon = R.drawable.menu,
                                title = stringResource(R.string.visualizer_auto_hide_buttons_title),
                                text = stringResource(R.string.visualizer_auto_hide_buttons_description),
                                isChecked = showVisualizerButtons,
                                onCheckedChange = { showVisualizerButtons = it },
                                modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.player_behavior_and_visuals.show_visualizer_buttons")
                            )
                        }
                    }
                }
            }

            SettingsEntryVisibility(visible = visualizerEnabled && (showDimmingToggle || showDimmingSlider && !blackBackgroundForVisThumbnail)) {
                OtherSwitchSettingEntry(
                    icon = R.drawable.images_sharp,
                    title = stringResource(R.string.visualizer_dark_background_title),
                    text = stringResource(R.string.visualizer_dark_background_description),
                    isChecked = blackBackgroundForVisThumbnail,
                    onCheckedChange = { blackBackgroundForVisThumbnail = it },
                    modifier = Modifier.padding(start = 25.dp)
                        .settingsSearchTarget("appearance.player_behavior_and_visuals.black_background_for_visualizer"),
                )
            }

            SettingsEntryVisibility(visible = visualizerEnabled && showDimmingSlider && blackBackgroundForVisThumbnail) {
                CoverDimmingSlider(
                    title = stringResource(R.string.visualizer_cover_dimming_opacity),
                    opacity = coverDimmingOpacity,
                    defaultOpacity = defaultVisualizerCoverDimmingOpacity,
                    onOpacityChange = { if (blackBackgroundForVisThumbnail) coverDimmingOpacity = it },
                    modifier = Modifier.padding(start = 41.dp)
                        .settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer_cover_dimming_opacity"),
                )
            }

            SettingsEntryVisibility(visible = visualizerEnabled) {
                ImportantSettingsDescription(text = stringResource(R.string.visualizer_microphone_permission_message))
            }
            if (controlMatches == null || AutoHideVideoButtonsTarget in controlMatches) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget(AutoHideVideoButtonsTarget),
                    icon = R.drawable.menu,
                    title = stringResource(R.string.video_auto_hide_buttons_title),
                    text = stringResource(R.string.video_auto_hide_buttons_description),
                    isChecked = autoHideVideoButtons,
                    onCheckedChange = { autoHideVideoButtons = it },
                )
            }
            if (controlMatches == null || AutoHideLyricsButtonsTarget in controlMatches) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget(AutoHideLyricsButtonsTarget),
                    icon = R.drawable.menu,
                    title = stringResource(R.string.lyrics_auto_hide_buttons_title),
                    text = stringResource(R.string.lyrics_auto_hide_buttons_description),
                    isChecked = autoHideLyricsButtons,
                    onCheckedChange = { autoHideLyricsButtons = it },
                )
            }
            if (controlMatches == null || controlMatches.isNotEmpty()) VideoSubtitleSettings(controlMatches)

                    }
                )
                }
}
