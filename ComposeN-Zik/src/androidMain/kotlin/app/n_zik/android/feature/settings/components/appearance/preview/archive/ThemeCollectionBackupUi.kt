package app.n_zik.android.feature.settings.components.appearance.preview.archive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionEntry
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionResult
import app.n_zik.android.components.settings.appearance.preview.archive.prepareSelectedThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.readThemeCollectionIndex
import app.n_zik.android.components.settings.appearance.preview.archive.writeStagedThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.writeThemeCollectionArchive
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.backup.exporting.dialog.BackupDetailOption
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

internal data class ThemeCollectionImport(val source: Uri, val ids: Set<String>) {
    companion object {
        val Saver = listSaver<ThemeCollectionImport?, String>(
            save = { selection -> selection?.let { listOf(it.source.toString()) + it.ids } ?: emptyList() },
            restore = { values -> values.firstOrNull()?.let { ThemeCollectionImport(Uri.parse(it), values.drop(1).toSet()) } },
        )
    }
}

internal fun restoreSelectedThemeCollection(
    context: Context,
    target: String,
    selection: ThemeCollectionImport,
    ensureActive: () -> Unit = {},
): ThemeCollectionResult {
    check(getActiveProfile(context) == target)
    val owner = checkNotNull(profileStorageIdentity(context, target))
    return prepareSelectedThemeCollection(context, target, selection).use { prepared ->
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            ensureActive()
            check(getActiveProfile(context) == owner.id && profileStorageIdentity(context, target) == owner)
            prepared.install()
        }
    }
}

internal class ThemeCollectionBackupState(
    val canSubmit: Boolean,
    val inProgress: Boolean,
    val primaryLabelRes: Int,
    private val onSubmit: () -> Unit,
    private val content: @Composable (Boolean) -> Unit,
) {
    fun submit() = onSubmit()

    @Composable
    fun Content(enabled: Boolean = true) = content(enabled)
}

@Composable
internal fun rememberThemeCollectionBackup(
    export: Boolean,
    selected: Boolean,
    onComplete: () -> Unit,
    onImportPrepared: ((ThemeCollectionImport) -> Unit)? = null,
    expectedExportOwner: ProfileStorageIdentity? = null,
): ThemeCollectionBackupState {
    val context = LocalContext.current
    val profile = expectedExportOwner?.id ?: getActiveProfile(context)
    val library = remember(context, profile) { ThemeStoreLibrary(profileDataPrefs(context, profile)) }
    val offline by OfflineMode.rememberEnabled()
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val scope = rememberCoroutineScope()
    val complete by rememberUpdatedState(onComplete)
    var source by rememberSaveable(profile) { mutableStateOf<Uri?>(null) }
    var selection by rememberSaveable(profile, export) { mutableStateOf<ArrayList<String>?>(null) }
    var exportSelection by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<ThemeCollectionEntry>?>(null) }
    val downloads = remember(library, selected, export) {
        if (selected && export) library.downloads().filter { it.theme != null && it.theme.themeId != BundledThemeId }
        else emptyList()
    }

    LaunchedEffect(selected) {
        if (!selected && !export) {
            source = null
            entries = null
            selection = null
        }
    }

    LaunchedEffect(source, profile) {
        val uri = source ?: return@LaunchedEffect
        busy = true
        try {
            entries = withContext(NzikDispatchers.DATA) {
                checkNotNull(context.contentResolver.openInputStream(uri)).use {
                    readThemeCollectionIndex(context, it)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not read theme backup")
            entries = null
            source = null
            Toaster.e(R.string.theme_backup_archive_error)
        } finally {
            busy = false
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selection = null
            entries = null
            source = uri
        }
    }
    val downloadOptions = downloads.map { it.id to it.name }
    val options = if (export) downloadOptions else entries.orEmpty().map { it.id to it.name }
    val allIds = options.map { it.first }
    val checked = selection?.intersect(allIds.toSet()) ?: allIds.toSet()

    val outputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val requested = exportSelection
        exportSelection = null
        if (uri != null) {
            val ids = requested?.drop(2)?.toSet().orEmpty()
            busy = true
            scope.launch {
                var written = false
                try {
                    withContext(NzikDispatchers.DATA) {
                        val themes = DatabaseRestoreJournal.withProfileStorageMutation(context) {
                            val owner = checkNotNull(profileStorageIdentity(context, profile))
                            check(requested != null && requested.getOrNull(0) == owner.id && requested.getOrNull(1) == owner.generation)
                            val confirmed = ThemeStoreLibrary(profileDataPrefs(context, owner.id)).downloads()
                                .filter { it.id in ids && it.theme != null && it.theme.themeId != BundledThemeId }
                            check(ids.isNotEmpty() && confirmed.size == ids.size)
                            confirmed
                        }
                        writeStagedThemeArchive(context, uri) {
                            writeThemeCollectionArchive(context, it, themes, catalog, allowNetwork = !offline)
                        }
                        written = true
                    }
                    Toaster.s(R.string.theme_backup_export_success)
                    complete()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("ThemeStore").w(error, "Could not export theme backup")
                    Toaster.e(R.string.theme_backup_write_error)
                } finally {
                    if (!written) withContext(NonCancellable + NzikDispatchers.DATA) {
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    }
                    busy = false
                }
            }
        }
    }

    fun restore(selection: ThemeCollectionImport) {
        busy = true
        scope.launch {
            try {
                val result = withContext(NzikDispatchers.DATA) {
                    restoreSelectedThemeCollection(context, profile, selection) { ensureActive() }
                }
                Toaster.s(context.getString(R.string.theme_backup_import_success, result.imported, result.skipped))
                complete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not restore theme backup")
                Toaster.e(R.string.theme_backup_restore_error)
            } finally {
                busy = false
            }
        }
    }

    return ThemeCollectionBackupState(
        inProgress = busy || exportSelection != null,
        canSubmit = selected && !busy && exportSelection == null && when {
            export -> checked.isNotEmpty()
            source == null -> true
            else -> entries != null && checked.isNotEmpty()
        },
        primaryLabelRes = when {
            export -> R.string.theme_backup_export_selection
            entries == null -> R.string.theme_backup_choose_zip
            else -> R.string.theme_backup_import_selection
        },
        onSubmit = submit@{
            if (busy || exportSelection != null || !selected) return@submit
            when {
                export && checked.isNotEmpty() -> {
                    val owner = profileStorageIdentity(context, profile)
                    if (owner == null || (expectedExportOwner != null && expectedExportOwner != owner)) {
                        Toaster.e(R.string.theme_backup_write_error)
                        return@submit
                    }
                    exportSelection = ArrayList(listOf(owner.id, owner.generation) + checked)
                    try {
                        outputPicker.launch("n-zik-themes.zip")
                    } catch (error: Exception) {
                        exportSelection = null
                        Timber.tag("ThemeStore").w(error, "Could not open theme backup destination")
                        Toaster.e(R.string.theme_backup_write_error)
                    }
                }
                !export && source == null -> filePicker.launch(arrayOf("application/zip", "application/octet-stream"))
                !export && entries != null && checked.isNotEmpty() -> {
                    val prepared = ThemeCollectionImport(checkNotNull(source), checked)
                    if (onImportPrepared == null) {
                        restore(prepared)
                    } else {
                        // Only the mixed import owns the confirmed ZIP across cancellation and recreation.
                        source = null
                        entries = null
                        selection = null
                        onImportPrepared(prepared)
                    }
                }
            }
        },
    ) { enabled ->
        Column(Modifier.fillMaxWidth().padding(start = 44.dp, bottom = 8.dp)) {
            if (options.isEmpty() && export) {
                SettingsDescription(stringResource(R.string.theme_backup_no_downloads))
            } else {
                if (options.size > 1) {
                    BackupDetailOption(
                        stringResource(R.string.theme_backup_select_all), checked.size == options.size, enabled && !busy,
                    ) { select -> selection = ArrayList(if (select) allIds else emptyList()) }
                }
                options.forEach { (id, name) ->
                    BackupDetailOption(name, id in checked, enabled && !busy) { select ->
                        selection = ArrayList(if (select) checked + id else checked - id)
                    }
                }
            }
        }
    }
}
