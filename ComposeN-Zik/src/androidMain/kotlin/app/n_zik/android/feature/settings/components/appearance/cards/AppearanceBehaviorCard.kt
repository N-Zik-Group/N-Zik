package app.n_zik.android.feature.settings.components.appearance.cards

import kotlin.math.round
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.data.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.effectRotationDefault
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.playerSwipeSensitivityKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showVisualizerButtonsKey
import app.n_zik.android.data.settings.showVisualizerStateKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerCustomColorKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.data.settings.visualizerLineThicknessKey
import app.n_zik.android.data.settings.visualizerLineThicknessRange
import app.n_zik.android.data.settings.visualizerSupportsLineThickness
import app.n_zik.android.data.settings.visualizerWhiteColorOptionKey
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.settings.components.common.controls.AutoHideLyricsButtonsTarget
import app.n_zik.android.feature.settings.components.common.controls.AutoHideVideoButtonsTarget
import app.n_zik.android.feature.settings.components.common.controls.ColorSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.CoverDimmingSlider
import app.n_zik.android.feature.settings.components.common.controls.ImportantSettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesHeading
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesTarget
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.nextvisualizer.options.VisualizerWhiteColorOption

private val BehaviorLabels = intArrayOf(
    R.string.player_behavior_and_visuals,
    R.string.settings_player_disable_text_marquee_label,
    R.string.settings_player_disable_text_marquee_description,
    R.string.player_rotating_buttons,
    R.string.player_enable_rotation_buttons,
    R.string.settings_player_tap_artwork_toggle_lyrics_label,
    R.string.settings_player_tap_artwork_toggle_lyrics_description,
    R.string.settings_lyrics_seek_on_line_press_label,
    R.string.settings_lyrics_remember_state_label,
    R.string.settings_lyrics_remember_state_description,
    R.string.settings_lyrics_match_player_background_label,
    R.string.player_enable_lyrics_popup_message,
    R.string.settings_player_background_progress_label,
    R.string.visualizer_title,
    R.string.settings_visualizer_remember_state_label,
    R.string.settings_visualizer_remember_state_description,
    R.string.visualizer_microphone_permission_message,
)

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
    val disablePlayerHorizontalSwipeState = rememberPreference(disablePlayerHorizontalSwipeKey, false)
    val playerSwipeSensitivityState = rememberPreference(playerSwipeSensitivityKey, PlayerSwipeSensitivity.Medium)
    val disableScrollingTextState = rememberPreference(disableScrollingTextKey, false)
    val visualizerEnabledState = rememberPreference(visualizerEnabledKey, false)
    val visualizerWhiteColorOptionState = rememberPreference(
        visualizerWhiteColorOptionKey,
        VisualizerWhiteColorOption.White
    )
    val visualizerCustomColorState = rememberPreference(
        visualizerCustomColorKey,
        AndroidColor.WHITE
    )
    val currentVisualizerState = rememberPreference(currentVisualizerKey, 0)
    val visualizerLineThicknessState = rememberPreference(
        visualizerLineThicknessKey,
        6f
    )
    val effectRotationEnabledState = rememberPreference(effectRotationKey, effectRotationDefault)
    val backgroundProgressState = rememberPreference(
        backgroundProgressKey,
        BackgroundProgress.MiniPlayer
    )
    val showvisthumbnailState = rememberPreference(showvisthumbnailKey, true)
    val blackBackgroundForVisThumbnailState = rememberPreference(blackBackgroundForVisThumbnailKey, true)
    val coverDimmingOpacityState = rememberPreference(visualizerCoverDimmingOpacityKey, defaultVisualizerCoverDimmingOpacity)
    val showVisualizerButtonsState = rememberPreference(showVisualizerButtonsKey, true)
    val playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    val swipeSetting = PlayerSongSwipeSetting.forLayout(playerType, isLandscape)
    val rememberVisualizerState = rememberPreference(showVisualizerStateKey, false)
    val showDimmingToggle = search.matchesSetting(R.string.visualizer_dark_background_title)
    val showDimmingSlider = search.matchesSetting(R.string.visualizer_cover_dimming_opacity)
    val autoHideVideoButtonsState = rememberPreference(autoHideVideoButtonsKey, true)
    val autoHideLyricsButtonsState = rememberPreference(autoHideLyricsButtonsKey, true)
    val controlMatches = matchingPlayerControls(search)
    val matchesBehavior = showDimmingToggle || showDimmingSlider || search.matchesSetting(BehaviorLabels)
    AnimatedVisibility(
        visible = matchesBehavior || !controlMatches.isNullOrEmpty(),
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("appearance.card.behavior"),
            title = stringResource(R.string.player_behavior_and_visuals),
            icon = R.drawable.equalizer,
            content = {
                PlayerSwipeEntries(
                    search = search,
                    swipeSetting = swipeSetting,
                    disablePlayerHorizontalSwipeState = disablePlayerHorizontalSwipeState,
                    playerSwipeSensitivityState = playerSwipeSensitivityState,
                )
                PlayerTextAndProgressEntries(
                    search = search,
                    controlMatches = controlMatches,
                    disableScrollingTextState = disableScrollingTextState,
                    effectRotationEnabledState = effectRotationEnabledState,
                    backgroundProgressState = backgroundProgressState,
                )
                VisualizerSettingsEntries(
                    search = search,
                    showDimmingToggle = showDimmingToggle,
                    showDimmingSlider = showDimmingSlider,
                    visualizerEnabledState = visualizerEnabledState,
                    showvisthumbnailState = showvisthumbnailState,
                    showVisualizerButtonsState = showVisualizerButtonsState,
                    rememberVisualizerState = rememberVisualizerState,
                    visualizerCustomColorState = visualizerCustomColorState,
                    currentVisualizerState = currentVisualizerState,
                    visualizerLineThicknessState = visualizerLineThicknessState,
                    visualizerWhiteColorOptionState = visualizerWhiteColorOptionState,
                )
                VisualizerDimmingEntries(
                    showDimmingToggle = showDimmingToggle,
                    showDimmingSlider = showDimmingSlider,
                    visualizerEnabledState = visualizerEnabledState,
                    blackBackgroundForVisThumbnailState = blackBackgroundForVisThumbnailState,
                    coverDimmingOpacityState = coverDimmingOpacityState,
                )
                PlayerOverlayEntries(
                    controlMatches = controlMatches,
                    autoHideVideoButtonsState = autoHideVideoButtonsState,
                    autoHideLyricsButtonsState = autoHideLyricsButtonsState,
                )
            }
        )
    }
}

@UnstableApi
@Composable
private fun matchingPlayerControls(search: Search): Set<String>? {
    return if (search.inputValue.isBlank()) null else {
        settingsEntrySearchIndex(LocalContext.current.resources).search(search.inputValue)
            .map { it.id }
            .filter {
                it.startsWith(VideoSubtitlesTarget) || it == VideoSubtitlesHeading ||
                    it == AutoHideVideoButtonsTarget || it == AutoHideLyricsButtonsTarget || it == BackgroundProgressTarget
            }
            .toSet()
    }
}

@UnstableApi
@Composable
private fun PlayerSwipeEntries(
    search: Search,
    swipeSetting: PlayerSongSwipeSetting,
    disablePlayerHorizontalSwipeState: MutableState<Boolean>,
    playerSwipeSensitivityState: MutableState<PlayerSwipeSensitivity>,
) {
    var disablePlayerHorizontalSwipe by disablePlayerHorizontalSwipeState
    var playerSwipeSensitivity by playerSwipeSensitivityState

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
        if (search.matchesSetting(R.string.player_swipe_sensitivity)) {
            OtherEnumValueSelectorSettingsEntry(
                text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_track_swipe_sensitivity_description), playerSwipeSensitivity.text),
                icon = R.drawable.gesture,
                title = stringResource(R.string.player_swipe_sensitivity),
                selectedValue = playerSwipeSensitivity,
                onValueSelected = { playerSwipeSensitivity = it },
                valueText = { it.text },
                modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.player_swipe_sensitivity")
            )
        }
    }
}

@UnstableApi
@Composable
private fun PlayerTextAndProgressEntries(
    search: Search,
    controlMatches: Set<String>?,
    disableScrollingTextState: MutableState<Boolean>,
    effectRotationEnabledState: MutableState<Boolean>,
    backgroundProgressState: MutableState<BackgroundProgress>,
) {
    var disableScrollingText by disableScrollingTextState
    var effectRotationEnabled by effectRotationEnabledState
    var backgroundProgress by backgroundProgressState

    if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_text_and_visualizer, "appearance.player_behavior_and_visuals.section.visualizer")

    if (search.matchesSetting(R.string.settings_player_disable_text_marquee_label)
    )
        if (search.matchesSetting(
            R.string.settings_player_disable_text_marquee_label,
            R.string.settings_player_disable_text_marquee_description,
        )) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.disable_scrolling_text"),
                icon = R.drawable.text,
                title = stringResource(R.string.settings_player_disable_text_marquee_label),
                text = stringResource(R.string.settings_player_disable_text_marquee_description),
                isChecked = disableScrollingText,
                onCheckedChange = { disableScrollingText = it }
            )
        }

    if (search.matchesSetting(R.string.player_rotating_buttons)
    )
        if (search.matchesSetting(R.string.player_rotating_buttons, R.string.player_enable_rotation_buttons)) {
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
}

@UnstableApi
@Composable
private fun VisualizerSettingsEntries(
    search: Search,
    showDimmingToggle: Boolean,
    showDimmingSlider: Boolean,
    visualizerEnabledState: MutableState<Boolean>,
    showvisthumbnailState: MutableState<Boolean>,
    showVisualizerButtonsState: MutableState<Boolean>,
    rememberVisualizerState: MutableState<Boolean>,
    visualizerCustomColorState: MutableState<Int>,
    currentVisualizerState: MutableState<Int>,
    visualizerLineThicknessState: MutableState<Float>,
    visualizerWhiteColorOptionState: MutableState<VisualizerWhiteColorOption>,
) {
    var visualizerEnabled by visualizerEnabledState
    var showvisthumbnail by showvisthumbnailState
    var showVisualizerButtons by showVisualizerButtonsState
    var showVisualizerStateKey by rememberVisualizerState
    var visualizerCustomColor by visualizerCustomColorState
    val currentVisualizer by currentVisualizerState
    var visualizerLineThickness by visualizerLineThicknessState
    var visualizerWhiteColorOption by visualizerWhiteColorOptionState

    if (showDimmingToggle || showDimmingSlider || search.matchesSetting(R.string.visualizer_title)
    ) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer"),
            icon = R.drawable.sound_effect,
            title = stringResource(R.string.visualizer_title),
            text = stringResource(R.string.visualizer_enabled_description),
            isChecked = visualizerEnabled,
            onCheckedChange = { visualizerEnabled = it }
        )

        SettingsEntryVisibility(visible = visualizerEnabled) {
            Column {
                if (search.matchesSetting(
                    R.string.settings_visualizer_remember_state_label,
                    R.string.settings_visualizer_remember_state_description,
                )) {
                    OtherSwitchSettingEntry(
                icon = R.drawable.bookmark,
                        title = stringResource(R.string.settings_visualizer_remember_state_label),
                        text = stringResource(R.string.settings_visualizer_remember_state_description),
                        isChecked = showVisualizerStateKey,
                        onCheckedChange = { showVisualizerStateKey = it },
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.save_visualizer_state")
                    )
                }

                if (search.matchesSetting(R.string.visualizer_color_source)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.visualizer_color_source_description), stringResource(visualizerColorLabel(visualizerWhiteColorOption))),
                        title = stringResource(R.string.visualizer_color_source),
                        selectedValue = visualizerWhiteColorOption,
                        onValueSelected = { visualizerWhiteColorOption = it },
                        valueText = { stringResource(visualizerColorLabel(it)) },
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer_white_color_option"),
                        icon = R.drawable.color_palette
                    )
                }

                if (search.matchesSetting(R.string.visualizer_line_thickness)) {
                    SliderSettingsEntry(
                        icon = R.drawable.settings,
                        title = stringResource(R.string.visualizer_line_thickness),
                        text = stringResource(
                            if (visualizerSupportsLineThickness(currentVisualizer)) R.string.visualizer_line_thickness_description
                            else R.string.visualizer_line_thickness_requires_style,
                        ),
                        state = visualizerLineThickness,
                        onSlide = { visualizerLineThickness = round(it) },
                        range = visualizerLineThicknessRange,
                        stepSize = 0f,
                        defaultValue = 6f,
                        drawValuePoints = true,
                        isEnabled = visualizerSupportsLineThickness(currentVisualizer),
                        isIntegerOnly = true,
                        toDisplay = { it.toInt().toString() },
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.visualizer_line_thickness")
                    )
                }

                SettingsEntryVisibility(visible = visualizerWhiteColorOption == VisualizerWhiteColorOption.Custom) {
                    ColorSettingEntry(
                        title = stringResource(R.string.common_color_custom),
                        text = stringResource(R.string.visualizer_custom_color_description),
                        color = Color(visualizerCustomColor),
                        onColorSelected = { visualizerCustomColor = it.toArgb() },
                        modifier = Modifier.padding(start = 40.dp)
                            .settingsSearchTarget("appearance.player_behavior_and_visuals.color_custom"),
                    )
                }

                if (search.matchesSetting(R.string.settings_visualizer_artwork_visible_label)) {
                    OtherSwitchSettingEntry(
                        icon = R.drawable.equalizer,
                        title = stringResource(R.string.settings_visualizer_artwork_visible_label),
                        text = stringResource(R.string.visualizer_artwork_visible_description),
                        isChecked = showvisthumbnail,
                        onCheckedChange = { showvisthumbnail = it },
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.showvisthumbnail")
                    )
                }
                if (search.matchesSetting(R.string.visualizer_auto_hide_buttons_title)) {
                    OtherSwitchSettingEntry(
                        icon = R.drawable.menu,
                        title = stringResource(R.string.visualizer_auto_hide_buttons_title),
                        text = stringResource(R.string.visualizer_auto_hide_buttons_description),
                        isChecked = showVisualizerButtons,
                        onCheckedChange = { showVisualizerButtons = it },
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.player_behavior_and_visuals.show_visualizer_buttons")
                    )
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun VisualizerDimmingEntries(
    showDimmingToggle: Boolean,
    showDimmingSlider: Boolean,
    visualizerEnabledState: MutableState<Boolean>,
    blackBackgroundForVisThumbnailState: MutableState<Boolean>,
    coverDimmingOpacityState: MutableState<Float>,
) {
    val visualizerEnabled by visualizerEnabledState
    var blackBackgroundForVisThumbnail by blackBackgroundForVisThumbnailState
    var coverDimmingOpacity by coverDimmingOpacityState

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
}

@UnstableApi
@Composable
private fun PlayerOverlayEntries(
    controlMatches: Set<String>?,
    autoHideVideoButtonsState: MutableState<Boolean>,
    autoHideLyricsButtonsState: MutableState<Boolean>,
) {
    var autoHideVideoButtons by autoHideVideoButtonsState
    var autoHideLyricsButtons by autoHideLyricsButtonsState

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

private fun visualizerColorLabel(option: VisualizerWhiteColorOption): Int = when (option) {
    VisualizerWhiteColorOption.White -> R.string.common_color_white
    VisualizerWhiteColorOption.Theme -> R.string.common_color_source_theme
    VisualizerWhiteColorOption.Cover -> R.string.common_color_source_artwork
    VisualizerWhiteColorOption.Custom -> R.string.common_color_custom
}
