package app.n_zik.android.components.ui.screens.rescue

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R

@Composable
internal fun RescueProfileDatabaseSection(
    hasLegacyArchives: Boolean,
    exporting: Boolean,
    hasBackup: Boolean,
    onRecoverLegacyMedia: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onReset: () -> Unit,
    onRestore: () -> Unit,
) {
    RescueSectionCard(
        title = stringResource(R.string.recovery_group_database),
        iconRes = R.drawable.server,
        content = {
            RescueActionCard(
                iconRes = R.drawable.restore,
                title = stringResource(R.string.recovery_legacy_media),
                description = stringResource(R.string.recovery_legacy_media_description),
                enabled = hasLegacyArchives,
                disabledReason = stringResource(R.string.recovery_no_backup),
                onClick = onRecoverLegacyMedia,
            )
            RescueActionCard(
                iconRes = R.drawable.server,
                title = stringResource(R.string.recovery_export_database),
                description = stringResource(R.string.recovery_export_database_with_covers_description),
                enabled = !exporting,
                onClick = onExport,
            )
            RescueActionCard(
                iconRes = R.drawable.server,
                title = stringResource(R.string.recovery_import_database),
                description = stringResource(R.string.recovery_import_database_with_covers_description),
                onClick = onImport,
            )
            RescueActionCard(
                iconRes = R.drawable.server,
                title = stringResource(R.string.recovery_reset_database),
                description = stringResource(R.string.recovery_reset_database_description),
                onClick = onReset,
            )
            RescueActionCard(
                iconRes = R.drawable.restore,
                title = stringResource(R.string.recovery_restore_database),
                description = stringResource(R.string.recovery_restore_database_description),
                enabled = hasBackup,
                disabledReason = stringResource(R.string.recovery_no_backup),
                onClick = onRestore,
            )
        },
    )
}

@Composable
internal fun RescueProfileSettingsSection(
    hasBackup: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onReset: () -> Unit,
    onRestore: () -> Unit,
) {
    RescueSectionCard(
        title = stringResource(R.string.recovery_group_settings),
        iconRes = R.drawable.settings,
        content = {
            RescueActionCard(
                iconRes = R.drawable.settings,
                title = stringResource(R.string.recovery_export_settings),
                description = stringResource(R.string.recovery_export_settings_description),
                onClick = onExport,
            )
            RescueActionCard(
                iconRes = R.drawable.settings,
                title = stringResource(R.string.recovery_import_settings),
                description = stringResource(R.string.recovery_import_settings_description),
                onClick = onImport,
            )
            RescueActionCard(
                iconRes = R.drawable.settings,
                title = stringResource(R.string.recovery_reset_settings),
                description = stringResource(R.string.recovery_reset_settings_description),
                onClick = onReset,
            )
            RescueActionCard(
                iconRes = R.drawable.restore,
                title = stringResource(R.string.recovery_restore_settings),
                description = stringResource(R.string.recovery_restore_settings_description),
                enabled = hasBackup,
                disabledReason = stringResource(R.string.recovery_no_settings_backup),
                onClick = onRestore,
            )
        },
    )
}
