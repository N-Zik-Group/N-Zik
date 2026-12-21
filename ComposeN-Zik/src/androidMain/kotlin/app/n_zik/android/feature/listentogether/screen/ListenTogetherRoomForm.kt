package app.n_zik.android.feature.listentogether.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.controls.PageButton as Button
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardAlignedInset
import app.n_zik.android.design.buttons.icon.UiIconButton as IconButton
import app.n_zik.android.design.loading.InlineLoader
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun JoinCreateRoomSection(
    usernameInput: String,
    onUsernameChange: (String) -> Unit,
    roomCodeInput: String,
    onRoomCodeChange: (String) -> Unit,
    savedUsername: String,
    isJoiningRoom: Boolean,
    isCreatingRoom: Boolean,
    joinErrorMessage: String?,
    waitingForApprovalText: String,
    bringIntoViewRequester: BringIntoViewRequester,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onCancel: () -> Unit,
    onFieldFocused: () -> Unit = {},
) {
    val palette = colorPalette()

    SettingsSectionCard(
        title = stringResource(R.string.listen_together_room),
        icon = R.drawable.people,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingsCardAlignedInset()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TextField(
                    value = usernameInput,
                    onValueChange = onUsernameChange,
                    placeholder = { Text(stringResource(R.string.listen_together_enter_username)) },
                    trailingIcon = {
                        if (usernameInput.isNotBlank()) {
                            IconButton(onClick = { onUsernameChange("") }) {
                                Icon(
                                    painterResource(R.drawable.close),
                                    null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = uiRoundnessShape(),
                    colors = InputDialog.defaultTextFieldColors(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (it.isFocused) onFieldFocused() },
                )

                Spacer(Modifier.height(16.dp))
                TextField(
                    value = roomCodeInput,
                    onValueChange = { if (it.length <= 8) onRoomCodeChange(it.uppercase()) },
                    placeholder = { Text(stringResource(R.string.listen_together_enter_room_code)) },
                    trailingIcon = {
                        if (roomCodeInput.isNotBlank()) {
                            IconButton(onClick = { onRoomCodeChange("") }) {
                                Icon(
                                    painterResource(R.drawable.close),
                                    null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = uiRoundnessShape(),
                    colors = InputDialog.defaultTextFieldColors(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(bringIntoViewRequester)
                            .onFocusChanged { if (it.isFocused) onFieldFocused() },
                )

                // waiting text and a cancel action (create/join had no way to be cancelled)
                AnimatedVisibility(
                    visible = isJoiningRoom || isCreatingRoom,
                    enter = fadeIn() + slideInVertically() + expandVertically(),
                    exit = fadeOut() + slideOutVertically() + shrinkVertically(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        InlineLoader()
                        Text(
                            text = waitingForApprovalText,
                            style = typography().s.semiBold,
                            color = palette.accent,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onCancel,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.background2,
                                    contentColor = palette.text,
                                ),
                            shape = uiRoundnessShape(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(R.string.common_action_cancel),
                                style = typography().s.semiBold,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = joinErrorMessage != null,
                    enter = fadeIn() + slideInVertically() + expandVertically(),
                    exit = fadeOut() + slideOutVertically() + shrinkVertically(),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp)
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
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = joinErrorMessage ?: "",
                                style = typography().xs,
                                color = palette.red,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                val hasUsername = usernameInput.trim().isNotBlank() || savedUsername.isNotBlank()
                val hasRoomCode = roomCodeInput.length == 8

                AnimatedVisibility(visible = !isJoiningRoom && !isCreatingRoom && hasUsername && !hasRoomCode) {
                    RoomActionButton(
                        enabled = hasUsername,
                        text = stringResource(R.string.listen_together_create_room),
                        onClick = onCreateRoom,
                    )
                }

                AnimatedVisibility(visible = !isJoiningRoom && !isCreatingRoom && hasUsername && hasRoomCode) {
                    RoomActionButton(
                        enabled = hasUsername && hasRoomCode,
                        text = stringResource(R.string.listen_together_join_room),
                        onClick = onJoinRoom,
                    )
                }
            }
        },
    )
}

@Composable
private fun RoomActionButton(
    enabled: Boolean,
    text: String,
    onClick: () -> Unit,
) {
    val palette = colorPalette()
    Button(
        onClick = onClick,
        enabled = enabled,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.textSecondary,
            ),
        shape = uiRoundnessShape(),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Text(
            text = text,
            style = typography().s.semiBold,
        )
    }
}
