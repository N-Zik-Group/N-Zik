package app.n_zik.android.feature.settings.components.accounts.github

import java.util.concurrent.atomic.AtomicBoolean
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.json.JSONObject
import app.n_zik.android.R
import app.n_zik.android.design.glass.menu.CustomModalBottomSheet
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.settings.components.accounts.AccountSheetWebView

internal const val GITHUB_DEVICE_PAGE = "https://github.com/login/device"
internal const val GITHUB_PERSONAL_INSTALLATIONS_PAGE = "https://github.com/settings/installations"
internal const val GITHUB_APP_INSTALLATION_PAGE = "https://github.com/apps/n-zik-sign-in/installations/new"
private const val GITHUB_APP_INSTALLATION_TARGET_PAGE = "https://github.com/apps/n-zik-sign-in/installations/select_target"

@Composable
internal fun GitHubLoginWebView(code: String, dismiss: () -> Unit) {
    CopyGitHubDeviceCode(code)
    GitHubWebView(GITHUB_DEVICE_PAGE, dismiss = dismiss)
}

@Composable
internal fun CopyGitHubDeviceCode(code: String) {
    val context = LocalContext.current
    LaunchedEffect(code) {
        context.getSystemService(ClipboardManager::class.java)
            ?.let {
                it.setPrimaryClip(ClipData.newPlainText("GitHub", code))
                Toaster.s(R.string.github_account_code_copied)
            }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun GitHubWebView(
    url: String,
    preparingInstallation: Boolean = false,
    installationLogin: String? = null,
    onInstallationConfirmed: ((String) -> Unit)? = null,
    dismiss: () -> Unit,
) {
    val confirmation by rememberUpdatedState(onInstallationConfirmed)
    val expectedInstallationLogin by rememberUpdatedState(installationLogin)
    var waitingForNextPage by remember { mutableStateOf(false) }
    val waiting = waitingForNextPage || preparingInstallation
    var loaderTimedOut by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        loaderTimedOut = false
        if (waiting) {
            delay(5_000)
            loaderTimedOut = true
        }
    }
    val showLoader = waiting && !loaderTimedOut
    val active = remember { AtomicBoolean(true) }
    DisposableEffect(Unit) {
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
                                    if (!active.get() || view.tag != GITHUB_DEVICE_PAGE || view.url != pageUrl) return
                                    val page = Uri.parse(pageUrl)
                                    if (page.scheme != "https" || page.host != "github.com") return
                                    view.evaluateJavascript(
                                        "document.body?.innerText.includes('Your device is now connected.')",
                                    ) { confirmed ->
                                        if (active.get() && view.tag == GITHUB_DEVICE_PAGE && view.url == pageUrl && confirmed == "true") {
                                            waitingForNextPage = true
                                        }
                                    }
                                }

                                override fun onPageCommitVisible(view: WebView, pageUrl: String) {
                                    if (!active.get() || view.url != pageUrl) return
                                    if (view.tag == GITHUB_DEVICE_PAGE) checkDeviceConfirmation(view, pageUrl)
                                    else waitingForNextPage = false
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (active.get() && request.isForMainFrame && view.tag != GITHUB_DEVICE_PAGE) {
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
                                        (pageLocation == GITHUB_APP_INSTALLATION_PAGE || pageLocation == GITHUB_APP_INSTALLATION_TARGET_PAGE) &&
                                        view.tag == GITHUB_APP_INSTALLATION_PAGE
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
                            if (view.tag == GITHUB_DEVICE_PAGE) waitingForNextPage = true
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
