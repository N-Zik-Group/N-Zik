package app.n_zik.android.feature.settings.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

@Composable
internal fun NavigationStyleEntries(
    search: Search,
    disableBackStackState: MutableState<Boolean>,
    navigationBarPositionState: MutableState<NavigationBarPosition>,
    navigationBarTypeState: MutableState<NavigationBarType>,
    menuStyleState: MutableState<MenuStyle>,
    transitionEffectState: MutableState<TransitionEffect>,
    playerPositionState: MutableState<PlayerPosition>,
) {
    var disableBackStack by disableBackStackState
    var navigationBarPosition by navigationBarPositionState
    var navigationBarType by navigationBarTypeState
    var menuStyle by menuStyleState
    var transitionEffect by transitionEffectState
    var playerPosition by playerPositionState

    var showNavPosDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_navigation_position_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.navigation_bar_position"),
            title = stringResource(R.string.settings_navigation_position_label),
            text = stringResource(R.string.interface_navigation_bar_position_description),
            selectedValueText = navigationBarPosition.text,
            icon = R.drawable.locate,
            onClick = { showNavPosDialog = true }
        )
    }
    DialogPresence(visible = showNavPosDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_navigation_position_label),
            selectedValue = navigationBarPosition,
            onValueSelected = { navigationBarPosition = it },
            valueText = { it.text },
            values = NavigationBarPosition.values().toList(),
            onDismiss = { showNavPosDialog = false }
        )
    }

    var showNavTypeDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_navigation_style_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.navigation_bar_type"),
            title = stringResource(R.string.settings_navigation_style_label),
            text = stringResource(R.string.interface_navigation_bar_type_description),
            selectedValueText = navigationBarType.text,
            icon = R.drawable.burger,
            onClick = { showNavTypeDialog = true }
        )
    }
    DialogPresence(visible = showNavTypeDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_navigation_style_label),
            selectedValue = navigationBarType,
            onValueSelected = { navigationBarType = it },
            valueText = { it.text },
            values = NavigationBarType.values().toList(),
            onDismiss = { showNavTypeDialog = false }
        )
    }

    var showPlayerPosDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.player_position)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.player_position"),
            title = stringResource(R.string.player_position),
            text = stringResource(R.string.interface_player_position_description),
            selectedValueText = playerPosition.text,
            icon = R.drawable.position,
            onClick = { showPlayerPosDialog = true }
        )
    }
    DialogPresence(visible = showPlayerPosDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.player_position),
            selectedValue = playerPosition,
            onValueSelected = { playerPosition = it },
            valueText = { it.text },
            values = PlayerPosition.values().toList(),
            onDismiss = { showPlayerPosDialog = false }
        )
    }

    var showMenuStyleDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_menu_style_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.menu_style"),
            title = stringResource(R.string.settings_menu_style_label),
            text = stringResource(R.string.interface_menu_style_description),
            selectedValueText = menuStyle.text,
            icon = R.drawable.reorder,
            onClick = { showMenuStyleDialog = true }
        )
    }
    DialogPresence(visible = showMenuStyleDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_menu_style_label),
            selectedValue = menuStyle,
            onValueSelected = { menuStyle = it },
            valueText = { it.text },
            values = MenuStyle.values().toList(),
            onDismiss = { showMenuStyleDialog = false }
        )
    }

    var showTransDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_navigation_transition_effect_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.transition_effect"),
            title = stringResource(R.string.settings_navigation_transition_effect_label),
            text = stringResource(R.string.interface_transition_effect_description),
            selectedValueText = transitionEffect.text,
            icon = R.drawable.images_sharp,
            onClick = { showTransDialog = true }
        )
    }
    DialogPresence(visible = showTransDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_navigation_transition_effect_label),
            selectedValue = transitionEffect,
            onValueSelected = { transitionEffect = it },
            valueText = { it.text },
            values = TransitionEffect.values().toList(),
            onDismiss = { showTransDialog = false }
        )
    }

    if (search.matchesSetting(R.string.settings_navigation_back_to_home_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("ui.user_interface.disable_navigation_back_stack"),
            title = stringResource(R.string.settings_navigation_back_to_home_label),
            text = stringResource(R.string.settings_navigation_back_to_home_description),
            icon = R.drawable.chevron_back,
            isChecked = disableBackStack,
            onCheckedChange = { disableBackStack = it }
        )
    }
}
