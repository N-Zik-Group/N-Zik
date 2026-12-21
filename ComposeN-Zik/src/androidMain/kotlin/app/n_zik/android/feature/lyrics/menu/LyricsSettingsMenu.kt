package app.n_zik.android.feature.lyrics.menu

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.dialog.common.selection.DialogColorPicker
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.ActionSettingEntry
import app.n_zik.android.design.menu.entries.ToggleSettingEntry
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.components.lyrics.karaoke.karaokeClipRectsDebugKey
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsBackground
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.clickOnLyricsTextKey
import app.n_zik.android.data.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.data.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.data.settings.landscapeControlsKey
import app.n_zik.android.data.settings.lyricsAlignmentKey
import app.n_zik.android.data.settings.lyricsBackgroundKey
import app.n_zik.android.data.settings.lyricsColorKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsCustomColorKey
import app.n_zik.android.data.settings.lyricsFontSizeKey
import app.n_zik.android.data.settings.lyricsHighlightKey
import app.n_zik.android.data.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.data.settings.lyricsOutlineKey
import app.n_zik.android.data.settings.lyricsSizeAnimateKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.otherLanguageAppLyricsKey
import app.n_zik.android.data.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.settings.showBackgroundLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showSecondLineKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.thumbnailTapEnabledKey

@UnstableApi
class LyricsSettingsMenu private constructor(
    private val isLandscape: Boolean,
    private val isOnCover: () -> Boolean,
    private val translateEnabled: MutableState<Boolean>,
    private val canRefetchLyrics: () -> Boolean,
    private val actualLyricsType: () -> LyricsType?,
    private val onShowLyricsSizeDialog: () -> Unit,
    private val onEditLyrics: () -> Unit,
    private val canCopyLyrics: () -> Boolean,
    private val onCopyLyrics: () -> Unit,
    private val onSearchLyricsOnline: () -> Unit,
    private val onFetchLyricsAgain: () -> Unit,
    private val onPickFromLrcLib: () -> Unit,
    private val onShowProviders: () -> Unit,
    private val onShowOffsetDialog: () -> Unit,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    companion object {
        @Composable
        operator fun invoke(
            isLandscape: Boolean,
            isOnCover: () -> Boolean,
            translateEnabled: MutableState<Boolean>,
            canRefetchLyrics: () -> Boolean,
            actualLyricsType: () -> LyricsType?,
            onShowLyricsSizeDialog: () -> Unit,
            onEditLyrics: () -> Unit,
            canCopyLyrics: () -> Boolean,
            onCopyLyrics: () -> Unit,
            onSearchLyricsOnline: () -> Unit,
            onFetchLyricsAgain: () -> Unit,
            onPickFromLrcLib: () -> Unit,
            onShowProviders: () -> Unit,
            onShowOffsetDialog: () -> Unit
        ): LyricsSettingsMenu =
            LyricsSettingsMenu(
                isLandscape = isLandscape,
                isOnCover = isOnCover,
                translateEnabled = translateEnabled,
                canRefetchLyrics = canRefetchLyrics,
                actualLyricsType = actualLyricsType,
                onShowLyricsSizeDialog = onShowLyricsSizeDialog,
                onEditLyrics = onEditLyrics,
                canCopyLyrics = canCopyLyrics,
                onCopyLyrics = onCopyLyrics,
                onSearchLyricsOnline = onSearchLyricsOnline,
                onFetchLyricsAgain = onFetchLyricsAgain,
                onPickFromLrcLib = onPickFromLrcLib,
                onShowProviders = onShowProviders,
                onShowOffsetDialog = onShowOffsetDialog,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() { /* Handled in MenuComponent */ }

    @Composable
    override fun GridMenu() { /* Handled in MenuComponent */ }

    @Composable
    override fun MenuComponent() {
        // Network-only actions hidden in full offline mode
        val offlineMode by OfflineMode.rememberEnabled()
        // Preferences
        var landscapeControls by rememberPreference(landscapeControlsKey, true)
        var lyricsAlignment by rememberPreference(lyricsAlignmentKey, LyricsAlignment.Center)
        // Shared default: the lyrics screen renders with the same fallback,
        // so the menu and the rendered size always agree on fresh installs
        var fontSize by rememberPreference(lyricsFontSizeKey, LyricsFontSize.DEFAULT)
        var showClipRectsDebug by rememberPreference(karaokeClipRectsDebugKey, false)
        var lyricsColor by rememberPreference(lyricsColorKey, LyricsColor.White)
        var lyricsCustomColor by rememberPreference(lyricsCustomColorKey, android.graphics.Color.WHITE)
        var showColorPicker by remember { mutableStateOf(false) }
        AboveMenuDialogPresence(menuState = menuState, visible = showColorPicker) {
            DialogColorPicker(onDismiss = { showColorPicker = false }, initialColor = Color(lyricsCustomColor)) { color ->
                lyricsCustomColor = color.toArgb()
                showColorPicker = false
            }
        }
        var lyricsOutline by rememberPreference(lyricsOutlineKey, LyricsOutline.None)
        val romanization = rememberPreference(romanizationEnabledKey, true)
        var showIntervalIndicator by rememberPreference(lyricsIntervalIndicatorKey, true)
        val secondLine = rememberPreference(showSecondLineKey, false)
        var lyricsSizeAnimate by rememberPreference(lyricsSizeAnimateKey, false)
        var lyricsHighlight by rememberPreference(lyricsHighlightKey, LyricsHighlight.None)
        var lyricsBackground by rememberPreference(lyricsBackgroundKey, LyricsBackground.Black)
        var lyricsType by rememberPreference(lyricsTypeKey, LyricsType.Auto)
        val actualType = actualLyricsType()
        val renderedType = actualType ?: lyricsType
        var preferLyricsOnCover by rememberPreference(showlyricsthumbnailKey, true)
        val lyricsOnCover = isOnCover()
        var coverDimmingEnabled by rememberPreference(lyricsCoverDimmingEnabledKey, true)
        var coverDimmingOpacity by rememberPreference(lyricsCoverDimmingOpacityKey, defaultLyricsCoverDimmingOpacity)
        var showButtonPlayerLyrics by rememberPreference(showButtonPlayerLyricsKey, true)
        var thumbnailTapEnabled by rememberPreference(thumbnailTapEnabledKey, true)
        var clickLyricsText by rememberPreference(clickOnLyricsTextKey, true)
        var showLyricsStateKeyPref by rememberPreference(showLyricsStateKey, false)
        var showBackgroundLyrics by rememberPreference(showBackgroundLyricsKey, false)
        var playerEnableLyricsPopupMessage by rememberPreference(playerEnableLyricsPopupMessageKey, true)
        var karaokeRespectAgentPosition by rememberPreference(karaokeRespectAgentPositionKey, true)
        val translationLanguage = rememberPreference(otherLanguageAppLyricsKey, Languages.System)

        @Composable
        fun providerSettingsEntry() {
            ActionSettingEntry(
                title = stringResource(R.string.lyrics_provider_settings_title),
                icon = R.drawable.search,
                onClick = onShowProviders,
            )
        }

        @Composable
        fun dimmingToggle() = LyricsDimmingToggle(coverDimmingEnabled) { coverDimmingEnabled = it }

        @Composable
        fun dimmingSlider() = LyricsDimmingSlider(coverDimmingOpacity) { coverDimmingOpacity = it }

        @Composable
        fun artworkVisibilityEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_lyrics_artwork_visible_label),
            icon = R.drawable.image,
            isChecked = preferLyricsOnCover,
            onCheckedChange = { preferLyricsOnCover = it }
        )

        @Composable
        fun playerLyricsButtonEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_action_bar_show_lyrics_button),
            icon = R.drawable.song_lyrics,
            isChecked = showButtonPlayerLyrics,
            onCheckedChange = { showButtonPlayerLyrics = it }
        )

        @Composable
        fun landscapeControlsEntry() = ToggleSettingEntry(
            title = stringResource(R.string.lyrics_action_toggle_landscape_controls),
            icon = R.drawable.play,
            isChecked = landscapeControls,
            onCheckedChange = { landscapeControls = it }
        )

        @Composable
        fun clipRectsDebugEntry() = ToggleSettingEntry(
            title = stringResource(R.string.lyrics_show_clip_rects),
            icon = R.drawable.eye,
            isChecked = showClipRectsDebug,
            onCheckedChange = { showClipRectsDebug = it }
        )

        @Composable
        fun artworkTapEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_label),
            subtitle = stringResource(R.string.settings_player_tap_artwork_toggle_lyrics_description),
            icon = R.drawable.song_lyrics,
            isChecked = thumbnailTapEnabled,
            onCheckedChange = { thumbnailTapEnabled = it }
        )

        @Composable
        fun seekOnLinePressEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_lyrics_seek_on_line_press_label),
            icon = R.drawable.arrow_down,
            isChecked = clickLyricsText,
            onCheckedChange = { clickLyricsText = it }
        )

        @Composable
        fun rememberLyricsStateEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_lyrics_remember_state_label),
            subtitle = stringResource(R.string.settings_lyrics_remember_state_description),
            icon = R.drawable.bookmark,
            isChecked = showLyricsStateKeyPref,
            onCheckedChange = { showLyricsStateKeyPref = it }
        )

        @Composable
        fun matchPlayerBackgroundEntry() = ToggleSettingEntry(
            title = stringResource(R.string.settings_lyrics_match_player_background_label),
            icon = R.drawable.image,
            isChecked = showBackgroundLyrics,
            onCheckedChange = { showBackgroundLyrics = it }
        )

        @Composable
        fun lyricsPopupMessageEntry() = ToggleSettingEntry(
            title = stringResource(R.string.player_enable_lyrics_popup_message),
            icon = R.drawable.alert,
            isChecked = playerEnableLyricsPopupMessage,
            onCheckedChange = { playerEnableLyricsPopupMessage = it }
        )

        @Composable
        fun intervalIndicatorEntry() = ToggleSettingEntry(
            title = stringResource(R.string.lyrics_interval_loader_label),
            icon = R.drawable.close,
            isChecked = showIntervalIndicator,
            onCheckedChange = { showIntervalIndicator = it }
        )

        @Composable
        fun fontSizeAnimationEntry() = ToggleSettingEntry(
            title = stringResource(R.string.lyrics_font_size_animation_label),
            icon = R.drawable.close,
            isChecked = lyricsSizeAnimate,
            onCheckedChange = { lyricsSizeAnimate = it }
        )

        @Composable
        fun karaokeAgentPositionEntry() = ToggleSettingEntry(
            title = stringResource(R.string.lyrics_karaoke_respect_agent_position_label),
            icon = R.drawable.text,
            isChecked = karaokeRespectAgentPosition,
            onCheckedChange = { karaokeRespectAgentPosition = it }
        )

        @Composable
        fun typeEntry() = LyricsTypeEntry(lyricsType) { lyricsType = it }

        @Composable
        fun fontSizeEntry() = LyricsFontSizeEntry(fontSize, { fontSize = it }, onShowLyricsSizeDialog)

        @Composable
        fun colorSourceEntry() = LyricsColorSourceEntry(lyricsColor) { lyricsColor = it }

        @Composable
        fun alignmentEntry() = LyricsAlignmentEntry(lyricsAlignment) { lyricsAlignment = it }

        @Composable
        fun outlineEntry() = LyricsOutlineEntry(lyricsOutline, renderedType) { lyricsOutline = it }

        @Composable
        fun highlightEntry() = LyricsHighlightEntry(lyricsHighlight) { lyricsHighlight = it }

        @Composable
        fun backgroundEntry() = LyricsBackgroundEntry(lyricsBackground) { lyricsBackground = it }

        val settings = listOf(
            lyricsMenuSection(R.string.common_information_title),
            LyricsMenuSetting(
                key = R.string.lyrics_current_state_format,
                fullWidth = true,
                gridVisible = actualType != null,
                listContent = { LyricsCurrentTypeEntry(actualType, label = "LyricsStateAnimation") },
                gridContent = { LyricsCurrentTypeEntry(actualType, label = "LyricsStateGridAnimation") },
            ),
            lyricsMenuSetting(R.string.lyrics_provider_settings_title) { providerSettingsEntry() },
            lyricsMenuSetting(R.string.lyrics_mode_label) { typeEntry() },
            lyricsMenuSection(R.string.lyrics_display_section_title),
            lyricsMenuSetting(R.string.settings_lyrics_artwork_visible_label) { artworkVisibilityEntry() },
            lyricsMenuSetting(R.string.lyrics_cover_dimming_title, visible = preferLyricsOnCover) { dimmingToggle() },
            lyricsMenuSetting(
                R.string.lyrics_cover_dimming_opacity,
                visible = preferLyricsOnCover && coverDimmingEnabled, fullWidth = true,
            ) { dimmingSlider() },
            lyricsMenuSetting(R.string.lyrics_auto_hide_buttons_title) {
                var enabled by rememberPreference(autoHideLyricsButtonsKey, true)
                ToggleSettingEntry(stringResource(R.string.lyrics_auto_hide_buttons_title), R.drawable.menu, enabled, { enabled = it })
            },
            lyricsMenuSetting(R.string.settings_action_bar_show_lyrics_button) { playerLyricsButtonEntry() },
            lyricsMenuSetting(
                R.string.lyrics_action_toggle_landscape_controls,
                visible = isLandscape && !lyricsOnCover,
            ) { landscapeControlsEntry() },
            lyricsMenuSection(R.string.lyrics_text_style_section_title),
            lyricsMenuSetting(R.string.lyrics_size) { fontSizeEntry() },
            lyricsMenuSetting(R.string.lyrics_show_clip_rects) { clipRectsDebugEntry() },
            lyricsMenuSetting(R.string.lyrics_color) { colorSourceEntry() },
            LyricsMenuSetting(
                key = R.string.common_color_custom,
                gridVisible = lyricsColor == LyricsColor.Custom,
                listContent = { LyricsCustomColorListEntry(lyricsColor == LyricsColor.Custom, lyricsCustomColor) { showColorPicker = true } },
                gridContent = { LyricsCustomColorGridEntry(lyricsCustomColor) { showColorPicker = true } },
            ),
            lyricsMenuSetting(
                R.string.lyrics_alignment_label,
                visible = !(renderedType == LyricsType.Karaoke && karaokeRespectAgentPosition),
            ) { alignmentEntry() },
            lyricsMenuSetting(
                R.string.lyrics_text_outline_label,
                visible = !lyricsOnCover && (renderedType == LyricsType.Synced || renderedType == LyricsType.Unsynced),
            ) { outlineEntry() },
            lyricsMenuSetting(R.string.lyrics_text_highlight_label, visible = !lyricsOnCover) { highlightEntry() },
            lyricsMenuSetting(R.string.lyrics_background_label, visible = !lyricsOnCover) { backgroundEntry() },
            lyricsMenuSection(R.string.lyrics_behavior_section_title),
            lyricsMenuSetting(R.string.settings_player_tap_artwork_toggle_lyrics_label) { artworkTapEntry() },
            lyricsMenuSetting(R.string.settings_lyrics_seek_on_line_press_label) { seekOnLinePressEntry() },
            lyricsMenuSetting(R.string.settings_lyrics_remember_state_label) { rememberLyricsStateEntry() },
            lyricsMenuSetting(
                R.string.settings_lyrics_match_player_background_label,
                visible = lyricsOnCover,
            ) { matchPlayerBackgroundEntry() },
            lyricsMenuSetting(R.string.player_enable_lyrics_popup_message) { lyricsPopupMessageEntry() },
            lyricsMenuSetting(
                R.string.lyrics_interval_loader_label,
                visible = lyricsType != LyricsType.Unsynced,
            ) { intervalIndicatorEntry() },
            lyricsMenuSetting(
                R.string.lyrics_font_size_animation_label,
                visible = !lyricsOnCover && lyricsType != LyricsType.Unsynced,
            ) { fontSizeAnimationEntry() },
            lyricsMenuSetting(R.string.lyrics_karaoke_respect_agent_position_label) { karaokeAgentPositionEntry() },
        )

        @Composable
        fun settingsContent() {
            LyricsMenuListSettings(settings)
            if (!offlineMode) {
                LyricsTranslationListEntries(
                    translateEnabled = translateEnabled,
                    translationLanguage = translationLanguage,
                    romanization = romanization,
                    secondLine = secondLine,
                )
            }

            LyricsListActions(
                menuState = menuState,
                isOffline = { offlineMode },
                renderedType = renderedType,
                lyricsType = { lyricsType },
                onEditLyrics = onEditLyrics,
                canCopyLyrics = canCopyLyrics,
                onCopyLyrics = onCopyLyrics,
                onSearchLyricsOnline = onSearchLyricsOnline,
                canRefetchLyrics = canRefetchLyrics,
                onFetchLyricsAgain = onFetchLyricsAgain,
                onShowOffsetDialog = onShowOffsetDialog,
                onPickFromLrcLib = onPickFromLrcLib,
            )
        }

        fun LazyGridScope.settingsGridContent() {
            lyricsMenuGridSettings(settings)
            if (!offlineMode) {
                lyricsTranslationGridEntries(
                    menu = this@LyricsSettingsMenu,
                    translateEnabled = translateEnabled,
                    translationLanguage = translationLanguage,
                    romanization = romanization,
                    secondLine = secondLine,
                )
            }

            lyricsGridActions(
                menu = this@LyricsSettingsMenu,
                menuState = menuState,
                isOffline = { offlineMode },
                renderedType = renderedType,
                lyricsType = { lyricsType },
                onEditLyrics = onEditLyrics,
                canCopyLyrics = canCopyLyrics,
                onCopyLyrics = onCopyLyrics,
                onSearchLyricsOnline = onSearchLyricsOnline,
                canRefetchLyrics = canRefetchLyrics,
                onFetchLyricsAgain = onFetchLyricsAgain,
                onShowOffsetDialog = onShowOffsetDialog,
                onPickFromLrcLib = onPickFromLrcLib,
            )
        }
        // Show menu based on style preference
        if (menuStyle == MenuStyle.List) {
            ListMenu.Menu(title = stringResource(R.string.lyrics_title)) {
                settingsContent()
            }
        } else {
            GridMenu.Menu(title = stringResource(R.string.lyrics_title)) {
                settingsGridContent()
            }
        }
    }
}
