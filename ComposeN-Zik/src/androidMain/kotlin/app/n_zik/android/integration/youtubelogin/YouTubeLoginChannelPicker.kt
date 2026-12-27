package app.n_zik.android.integration.youtubelogin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.selection.SettingsChoiceRadio
import app.n_zik.android.design.buttons.UiButton
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.semiBold
import app.n_zik.innertube.session.YouTubeChannel

@Composable
internal fun ChannelPicker(
    channels: List<YouTubeChannel>,
    selection: YouTubeChannel?,
    accounts: List<YouTubeBrowserAccount>,
    currentProfile: String?,
    onSelect: (YouTubeChannel) -> Unit,
    onSelectAccount: (YouTubeBrowserAccount, YouTubeBrowserChannel?) -> Unit,
    onSignOutAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
) {
    val palette = colorPalette()
    var signOutTarget by remember { mutableStateOf<String?>(null) }
    signOutTarget?.let { profileName ->
        DefaultDialog(
            title = stringResource(R.string.account_youtube_google_sign_out),
            onDismiss = { signOutTarget = null },
            footer = {
                ButtonRow(
                    listOf(
                        DialogButton(stringResource(R.string.common_action_cancel), { signOutTarget = null }),
                        DialogButton(
                            text = stringResource(R.string.account_action_logout),
                            danger = true,
                            onClick = {
                                signOutTarget = null
                                onSignOutAccount(profileName)
                            },
                        ),
                    ),
                )
            },
        ) {
            Text(
                text = stringResource(R.string.account_youtube_google_sign_out_description),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = typography().xs,
                color = palette.text,
            )
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.account_youtube_choose_channel),
            modifier = Modifier.padding(top = 12.dp, bottom = 20.dp),
            style = typography().s.semiBold,
            color = palette.text,
            textAlign = TextAlign.Center,
        )
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup()) {
            for (account in accounts) {
                val signOut = account.profileName?.let { name -> { signOutTarget = name } }
                if (account.profileName == currentProfile && channels.isNotEmpty()) {
                    channels.groupBy { it.email }.entries.forEachIndexed { index, (email, group) ->
                        GoogleAccountHeader(
                            email = email ?: account.label.takeIf(String::isNotBlank),
                            modifier = Modifier.padding(bottom = 4.dp),
                            onSignOut = signOut.takeIf { index == 0 },
                        )
                        for (channel in group) {
                            ChannelRadioRow(channel.name, channel.handle, channel.thumbnailUrl, selection == channel) { onSelect(channel) }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    continue
                }
                GoogleAccountHeader(account.label.takeIf(String::isNotBlank), Modifier.padding(bottom = 4.dp), signOut)
                val savedChannels = accounts.uniqueSavedChannels(account)
                if (savedChannels.isEmpty()) {
                    if (account.profileName != currentProfile) {
                        UiTextButton(onClick = { onSelectAccount(account, null) }) {
                            Text(stringResource(R.string.account_youtube_google_select), color = palette.accent)
                        }
                    }
                } else {
                    for (channel in savedChannels) {
                        ChannelRadioRow(channel.name, channel.handle, channel.avatar, false) {
                            onSelectAccount(account, channel)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        UiButton(
            onClick = onAddAccount,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.background2, contentColor = palette.text),
        ) {
            Text(stringResource(R.string.account_youtube_add_google_account))
        }
    }
}

@Composable
private fun ChannelRadioRow(name: String, handle: String?, avatar: String?, selected: Boolean, onClick: () -> Unit) {
    val palette = colorPalette()
    val avatarShape = artistThumbnailShape()
    Row(
        modifier = Modifier.fillMaxWidth().clip(uiRoundnessShape())
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 8.dp, horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsChoiceRadio(selected = selected)
        if (avatar != null) {
            ImageCacheFactory.AsyncImage(avatar, mediaArtwork = false, modifier = Modifier.size(40.dp).clip(avatarShape), shape = avatarShape)
        } else {
            Icon(
                painter = painterResource(R.drawable.person),
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(avatarShape).padding(8.dp),
                tint = palette.textSecondary,
            )
        }
        Column {
            Text(name, style = typography().xs.semiBold, color = palette.text)
            handle?.let { Text(it, style = typography().xxs, color = palette.textSecondary) }
        }
    }
}

@Composable
private fun GoogleAccountHeader(email: String?, modifier: Modifier, onSignOut: (() -> Unit)?) {
    val palette = colorPalette()
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.account_youtube_google_account), style = typography().xs.semiBold, color = palette.text)
            email?.let { Text(it, style = typography().xxs, color = palette.textSecondary) }
        }
        if (onSignOut != null) {
            UiButton(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(containerColor = palette.red, contentColor = Color.White),
            ) {
                Text(stringResource(R.string.account_action_logout))
            }
        }
    }
}
