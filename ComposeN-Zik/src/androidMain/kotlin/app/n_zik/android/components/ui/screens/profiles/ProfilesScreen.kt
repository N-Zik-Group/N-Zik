package app.n_zik.android.components.ui.screens.profiles

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.components.navigation.Skeleton
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DefaultDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.settings.common.SettingsPageTitle
import app.n_zik.android.components.settings.common.SettingsPageDescription
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.DEFAULT_PROFILE_ID
import app.n_zik.android.utils.center
import app.n_zik.android.utils.encryptedPreferences
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.intent
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.profileDisplayName
import app.n_zik.android.utils.profileLastUsed
import app.n_zik.android.utils.readProfileEntriesOrThrow
import app.n_zik.android.utils.readProfileIds
import app.n_zik.android.utils.resolveProfileDisplayName
import app.n_zik.android.utils.saveProfileLastUsed
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.setActiveProfile
import app.n_zik.android.components.ui.iconBadgeBackground
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.export.ExportProfileStateDialog
import app.n_zik.android.components.dialog.settings.SettingsInputDialog
import app.n_zik.android.components.import.ImportProfileState
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.core.backup.ProfileStateArchive
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.notifications.cancelProfileNotifications
import app.n_zik.android.core.profiles.ProfileDataItem
import app.n_zik.android.core.profiles.ProfileNameChange
import app.n_zik.android.core.profiles.ProfileRegistry
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.profileSharedItems
import app.n_zik.android.core.profiles.profileStorageGeneration
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.core.notifications.renameProfileChannels
import app.n_zik.android.core.rescue.RescueFiles
import app.n_zik.android.download.services.MyDownloadService
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.shortcuts.registerAppShortcuts
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.FaceAvatar
import app.n_zik.android.utils.ProfileFace
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlin.system.exitProcess

/** One card row of the profiles page, resolved off the composition (DATA dispatcher). */
private data class ProfileRow(
    val owner: ProfileStorageIdentity,
    val displayName: String,
    val face: ProfileFace,
    val lastUsed: Long?,
    val dbSizeBytes: Long?,
    val settingsSizeBytes: Long?,
    /** Sizes of the profile's separate data directories. */
    val imagesSizeBytes: Long?,
    val songCacheSizeBytes: Long?,
    val downloadsSizeBytes: Long?,
    /** The items the profile shares with the base (the sharing toggles' state). */
    val sharedItems: Set<ProfileDataItem>,
) {
    val id: String get() = owner.id
}

/** Whole page state: the active profile, the base-first card rows and the export eligibility. */
private data class ProfilePageState(
    val activeId: String,
    val rows: List<ProfileRow>,
    val hasState: Boolean,
)

@Composable
fun ProfileScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scrollState = rememberLazyListState()
    val defaultName = stringResource(R.string.profile_base_name)

    var state by remember { mutableStateOf<ProfilePageState?>(null) }
    var readFailed by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var loadedVersion by remember { mutableStateOf(-1) }
    var rowActionInProgress by remember { mutableStateOf(false) }

    var showAddPopup by remember { mutableStateOf(false) }
    var showErrorPopup by remember { mutableStateOf(false) }
    var showChangePopup by remember { mutableStateOf(false) }
    var removingProfile by remember { mutableStateOf<ProfileRow?>(null) }
    var profileToSwitch by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
    var profileToRename by remember { mutableStateOf<ProfileRow?>(null) }

    // The archive shares its format with Backup and Rescue.
    val exportProfileState = ExportProfileStateDialog(context)
    var showImportConfirm by remember { mutableStateOf(false) }
    var crossProfilePending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val importProfileState = ImportProfileState(
        context,
        onImportComplete = {
            refresh++
        },
    ) { tag, proceed ->
        crossProfilePending = tag to proceed
    }

    LaunchedEffect(refresh) {
        val version = refresh
        readFailed = false
        try {
            state = withContext(NzikDispatchers.DATA) {
                val owners = DatabaseRestoreJournal.withProfileStorageMutation(app) {
                    val ids = app.readProfileEntriesOrThrow().map { it.first }
                    (listOf(DEFAULT_PROFILE_ID) + ids).map { id ->
                        ProfileStorageIdentity(id, profileStorageGeneration(app, id))
                    }
                }
                ProfilePageState(
                    activeId = getActiveProfile(context),
                    hasState = ProfileStateArchive.hasState(context),
                    rows = owners.map { owner ->
                        val id = owner.id
                        val displayName = resolveProfileDisplayName(
                            id,
                            context.profileDisplayName(id),
                            defaultName
                        )
                        val sizes = profileDataSizes(context, id)
                        ProfileRow(
                            owner = owner,
                            displayName = displayName,
                            face = runCatching { loadProfileFace(context, id, defaultName) }
                                .getOrElse { ProfileFace(displayName, FaceAvatar.Initials(displayName)) },
                            lastUsed = context.profileLastUsed(id),
                            // Missing files render "No data".
                            dbSizeBytes = runCatching {
                                context.getDatabasePath(Database.fileNameForProfile(id)).length().takeIf { it > 0L }
                            }.getOrNull(),
                            settingsSizeBytes = runCatching { profilePrefsFile(context, id).length().takeIf { it > 0L } }.getOrNull(),
                            imagesSizeBytes = sizes.imagesBytes,
                            songCacheSizeBytes = sizes.songCacheBytes,
                            downloadsSizeBytes = sizes.downloadsBytes,
                            sharedItems = context.profileSharedItems(id),
                        )
                    },
                )
            }
            loadedVersion = version
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ProfilesScreen").w(error, "Could not read profile cards")
            readFailed = true
        }
    }

    fun canUseProfileRows() = loadedVersion == refresh && !readFailed && !rowActionInProgress
    fun changeProfileName(operation: suspend () -> ProfileNameChange, created: Boolean = false, onSaved: () -> Unit) {
        if (!canUseProfileRows()) return
        rowActionInProgress = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                when (val result = operation()) {
                    is ProfileNameChange.Saved -> {
                        withContext(NzikDispatchers.DATA) {
                            registerAppShortcuts(app)
                            runCatching {
                                if (created) ensureProfileChannels(app, result.id)
                                else renameProfileChannels(app, result.id)
                            }.onFailure { Timber.tag("ProfilesScreen").w(it, "Could not update profile channels") }
                        }
                        if (!created) profileFaceUpdateTrigger++
                        refresh++
                        onSaved()
                    }
                    ProfileNameChange.InvalidName -> showErrorPopup = true
                    ProfileNameChange.Unchanged -> onSaved()
                    ProfileNameChange.MissingProfile -> {
                        refresh++
                        Toaster.e(R.string.profile_save_failed)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ProfilesScreen").w(error, "Could not save profile name")
                Toaster.e(R.string.profile_save_failed)
            } finally {
                rowActionInProgress = false
            }
        }
    }

    Skeleton(
        navController,
        topInsetHandledByContent = true,
        miniPlayer = miniPlayer,
        navBarContent = { item ->
            item(0, stringResource(R.string.profile_title), R.drawable.person)

        }
    ) {
        val page = state
        LazyColumn(
            state = scrollState,
            contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer))
        ) {
            item(key = "header", contentType = 0) {
                SettingsPageTitle(stringResource(R.string.profile_title), R.drawable.person)
                SettingsPageDescription(stringResource(R.string.profile_description))
            }
            if (page != null) {
                items(
                    items = page.rows,
                    // Namespaced so an ID cannot collide with the fixed "header" / "add" keys.
                    key = { "profile_${it.id}" },
                    contentType = { 1 }
                ) { row ->
                    ProfileCard(
                        face = row.face,
                        lastUsed = row.lastUsed,
                        dbSizeBytes = row.dbSizeBytes,
                        settingsSizeBytes = row.settingsSizeBytes,
                        imagesSizeBytes = row.imagesSizeBytes,
                        songCacheSizeBytes = row.songCacheSizeBytes,
                        downloadsSizeBytes = row.downloadsSizeBytes,
                        sharedItems = row.sharedItems,
                        isActive = row.id == page.activeId,
                        onSwitch = if (!canUseProfileRows() || row.id == page.activeId) {
                            null
                        } else {
                            {
                                profileToSwitch = row.owner
                                showChangePopup = true
                            }
                        },
                        onRename = if (canUseProfileRows()) {
                            {
                                profileToRename = row
                            }
                        } else null,
                        onDelete = if (!canUseProfileRows() || row.id == DEFAULT_PROFILE_ID || row.id == page.activeId) {
                            null
                        } else {
                            {
                                removingProfile = row
                            }
                        },
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else if (!readFailed) {
                item(key = "profile_loading", contentType = 1) {
                    ProfileCard(
                        face = null,
                        lastUsed = null,
                        dbSizeBytes = null,
                        settingsSizeBytes = null,
                        imagesSizeBytes = null,
                        songCacheSizeBytes = null,
                        downloadsSizeBytes = null,
                        isActive = false,
                        onSwitch = null,
                        onRename = null,
                        onDelete = null,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            if (readFailed) {
                item(key = "retry_profiles", contentType = 2) {
                    ProfileStateActionCard(
                        icon = R.drawable.refresh,
                        title = stringResource(R.string.common_action_retry),
                        description = stringResource(R.string.common_load_failed),
                        onClick = { refresh++ },
                    )
                }
            }
            item(key = "add", contentType = 2) {
                ProfileStateActionCard(
                    icon = R.drawable.add,
                    title = stringResource(R.string.profile_action_add),
                    description = stringResource(R.string.profile_add_description),
                    enabled = page != null && canUseProfileRows(),
                    onClick = { showAddPopup = true },
                )
            }
            item(key = "export_state", contentType = 3) {
                ProfileStateActionCard(
                    icon = R.drawable.export_outline,
                    title = stringResource(R.string.profile_action_export),
                    description = if (page == null && !readFailed) {
                        null
                    } else if (page == null) {
                        stringResource(R.string.common_load_failed)
                    } else if (page.hasState) {
                        stringResource(R.string.backup_export_accounts_description)
                    } else {
                        stringResource(R.string.recovery_no_profile_state)
                    },
                    enabled = page?.hasState == true,
                    onClick = { exportProfileState.export() },
                )
            }
            item(key = "import_state", contentType = 4) {
                ProfileStateActionCard(
                    icon = R.drawable.import_outline,
                    title = stringResource(R.string.profile_action_import),
                    description = stringResource(R.string.backup_import_accounts_description),
                    enabled = page != null,
                    onClick = { showImportConfirm = true },
                )
            }
        }

    }

    DialogPresence(visible = showAddPopup) {
        SettingsInputDialog(
            title = stringResource(R.string.profile_action_add),
            initialValue = "",
            placeholder = stringResource(R.string.profile_name_input_hint),
            onDismiss = { showAddPopup = false },
            dismissOnSubmit = false,
            submitting = rowActionInProgress,
            onSetValue = { name ->
                changeProfileName(operation = { ProfileRegistry.add(app, name, defaultName) }, created = true) {
                    showAddPopup = false
                }
            },
        ).apply {
            showDialog()
            Render()
        }
    }

    DialogPresence(target = profileToRename) { renameRow ->
        SettingsInputDialog(
            title = stringResource(R.string.profile_rename),
            initialValue = renameRow.displayName,
            placeholder = stringResource(R.string.profile_name_input_hint),
            onDismiss = { profileToRename = null },
            dismissOnSubmit = false,
            submitting = rowActionInProgress,
            onSetValue = { name ->
                changeProfileName(operation = { ProfileRegistry.rename(app, renameRow.owner, name, defaultName) }) {
                    profileToRename = null
                }
            },
        ).apply {
            showDialog()
            Render()
        }
    }

    DialogPresence(target = removingProfile) { profile ->
        ConfirmationDialog(
            title = stringResource(R.string.profile_action_remove),
            confirmText = stringResource(R.string.common_action_remove),
            text = if (profile.displayName.isBlank()) stringResource(R.string.profile_remove_confirmation)
                else stringResource(R.string.profile_remove_named_confirmation, profile.displayName),
            onDismiss = { removingProfile = null },
            onConfirm = delete@{
                if (!canUseProfileRows()) return@delete
                rowActionInProgress = true
                NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                    try {
                        if (ProfileRegistry.delete(app, profile.owner)) {
                            withContext(NzikDispatchers.DATA) { registerAppShortcuts(app) }
                        } else {
                            Toaster.e(R.string.profile_delete_failed)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (unavailable: RescueFiles.ActionUnavailableException) {
                        Toaster.e(unavailable.messageRes)
                    } catch (error: Exception) {
                        Timber.tag("ProfilesScreen").w(error, "Could not delete profile")
                        Toaster.e(R.string.profile_delete_failed)
                    } finally {
                        refresh++
                        rowActionInProgress = false
                    }
                }
            }
        )
    }

    DialogPresence(visible = showErrorPopup) {
        DefaultDialog(
            title = stringResource(R.string.profile_error_dialog_title),
            onDismiss = { showErrorPopup = false },
            modifier = Modifier,
            footer = {
                ButtonRow(
                    buttons = listOf(
                        DialogButton(
                            text = stringResource(R.string.common_action_close),
                            danger = true,
                            onClick = {
                                showErrorPopup = false
                            }
                        )
                    )
                )
            }
        ) {
            BasicText(
                text = stringResource(R.string.profile_name_invalid_or_taken),
                style = typography().xs.medium.center,
            )


        }
    }
    DialogPresence(visible = showChangePopup) {
        ConfirmationDialog(
            title = stringResource(R.string.profile_switch_dialog_title),
            confirmText = stringResource(R.string.profile_switch_dialog_title),
            text = stringResource(R.string.profile_restart_required),
            onDismiss = { showChangePopup = false },
            onConfirm = switch@{
                if (!canUseProfileRows()) return@switch
                val target = profileToSwitch ?: return@switch
                rowActionInProgress = true
                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    val switched = try {
                        executeRegisteredProfileSwitch(target, app)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("ProfilesScreen").w(error, "Could not switch profiles")
                        // A failure after persisting the selection still requires a restart.
                        getActiveProfile(app) == target.id
                    }
                    withContext(NzikDispatchers.UI) {
                        if (switched) {
                            (context as? Activity)?.finishAffinity()
                            exitProcess(0)
                        }
                        refresh++
                        rowActionInProgress = false
                        Toaster.i(R.string.common_load_failed)
                    }
                }
            }
        )

    }

    DialogPresence(visible = showImportConfirm) {
        ConfirmationDialog(
            title = stringResource(R.string.profile_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = stringResource(R.string.recovery_confirm_import_accounts),
            onDismiss = { showImportConfirm = false },
            onConfirm = {
                showImportConfirm = false
                importProfileState.onShortClick()
            }
        )
    }

    // A picked file tagged with a different profile: confirm before importing it.
    DialogPresence(target = crossProfilePending) { (tag, proceed) ->
        ConfirmationDialog(
            title = stringResource(R.string.backup_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = context.getString(
                R.string.recovery_cross_profile_confirm,
                tag,
                resolveProfileDisplayName(
                    getActiveProfile(context),
                    context.profileDisplayName(getActiveProfile(context)),
                    defaultName
                )
            ),
            onDismiss = { crossProfilePending = null },
            onConfirm = {
                crossProfilePending = null
                proceed()
            }
        )
    }
}

internal fun executeRegisteredProfileSwitch(profile: String, context: Context): Boolean =
    profileStorageIdentity(context, profile)?.let { executeRegisteredProfileSwitch(it, context) } == true

internal fun executeRegisteredProfileSwitch(profile: ProfileStorageIdentity, context: Context): Boolean =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        if (profileStorageIdentity(context, profile.id) != profile) {
            return@withProfileStorageMutation false
        }
        executeProfileSwitch(profile.id, context)
    }


/** Persists a profile switch before preparing the services and channels for process exit. */
internal fun executeProfileSwitch(profile: String, context: Context): Boolean {
    val leftProfile = getActiveProfile(context)

    // Flush the outgoing profile while both accessors still resolve its stores.
    context.preferences.edit().commit()
    context.encryptedPreferences.edit().commit()
    if (!setActiveProfile(profile, context)) return false

    // Pending notifications survive process death, so cancel them on the outgoing channels.
    cancelProfileNotifications(context, leftProfile)

    context.saveProfileLastUsed(profile, System.currentTimeMillis(), commit = true)

    context.stopService( context.intent<PlayerServiceModern>() )
    context.stopService( context.intent<MyDownloadService>() )

    // Close other activities
    (context as? Activity)?.finishAffinity()

    // The 6 channels of the incoming profile must exist before the process dies (the next
    // boot re-creates them via MainApplication as a safety net).
    ensureProfileChannels(context, profile)
    return true
}

/** Action card for profile creation and archive import or export. */
@Composable
private fun ProfileStateActionCard(
    icon: Int,
    title: String,
    description: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = colorPalette()
    ProfileCardSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        onClick = onClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .iconBadgeBackground(palette.accent.copy(alpha = 0.1f), uiRoundnessShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    tint = palette.accent,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = typography().s.semiBold.copy(color = palette.text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                if (description == null) {
                    ItemTextPlaceholder(null, typography().xxs, width = 0.62f)
                } else BasicText(
                    text = description,
                    style = typography().xxs.copy(color = palette.textSecondary),
                )
            }
        }
    }
}
