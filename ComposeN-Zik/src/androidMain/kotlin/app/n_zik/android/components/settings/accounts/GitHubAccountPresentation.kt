package app.n_zik.android.components.settings.accounts

import android.content.ClipData
import android.content.ClipboardManager
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.CustomModalBottomSheet
import app.n_zik.android.components.menu.MenuSheetDragHandle
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreAlertWorker
import app.n_zik.android.components.settings.common.OtherSettingsEntry
import app.n_zik.android.components.settings.common.SettingsSectionCard
import app.n_zik.android.components.settings.common.SwitchSettingEntry
import app.n_zik.android.components.settings.common.settingsSearchTarget
import app.n_zik.android.components.ui.AccountSheetWebView
import app.n_zik.android.components.ui.InlineCircularLoader
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.rememberPreference

private const val githubDevicePage = "https://github.com/login/device"
private const val githubPersonalInstallationsPage = "https://github.com/settings/installations"
private const val githubAppInstallationPage = "https://github.com/apps/n-zik-sign-in/installations/new"
private const val githubAppInstallationTargetPage = "https://github.com/apps/n-zik-sign-in/installations/select_target"

@Composable
internal fun GitHubAccountCard(
    horizontalPadding: Dp? = null,
    showAppInstallation: Boolean = false,
    shimmer: Boolean = false,
    installationModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val login by GitHubAccount.login.collectAsStateWithLifecycle()
    val savedLogin by GitHubAccount.savedLogin.collectAsStateWithLifecycle()
    val awaiting by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    val code by GitHubAccount.code.collectAsStateWithLifecycle()
    val offline by OfflineMode.rememberEnabled()
    var backgroundChecks by rememberPreference(GITHUB_BACKGROUND_CHECKS_KEY, true)
    androidx.compose.runtime.LaunchedEffect(context, login, offline, backgroundChecks) {
        val id = GitHubAccount.userId(context) ?: return@LaunchedEffect
        if (!offline && backgroundChecks) {
            try {
                val message = githubContributionBlock(id)
                if (message != null && GitHubAccount.backgroundChecksEnabled(context) && GitHubAccount.userId(context) == id) {
                    GitHubAccount.disconnect(context)
                    Toaster.e(message, android.widget.Toast.LENGTH_LONG)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Publication and new connections check the policy independently.
            }
        }
    }
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var showInstallationManagement by rememberSaveable { mutableStateOf(false) }
    val installationState by GitHubAccount.installation.state.collectAsStateWithLifecycle()
    val pendingSetup = installationState.session
    val checkingFork = installationState.preparing
    androidx.compose.runtime.LaunchedEffect(context) { GitHubAccount.read(context) }
    val content: @Composable () -> Unit = {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget(
                if (login == null) GITHUB_SETTINGS_SIGN_IN_TARGET else GITHUB_SETTINGS_SIGN_OUT_TARGET,
            ),
            title = stringResource(if (login == null) R.string.github_account_login else R.string.github_account_logout),
            text = login?.let { "@$it" } ?: code?.let { stringResource(R.string.github_account_code, it) } ?: stringResource(
                if (offline) R.string.github_account_offline else R.string.github_account_description
            ),
            icon = R.drawable.github_icon,
            isEnabled = (!awaiting || code != null) && (!offline || login != null),
            shimmer = shimmer,
            onClick = {
                when {
                    login != null -> {
                        showInstallationManagement = false
                        GitHubAccount.disconnect(context)
                    }
                    GitHubAccount.resumeSavedAccount(context) -> Unit
                    else -> {
                        showLogin = true
                        if (!awaiting) {
                            if (showAppInstallation) {
                                GitHubAccount.startSetup(context)
                            } else GitHubAccount.start(context)
                        }
                    }
                }
            },
        )
        val connectedLogin = login
        val saved = savedLogin
        if (connectedLogin == null && saved != null) OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget(GITHUB_SETTINGS_SIGN_OUT_TARGET),
            title = stringResource(R.string.github_account_logout),
            text = "@$saved",
            icon = R.drawable.github_icon,
            shimmer = shimmer,
            onClick = { GitHubAccount.disconnect(context) },
        )
        if (connectedLogin != null) SwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget(GITHUB_SETTINGS_BACKGROUND_CHECKS_TARGET),
            title = stringResource(R.string.github_account_background_checks),
            text = stringResource(R.string.github_account_background_checks_description),
            isChecked = backgroundChecks,
            onCheckedChange = { enabled ->
                backgroundChecks = enabled
                if (enabled) ThemeStoreAlertWorker.schedule(context.applicationContext)
            },
        )
        if (showAppInstallation && connectedLogin != null) OtherSettingsEntry(
            modifier = installationModifier.settingsSearchTarget(GITHUB_SETTINGS_APP_INSTALLATION_TARGET),
            title = stringResource(R.string.github_app_installation),
            text = stringResource(R.string.github_app_installation_description),
            icon = R.drawable.github_icon,
            isEnabled = !offline && !checkingFork,
            shimmer = shimmer,
            onClick = { showInstallationManagement = true },
        )
        if (awaiting) OtherSettingsEntry(
            title = stringResource(android.R.string.cancel),
            text = "",
            icon = R.drawable.github_icon,
            onClick = GitHubAccount::cancel,
            shimmer = shimmer,
        )
    }
    val title = stringResource(R.string.common_brand_github)
    if (horizontalPadding == null) {
        SettingsSectionCard(title = title, icon = R.drawable.github_icon, content = { content() })
    } else {
        SettingsSectionCard(title = title, icon = R.drawable.github_icon, horizontalPadding = horizontalPadding, content = { content() })
    }
    val userCode = code
    val installationPage = showLogin && pendingSetup != null && !offline
    val managementPage = showInstallationManagement && login != null && !offline
    val loginPage = showLogin && (userCode != null || checkingFork)
    if (installationPage || managementPage || loginPage) {
        if (showLogin && userCode != null) CopyGitHubDeviceCode(userCode)
        GitHubWebView(
            when {
                installationPage -> githubAppInstallationPage
                managementPage -> githubPersonalInstallationsPage
                else -> githubDevicePage
            },
            preparingInstallation = checkingFork,
            installationLogin = if (installationPage) pendingSetup?.login else null,
            onInstallationConfirmed = if (installationPage) { account ->
                showInstallationManagement = false
                showLogin = false
                if (account.equals(pendingSetup.login, ignoreCase = true)) {
                    if (GitHubAccount.completeSetup(context, pendingSetup)) {
                        Toaster.s(R.string.github_app_installation_confirmed)
                    }
                } else {
                    GitHubAccount.cancel()
                    Toaster.e(context.getString(R.string.github_app_installation_other_account, account))
                }
            } else null,
        ) {
            showInstallationManagement = false
            showLogin = false
            GitHubAccount.cancel()
        }
    }
    androidx.compose.runtime.LaunchedEffect(awaiting, checkingFork, pendingSetup) {
        if (!awaiting && !checkingFork && pendingSetup == null) showLogin = false
    }
}

@Composable
internal fun GitHubLoginWebView(code: String, dismiss: () -> Unit) {
    CopyGitHubDeviceCode(code)
    GitHubWebView(githubDevicePage, dismiss = dismiss)
}

@Composable
private fun CopyGitHubDeviceCode(code: String) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(code) {
        context.getSystemService(ClipboardManager::class.java)
            ?.let {
                it.setPrimaryClip(ClipData.newPlainText("GitHub", code))
                Toaster.s(R.string.github_account_code_copied)
            }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun GitHubWebView(
    url: String,
    preparingInstallation: Boolean = false,
    installationLogin: String? = null,
    onInstallationConfirmed: ((String) -> Unit)? = null,
    dismiss: () -> Unit,
) {
    val confirmation by androidx.compose.runtime.rememberUpdatedState(onInstallationConfirmed)
    val expectedInstallationLogin by androidx.compose.runtime.rememberUpdatedState(installationLogin)
    var waitingForNextPage by remember { mutableStateOf(false) }
    val waiting = waitingForNextPage || preparingInstallation
    var loaderTimedOut by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(waiting) {
        loaderTimedOut = false
        if (waiting) {
            delay(5_000)
            loaderTimedOut = true
        }
    }
    val showLoader = waiting && !loaderTimedOut
    val active = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        active.set(true)
        onDispose { active.set(false) }
    }
    CustomModalBottomSheet(
        showSheet = true,
        onDismissRequest = dismiss,
        containerColor = colorPalette().background0,
        contentColor = colorPalette().text,
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = uiRoundnessShape(),
        dragHandle = { MenuSheetDragHandle(minTouchHeight = 48.dp) },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (installationLogin != null) {
                Text(
                    stringResource(R.string.github_app_installation_instructions, installationLogin),
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    textAlign = TextAlign.Center,
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { webContext ->
                        AccountSheetWebView(webContext).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                private var checkedPersonalInstallation = false

                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    request.url.scheme != "https" || request.url.host != "github.com"

                                private fun checkDeviceConfirmation(view: WebView, pageUrl: String) {
                                    if (!active.get() || view.tag != githubDevicePage || view.url != pageUrl) return
                                    val page = android.net.Uri.parse(pageUrl)
                                    if (page.scheme != "https" || page.host != "github.com") return
                                    view.evaluateJavascript(
                                        "document.body?.innerText.includes('Your device is now connected.')",
                                    ) { confirmed ->
                                        if (active.get() && view.tag == githubDevicePage && view.url == pageUrl && confirmed == "true") {
                                            waitingForNextPage = true
                                        }
                                    }
                                }

                                override fun onPageCommitVisible(view: WebView, pageUrl: String) {
                                    if (!active.get() || view.url != pageUrl) return
                                    if (view.tag == githubDevicePage) checkDeviceConfirmation(view, pageUrl)
                                    else waitingForNextPage = false
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (active.get() && request.isForMainFrame && view.tag != githubDevicePage) {
                                        waitingForNextPage = false
                                    }
                                }

                                override fun onPageFinished(view: WebView, pageUrl: String?) {
                                    if (pageUrl == null) return
                                    checkDeviceConfirmation(view, pageUrl)
                                    if (confirmation == null) return
                                    if (isPersonalInstallationPage(pageUrl)) {
                                        checkConfiguredFork(view, pageUrl)
                                        return
                                    }
                                    val pageLocation = pageUrl.substringBefore('?').substringBefore('#').trimEnd('/')
                                    if (!checkedPersonalInstallation &&
                                        (pageLocation == githubAppInstallationPage || pageLocation == githubAppInstallationTargetPage) &&
                                        view.tag == githubAppInstallationPage
                                    ) {
                                        checkedPersonalInstallation = true
                                        checkExistingPersonalInstallation(view, pageUrl)
                                        return
                                    }
                                    view.evaluateJavascript(
                                        "Array.from(document.querySelectorAll('.flash, [role=status], [role=alert]')).map(e => e.textContent.replace(/\\s+/g, ' ').trim()).join(' ')",
                                    ) { notice ->
                                        if (!active.get() || view.url != pageUrl) return@evaluateJavascript
                                        confirmedGitHubInstallationAccount(pageUrl, notice.orEmpty())?.let { account ->
                                            if (active.compareAndSet(true, false)) confirmation?.invoke(account)
                                        }
                                    }
                                }

                                private fun checkExistingPersonalInstallation(view: WebView, pageUrl: String) {
                                    val expectedLogin = expectedInstallationLogin ?: return
                                    view.evaluateJavascript(
                                        """
                                        (() => {
                                            const login = document.querySelector('meta[name="user-login"]')?.content;
                                            if (!login || login.toLowerCase() !== ${JSONObject.quote(expectedLogin.lowercase())}) return null;
                                            return Array.from(document.querySelectorAll('a[href]')).find(link => {
                                                if (link.origin !== location.origin || !/^\/settings\/installations\/\d+\/?$/.test(link.pathname)) return false;
                                                const words = (link.innerText || '').toLowerCase().split(/\s+/);
                                                return words.includes(login.toLowerCase());
                                            })?.href ?? null;
                                        })()
                                        """.trimIndent(),
                                    ) { configureUrl ->
                                        if (!active.get() || view.url != pageUrl || expectedInstallationLogin != expectedLogin) {
                                            return@evaluateJavascript
                                        }
                                        val target = configureUrl.orEmpty().removeSurrounding("\"")
                                        if (isPersonalInstallationPage(target)) view.loadUrl(target)
                                    }
                                }

                                private fun checkConfiguredFork(view: WebView, pageUrl: String) {
                                    val login = expectedInstallationLogin ?: return
                                    view.evaluateJavascript(
                                        githubInstallationAccessScript(login),
                                    ) { configured ->
                                        if (view.url == pageUrl && expectedInstallationLogin == login &&
                                            confirmedGitHubInstallationAccess(pageUrl, login, configured.orEmpty()) != null &&
                                            active.compareAndSet(true, false)
                                        ) confirmation?.invoke(login)
                                    }
                                }
                            }
                        }
                    },
                    onRelease = { it.destroy() },
                    update = { view ->
                        if (view.tag != url) {
                            if (view.tag == githubDevicePage) waitingForNextPage = true
                            view.tag = url
                            view.loadUrl(url)
                        }
                        view.visibility = if (showLoader) View.INVISIBLE else View.VISIBLE
                    },
                )
                if (showLoader) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        InlineCircularLoader(color = colorPalette().accent)
                        Text(
                            stringResource(R.string.github_account_finishing_connection),
                            Modifier.padding(top = 12.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
