// Ported from Metrolist's ListenTogetherSettings.kt.

package app.n_zik.android.feature.settings.components.accounts.listentogether

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.listentogether.screen.ListenTogetherBlockedUsersMenu
import app.n_zik.android.feature.listentogether.screen.ListenTogetherLogsMenu
import app.n_zik.android.feature.listentogether.screen.PREF_USERNAME
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherServers
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.index.ListenTogetherCustomServerTarget
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

internal const val LISTEN_TOGETHER_SETTINGS_TAG = "ListenTogetherSettings"

/** Reads the client's preferences on composition so edits from the room screen appear here. */
@Composable
fun ListenTogetherSettingsCard(onOpenScreen: (() -> Unit)? = null) {
    val context = LocalContext.current
    val manager = remember { ListenTogetherManager.getInstance() }
    if (manager == null) {
        Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).w("Manager not initialized, settings card not rendered")
        return
    }

    val roomState by manager.roomState.collectAsStateWithLifecycle()
    val role by manager.role.collectAsStateWithLifecycle()
    val logs by manager.logs.collectAsStateWithLifecycle()
    val blockedUsernames by manager.blockedUsernames.collectAsStateWithLifecycle()
    val syncHostVolume by manager.syncHostVolumeEnabled.collectAsStateWithLifecycle()

    // Refresh the connection labels after their form sheets save.
    val settingsVersion = remember { mutableStateOf(0) }
    val serverUrl =
        remember(settingsVersion.value) {
            DataStoreUtils.getString(
                context,
                ListenTogetherClient.PREF_SERVER_URL,
                ListenTogetherServers.defaultServerUrl,
            )
        }
    val username =
        remember(settingsVersion.value) { DataStoreUtils.getString(context, PREF_USERNAME) }
    val autoApprovalJoins by rememberDataStoreBooleanPreference(ListenTogetherClient.PREF_AUTO_APPROVAL, false)
    val autoApproveSuggestions by rememberDataStoreBooleanPreference(
        ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS, false,
    )
    val historyEnabled by rememberDataStoreBooleanPreference(ListenTogetherClient.PREF_HISTORY, false)

    val menuState = LocalMenuState.current

    // Dedicated form sheets keep their anchors content-driven as the keyboard opens and closes.
    var showServerChooserSheet by rememberSaveable { mutableStateOf(false) }
    var showUsernameSheet by rememberSaveable { mutableStateOf(false) }
    val settingsTargets = LocalSettingsTargets.current
    val searchingCustomServer = settingsTargets?.sheetTarget == ListenTogetherCustomServerTarget

    val isInRoom = roomState != null
    // Guests cannot change host-side approvals while in a room (hosts always can)
    val canEditApprovals = !isInRoom || role != RoomRole.GUEST
    val approvalEditHint = if (canEditApprovals) "" else "\n" +
        stringResource(R.string.listen_together_auto_approval_guest_hint)

    val selectedServer = remember(serverUrl) { ListenTogetherServers.findByUrl(serverUrl) }

    SettingsSectionCard(
        title = stringResource(R.string.listen_together_title),
        icon = R.drawable.people,
        content = {
            CardCategoryLabel(
                stringResource(R.string.settings_group_room_connection),
                Modifier.settingsSearchTarget("embedded.listen_together.section.connection"),
            )
        // Optional deep link to the Listen Together screen (wired by the Accounts
        // tab, spec-customizable-burger-menu goal B); first row of the card.
        onOpenScreen?.let { onOpen ->
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.listen_together.module_open"),
                title = stringResource(R.string.modules_open),
                text = stringResource(R.string.listen_together_open_description),
                icon = R.drawable.chevron_forward,
                onClick = onOpen,
            )
        }

        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_server_url"),
            title = stringResource(R.string.listen_together_server_url),
            text = stringResource(R.string.listen_together_server_url_description),
            selectedValueText = selectedServer?.let { server -> "${server.name} - ${stringResource(server.locationRes)}" }
                ?: serverUrl,
            icon = R.drawable.server,
            onClick = { showServerChooserSheet = true },
        )

        // Username (read-only while in a room, per protocol)
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_username"),
            title = stringResource(R.string.listen_together_username),
            text = stringResource(R.string.listen_together_username_description),
            selectedValueText = username.ifEmpty { stringResource(R.string.listen_together_not_set) },
            icon = R.drawable.person,
            onClick = {
                if (isInRoom) {
                    Toaster.i(R.string.listen_together_cannot_edit_username_in_room)
                } else {
                    showUsernameSheet = true
                }
            },
        )

        SearchableSettingsSectionHeading(
            R.string.settings_group_room_controls,
            "embedded.listen_together.section.controls",
        )

        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_auto_approval_joins"),
            title = stringResource(R.string.listen_together_auto_approval_joins),
            text = stringResource(R.string.listen_together_auto_approval_joins_description) + approvalEditHint,
            isChecked = autoApprovalJoins,
            enabled = canEditApprovals,
            onCheckedChange = {
                DataStoreUtils.saveBoolean(context, ListenTogetherClient.PREF_AUTO_APPROVAL, it)
                Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).i("Auto-approve joins -> $it")
            },
            icon = R.drawable.checkmark,
        )

        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_auto_approval_suggestions"),
            title = stringResource(R.string.listen_together_auto_approval_suggestions),
            text = stringResource(R.string.listen_together_auto_approval_suggestions_description) + approvalEditHint,
            isChecked = autoApproveSuggestions,
            enabled = canEditApprovals,
            onCheckedChange = {
                DataStoreUtils.saveBoolean(
                    context,
                    ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS,
                    it,
                )
                Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).i("Auto-approve suggestions -> $it")
            },
            icon = R.drawable.musical_notes,
        )

        // Host volume sync (live, in-memory on the manager)
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_sync_volume"),
            title = stringResource(R.string.listen_together_sync_volume),
            text = stringResource(R.string.listen_together_sync_volume_description),
            isChecked = syncHostVolume,
            onCheckedChange = { manager.setSyncHostVolumeEnabled(it) },
            icon = R.drawable.volume_up,
        )

        // Record LT tracks in the local history (off by default — host metadata
        // belongs to the host app; only a browseId-only placeholder row is written)
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_history"),
            title = stringResource(R.string.listen_together_history),
            text = stringResource(R.string.listen_together_history_description),
            isChecked = historyEnabled,
            onCheckedChange = {
                DataStoreUtils.saveBoolean(context, ListenTogetherClient.PREF_HISTORY, it)
                Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).i("Local history -> $it")
            },
            icon = R.drawable.history,
        )

        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_blocked_users"),
            title = stringResource(R.string.listen_together_blocked_users),
            text = stringResource(R.string.listen_together_blocked_users_description),
            selectedValueText = if (blockedUsernames.isNotEmpty()) {
                pluralStringResource(R.plurals.listen_together_blocked_user_count, blockedUsernames.size, blockedUsernames.size)
            } else {
                stringResource(R.string.listen_together_no_blocked_users)
            },
            icon = R.drawable.close,
            onClick = {
                menuState.display {
                    ListenTogetherBlockedUsersMenu(
                        blockedUsernames = blockedUsernames,
                        onUnblock = { manager.unblockUser(it) },
                    )
                }
            },
        )

        SearchableSettingsSectionHeading(
            R.string.settings_group_connection_diagnostics,
            "embedded.listen_together.section.diagnostics",
        )

        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("embedded.listen_together.listen_together_view_logs"),
            title = stringResource(R.string.listen_together_view_logs),
            text = stringResource(R.string.listen_together_view_logs_description),
            icon = R.drawable.bugs,
            onClick = {
                menuState.display {
                    ListenTogetherLogsMenu(logs = logs, onClear = { manager.clearLogs() })
                }
            },
        )
        }
    )

    ServerChooserSheet(
        showSheet = showServerChooserSheet || searchingCustomServer,
        onSaved = { settingsVersion.value++ },
        onDismiss = {
            showServerChooserSheet = false
            if (searchingCustomServer) settingsTargets?.sheetTarget = null
        },
        currentUrl = serverUrl,
        customServerModifier = if (searchingCustomServer) {
            Modifier.settingsSearchTarget(ListenTogetherCustomServerTarget)
        } else Modifier,
    )
    UsernameSheet(
        showSheet = showUsernameSheet,
        onSaved = { settingsVersion.value++ },
        onDismiss = { showUsernameSheet = false },
        savedUsername = username,
        canEditUsername = { !manager.isInRoom },
    )
}
