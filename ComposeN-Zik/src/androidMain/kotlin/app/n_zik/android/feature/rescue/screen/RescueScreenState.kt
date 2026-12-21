package app.n_zik.android.feature.rescue.screen

import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.ProtectedProfileHistory

internal data class ConfirmAction(
    val messageRes: Int,
    val onConfirm: () -> Unit
) {
    val titleRes: Int
        get() = when (messageRes) {
            R.string.recovery_confirm_delete_profiles -> R.string.recovery_delete_profiles
            R.string.recovery_confirm_reset_profiles -> R.string.recovery_reset_profiles
            R.string.recovery_confirm_restore_profiles -> R.string.recovery_restore_profiles
            R.string.recovery_confirm_import_database -> R.string.recovery_import_database
            R.string.recovery_confirm_reset_database,
            R.string.recovery_confirm_reset_database_replace_backup -> R.string.recovery_reset_database
            R.string.recovery_confirm_restore_database -> R.string.recovery_restore_database
            R.string.recovery_confirm_import_settings -> R.string.recovery_import_settings
            R.string.recovery_confirm_reset_settings,
            R.string.recovery_confirm_reset_settings_replace_backup -> R.string.recovery_reset_settings
            R.string.recovery_confirm_restore_settings -> R.string.recovery_restore_settings
            R.string.recovery_confirm_import_accounts -> R.string.profile_action_import
            R.string.recovery_confirm_delete_logs -> R.string.recovery_delete_logs
            R.string.recovery_confirm_clear_cache -> R.string.recovery_clear_cache
            R.string.recovery_confirm_delete_downloads -> R.string.recovery_delete_downloads
            R.string.recovery_confirm_delete_backups -> R.string.recovery_delete_backups
            R.string.recovery_confirm_kill_app -> R.string.recovery_kill_app
            else -> messageRes
        }
}

/** Availability of the actions that depend on files present on disk. */
internal data class RescueFileState(
    val hasLogs: Boolean = false,
    val hasDeletableLogs: Boolean = false,
    val hasDatabaseBackup: Boolean = false,
    val hasSettingsBackup: Boolean = false,
    val hasProfileState: Boolean = false,
    val profileBackups: Set<String> = emptySet(),
    val protectedHistoryArchives: List<ProtectedProfileHistory.Archive> = emptyList(),
)
