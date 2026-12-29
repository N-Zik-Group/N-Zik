package app.n_zik.android.feature.settings.components.appearance.cards

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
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
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.DialogColorPicker
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.settings.components.common.controls.CoverDimmingSlider
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

private val LyricsLabels = intArrayOf(
    R.string.settings_player_tap_artwork_toggle_lyrics_label,
    R.string.settings_lyrics_seek_on_line_press_label,
    R.string.lyrics_color,
    R.string.settings_lyrics_remember_state_label,
    R.string.settings_lyrics_match_player_background_label,
    R.string.player_enable_lyrics_popup_message,
)

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceLyricsCard(search: Search) {
    val showlyricsthumbnailState = rememberPreference(showlyricsthumbnailKey, true)
    val coverDimmingEnabledState = rememberPreference(lyricsCoverDimmingEnabledKey, true)
    val coverDimmingOpacityState = rememberPreference(lyricsCoverDimmingOpacityKey, defaultLyricsCoverDimmingOpacity)
    val showthumbnailState = rememberPreference(showthumbnailKey, true)
    val thumbnailTapEnabledState = rememberPreference(thumbnailTapEnabledKey, true)
    val clickLyricsTextState = rememberPreference(clickOnLyricsTextKey, true)
    val lyricsColorState = rememberPreference(lyricsColorKey, LyricsColor.White)
    val lyricsCustomColorState = rememberPreference(lyricsCustomColorKey, AndroidColor.WHITE)
    val showBackgroundLyricsState = rememberPreference(showBackgroundLyricsKey, false)
    val playerEnableLyricsPopupMessageState = rememberPreference(
        playerEnableLyricsPopupMessageKey,
        true
    )
    val rememberLyricsState = rememberPreference(showLyricsStateKey, false)
    val showDimmingToggle = search.matchesSetting(R.string.lyrics_cover_dimming_title)
    val showDimmingSlider = search.matchesSetting(R.string.lyrics_cover_dimming_opacity)
    val matchesLyrics = showDimmingToggle || showDimmingSlider || search.matchesSetting(LyricsLabels)
    AnimatedVisibility(
        visible = matchesLyrics,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("appearance.card.lyrics"),
            title = stringResource(R.string.lyrics_title),
            icon = R.drawable.song_lyrics,
            content = {
                LyricsInteractionEntries(
                    search = search,
                    thumbnailTapEnabledState = thumbnailTapEnabledState,
                    clickLyricsTextState = clickLyricsTextState,
                    playerEnableLyricsPopupMessageState = playerEnableLyricsPopupMessageState,
                    rememberLyricsState = rememberLyricsState,
                )
                LyricsArtworkVisibility(search, showlyricsthumbnailState, showthumbnailState)
                LyricsDimmingEntries(
                    showDimmingToggle = showDimmingToggle,
                    showDimmingSlider = showDimmingSlider,
                    showlyricsthumbnailState = showlyricsthumbnailState,
                    coverDimmingEnabledState = coverDimmingEnabledState,
                    showthumbnailState = showthumbnailState,
                    coverDimmingOpacityState = coverDimmingOpacityState,
                )
                LyricsBackgroundEntry(
                    search = search,
                    showlyricsthumbnailState = showlyricsthumbnailState,
                    showthumbnailState = showthumbnailState,
                    showBackgroundLyricsState = showBackgroundLyricsState,
                )
                LyricsColorEntries(search, lyricsColorState, lyricsCustomColorState)
            }
        )
    }
}

@UnstableApi
@Composable
private fun LyricsInteractionEntries(
    search: Search,
    thumbnailTapEnabledState: MutableState<Boolean>,
    clickLyricsTextState: MutableState<Boolean>,
    playerEnableLyricsPopupMessageState: MutableState<Boolean>,
    rememberLyricsState: MutableState<Boolean>,
) {
    var thumbnailTapEnabled by thumbnailTapEnabledState
    var clickLyricsText by clickLyricsTextState
    var playerEnableLyricsPopupMessage by playerEnableLyricsPopupMessageState
    var showLyricsStateKey by rememberLyricsState

    if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_lyrics_interaction, "appearance.txt_lyrics.section.interaction", showDivider = false)
    if (search.matchesSetting(R.string.settings_player_tap_artwork_toggle_lyrics_label)
    )
        if (search.matchesSetting(
            R.string.settings_player_tap_artwork_toggle_lyrics_label,
            R.string.settings_player_tap_artwork_toggle_lyrics_description,
        )) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.toggle_lyrics"),
                icon = R.drawable.song_lyrics,
                title = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label),
                text = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_description),
                isChecked = thumbnailTapEnabled,
                onCheckedChange = { thumbnailTapEnabled = it }
            )
        }

    if (search.matchesSetting(R.string.settings_lyrics_seek_on_line_press_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.click_lyrics_text"),
            icon = R.drawable.arrow_down,
            title = stringResource(R.string.settings_lyrics_seek_on_line_press_label),
            text = stringResource(R.string.lyrics_tap_to_seek_description),
            isChecked = clickLyricsText,
            onCheckedChange = { clickLyricsText = it }
        )
    }

    if (search.matchesSetting(R.string.settings_lyrics_remember_state_label)
    )
        if (search.matchesSetting(
            R.string.settings_lyrics_remember_state_label,
            R.string.settings_lyrics_remember_state_description,
        )) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.save_lyrics_state"),
                icon = R.drawable.bookmark,
                title = stringResource(R.string.settings_lyrics_remember_state_label),
                text = stringResource(R.string.settings_lyrics_remember_state_description),
                isChecked = showLyricsStateKey,
                onCheckedChange = { showLyricsStateKey = it }
            )
        }

    if (search.matchesSetting(R.string.player_enable_lyrics_popup_message)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.player_enable_lyrics_popup_message"),
            icon = R.drawable.alert,
            title = stringResource(R.string.player_enable_lyrics_popup_message),
            text = stringResource(R.string.lyrics_popup_messages_description),
            isChecked = playerEnableLyricsPopupMessage,
            onCheckedChange = { playerEnableLyricsPopupMessage = it }
        )
    }
}

@UnstableApi
@Composable
private fun LyricsArtworkVisibility(
    search: Search,
    showlyricsthumbnailState: MutableState<Boolean>,
    showthumbnailState: MutableState<Boolean>,
) {
    var showlyricsthumbnail by showlyricsthumbnailState
    val showthumbnail by showthumbnailState

    if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_lyrics_appearance, "appearance.txt_lyrics.section.appearance")

    if (showthumbnail && search.matchesSetting(R.string.settings_lyrics_artwork_visible_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.show_lyrics_thumbnail"),
            icon = R.drawable.image,
            title = stringResource(R.string.settings_lyrics_artwork_visible_label),
            text = stringResource(R.string.lyrics_artwork_overlay_description),
            isChecked = showlyricsthumbnail,
            onCheckedChange = { showlyricsthumbnail = it }
        )
    }
}

@UnstableApi
@Composable
private fun LyricsDimmingEntries(
    showDimmingToggle: Boolean,
    showDimmingSlider: Boolean,
    showlyricsthumbnailState: MutableState<Boolean>,
    coverDimmingEnabledState: MutableState<Boolean>,
    showthumbnailState: MutableState<Boolean>,
    coverDimmingOpacityState: MutableState<Float>,
) {
    val showlyricsthumbnail by showlyricsthumbnailState
    var coverDimmingEnabled by coverDimmingEnabledState
    val showthumbnail by showthumbnailState
    var coverDimmingOpacity by coverDimmingOpacityState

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
}

@UnstableApi
@Composable
private fun LyricsBackgroundEntry(
    search: Search,
    showlyricsthumbnailState: MutableState<Boolean>,
    showthumbnailState: MutableState<Boolean>,
    showBackgroundLyricsState: MutableState<Boolean>,
) {
    val showlyricsthumbnail by showlyricsthumbnailState
    val showthumbnail by showthumbnailState
    var showBackgroundLyrics by showBackgroundLyricsState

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
}

@UnstableApi
@Composable
private fun LyricsColorEntries(
    search: Search,
    lyricsColorState: MutableState<LyricsColor>,
    lyricsCustomColorState: MutableState<Int>,
) {
    var lyricsColor by lyricsColorState
    var lyricsCustomColor by lyricsCustomColorState

    if (search.matchesSetting(R.string.lyrics_color)) {
        OtherEnumValueSelectorSettingsEntry(
            text = stringResource(R.string.settings_description_with_value, stringResource(R.string.lyrics_color_source_description), stringResource(lyricsColorLabel(lyricsColor))),
            modifier = Modifier.settingsSearchTarget("appearance.txt_lyrics.lyricscolor"),
            title = stringResource(R.string.lyrics_color),
            selectedValue = lyricsColor,
            onValueSelected = { lyricsColor = it },
            valueText = { stringResource(lyricsColorLabel(it)) },
            icon = R.drawable.color_palette
        )
    }

    SettingsEntryVisibility(visible = lyricsColor == LyricsColor.Custom) {
        var showColorPicker by remember { mutableStateOf(false) }
        val customColorString = stringResource(R.string.common_color_custom)
        OtherSettingsEntry(
            title = customColorString,
            text = stringResource(R.string.lyrics_custom_color_description),
            icon = R.drawable.color_palette,
            onClick = { showColorPicker = true },
            modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.txt_lyrics.color_custom"),
            trailingContent = {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(Color(lyricsCustomColor))
                        .border(BorderStroke(1.dp, Color.LightGray))
                )
            }
        )
        DialogPresence(visible = showColorPicker) {
            DialogColorPicker(onDismiss = { showColorPicker = false }, initialColor = Color(lyricsCustomColor)) {
                lyricsCustomColor = it.toArgb()
                showColorPicker = false
                Toaster.n(R.string.settings_theme_color_applied_format, customColorString)
            }
        }
    }
}

private fun lyricsColorLabel(option: LyricsColor): Int = when (option) {
    LyricsColor.White -> R.string.common_color_white
    LyricsColor.Thememode -> R.string.common_color_source_theme
    LyricsColor.Cover -> R.string.common_color_source_artwork
    LyricsColor.Custom -> R.string.common_color_custom
}
