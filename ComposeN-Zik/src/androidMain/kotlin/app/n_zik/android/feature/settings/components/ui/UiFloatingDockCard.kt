package app.n_zik.android.feature.settings.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.DockToolbarSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search

/** Dock preferences apply to Bottom Floating with either material mode. */
@Composable
internal fun UiFloatingDockCard(search: Search) {
    val title = stringResource(R.string.settings_dock_title)
    val orderTitle = stringResource(R.string.settings_dock_expanded_tab_order_label)
    val orderDescription = stringResource(R.string.settings_dock_expanded_tab_order_description)
    val query = normalizedSettingsText(search.inputValue)
    val terms = listOf(title, orderTitle, orderDescription)
    AnimatedVisibility(
        visible = query.isEmpty() || terms.any { normalizedSettingsText(it).contains(query) },
        enter = settingsCardEnter,
        exit = settingsCardExit,
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.floating-dock"),
            title = title,
            icon = R.drawable.ellipsis_horizontal,
            content = {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ui.floating_dock.toolbar_order"),
                    title = orderTitle,
                    text = orderDescription,
                    icon = R.drawable.reorder,
                    onClick = { DockToolbarSettingsDialog.showDialog() },
                )
            },
        )
    }
}
