package app.n_zik.android.feature.settings.components.data.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Reuses the existing automatic backup controls. */
@Composable
internal fun DataAutoBackupCard(target: ProfileStorageIdentity) {
    SettingsSectionCard(
        title = stringResource(R.string.backup_auto_title),
        icon = R.drawable.history,
        headerModifier = Modifier.settingsSearchTarget("embedded.auto_backup.section"),
        content = { AutoBackupSettingsBlock(target) },
    )
}
