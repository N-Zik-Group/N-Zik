package app.n_zik.android.components.settings.appearance.preview.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DefaultDialog
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.settings.appearance.preview.ThemeSettingsCategoryRow
import app.n_zik.android.components.settings.appearance.preview.format.ThemeSettings
import app.n_zik.android.components.settings.common.controls.SettingsDescription

@Composable
internal fun ThemeCustomizeDialog(
    groups: Map<StoreGroup, ThemeSettings>,
    compatibilityNotice: String?,
    dismiss: () -> Unit,
    onApply: (Set<StoreGroup>) -> Unit,
) {
    var selected by remember(groups) { mutableStateOf(groups.keys) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val canApply = selected.isNotEmpty() && compatibilityNotice == null
    DefaultDialog(
        title = stringResource(R.string.theme_store_customize),
        onDismiss = dismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), dismiss, danger = true),
                DialogButton(
                    stringResource(R.string.common_action_apply),
                    { onApply(selected) },
                    primary = true,
                    enabled = canApply,
                ),
            ))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsDescription(stringResource(R.string.theme_store_choose_groups))
            StoreGroup.entries.forEach { group ->
                val (label, icon) = when (group) {
                    StoreGroup.Colors -> R.string.theme_store_group_colors to R.drawable.color_palette
                    StoreGroup.PlayerAndQueue -> R.string.theme_store_group_player_queue to R.drawable.musical_notes
                    StoreGroup.Glass -> R.string.theme_store_preview_glass to R.drawable.sparkles
                    StoreGroup.Font -> R.string.theme_store_group_font to R.drawable.text
                    StoreGroup.Navigation -> R.string.theme_store_group_navigation to R.drawable.arrow_forward
                    StoreGroup.PageLayout -> R.string.theme_store_group_layout to R.drawable.sort_grid
                    StoreGroup.Lyrics -> R.string.theme_store_group_lyrics to R.drawable.song_lyrics
                    StoreGroup.Animations -> R.string.theme_store_group_animations to R.drawable.star_brilliant
                }
                ThemeSettingsCategoryRow(
                    label, icon, groups[group], group in selected, expanded == group.name,
                    onCheckedChange = { checked -> selected = if (checked) selected + group else selected - group },
                    onExpand = { expanded = if (expanded == group.name) null else group.name },
                )
            }
            SettingsDescription(stringResource(R.string.theme_store_customize_description))
            compatibilityNotice?.let { SettingsDescription(it) }
        }
    }
}
