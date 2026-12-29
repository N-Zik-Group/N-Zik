package app.n_zik.android.feature.rescue.screen

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.dmoral.toasty.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionEntry
import app.n_zik.android.components.settings.appearance.preview.archive.readRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.restoreRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.writeRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.writeStagedThemeArchive
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.feature.backup.exporting.dialog.BackupDetailOption
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary

@Composable
internal fun RescueThemesCard(profiles: Map<String, String>, guardWrite: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val profile = profiles.keys.singleOrNull()
    val recent = remember(context) {
        context.getSharedPreferences("rescueThemeArchives", Context.MODE_PRIVATE)
    }
    var previous by remember(profile) {
        mutableStateOf(profile?.let { recent.getString(it, null) }?.let(Uri::parse))
    }
    var operation by rememberSaveable(profile) { mutableStateOf<RescueThemeAction?>(null) }
    var requestedProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var importedArchive by rememberSaveable(profile) { mutableStateOf<Uri?>(null) }
    val input = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = requestedProfile
        requestedProfile = null
        if (uri != null && target != null && target == profile) {
            importedArchive = uri
            operation = RescueThemeAction.Import
        }
    }

    suspend fun rememberExport(uri: Uri) {
        val id = profile ?: return
        val resolver = context.contentResolver
        val remembered = withContext(NzikDispatchers.DATA) {
            rememberRescueExport(
                recent, id, uri.toString(),
                readGrant = { value ->
                    resolver.persistedUriPermissions.firstOrNull {
                        it.uri.toString() == value && it.isReadPermission
                    }?.persistedTime
                },
                take = { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) },
                release = { resolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) },
            )
        }
        if (remembered) previous = uri
    }

    RescueSectionCard(stringResource(R.string.recovery_theme_backup_title), R.drawable.ui) {
        RescueActionCard(
            R.drawable.import_outline, stringResource(R.string.common_action_import),
            stringResource(R.string.backup_import_themes_description), enabled = profile != null,
        ) {
            requestedProfile = profile
            input.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        RescueActionCard(
            R.drawable.export_outline, stringResource(R.string.common_action_export),
            stringResource(R.string.backup_export_themes_description), enabled = profile != null,
        ) { operation = RescueThemeAction.Export }
        RescueActionCard(
            R.drawable.restore, stringResource(R.string.recovery_theme_backup_restore_action),
            stringResource(R.string.recovery_theme_backup_restore_description), enabled = previous != null,
            disabledReason = stringResource(R.string.recovery_no_backup),
        ) { operation = RescueThemeAction.Restore }
    }
    operation?.let {
        RescueThemesDialog(
            exporting = it == RescueThemeAction.Export,
            profiles = profiles,
            initialArchive = when (it) {
                RescueThemeAction.Import -> importedArchive
                RescueThemeAction.Restore -> previous
                RescueThemeAction.Export -> null
            },
            guardWrite = guardWrite,
            onArchiveUsed = ::rememberExport,
            onDismiss = {
                operation = null
                importedArchive = null
            },
        )
    }
}

private val rescueGrantLock = Any()

internal fun rememberRescueExport(
    recent: SharedPreferences,
    profile: String,
    uri: String,
    readGrant: (String) -> Long?,
    take: () -> Unit,
    release: (String) -> Unit,
): Boolean = synchronized(rescueGrantLock) {
    val previous = recent.getString(profile, null)
    val ownerKey = "owned:$uri"
    val oldTime = recent.getLong(ownerKey, -1)
    val acquired = try {
        if (readGrant(uri) == null) {
            take()
            readGrant(uri) ?: return@synchronized false
        } else null
    } catch (error: SecurityException) {
        Timber.tag("Rescue").d("Archive provider denied persistent read access")
        return@synchronized false
    }
    val replaced = previous?.takeIf { it != uri }
    val oldGrant = replaced?.let { recent.getLong("owned:$it", -1) }
    val shared = replaced != null && recent.all.any { (key, value) -> key != profile && value == replaced }
    val saved = recent.edit().putString(profile, uri).apply {
        if (acquired != null) putLong(ownerKey, acquired)
        if (replaced != null && !shared) remove("owned:$replaced")
    }.commit()
    if (!saved) {
        restoreRecentGrant(recent, profile, previous, ownerKey, oldTime, replaced, oldGrant)
        releaseIfOwned(recent, uri, acquired, readGrant, release)
        Timber.tag("Rescue").w("Could not save recent theme archive")
        return@synchronized false
    }
    if (replaced != null && !shared) releaseIfOwned(recent, replaced, oldGrant, readGrant, release)
    true
}

private fun releaseIfOwned(
    recent: SharedPreferences,
    value: String,
    acquired: Long?,
    readGrant: (String) -> Long?,
    release: (String) -> Unit,
) {
    if (acquired == null || acquired < 0 || value in recent.all.values) return
    try {
        if (readGrant(value) == acquired) release(value)
    } catch (error: SecurityException) {
        Timber.tag("Rescue").d("Archive read grant could not be released")
    }
}

// A failed commit still changed SharedPreferences in memory.
private fun restoreRecentGrant(
    recent: SharedPreferences,
    profile: String,
    previous: String?,
    ownerKey: String,
    oldTime: Long,
    replaced: String?,
    oldGrant: Long?,
) {
    recent.edit().putString(profile, previous).apply {
        if (oldTime < 0) remove(ownerKey) else putLong(ownerKey, oldTime)
        if (replaced != null && oldGrant != null && oldGrant >= 0) putLong("owned:$replaced", oldGrant)
    }.commit()
}

private enum class RescueThemeAction { Import, Export, Restore }

@Composable
private fun RescueThemesDialog(
    exporting: Boolean,
    profiles: Map<String, String>,
    initialArchive: Uri?,
    guardWrite: (() -> Unit) -> Unit,
    onArchiveUsed: suspend (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val libraries = remember(context, profiles) {
        profiles.mapValues { (id, _) -> ThemeStoreLibrary(profileDataPrefs(context, id)) }
    }
    var source by remember { mutableStateOf<Uri?>(null) }
    var options by remember { mutableStateOf<Map<String, List<ThemeCollectionEntry>>>(emptyMap()) }
    var selected by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }
    var omittedProfiles by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(exporting || initialArchive != null) }

    fun showFailure(error: Exception) {
        Timber.tag("Rescue").w(error, "Theme archive operation failed")
        Toasty.error(context, context.getString(R.string.recovery_theme_backup_operation_failed), Toast.LENGTH_LONG, true).show()
    }

    suspend fun perform(operation: suspend () -> Unit) {
        busy = true
        try {
            operation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showFailure(error)
        } finally {
            busy = false
        }
    }

    fun selectOptions(entries: Map<String, List<ThemeCollectionEntry>>) {
        options = entries.filterKeys { it in profiles }.filterValues { it.isNotEmpty() }
        omittedProfiles = entries.keys.any { it !in profiles }
        selected = options.flatMap { (profile, themes) -> themes.map { profile to it.id } }.toSet()
    }

    LaunchedEffect(libraries, exporting) {
        if (exporting) perform {
            selectOptions(withContext(NzikDispatchers.DATA) {
                libraries.mapValues { (_, library) ->
                    exportableThemes(library)
                }
            })
        }
    }

    suspend fun loadArchive(uri: Uri) {
        source = null
        selectOptions(emptyMap())
        perform {
            val entries = withContext(NzikDispatchers.DATA) {
                checkNotNull(context.contentResolver.openInputStream(uri)).use {
                    readRescueThemeArchive(context, it, ordinaryTarget = profiles.keys.singleOrNull())
                }
            }
            source = uri
            selectOptions(entries)
        }
    }

    LaunchedEffect(initialArchive) {
        initialArchive?.let { loadArchive(it) }
    }

    val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val picks = selected.groupBy({ it.first }, { it.second })
            scope.launch {
                perform {
                    exportRescueThemes(context, uri, picks, libraries)
                    onArchiveUsed(uri)
                    Toasty.success(context, context.getString(R.string.theme_backup_export_success), Toast.LENGTH_SHORT, true).show()
                    onDismiss()
                }
            }
        }
    }

    fun submit() {
        val archive = source
        when {
            exporting -> output.launch("n-zik-rescue-themes.zip")
            archive == null || selected.isEmpty() -> Unit
            else -> guardWrite {
                val picks = selected.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet() }
                scope.launch {
                    perform {
                        val result = withContext(NzikDispatchers.DATA) {
                            checkNotNull(context.contentResolver.openInputStream(archive)).use {
                                restoreRescueThemeArchive(context, it, libraries, picks)
                            }
                        }
                        Toasty.success(context, context.getString(R.string.theme_backup_import_success, result.imported, result.skipped),
                            Toast.LENGTH_SHORT, true).show()
                        onDismiss()
                    }
                }
            }
        }
    }

    RescueThemeSelection(
        profiles, options, selected, omittedProfiles, busy, exporting, ::submit, onDismiss,
        select = { change -> selected = change(selected) },
    )
}

private fun exportableThemes(library: ThemeStoreLibrary): List<ThemeCollectionEntry> =
    library.downloads().filter { it.theme != null && it.theme.themeId != BundledThemeId }
        .map { ThemeCollectionEntry(it.id, it.name) }

private suspend fun exportRescueThemes(
    context: Context,
    uri: Uri,
    picks: Map<String, List<String>>,
    libraries: Map<String, ThemeStoreLibrary>,
) {
    withContext(NzikDispatchers.DATA) {
        val themes = picks.mapValues { (profile, ids) ->
            ids.map { checkNotNull(libraries.getValue(profile).download(it)) }
        }
        writeStagedThemeArchive(context, uri) {
            val networkProfiles = picks.keys.filterNot { profile ->
                profileDataPrefs(context, profile).getBoolean(fullOfflineModeKey, false)
            }.toSet()
            writeRescueThemeArchive(context, it, themes, themeStoreCatalog(context, offline = false), networkProfiles)
        }
    }
}

@Composable
private fun RescueThemeSelectionStatus(
    exporting: Boolean,
    omittedProfiles: Boolean,
    busy: Boolean,
    noOptions: Boolean,
) {
    Text(
        text = stringResource(
            if (exporting) R.string.backup_export_themes_description
            else R.string.backup_import_themes_description,
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    if (omittedProfiles) {
        Text(stringResource(R.string.recovery_theme_backup_no_match), style = MaterialTheme.typography.bodySmall)
    }
    if (exporting && !busy && noOptions) {
        Text(stringResource(R.string.theme_backup_no_downloads))
    }
}

@Composable
private fun RescueThemeSelection(
    profiles: Map<String, String>,
    options: Map<String, List<ThemeCollectionEntry>>,
    selected: Set<Pair<String, String>>,
    omittedProfiles: Boolean,
    busy: Boolean,
    exporting: Boolean,
    submit: () -> Unit,
    onDismiss: () -> Unit,
    select: ((Set<Pair<String, String>>) -> Set<Pair<String, String>>) -> Unit,
) {
    val all = options.flatMap { (profile, themes) -> themes.map { profile to it.id } }.toSet()
    DialogFrame(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(if (exporting) R.string.theme_backup_export_selection else R.string.theme_backup_import_selection),
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), onDismiss, enabled = !busy, danger = true),
                DialogButton(
                    text = stringResource(if (exporting) R.string.common_action_export else R.string.common_action_import),
                    onClick = submit, enabled = !busy && selected.isNotEmpty(), primary = true,
                ),
            ))
        },
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            RescueThemeSelectionStatus(exporting, omittedProfiles, busy, options.isEmpty())
            if (all.size > 1) {
                BackupDetailOption(stringResource(R.string.theme_backup_select_all), all == selected, !busy) {
                    select { _ -> if (it) all else emptySet() }
                }
            }
            options.forEach { (profile, themes) ->
                Text(profiles.getValue(profile), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
                themes.forEach { theme ->
                    val entry = profile to theme.id
                    BackupDetailOption(theme.name, entry in selected, !busy) {
                        select { current -> if (it) current + entry else current - entry }
                    }
                }
            }
        }
    }
}
