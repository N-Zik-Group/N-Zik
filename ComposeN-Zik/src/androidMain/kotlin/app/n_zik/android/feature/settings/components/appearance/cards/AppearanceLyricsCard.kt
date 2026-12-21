package app.n_zik.android.feature.settings.components.appearance.cards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.DialogColorPicker
import app.n_zik.android.feature.settings.components.common.controls.CoverDimmingSlider
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.data.settings.clickOnLyricsTextKey
import app.n_zik.android.data.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.data.settings.lyricsColorKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsCustomColorKey
import app.n_zik.android.data.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showBackgroundLyricsKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.thumbnailTapEnabledKey

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceLyricsCard(search: Search) {
    var showlyricsthumbnail by rememberPreference(showlyricsthumbnailKey, true)
    var coverDimmingEnabled by rememberPreference(lyricsCoverDimmingEnabledKey, true)
    var coverDimmingOpacity by rememberPreference(lyricsCoverDimmingOpacityKey, defaultLyricsCoverDimmingOpacity)
    val showthumbnail by rememberPreference(showthumbnailKey, true)
    var thumbnailTapEnabled by rememberPreference(thumbnailTapEnabledKey, true)
    var clickLyricsText by rememberPreference(clickOnLyricsTextKey, true)
    var lyricsColor by rememberPreference(lyricsColorKey, LyricsColor.White)
    var lyricsCustomColor by rememberPreference(lyricsCustomColorKey, android.graphics.Color.WHITE)
    var showBackgroundLyrics by rememberPreference(showBackgroundLyricsKey, false)
    var playerEnableLyricsPopupMessage by rememberPreference(
        playerEnableLyricsPopupMessageKey,
        true
    )
    var showLyricsStateKey by rememberPreference(showLyricsStateKey, false)
    val showDimmingToggle = search.inputValue.isBlank() ||
        stringResource(R.string.lyrics_cover_dimming_title).contains(search.inputValue, true)
    val showDimmingSlider = search.inputValue.isBlank() ||
        stringResource(R.string.lyrics_cover_dimming_opacity).contains(search.inputValue, true)
    val searchCtx_lyrics = showDimmingToggle || showDimmingSlider || search.inputValue.isBlank() || stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_seek_on_line_press_label).contains(search.inputValue, true) || stringResource(R.string.lyrics_color).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_remember_state_label).contains(search.inputValue, true) || stringResource(R.string.settings_lyrics_match_player_background_label).contains(search.inputValue, true) || stringResource(R.string.player_enable_lyrics_popup_message).contains(search.inputValue, true)
    AnimatedVisibility(
                visible = searchCtx_lyrics,
                enter = settingsCardEnter,
                exit = settingsCardExit
            ) {
                SettingsSectionCard(
                    modifier = Modifier.testTag("appearance.card.lyrics"),
                    title = stringResource(R.string.lyrics_title),
                    icon = R.drawable.song_lyrics,
                    content = {
                        if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_lyrics_interaction, "appearance.txt_lyrics.section.interaction", showDivider = false)
            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label).contains(search.inputValue, true) || (stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_description)).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.toggle_lyrics"),
                        icon = R.drawable.song_lyrics,
                        title = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label),
                        text = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_description),
                        isChecked = thumbnailTapEnabled,
                        onCheckedChange = { thumbnailTapEnabled = it }
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_seek_on_line_press_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_seek_on_line_press_label).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.click_lyrics_text"),
                        icon = R.drawable.arrow_down,
                        title = stringResource(R.string.settings_lyrics_seek_on_line_press_label),
                        text = stringResource(R.string.lyrics_tap_to_seek_description),
                        isChecked = clickLyricsText,
                        onCheckedChange = { clickLyricsText = it }
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_remember_state_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_remember_state_label).contains(search.inputValue, true) || (stringResource(R.string.settings_lyrics_remember_state_description)).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.save_lyrics_state"),
                        icon = R.drawable.bookmark,
                        title = stringResource(R.string.settings_lyrics_remember_state_label),
                        text = stringResource(R.string.settings_lyrics_remember_state_description),
                        isChecked = showLyricsStateKey,
                        onCheckedChange = { showLyricsStateKey = it }
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.player_enable_lyrics_popup_message).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.player_enable_lyrics_popup_message).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.player_enable_lyrics_popup_message"),
                        icon = R.drawable.alert,
                        title = stringResource(R.string.player_enable_lyrics_popup_message),
                        text = stringResource(R.string.lyrics_popup_messages_description),
                        isChecked = playerEnableLyricsPopupMessage,
                        onCheckedChange = { playerEnableLyricsPopupMessage = it }
                    )
                }

            if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_lyrics_appearance, "appearance.txt_lyrics.section.appearance")

            if (search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_artwork_visible_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (showthumbnail && (showDimmingToggle || showDimmingSlider || search.inputValue.isBlank() || stringResource(R.string.settings_lyrics_artwork_visible_label).contains(search.inputValue, true))) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.show_lyrics_thumbnail"),
                        icon = R.drawable.image,
                        title = stringResource(R.string.settings_lyrics_artwork_visible_label),
                        text = stringResource(R.string.lyrics_artwork_overlay_description),
                        isChecked = showlyricsthumbnail,
                        onCheckedChange = { showlyricsthumbnail = it }
                    )
                }

            SettingsEntryVisibility(visible = showthumbnail && showlyricsthumbnail && (showDimmingToggle || showDimmingSlider && !coverDimmingEnabled)) {
                OtherSwitchSettingEntry(
                    icon = R.drawable.images_sharp,
                    title = stringResource(R.string.lyrics_cover_dimming_title),
                    text = stringResource(R.string.lyrics_cover_dimming_description),
                    isChecked = coverDimmingEnabled,
                    onCheckedChange = { coverDimmingEnabled = it },
                    modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.cover_dimming_enabled"),
                )
            }

            SettingsEntryVisibility(visible = showthumbnail && showlyricsthumbnail && showDimmingSlider && coverDimmingEnabled) {
                CoverDimmingSlider(
                    title = stringResource(R.string.lyrics_cover_dimming_opacity),
                    opacity = coverDimmingOpacity,
                    defaultOpacity = defaultLyricsCoverDimmingOpacity,
                    onOpacityChange = { if (coverDimmingEnabled) coverDimmingOpacity = it },
                    modifier = Modifier.padding(start = 16.dp)
                        .settingsSearchTarget("appearance.txt_lyrics.cover_dimming_opacity"),
                )
            }

            val backgroundTitle = stringResource(R.string.settings_lyrics_match_player_background_label)
            SettingsEntryVisibility(
                visible = showthumbnail && showlyricsthumbnail &&
                    (search.inputValue.isBlank() || backgroundTitle.contains(search.inputValue, ignoreCase = true)),
            ) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.show_background_in_lyrics"),
                    icon = R.drawable.image,
                    title = backgroundTitle,
                    text = stringResource(R.string.lyrics_background_enabled_description),
                    isChecked = showBackgroundLyrics,
                    onCheckedChange = { showBackgroundLyrics = it },
                )
            }

                if (search.inputValue.isBlank() || stringResource(R.string.lyrics_color).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.lyrics_color_source_description), stringResource(when(lyricsColor) { LyricsColor.White -> R.string.common_color_white; LyricsColor.Thememode -> R.string.common_color_source_theme; LyricsColor.Cover -> R.string.common_color_source_artwork; LyricsColor.Custom -> R.string.common_color_custom })),
                        modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.lyricscolor"),
                        title = stringResource(R.string.lyrics_color),
                        selectedValue = lyricsColor,
                        onValueSelected = { lyricsColor = it },
                        valueText = { stringResource(when(it) { LyricsColor.White -> R.string.common_color_white; LyricsColor.Thememode -> R.string.common_color_source_theme; LyricsColor.Cover -> R.string.common_color_source_artwork; LyricsColor.Custom -> R.string.common_color_custom }) },
                        icon = R.drawable.color_palette
                    )
                }

                SettingsEntryVisibility(visible = lyricsColor == LyricsColor.Custom) {
                    var showColorPicker by remember { mutableStateOf(false) }
                    val customColorString = stringResource(R.string.common_color_custom)
                    if (search.inputValue.isBlank() || true) {
                        OtherSettingsEntry(
                            title = customColorString,
                            text = stringResource(R.string.lyrics_custom_color_description),
                            icon = R.drawable.color_palette,
                            onClick = { showColorPicker = true },
                            modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.txt_lyrics.color_custom"),
                            trailingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .background(androidx.compose.ui.graphics.Color(lyricsCustomColor))
                                        .border(BorderStroke(1.dp, androidx.compose.ui.graphics.Color.LightGray))
                                )
                            }
                        )
                    }
                    DialogPresence(visible = showColorPicker) {
                        DialogColorPicker(onDismiss = { showColorPicker = false }, initialColor = androidx.compose.ui.graphics.Color(lyricsCustomColor)) {
                            lyricsCustomColor = it.toArgb()
                            showColorPicker = false
                            Toaster.n(R.string.settings_theme_color_applied_format, customColorString)
                        }
                    }
                }
                    }
                )
            }
}
