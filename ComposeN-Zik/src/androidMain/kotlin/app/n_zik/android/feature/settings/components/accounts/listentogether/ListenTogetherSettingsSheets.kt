// Ported from Metrolist's ListenTogetherSettings.kt.

package app.n_zik.android.feature.settings.components.accounts.listentogether

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.design.buttons.icon.UiIconButton as IconButton
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.controls.PageButton as Button
import app.n_zik.android.design.glass.menu.SampledMenuSheet
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.menuHeaderBackLeading
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.listentogether.screen.PREF_USERNAME
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherServers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ServerChooserSheet(
    showSheet: Boolean,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
    currentUrl: String,
    customServerModifier: Modifier = Modifier,
    hasParentMenu: Boolean = false,
) {
    val context = LocalContext.current
    val palette = colorPalette()
    var customUrl by remember { mutableStateOf(currentUrl) }
    var invalidCustomUrl by remember { mutableStateOf(false) }
    val trimmedCustomUrl = customUrl.trim()

    // Re-sync the draft each time the sheet opens (the composable stays composed
    // across open/close, so plain remember would keep a stale value).
    LaunchedEffect(showSheet) {
        if (showSheet) {
            customUrl = currentUrl
            invalidCustomUrl = false
        }
    }

    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
            RoundedCornerShape(
                topStart = it.topStart,
                topEnd = it.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        } ?: uiRoundnessShape(),
    ) {
        // Keep the form's anchor content-driven so it can grow with the keyboard.
        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (screenHeightDp * 0.5f).dp),
        ) {
            ListMenu.Menu(
                title = stringResource(R.string.listen_together_choose_server),
                headerLeading = menuHeaderBackLeading(onDismiss.takeIf { hasParentMenu }),
            ) {
                Column(modifier = Modifier.padding(vertical = 16.dp)) {
                    ListenTogetherServers.servers.forEach { server ->
                        val isSelected = server.url == currentUrl
                        ListMenu.Entry(
                            text = server.name,
                            subtitle = "${stringResource(server.locationRes)} · ${server.operator}",
                            icon = { SettingIcon(R.drawable.server, palette.accent) },
                            trailingContent = {
                                if (isSelected) {
                                    Icon(
                                        painter = painterResource(R.drawable.checkmark),
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            onClick = {
                                DataStoreUtils.saveString(
                                    context,
                                    ListenTogetherClient.PREF_SERVER_URL,
                                    server.url,
                                )
                                Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).i("Server URL -> ${server.url}")
                                onSaved()
                                onDismiss()
                            },
                        )
                    }

                    HorizontalDivider(
                        color = palette.background2,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.listen_together_custom_server),
                        style = typography().xs.semiBold,
                        color = palette.text,
                    )
                    TextField(
                        value = customUrl,
                        onValueChange = {
                            customUrl = it
                            invalidCustomUrl = false
                        },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.listen_together_server_url_hint)) },
                        colors = InputDialog.defaultTextFieldColors(),
                        shape = uiRoundnessShape(),
                        isError = invalidCustomUrl,
                        modifier = customServerModifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                    if (invalidCustomUrl) {
                        Text(
                            text = stringResource(R.string.common_validation_invalid_input),
                            style = typography().xxs,
                            color = palette.red,
                        )
                    }
                    Button(
                        onClick = {
                            val url = ListenTogetherServers.customUrlForSave(trimmedCustomUrl)
                            if (url == null) {
                                invalidCustomUrl = true
                            } else {
                                DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, url)
                                onSaved()
                                onDismiss()
                            }
                        },
                        enabled = trimmedCustomUrl.isNotBlank(),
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
                        Text(stringResource(R.string.listen_together_use_custom_server))
                    }
                }
            }
        }
    }
}

/** Saving an empty value resets the username and requires a new name when joining. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UsernameSheet(
    showSheet: Boolean,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
    savedUsername: String,
    canEditUsername: () -> Boolean,
    hasParentMenu: Boolean = false,
) {
    val context = LocalContext.current
    val palette = colorPalette()
    var tempUsername by remember { mutableStateOf(savedUsername) }

    // Re-sync the draft each time the sheet opens (the composable stays composed
    // across open/close, so plain remember would keep a stale value).
    LaunchedEffect(showSheet) {
        if (showSheet) tempUsername = savedUsername
    }

    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
            RoundedCornerShape(
                topStart = it.topStart,
                topEnd = it.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        } ?: uiRoundnessShape(),
    ) {
        // Keep the form's anchor content-driven so it can grow with the keyboard.
        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (screenHeightDp * 0.5f).dp),
        ) {
            ListMenu.Menu(
                title = stringResource(R.string.listen_together_username),
                headerLeading = menuHeaderBackLeading(onDismiss.takeIf { hasParentMenu }),
            ) {
                Column(modifier = Modifier.padding(vertical = 16.dp)) {
                    TextField(
                        value = tempUsername,
                        onValueChange = { tempUsername = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.listen_together_username_hint)) },
                        trailingIcon = {
                            IconButton(onClick = { tempUsername = "" }) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.common_action_clear),
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        colors = InputDialog.defaultTextFieldColors(),
                        shape = uiRoundnessShape(),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                    )
                    Button(
                        onClick = {
                            if (!canEditUsername()) {
                                Toaster.i(R.string.listen_together_cannot_edit_username_in_room)
                                return@Button
                            }
                            val value = tempUsername.trim()
                            DataStoreUtils.saveString(context, PREF_USERNAME, value)
                            Timber.tag(LISTEN_TOGETHER_SETTINGS_TAG).i("Username preference saved")
                            onSaved()
                            onDismiss()
                        },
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
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingIcon(@DrawableRes icon: Int, color: Color) {
    Box(
        modifier =
            Modifier
                .size(32.dp)
                .iconBadgeBackground(color.copy(alpha = 0.1f), uiRoundnessShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
    }
}
