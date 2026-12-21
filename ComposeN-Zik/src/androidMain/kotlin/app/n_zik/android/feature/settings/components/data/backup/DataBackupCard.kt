package app.n_zik.android.feature.settings.components.data.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.backup.dialog.ImportBackupDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportBackupDialog
import app.n_zik.android.feature.settings.components.common.controls.ImportantSettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Opens the backup export and restore dialogs. */
@Composable
internal fun DataBackupCard(search: Search) {
    val context = LocalContext.current
    SettingsSectionCard(
        modifier = Modifier.testTag("data.card.backup"),
        title = stringResource(R.string.settings_section_backup_and_restore_title),
        icon = R.drawable.backup,
        content = {

            if (search.inputValue.isBlank() || stringResource(R.string.backup_action_import).contains(search.inputValue, true) || stringResource(R.string.backup_import_with_themes_description).contains(search.inputValue, true)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("data.title_backup_and_restore.import_backup"),
                    title = stringResource(R.string.backup_action_import),
                    text = stringResource(R.string.backup_import_with_themes_description),
                    icon = R.drawable.import_outline,
                    onClick = { ImportBackupDialog.showDialog() }
                )
            }
            ImportantSettingsDescription(text = stringResource(
                R.string.backup_restore_overwrite_and_restart_warning,
                context.applicationInfo.nonLocalizedLabel
            ))

            if (search.inputValue.isBlank() || stringResource(R.string.backup_action_export).contains(search.inputValue, true) || stringResource(R.string.backup_export_with_themes_description).contains(search.inputValue, true)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("data.title_backup_and_restore.export_backup"),
                    title = stringResource(R.string.backup_action_export),
                    text = stringResource(R.string.backup_export_with_themes_description),
                    icon = R.drawable.export_outline,
                    onClick = { ExportBackupDialog.showDialog() }
                )
            }
            ImportantSettingsDescription(text = stringResource(
                R.string.backup_export_separate_files_description
            ))

        }
    )
}
