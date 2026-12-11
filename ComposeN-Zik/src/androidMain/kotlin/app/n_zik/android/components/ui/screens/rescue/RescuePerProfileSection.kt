package app.n_zik.android.components.ui.screens.rescue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun RescuePerProfileSection(
    profileOptions: List<ProfileOption>,
    targetProfile: String,
    onSelectProfile: (String) -> Unit,
    guardWrite: (() -> Unit) -> Unit,
    fileState: () -> RescueFileState,
    exportingDatabase: Boolean,
    onRecoverLegacyMedia: () -> Unit,
    onExportDatabase: () -> Unit,
    onImportDatabase: (Int) -> Unit,
    onResetDatabase: (() -> Int) -> Unit,
    onRestoreDatabase: (Int) -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit,
    onResetSettings: () -> Unit,
    onRestoreSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RescueTargetProfileSelector(
            profileOptions = profileOptions,
            targetProfile = targetProfile,
            onSelect = onSelectProfile,
        )
        RescueThemesCard(
            profiles = profileOptions.filter { it.id == targetProfile }.associate { it.id to it.label },
            guardWrite = guardWrite,
        )
        RescueDatabaseActions(
            hasLegacyArchives = fileState().protectedHistoryArchives.isNotEmpty(),
            exporting = exportingDatabase,
            hasBackup = { fileState().hasDatabaseBackup },
            onRecoverLegacyMedia = onRecoverLegacyMedia,
            onExport = onExportDatabase,
            onImport = onImportDatabase,
            onReset = onResetDatabase,
            onRestore = onRestoreDatabase,
        )
        RescueProfileSettingsSection(
            hasBackup = fileState().hasSettingsBackup,
            onExport = onExportSettings,
            onImport = onImportSettings,
            onReset = onResetSettings,
            onRestore = onRestoreSettings,
        )
    }
}
