package app.n_zik.android.feature.listentogether.screen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.menuToggleSemantics
import app.n_zik.android.feature.listentogether.session.transport.ConnectionState
import app.n_zik.android.design.buttons.icon.IconButton as ThemeIconButton
import app.n_zik.android.design.styling.ColorPalette

internal fun LazyGridScope.GridLtMenuContent(content: LtMenuContent, palette: ColorPalette) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.listen_together_connection))
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        ConnectionStatusRow(content.connectionState)
    }
    when (content.connectionState) {
        ConnectionState.DISCONNECTED,
        ConnectionState.ERROR ->
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.listen_together_connect),
                    icon = { GridEntryIcon(R.drawable.link, palette.accent) },
                    onClick = content.onConnect,
                )
            }

        ConnectionState.CONNECTING,
        ConnectionState.RECONNECTING ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                LoadingRow()
            }

        ConnectionState.CONNECTED -> {
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.listen_together_reconnect),
                    icon = { GridEntryIcon(R.drawable.link, palette.accent) },
                    onClick = content.onReconnect,
                )
            }
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.listen_together_disconnect),
                    icon = { GridEntryIcon(R.drawable.logout, palette.red) },
                    onClick = content.onDisconnect,
                )
            }
        }
    }

    if (content.roomCode != null) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.listen_together_room_code))
        }
        item {
            GridMenu.Entry(
                text = stringResource(R.string.listen_together_copy_code),
                subtitle = content.roomCode,
                icon = { GridEntryIcon(R.drawable.copy, palette.accent) },
                onClick = content.onCopyCode,
            )
        }
        item {
            GridMenu.Entry(
                text = stringResource(R.string.listen_together_copy_link),
                subtitle = content.inviteLink,
                icon = { GridEntryIcon(R.drawable.link, palette.accent) },
                onClick = content.onCopyLink,
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(
                "${stringResource(R.string.listen_together_connected_users)} (${content.connectedUsers.size})",
            )
        }
        content.connectedUsers.forEach { user ->
            item {
                GridMenu.Entry(
                    text = user.username,
                    subtitle =
                        when {
                            user.isHost -> stringResource(R.string.listen_together_host_label)
                            user.userId == content.currentUserId ->
                                stringResource(R.string.listen_together_you_label)
                            else -> null
                        },
                    icon = {
                        GridEntryIcon(
                            if (user.isHost) R.drawable.star_brilliant else R.drawable.person,
                            if (user.isHost) palette.accent else palette.textSecondary,
                        )
                    },
                    onClick = if (content.isHost && user.userId != content.currentUserId) {
                        { content.onUserClick(user.userId, user.username) }
                    } else null,
                )
            }
        }

        if (content.isHost && content.pendingJoinRequests.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.listen_together_join_requests))
            }
            content.pendingJoinRequests.forEach { request ->
                item {
                    GridMenu.Entry(
                        text = request.username,
                        icon = { GridEntryIcon(R.drawable.person, palette.accent) },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                ThemeIconButton(
                                    onClick = { content.onApproveJoin(request.userId) },
                                    contentDescription = stringResource(R.string.listen_together_action_approve),
                                    icon = R.drawable.checkmark,
                                    color = palette.accent,
                                    modifier = Modifier.size(24.dp),
                                )
                                ThemeIconButton(
                                    onClick = { content.onRejectJoin(request.userId) },
                                    contentDescription = stringResource(R.string.listen_together_action_reject),
                                    icon = R.drawable.close,
                                    color = palette.red,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        },
                    )
                }
            }
        }

        if (content.isHost && content.pendingSuggestions.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.listen_together_pending_suggestions))
            }
            content.pendingSuggestions.forEach { suggestion ->
                item {
                    GridMenu.Entry(
                        text = suggestion.trackInfo.title.ifBlank { stringResource(R.string.metadata_unknown_title) },
                        subtitle = suggestion.fromUsername,
                        icon = { GridEntryIcon(R.drawable.musical_notes, palette.accent) },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                ThemeIconButton(
                                    onClick = { content.onApproveSuggestion(suggestion.suggestionId) },
                                    contentDescription = stringResource(R.string.listen_together_action_approve),
                                    icon = R.drawable.checkmark,
                                    color = palette.accent,
                                    modifier = Modifier.size(24.dp),
                                )
                                ThemeIconButton(
                                    onClick = { content.onRejectSuggestion(suggestion.suggestionId) },
                                    contentDescription = stringResource(R.string.listen_together_action_reject),
                                    icon = R.drawable.close,
                                    color = palette.red,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        },
                    )
                }
            }
        }

        item {
            GridMenu.Entry(
                text = stringResource(R.string.listen_together_leave_room),
                icon = { GridEntryIcon(R.drawable.logout, palette.red) },
                onClick = content.onLeaveRoom,
            )
        }
    } else {
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.listen_together_room))
        }
        if (content.waiting) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WaitingApprovalRow(stringResource(R.string.listen_together_waiting_for_approval))
            }
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.common_action_cancel),
                    icon = { GridEntryIcon(R.drawable.close, palette.red) },
                    onClick = content.onCancelWaiting,
                )
            }
        } else {
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.listen_together_create_room),
                    subtitle = stringResource(R.string.listen_together_create_room_description),
                    icon = { GridEntryIcon(R.drawable.people, palette.accent) },
                    onClick = content.onCreateRoom,
                )
            }
            item {
                GridMenu.Entry(
                    text = stringResource(R.string.listen_together_join_room),
                    subtitle = stringResource(R.string.listen_together_enter_room_code),
                    icon = { GridEntryIcon(R.drawable.people, palette.accent) },
                    onClick = content.onJoinRoom,
                )
            }
        }
        content.joinErrorMessage?.let { message ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                JoinErrorBox(message)
            }
        }
    }

    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.settings_title))
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_server_url),
            subtitle = content.serverLabel,
            icon = { GridEntryIcon(R.drawable.server, palette.accent) },
            onClick = content.onOpenServerChooser,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_username),
            subtitle = content.usernameLabel,
            icon = { GridEntryIcon(R.drawable.person, palette.accent) },
            onClick = content.onOpenUsernameSheet,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_auto_approval_joins),
            subtitle = stringResource(R.string.listen_together_auto_approval_joins_description),
            icon = { GridEntryIcon(R.drawable.checkmark, palette.accent) },
            enabled = content.canEditApprovals,
            modifier = Modifier.menuToggleSemantics(content.autoApprovalJoins),
            trailingContent = { ToggleSwitch(content.autoApprovalJoins) },
            onClick = content.onToggleAutoApprovalJoins,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_auto_approval_suggestions),
            subtitle = stringResource(R.string.listen_together_auto_approval_suggestions_description),
            icon = { GridEntryIcon(R.drawable.musical_notes, palette.accent) },
            enabled = content.canEditApprovals,
            modifier = Modifier.menuToggleSemantics(content.autoApproveSuggestions),
            trailingContent = { ToggleSwitch(content.autoApproveSuggestions) },
            onClick = content.onToggleAutoApproveSuggestions,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_sync_volume),
            subtitle = stringResource(R.string.listen_together_sync_volume_description),
            icon = { GridEntryIcon(R.drawable.volume_up, palette.accent) },
            modifier = Modifier.menuToggleSemantics(content.syncHostVolume),
            trailingContent = { ToggleSwitch(content.syncHostVolume) },
            onClick = content.onToggleSyncVolume,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_history),
            subtitle = stringResource(R.string.listen_together_history_description),
            icon = { GridEntryIcon(R.drawable.history, palette.accent) },
            modifier = Modifier.menuToggleSemantics(content.historyEnabled),
            trailingContent = { ToggleSwitch(content.historyEnabled) },
            onClick = content.onToggleHistory,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_view_logs),
            subtitle = stringResource(R.string.listen_together_view_logs_description),
            icon = { GridEntryIcon(R.drawable.bugs, palette.accent) },
            onClick = content.onOpenLogs,
        )
    }
    item {
        GridMenu.Entry(
            text = stringResource(R.string.listen_together_blocked_users),
            subtitle = content.blockedLabel,
            icon = { GridEntryIcon(R.drawable.close, palette.red) },
            onClick = content.onOpenBlockedUsers,
        )
    }
}

@Composable
private fun GridEntryIcon(@DrawableRes icon: Int, color: Color) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(18.dp),
    )
}
