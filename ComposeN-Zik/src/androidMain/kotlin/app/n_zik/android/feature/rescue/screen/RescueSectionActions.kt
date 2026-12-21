package app.n_zik.android.feature.rescue.screen

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.process.RescueProcess
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity

@Composable
internal fun RescuePerProfileActions(
    context: Context,
    scope: CoroutineScope,
    profileOptions: List<ProfileOption>,
    targetProfile: () -> String,
    onSelectProfile: (String) -> Unit,
    guardWrite: (() -> Unit) -> Unit,
    fileState: () -> RescueFileState,
    documents: RescueDocumentActions,
    onLegacyRecoveryTarget: (ProfileStorageIdentity?) -> Unit,
    onConfirm: (ConfirmAction) -> Unit,
    onExportSettings: () -> Unit,
    onRestoreSettings: (String) -> Unit,
    showResult: (Result<*>) -> Unit,
) {
    RescuePerProfileSection(
        profileOptions = profileOptions,
        targetProfile = targetProfile(),
        onSelectProfile = onSelectProfile,
        guardWrite = guardWrite,
        fileState = fileState,
        exportingDatabase = documents.databaseExporting,
        onRecoverLegacyMedia = {
            val id = targetProfile()
            guardWrite {
                scope.launch {
                    onLegacyRecoveryTarget(withContext(NzikDispatchers.DATA) {
                        profileStorageIdentity(context, id)
                    })
                }
            }
        },
        onExportDatabase = documents.exportDatabase,
        onImportDatabase = { message ->
            guardWrite {
                onConfirm(ConfirmAction(message) {
                    documents.importDatabase()
                })
            }
        },
        onResetDatabase = { confirmationMessage ->
            guardWrite {
                onConfirm(ConfirmAction(confirmationMessage()) {
                    scope.launch {
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.resetDatabase(context)
                        }
                        showResult(result)
                    }
                })
            }
        },
        onRestoreDatabase = { message ->
            guardWrite {
                onConfirm(ConfirmAction(message) {
                    scope.launch {
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.restoreDatabase(context)
                        }
                        showResult(result)
                    }
                })
            }
        },
        onExportSettings = onExportSettings,
        onImportSettings = {
            guardWrite {
                onConfirm(ConfirmAction(R.string.recovery_confirm_import_settings) {
                    documents.importSettings()
                })
            }
        },
        onResetSettings = {
            guardWrite {
                // A second reset would overwrite the backup with already-cleared settings.
                val message = if (fileState().hasSettingsBackup) {
                    R.string.recovery_confirm_reset_settings_replace_backup
                } else {
                    R.string.recovery_confirm_reset_settings
                }
                val profile = targetProfile()
                onConfirm(ConfirmAction(message) {
                    scope.launch {
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.resetSettings(context, profile = profile) {
                                runCatching { profileSecurePrefs(context, profile) }
                            }
                        }
                        showResult(result)
                    }
                })
            }
        },
        onRestoreSettings = {
            guardWrite {
                val profile = targetProfile()
                onConfirm(ConfirmAction(R.string.recovery_confirm_restore_settings) {
                    onRestoreSettings(profile)
                })
            }
        },
    )
}

@Composable
internal fun RescueGlobalActions(
    context: Context,
    scope: CoroutineScope,
    date: String,
    fullDate: String,
    targetProfile: () -> String,
    fileState: RescueFileState,
    profileOptions: List<ProfileOption>,
    documents: RescueDocumentActions,
    profileSelections: RescueProfileSelections,
    guardWrite: (() -> Unit) -> Unit,
    onConfirm: (ConfirmAction) -> Unit,
    mainProcessRunning: Boolean?,
    onKillRequested: () -> Unit,
    showResult: (Result<*>) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        RescueGlobalProfilesSection(
            hasProfileState = fileState.hasProfileState,
            hasDeletableProfiles = profileOptions.any { it.id != DEFAULT_PROFILE_ID },
            hasProfileBackups = fileState.profileBackups.isNotEmpty(),
            onExport = {
                documents.exportProfileState(
                    "${BuildConfig.APP_NAME}_${targetProfile()}_${fullDate}_Profiles_Export.txt"
                )
            },
            onImport = {
                guardWrite {
                    onConfirm(ConfirmAction(R.string.recovery_confirm_import_accounts) {
                        documents.importProfileState()
                    })
                }
            },
            onDelete = {
                guardWrite {
                    profileSelections.deleteSelection = emptySet()
                    profileSelections.deleteProfilesDialog = true
                }
            },
            onReset = {
                guardWrite {
                    profileSelections.resetSelection = emptySet()
                    profileSelections.resetProfilesDialog = true
                }
            },
            onRestore = {
                guardWrite {
                    profileSelections.restoreSelection = emptySet()
                    profileSelections.restoreProfilesDialog = true
                }
            },
        )
        RescueLogsSection(
            hasLogs = fileState.hasLogs,
            hasDeletableLogs = fileState.hasDeletableLogs,
            onExport = {
                documents.exportLogs("${BuildConfig.APP_NAME} $date Logs.txt")
            },
            onDelete = {
                guardWrite {
                    onConfirm(ConfirmAction(R.string.recovery_confirm_delete_logs) {
                        scope.launch {
                            val result = withContext(NzikDispatchers.DATA) {
                                RescueFiles.deleteLogs(context)
                            }
                            showResult(result)
                        }
                    })
                }
            },
        )
        RescueStorageSection(
            hasBackups = fileState.hasDatabaseBackup ||
                fileState.hasSettingsBackup ||
                fileState.profileBackups.isNotEmpty(),
            onClearCache = {
                guardWrite {
                    onConfirm(ConfirmAction(R.string.recovery_confirm_clear_cache) {
                        scope.launch {
                            val result = withContext(NzikDispatchers.DATA) {
                                RescueFiles.clearCache(context)
                            }
                            showResult(result)
                        }
                    })
                }
            },
            onDeleteDownloads = {
                guardWrite {
                    onConfirm(ConfirmAction(R.string.recovery_confirm_delete_downloads) {
                        scope.launch {
                            val result = withContext(NzikDispatchers.DATA) {
                                RescueFiles.deleteDownloads(context)
                            }
                            showResult(result)
                        }
                    })
                }
            },
            onDeleteBackups = {
                guardWrite {
                    onConfirm(ConfirmAction(R.string.recovery_confirm_delete_backups) {
                        scope.launch {
                            val result = withContext(NzikDispatchers.DATA) {
                                RescueFiles.deleteBackups(context)
                            }
                            showResult(result)
                        }
                    })
                }
            },
        )
        RescueMainAppSection(
            canKillApp = mainProcessRunning == true,
            onKillApp = {
                onConfirm(ConfirmAction(R.string.recovery_confirm_kill_app) {
                    scope.launch {
                        withContext(NzikDispatchers.DATA) {
                            RescueProcess.requestKillMain(context)
                        }
                    }
                    // Restart the status polling so "stopping" → "stopped" is visible again.
                    onKillRequested()
                })
            },
        )
    }
}
