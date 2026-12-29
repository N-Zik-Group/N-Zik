package app.n_zik.android.integration.youtubelogin

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.n_zik.android.R
import app.n_zik.android.design.buttons.UiButton
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.styling.colorPalette

internal enum class LoginStage {
    Browser, Opening, Discovering, Selecting, Verifying, Failed, Finished;

    val canComplete: Boolean
        get() = this == Browser || this == Opening

    fun onNavigation(url: String?): LoginStage = when (this) {
        Failed, Finished -> this
        Opening -> if (url == null || isYouTubeMusicPage(url)) Opening else Browser
        else -> Browser
    }
}

@Composable
fun YouTubeLogin(
    onLogin: (String) -> Unit,
    onCancel: () -> Unit,
    changingAccount: Boolean = false,
    isActive: () -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val login by rememberUpdatedState(onLogin)
    val cancel by rememberUpdatedState(onCancel)
    val sheetIsActive by rememberUpdatedState(isActive)
    val flow = remember(context, scope, changingAccount) {
        YouTubeLoginFlow(context, scope, changingAccount, { login(it) }, { cancel() }, { sheetIsActive() })
    }

    BackHandler(enabled = flow.stage != LoginStage.Finished) {
        val view = flow.browser
        if (flow.stage == LoginStage.Browser && view?.canGoBack() == true) view.goBack() else flow.close()
    }
    LaunchedEffect(flow, flow.browser, flow.devicePromptUrl, flow.stage, flow.resumedGoogleSession) {
        flow.watchDevicePrompt()
    }

    key(flow, flow.webProfileName) {
        val boundProfileName = flow.webProfileName
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { flow.createBrowser(it, boundProfileName) },
                    update = { it.visibility = if (flow.stage == LoginStage.Browser) View.VISIBLE else View.INVISIBLE },
                    onRelease = flow::release,
                )
                LoginOverlay(flow, changingAccount)
            }
            CompleteSignInButton(flow)
        }
    }
}

@Composable
private fun BoxScope.LoginOverlay(flow: YouTubeLoginFlow, changingAccount: Boolean) {
    val palette = colorPalette()
    when (flow.stage) {
        LoginStage.Selecting -> ChannelChoice(flow)
        LoginStage.Opening, LoginStage.Discovering, LoginStage.Verifying -> Column(
            modifier = Modifier.align(Alignment.Center).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            InlineCircularLoader(color = palette.accent)
            Text(stringResource(R.string.account_youtube_checking_login), color = palette.text)
        }
        LoginStage.Failed -> Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.account_youtube_verify_failed), color = palette.text)
            UiButton(
                onClick = flow::retry,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
            ) {
                Text(stringResource(R.string.common_action_retry))
            }
            val signInUrl = if (changingAccount && !flow.supportsBrowserProfiles) ADD_GOOGLE_ACCOUNT else GOOGLE_SIGN_IN
            val signInLabel = if (changingAccount) R.string.account_youtube_add_google_account else R.string.account_action_login
            UiTextButton(onClick = { flow.openBrowserAccount(flow.webProfileName, signInUrl) }) {
                Text(stringResource(signInLabel), color = palette.accent)
            }
        }
        else -> Unit
    }
}

@Composable
private fun ChannelChoice(flow: YouTubeLoginFlow) {
    val source = flow.selection ?: return
    ChannelPicker(
        channels = source.channels,
        selection = flow.selected,
        accounts = flow.knownAccounts,
        currentProfile = flow.webProfileName,
        onSelect = { channel -> flow.browser?.let { flow.select(it, source, channel) } },
        onSelectAccount = { account, channel -> flow.openBrowserAccount(account.profileName, MUSIC_HOME, channel) },
        onSignOutAccount = flow::signOutBrowserAccount,
        onAddAccount = {
            if (flow.supportsBrowserProfiles) {
                flow.openBrowserAccount(newYouTubeBrowserProfileName(), GOOGLE_SIGN_IN)
            } else {
                flow.openBrowserAccount(null, ADD_GOOGLE_ACCOUNT)
            }
        },
    )
}

@Composable
private fun CompleteSignInButton(flow: YouTubeLoginFlow) {
    val page = flow.offeredPage ?: return
    val view = flow.browser ?: return
    if (!flow.stage.canComplete) return
    val palette = colorPalette()
    UiButton(
        onClick = { flow.completeSignIn(view, page.url, page) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
    ) {
        Text(stringResource(R.string.account_youtube_complete_sign_in))
    }
}
