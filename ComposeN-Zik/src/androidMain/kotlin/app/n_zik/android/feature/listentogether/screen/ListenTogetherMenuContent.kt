package app.n_zik.android.feature.listentogether.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.menuToggleSemantics
import app.n_zik.android.design.loading.InlineLoader
import app.n_zik.android.design.toggles.Switch
import app.n_zik.android.feature.listentogether.session.transport.ConnectionState
import app.n_zik.android.feature.listentogether.session.transport.JoinRequestPayload
import app.n_zik.android.feature.listentogether.session.transport.SuggestionReceivedPayload
import app.n_zik.android.feature.listentogether.session.transport.UserInfo
import app.n_zik.android.design.buttons.icon.IconButton as ThemeIconButton
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.semiBold

internal class LtMenuContent(
    val connectionState: ConnectionState,
    val currentUserId: String,
    val roomCode: String?,
    val inviteLink: String?,
    val connectedUsers: List<UserInfo>,
    val isHost: Boolean,
    val canEditApprovals: Boolean,
    val waiting: Boolean,
    val joinErrorMessage: String?,
    val pendingJoinRequests: List<JoinRequestPayload>,
    val pendingSuggestions: List<SuggestionReceivedPayload>,
    val serverLabel: String,
    val usernameLabel: String,
    val autoApprovalJoins: Boolean,
    val autoApproveSuggestions: Boolean,
    val syncHostVolume: Boolean,
    val historyEnabled: Boolean,
    val blockedLabel: String,
    val onConnect: () -> Unit,
    val onDisconnect: () -> Unit,
    val onReconnect: () -> Unit,
    val onCopyCode: () -> Unit,
    val onCopyLink: () -> Unit,
    val onUserClick: (String, String) -> Unit,
    val onApproveJoin: (String) -> Unit,
    val onRejectJoin: (String) -> Unit,
    val onApproveSuggestion: (String) -> Unit,
    val onRejectSuggestion: (String) -> Unit,
    val onLeaveRoom: () -> Unit,
    val onCreateRoom: () -> Unit,
    val onJoinRoom: () -> Unit,
    val onCancelWaiting: () -> Unit,
    val onOpenServerChooser: () -> Unit,
    val onOpenUsernameSheet: () -> Unit,
    val onOpenLogs: () -> Unit,
    val onOpenBlockedUsers: () -> Unit,
    val onToggleAutoApprovalJoins: () -> Unit,
    val onToggleAutoApproveSuggestions: () -> Unit,
    val onToggleSyncVolume: () -> Unit,
    val onToggleHistory: () -> Unit,
)

@Composable
internal fun RoomMemberEntry(
    user: UserInfo,
    currentUserId: String,
    isHost: Boolean,
    grid: Boolean,
    palette: ColorPalette,
    onUserClick: (String, String) -> Unit,
) {
    val isSelf = user.userId == currentUserId
    val subtitle = when {
        user.isHost -> stringResource(R.string.listen_together_host_label)
        isSelf -> stringResource(R.string.listen_together_you_label)
        else -> null
    }
    val icon = if (user.isHost) R.drawable.star_brilliant else R.drawable.person
    val color = if (user.isHost) palette.accent else palette.textSecondary
    val onClick: (() -> Unit)? = if (isHost && !isSelf) {
        { onUserClick(user.userId, user.username) }
    } else null

    if (grid) {
        GridMenu.Entry(
            text = user.username,
            subtitle = subtitle,
            icon = { GridEntryIcon(icon, color) },
            onClick = onClick,
        )
    } else {
        ListMenu.Entry(
            text = user.username,
            subtitle = subtitle,
            icon = { SettingIcon(icon, color) },
            onClick = onClick,
        )
    }
}

@Composable
internal fun ListLtMenuContent(content: LtMenuContent) {
    val palette = colorPalette()
    val waitingForApprovalText = stringResource(R.string.listen_together_waiting_for_approval)

    MenuSectionTitle(stringResource(R.string.listen_together_connection))
    ConnectionStatusRow(content.connectionState)
    when (content.connectionState) {
        ConnectionState.DISCONNECTED,
        ConnectionState.ERROR ->
            ListMenu.Entry(
                text = stringResource(R.string.listen_together_connect),
                icon = { SettingIcon(R.drawable.link, palette.accent) },
                onClick = content.onConnect,
            )

        ConnectionState.CONNECTING,
        ConnectionState.RECONNECTING -> LoadingRow()

        ConnectionState.CONNECTED -> {
            ListMenu.Entry(
                text = stringResource(R.string.listen_together_reconnect),
                icon = { SettingIcon(R.drawable.link, palette.accent) },
                onClick = content.onReconnect,
            )
            ListMenu.Entry(
                text = stringResource(R.string.listen_together_disconnect),
                icon = { SettingIcon(R.drawable.logout, palette.red) },
                onClick = content.onDisconnect,
            )
        }
    }

    if (content.roomCode != null) {
        MenuSectionTitle(stringResource(R.string.listen_together_room_code))
        ListMenu.Entry(
            text = stringResource(R.string.listen_together_copy_code),
            subtitle = content.roomCode,
            icon = { SettingIcon(R.drawable.copy, palette.accent) },
            onClick = content.onCopyCode,
        )
        ListMenu.Entry(
            text = stringResource(R.string.listen_together_copy_link),
            subtitle = content.inviteLink,
            icon = { SettingIcon(R.drawable.link, palette.accent) },
            onClick = content.onCopyLink,
        )

        MenuSectionTitle(
            "${stringResource(R.string.listen_together_connected_users)} (${content.connectedUsers.size})",
        )
        content.connectedUsers.forEach { user ->
            RoomMemberEntry(
                user, content.currentUserId, content.isHost,
                grid = false, palette = palette, onUserClick = content.onUserClick,
            )
        }

        if (content.isHost && content.pendingJoinRequests.isNotEmpty()) {
            MenuSectionTitle(stringResource(R.string.listen_together_join_requests))
            content.pendingJoinRequests.forEach { request ->
                ListMenu.Entry(
                    text = request.username,
                    icon = { SettingIcon(R.drawable.person, palette.accent) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ThemeIconButton(
                                onClick = { content.onApproveJoin(request.userId) },
                                contentDescription = stringResource(R.string.listen_together_action_approve),
                                icon = R.drawable.checkmark,
                                color = palette.accent,
                                modifier = Modifier.size(36.dp),
                            )
                            ThemeIconButton(
                                onClick = { content.onRejectJoin(request.userId) },
                                contentDescription = stringResource(R.string.listen_together_action_reject),
                                icon = R.drawable.close,
                                color = palette.red,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    },
                )
            }
        }

        if (content.isHost && content.pendingSuggestions.isNotEmpty()) {
            MenuSectionTitle(stringResource(R.string.listen_together_pending_suggestions))
            content.pendingSuggestions.forEach { suggestion ->
                ListMenu.Entry(
                    text = suggestion.trackInfo.title.ifBlank { stringResource(R.string.metadata_unknown_title) },
                    subtitle = suggestion.fromUsername,
                    icon = { SettingIcon(R.drawable.musical_notes, palette.accent) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ThemeIconButton(
                                onClick = { content.onApproveSuggestion(suggestion.suggestionId) },
                                contentDescription = stringResource(R.string.listen_together_action_approve),
                                icon = R.drawable.checkmark,
                                color = palette.accent,
                                modifier = Modifier.size(36.dp),
                            )
                            ThemeIconButton(
                                onClick = { content.onRejectSuggestion(suggestion.suggestionId) },
                                contentDescription = stringResource(R.string.listen_together_action_reject),
                                icon = R.drawable.close,
                                color = palette.red,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    },
                )
            }
        }

        ListMenu.Entry(
            text = stringResource(R.string.listen_together_leave_room),
            icon = { SettingIcon(R.drawable.logout, palette.red) },
            onClick = content.onLeaveRoom,
        )
    } else {
        MenuSectionTitle(stringResource(R.string.listen_together_room))
        if (content.waiting) {
            WaitingApprovalRow(waitingForApprovalText)
            ListMenu.Entry(
                text = stringResource(R.string.common_action_cancel),
                icon = { SettingIcon(R.drawable.close, palette.red) },
                onClick = content.onCancelWaiting,
            )
        } else {
            ListMenu.Entry(
                text = stringResource(R.string.listen_together_create_room),
                subtitle = stringResource(R.string.listen_together_create_room_description),
                icon = { SettingIcon(R.drawable.people, palette.accent) },
                onClick = content.onCreateRoom,
            )
            ListMenu.Entry(
                text = stringResource(R.string.listen_together_join_room),
                subtitle = stringResource(R.string.listen_together_enter_room_code),
                icon = { SettingIcon(R.drawable.people, palette.accent) },
                onClick = content.onJoinRoom,
            )
        }
        content.joinErrorMessage?.let { JoinErrorBox(it) }
    }

    MenuSectionTitle(stringResource(R.string.settings_title))
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_server_url),
        subtitle = content.serverLabel,
        icon = { SettingIcon(R.drawable.server, palette.accent) },
        onClick = content.onOpenServerChooser,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_username),
        subtitle = content.usernameLabel,
        icon = { SettingIcon(R.drawable.person, palette.accent) },
        onClick = content.onOpenUsernameSheet,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_auto_approval_joins),
        subtitle = stringResource(R.string.listen_together_auto_approval_joins_description),
        icon = { SettingIcon(R.drawable.checkmark, palette.accent) },
        enabled = content.canEditApprovals,
        modifier = Modifier.menuToggleSemantics(content.autoApprovalJoins),
        trailingContent = { ToggleSwitch(content.autoApprovalJoins) },
        onClick = content.onToggleAutoApprovalJoins,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_auto_approval_suggestions),
        subtitle = stringResource(R.string.listen_together_auto_approval_suggestions_description),
        icon = { SettingIcon(R.drawable.musical_notes, palette.accent) },
        enabled = content.canEditApprovals,
        modifier = Modifier.menuToggleSemantics(content.autoApproveSuggestions),
        trailingContent = { ToggleSwitch(content.autoApproveSuggestions) },
        onClick = content.onToggleAutoApproveSuggestions,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_sync_volume),
        subtitle = stringResource(R.string.listen_together_sync_volume_description),
        icon = { SettingIcon(R.drawable.volume_up, palette.accent) },
        modifier = Modifier.menuToggleSemantics(content.syncHostVolume),
        trailingContent = { ToggleSwitch(content.syncHostVolume) },
        onClick = content.onToggleSyncVolume,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_history),
        subtitle = stringResource(R.string.listen_together_history_description),
        icon = { SettingIcon(R.drawable.history, palette.accent) },
        modifier = Modifier.menuToggleSemantics(content.historyEnabled),
        trailingContent = { ToggleSwitch(content.historyEnabled) },
        onClick = content.onToggleHistory,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_view_logs),
        subtitle = stringResource(R.string.listen_together_view_logs_description),
        icon = { SettingIcon(R.drawable.bugs, palette.accent) },
        onClick = content.onOpenLogs,
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_blocked_users),
        subtitle = content.blockedLabel,
        icon = { SettingIcon(R.drawable.close, palette.red) },
        onClick = content.onOpenBlockedUsers,
    )
}

@Composable
internal fun ConnectionStatusRow(connectionState: ConnectionState) {
    val palette = colorPalette()
    val stateColor =
        when (connectionState) {
            ConnectionState.CONNECTED -> palette.accent
            ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> palette.accent.copy(alpha = 0.6f)
            ConnectionState.ERROR -> palette.red
            ConnectionState.DISCONNECTED -> palette.textDisabled
        }
    val statusText = connectionStateLabel(connectionState)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 4.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(stateColor),
        )
        Text(
            text = statusText,
            style = typography().s.semiBold,
            color = stateColor,
        )
    }
}

@Composable
internal fun LoadingRow() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
    ) {
        InlineLoader()
    }
}

@Composable
internal fun WaitingApprovalRow(waitingText: String) {
    val palette = colorPalette()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
    ) {
        InlineLoader()
        Text(
            text = waitingText,
            style = typography().s.semiBold,
            color = palette.accent,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun JoinErrorBox(message: String, topPadding: Dp = 8.dp, spacer: Modifier = Modifier.size(12.dp)) {
    val palette = colorPalette()
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = topPadding)
                .background(palette.red.copy(alpha = 0.12f), uiRoundnessShape()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
        ) {
            Icon(
                painterResource(R.drawable.alert),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = palette.red,
            )
            Spacer(modifier = spacer)
            Text(
                text = message,
                style = typography().xs,
                color = palette.red,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun ToggleSwitch(checked: Boolean) {
    val palette = colorPalette()
    Switch(
        checked = checked,
        onCheckedChange = null,
        checkedThumbColor = palette.textSecondary,
        checkedTrackColor = palette.accent.copy(alpha = 0.3f),
        uncheckedThumbColor = palette.textSecondary,
        uncheckedTrackColor = palette.textSecondary.copy(alpha = 0.3f),
    )
}

@Composable
internal fun connectionStateLabel(connectionState: ConnectionState): String =
    when (connectionState) {
        ConnectionState.CONNECTED -> stringResource(R.string.listen_together_connected)
        ConnectionState.CONNECTING -> stringResource(R.string.listen_together_connecting)
        ConnectionState.RECONNECTING -> stringResource(R.string.listen_together_reconnecting)
        ConnectionState.ERROR -> stringResource(R.string.listen_together_error)
        ConnectionState.DISCONNECTED -> stringResource(R.string.listen_together_disconnected)
    }
