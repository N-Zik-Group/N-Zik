package app.n_zik.android.feature.listentogether.screen

import app.n_zik.android.design.menu.sheet.roundedMenuSheetShape
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.menu.SampledMenuSheet
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.menuHeaderBackLeading
import app.n_zik.android.design.buttons.UiButton as Button
import app.n_zik.android.design.buttons.icon.UiIconButton as IconButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.semiBold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateRoomSheet(
    showSheet: Boolean,
    savedUsername: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var tempUsername by remember { mutableStateOf(savedUsername) }

    // The sheet remains composed while closed, so reload the saved draft on open.
    LaunchedEffect(showSheet) {
        if (showSheet) tempUsername = savedUsername
    }

    ListenTogetherFormSheet(showSheet, onDismiss, R.string.listen_together_create_room) {
        RoomInput(tempUsername, R.string.listen_together_enter_username) { tempUsername = it }
        RoomConfirmButton(
            label = R.string.listen_together_create_room,
            enabled = tempUsername.isNotBlank(),
            onClick = {
                val name = tempUsername.trim()
                if (name.isNotBlank()) onConfirm(name)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JoinRoomSheet(
    showSheet: Boolean,
    savedUsername: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var tempCode by remember { mutableStateOf("") }
    var tempUsername by remember { mutableStateOf(savedUsername) }

    // Re-sync the drafts each time the sheet opens (fresh code, saved username).
    LaunchedEffect(showSheet) {
        if (showSheet) {
            tempCode = ""
            tempUsername = savedUsername
        }
    }

    val hasValidCode = tempCode.length == 8
    val hasValidUsername = tempUsername.trim().isNotBlank()

    ListenTogetherFormSheet(showSheet, onDismiss, R.string.listen_together_join_room) {
        RoomInput(tempCode, R.string.listen_together_enter_room_code) {
            if (it.length <= 8) tempCode = it.uppercase()
        }
        RoomInput(tempUsername, R.string.listen_together_enter_username) { tempUsername = it }
        RoomConfirmButton(
            label = R.string.listen_together_join_room,
            enabled = hasValidCode && hasValidUsername,
            onClick = {
                if (hasValidCode && hasValidUsername) {
                    onConfirm(tempCode, tempUsername.trim())
                }
            },
        )
    }
}

@Composable
private fun RoomInput(
    value: String,
    @androidx.annotation.StringRes placeholder: Int,
    onValueChange: (String) -> Unit,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(stringResource(placeholder)) },
        trailingIcon = {
            if (value.isNotBlank()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = stringResource(R.string.common_action_clear),
                        tint = colorPalette().textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        colors = InputDialog.defaultTextFieldColors(),
        shape = uiRoundnessShape(),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListenTogetherFormSheet(
    showSheet: Boolean,
    onDismiss: () -> Unit,
    @androidx.annotation.StringRes title: Int,
    hasParentMenu: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = roundedMenuSheetShape(),
    ) {
        // The menu otherwise expands to fill the whole window.
        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (screenHeightDp * 0.5f).dp),
        ) {
            ListMenu.Menu(
                title = stringResource(title),
                headerLeading = menuHeaderBackLeading(onDismiss.takeIf { hasParentMenu }),
            ) {
                Column(modifier = Modifier.padding(vertical = 16.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun RoomConfirmButton(
    @androidx.annotation.StringRes label: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = colorPalette()
    Button(
        enabled = enabled,
        onClick = onClick,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.textSecondary,
            ),
        shape = uiRoundnessShape(),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
    ) {
        Text(
            stringResource(label),
            style = typography().s.semiBold,
        )
    }
}
