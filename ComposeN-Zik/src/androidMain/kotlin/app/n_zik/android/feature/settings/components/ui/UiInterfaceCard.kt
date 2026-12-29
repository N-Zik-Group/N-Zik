package app.n_zik.android.feature.settings.components.ui

import kotlin.math.round
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.ChromeCollapseChoices
import app.n_zik.android.app.navigation.header.DefaultChromeCollapseDp
import app.n_zik.android.app.navigation.header.chromeDistanceDp
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.app.navigation.options.SearchDisplayOrder
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.disableNavigationBackStackKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.indexNavigationTabKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.navigationBarTypeKey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.rightToLeftInterfaceKey
import app.n_zik.android.data.settings.searchDisplayOrderKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.theme.options.MusicAnimationType
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.home.screen.effectiveDefaultHomePage
import app.n_zik.android.feature.home.screen.rememberDefaultHomePageChoices
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.index.ArtistRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.InterfaceRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.ThumbnailRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog

/** Owns the interface settings and their local dialogs. */
@Composable
internal fun UiInterfaceCard(search: Search) {
    val hideStatusBarState = rememberPreference(hideStatusBarKey, false)
    val rightToLeftState = rememberPreference(rightToLeftInterfaceKey, false)
    val labels = interfaceSearchLabels(search.inputValue)
    val indexNavigationTabState = rememberPreference(
        indexNavigationTabKey,
        HomeScreenTabs.Default
    )
    val navigationBarPositionState = rememberPreference(navigationBarPositionKey, NavigationBarPosition.BottomFloating)
    val navigationBarTypeState = rememberPreference(navigationBarTypeKey, NavigationBarType.IconOnly)
    val showFloatingIconState = rememberPreference(showFloatingIconKey, false)
    val menuStyleState = rememberPreference(menuStyleKey, MenuStyle.List)
    val transitionEffectState = rememberPreference(transitionEffectKey, TransitionEffect.Fade)
    val disableBackStackState = rememberPreference(disableNavigationBackStackKey, false)
    val playerPositionState = rememberPreference(playerPositionKey, PlayerPosition.Bottom)
    val searchDisplayOrderState = rememberPreference(searchDisplayOrderKey, SearchDisplayOrder.SuggestionsFirst)
    val playlistIndicatorState = rememberPreference(playlistindicatorKey, false)
    val nowPlayingIndicatorState = rememberPreference(nowPlayingIndicatorKey, MusicAnimationType.Bubbles)
    val showNowPlayingIndicatorDialogState = remember { mutableStateOf(false) }

    val interfaceRoundnessState = rememberPreference(uiRoundnessDpKey, 25f)
    val thumbnailRoundnessState = rememberPreference(thumbnailRoundnessDpKey, 12f)
    val artistRoundnessState = rememberPreference(artistThumbnailRoundnessDpKey, 48f)

    NowPlayingIndicatorDialog(
        labels = labels,
        showNowPlayingIndicatorDialogState = showNowPlayingIndicatorDialogState,
        nowPlayingIndicatorState = nowPlayingIndicatorState,
    )

    val collapseDistanceState = rememberPreference(chromeCollapseDistanceKey, DefaultChromeCollapseDp)

    AnimatedVisibility(
        visible = labels.visible,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.interface"),
            title = stringResource(R.string.settings_interface_title),
            icon = R.drawable.ui,
            content = {
                InterfaceNavigationHeading(search, labels, collapseDistanceState)
                NavigationStyleEntries(
                    search = search,
                    disableBackStackState = disableBackStackState,
                    navigationBarPositionState = navigationBarPositionState,
                    navigationBarTypeState = navigationBarTypeState,
                    menuStyleState = menuStyleState,
                    transitionEffectState = transitionEffectState,
                    playerPositionState = playerPositionState,
                )

                InterfaceHomeEntries(search, indexNavigationTabState)

                InterfaceDisplayEntries(
                    search = search,
                    labels = labels,
                    hideStatusBarState = hideStatusBarState,
                    rightToLeftState = rightToLeftState,
                    interfaceRoundnessState = interfaceRoundnessState,
                    thumbnailRoundnessState = thumbnailRoundnessState,
                    artistRoundnessState = artistRoundnessState,
                )

                InterfaceSearchEntries(search, showFloatingIconState, searchDisplayOrderState)

                InterfaceIndicatorEntries(
                    search = search,
                    labels = labels,
                    playlistIndicatorState = playlistIndicatorState,
                    showNowPlayingIndicatorDialogState = showNowPlayingIndicatorDialogState,
                    nowPlayingIndicatorState = nowPlayingIndicatorState,
                )
            }
        )
    }
}

@Composable
private fun InterfaceRoundnessSlider(
    target: String,
    icon: Int,
    title: String,
    description: String,
    value: Float,
    defaultValue: Float,
    shape: Shape,
    onSlide: (Float) -> Unit,
) {
    val accent = colorPalette().accent
    SliderSettingsEntry(
        modifier = Modifier.settingsSearchTarget(target),
        icon = icon,
        title = title,
        text = description,
        state = value,
        range = 0f..48f,
        stepSize = 0f,
        defaultValue = defaultValue,
        drawValuePoints = true,
        isIntegerOnly = true,
        onSlide = { onSlide(round(it)) },
        toDisplay = { it.toInt().toString() },
        trailingContent = {
            Spacer(Modifier.size(36.dp).background(accent.copy(alpha = 0.5f), shape).border(1.dp, accent, shape))
        },
    )
}

private fun collapseDistanceLabel(distance: Int): Int = when (distance) {
    0 -> R.string.settings_navigation_collapse_never
    96 -> R.string.settings_navigation_collapse_very_short
    160 -> R.string.settings_navigation_collapse_short
    240 -> R.string.settings_navigation_collapse_medium
    320 -> R.string.settings_navigation_collapse_long
    480 -> R.string.settings_navigation_collapse_very_long
    640 -> R.string.settings_navigation_collapse_longest
    else -> R.string.settings_navigation_collapse_first
}

@Composable
private fun NowPlayingIndicatorDialog(
    labels: InterfaceSearchLabels,
    showNowPlayingIndicatorDialogState: MutableState<Boolean>,
    nowPlayingIndicatorState: MutableState<MusicAnimationType>,
) {
    var showNowPlayingIndicatorDialog by showNowPlayingIndicatorDialogState
    var nowPlayingIndicator by nowPlayingIndicatorState

    DialogPresence(visible = showNowPlayingIndicatorDialog) {
        ValueSelectorDialog(
            title = labels.nowPlayingIndicator.title,
            selectedValue = nowPlayingIndicator,
            onValueSelected = { nowPlayingIndicator = it },
            valueText = { it.text },
            values = MusicAnimationType.entries,
            onDismiss = { showNowPlayingIndicatorDialog = false },
        )
    }
}

@Composable
private fun InterfaceNavigationHeading(
    search: Search,
    labels: InterfaceSearchLabels,
    collapseDistanceState: MutableState<Int>,
) {
    var collapseDistance by collapseDistanceState

    if (search.inputValue.isBlank()) {
        SearchableSettingsSectionHeading(R.string.common_navigation_section_title, "ui.user_interface.section.navigation", showDivider = false)
    }

    if (labels.collapse.matches) {
        OtherValueSelectorSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.collapse_distance"),
            title = labels.collapse.title,
            text = labels.collapse.description,
            icon = R.drawable.locate,
            selectedValue = chromeDistanceDp(collapseDistance),
            values = ChromeCollapseChoices,
            onValueSelected = { collapseDistance = it },
            valueText = { stringResource(collapseDistanceLabel(it)) },
        )
    }
}

@Composable
private fun InterfaceHomeEntries(
    search: Search,
    indexNavigationTabState: MutableState<HomeScreenTabs>,
) {
    var indexNavigationTab by indexNavigationTabState

    if (search.inputValue.isBlank()) {
        SearchableSettingsSectionHeading(R.string.home_title, "ui.user_interface.section.home")
    }

    val defaultPageChoices = rememberDefaultHomePageChoices()
    val effectiveDefaultPage = effectiveDefaultHomePage(indexNavigationTab, defaultPageChoices)
    var showDefPageDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_home_default_page_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.default_page"),
            title = stringResource(R.string.settings_home_default_page_label),
            text = stringResource(R.string.interface_default_page_description),
            selectedValueText = effectiveDefaultPage.text,
            icon = R.drawable.star_brilliant,
            onClick = { showDefPageDialog = true }
        )
    }
    DialogPresence(visible = showDefPageDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_home_default_page_label),
            selectedValue = effectiveDefaultPage,
            onValueSelected = { indexNavigationTab = it },
            valueText = { it.text },
            values = defaultPageChoices,
            onDismiss = { showDefPageDialog = false }
        )
    }

    if (search.matchesSetting(R.string.home_tabs_settings)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.home_tabs_settings"),
            title = stringResource(R.string.home_tabs_settings),
            text = stringResource(R.string.home_tabs_settings_description),
            onClick = { HomeTabsSettingsDialog.showDialog() },
            icon = R.drawable.sparkles
        )
    }
}

@Composable
private fun InterfaceDisplayEntries(
    search: Search,
    labels: InterfaceSearchLabels,
    hideStatusBarState: MutableState<Boolean>,
    rightToLeftState: MutableState<Boolean>,
    interfaceRoundnessState: MutableState<Float>,
    thumbnailRoundnessState: MutableState<Float>,
    artistRoundnessState: MutableState<Float>,
) {
    var hideStatusBar by hideStatusBarState
    var rightToLeft by rightToLeftState
    var interfaceRoundness by interfaceRoundnessState
    var thumbnailRoundness by thumbnailRoundnessState
    var artistRoundness by artistRoundnessState

    if (search.inputValue.isBlank()) {
        SearchableSettingsSectionHeading(R.string.settings_interface_group_display, "ui.user_interface.section.display")
    }

    if (search.matchesSetting(R.string.settings_interface_hide_status_bar_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("ui.settings_use_font_type.hide_status_bar"),
            title = stringResource(R.string.settings_interface_hide_status_bar_label),
            text = stringResource(R.string.interface_hide_status_bar_description),
            isChecked = hideStatusBar,
            onCheckedChange = { hideStatusBar = it },
            icon = R.drawable.eye_off
        )
    }

    if (labels.layoutDirection.matches) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.right_to_left"),
            title = labels.layoutDirection.title,
            text = labels.layoutDirection.description,
            icon = R.drawable.reorder,
            isChecked = rightToLeft,
            onCheckedChange = { rightToLeft = it },
        )
    }

    if (labels.interfaceRoundness.matches) {
        InterfaceRoundnessSlider(
            target = InterfaceRoundnessSettingsTarget,
            icon = R.drawable.ui,
            title = labels.interfaceRoundness.title,
            description = labels.interfaceRoundness.description,
            value = interfaceRoundness,
            defaultValue = 25f,
            shape = RoundedCornerShape(BoundedCornerSize(interfaceRoundness.dp, 0.4f)),
            onSlide = { interfaceRoundness = it },
        )
    }
    if (labels.thumbnailRoundness.matches) {
        InterfaceRoundnessSlider(
            target = ThumbnailRoundnessSettingsTarget,
            icon = R.drawable.image,
            title = labels.thumbnailRoundness.title,
            description = labels.thumbnailRoundness.description,
            value = thumbnailRoundness,
            defaultValue = 12f,
            shape = if (thumbnailRoundness >= 48f) CircleShape else
                RoundedCornerShape(BoundedCornerSize(thumbnailRoundness.dp, 0.25f)),
            onSlide = { thumbnailRoundness = it },
        )
    }
    if (labels.artistRoundness.matches) {
        InterfaceRoundnessSlider(
            target = ArtistRoundnessSettingsTarget,
            icon = R.drawable.image,
            title = labels.artistRoundness.title,
            description = labels.artistRoundness.description,
            value = artistRoundness,
            defaultValue = 48f,
            shape = if (artistRoundness >= 48f) CircleShape else
                RoundedCornerShape(BoundedCornerSize(artistRoundness.dp, 0.25f)),
            onSlide = { artistRoundness = it },
        )
    }
}

@Composable
private fun InterfaceSearchEntries(
    search: Search,
    showFloatingIconState: MutableState<Boolean>,
    searchDisplayOrderState: MutableState<SearchDisplayOrder>,
) {
    var showFloatingIcon by showFloatingIconState
    var searchDisplayOrder by searchDisplayOrderState

    if (search.inputValue.isBlank()) {
        SearchableSettingsSectionHeading(R.string.search_title, "ui.user_interface.section.search")
    }

    var showSearchOrderDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.search_display_order)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.search_display_order"),
            title = stringResource(R.string.search_display_order),
            text = stringResource(R.string.search_display_order_description),
            icon = R.drawable.search,
            onClick = { showSearchOrderDialog = true }
        )
    }
    DialogPresence(visible = showSearchOrderDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.search_display_order),
            selectedValue = searchDisplayOrder,
            onValueSelected = { searchDisplayOrder = it },
            valueText = {
                when (it) {
                    SearchDisplayOrder.SuggestionsFirst -> stringResource(R.string.search_display_order_suggestions_first)
                    SearchDisplayOrder.SavedSearchesFirst -> stringResource(R.string.search_display_order_saved_searches_first)
                }
            },
            values = SearchDisplayOrder.values().toList(),
            onDismiss = { showSearchOrderDialog = false }
        )
    }

    if (search.matchesSetting(R.string.settings_search_floating_button_visible_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.show_floating_icon"),
            title = stringResource(R.string.settings_search_floating_button_visible_label),
            text = stringResource(R.string.interface_show_floating_icon_description),
            isChecked = showFloatingIcon,
            onCheckedChange = { showFloatingIcon = it },
            icon = R.drawable.maximize
        )
    }
}

@Composable
private fun InterfaceIndicatorEntries(
    search: Search,
    labels: InterfaceSearchLabels,
    playlistIndicatorState: MutableState<Boolean>,
    showNowPlayingIndicatorDialogState: MutableState<Boolean>,
    nowPlayingIndicatorState: MutableState<MusicAnimationType>,
) {
    var playlistIndicator by playlistIndicatorState
    var showNowPlayingIndicatorDialog by showNowPlayingIndicatorDialogState
    val nowPlayingIndicator by nowPlayingIndicatorState

    if (search.inputValue.isBlank()) {
        SearchableSettingsSectionHeading(R.string.settings_interface_group_indicators, "ui.user_interface.section.indicators")
    }

    if (labels.playlistIndicator.matches) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("general.queue_management.playlistindicator"),
            title = labels.playlistIndicator.title,
            text = labels.playlistIndicator.description,
            isChecked = playlistIndicator,
            onCheckedChange = { playlistIndicator = it },
            icon = R.drawable.playlist,
        )
    }
    if (labels.nowPlayingIndicator.matches) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("general.queue_management.now_playing_indicator"),
            title = labels.nowPlayingIndicator.title,
            text = labels.nowPlayingIndicator.description,
            selectedValueText = nowPlayingIndicator.text,
            onClick = { showNowPlayingIndicatorDialog = true },
            icon = R.drawable.playing_indicator,
        )
    }
}
