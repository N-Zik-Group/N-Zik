package app.n_zik.android.components.ui.screens.rescue

import androidx.compose.runtime.Composable
import app.n_zik.android.R

@Composable
internal fun RescueDatabaseActions(
    hasLegacyArchives: Boolean,
    exporting: Boolean,
    hasBackup: () -> Boolean,
    onRecoverLegacyMedia: () -> Unit,
    onExport: () -> Unit,
    onImport: (Int) -> Unit,
    onReset: (() -> Int) -> Unit,
    onRestore: (Int) -> Unit,
) {
    RescueProfileDatabaseSection(
        hasLegacyArchives = hasLegacyArchives,
        exporting = exporting,
        hasBackup = hasBackup(),
        onRecoverLegacyMedia = onRecoverLegacyMedia,
        onExport = onExport,
        onImport = { onImport(R.string.recovery_confirm_import_database) },
        onReset = {
            onReset {
                if (hasBackup()) R.string.recovery_confirm_reset_database_replace_backup
                else R.string.recovery_confirm_reset_database
            }
        },
        onRestore = { onRestore(R.string.recovery_confirm_restore_database) },
    )
}
