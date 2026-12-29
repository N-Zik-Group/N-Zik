package app.n_zik.android.integration.youtubelogin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.feature.settings.components.accounts.AccountSheetWebView
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeAccountDetails
import app.n_zik.innertube.session.YouTubeChannel
import app.n_zik.innertube.session.YouTubeSession

internal const val GOOGLE_SIGN_IN =
    "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"
internal const val ADD_GOOGLE_ACCOUNT =
    "https://accounts.google.com/AddSession?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com"
private const val VERIFY_TIMEOUT = 20_000L
private const val GOOGLE_ORIGIN = "https://accounts.google.com/"

private class WebLoginAttempt {
    val page = YouTubeLoginPageGate()
    var operation: Job? = null
    var navigationTimeout: Job? = null
    var pendingChannel: YouTubeChannel? = null

    fun invalidatePage() {
        page.invalidate()
        operation?.cancel()
        operation = null
    }

    fun stop() {
        invalidatePage()
        navigationTimeout?.cancel()
        navigationTimeout = null
        pendingChannel = null
    }
}

internal class ChannelSelection(
    val session: YouTubeSession,
    val pageUrl: String,
    val revision: Long,
    val channels: List<YouTubeChannel>,
)

/** One open sheet owns one browser, its pending choice and the revision of the captured page. */
internal class YouTubeLoginFlow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val changingAccount: Boolean,
    private val login: (String) -> Unit,
    private val cancel: () -> Unit,
    private val sheetIsActive: () -> Boolean,
) {
    private val prefs = context.encryptedPreferences
    private val profile = getActiveProfile(context)
    private val attempt = WebLoginAttempt()
    val offeredPage get() = attempt.page.offeredPage
    val supportsBrowserProfiles = supportsYouTubeBrowserProfiles()
    private val initialUrl = if (changingAccount) MUSIC_HOME else GOOGLE_SIGN_IN
    var stage by mutableStateOf(LoginStage.Browser)
        private set
    var browser by mutableStateOf<WebView?>(null)
        private set
    var selection by mutableStateOf<ChannelSelection?>(null)
        private set
    var selected by mutableStateOf<YouTubeChannel?>(null)
        private set
    var devicePromptUrl by mutableStateOf<String?>(null)
        private set
    var resumedGoogleSession by mutableStateOf(false)
        private set
    var knownAccounts by mutableStateOf(readYouTubeBrowserAccounts(prefs))
        private set
    var webProfileName by mutableStateOf(
        readActiveYouTubeBrowserAccount(prefs)?.takeIf { supportsBrowserProfiles }
            ?: newYouTubeBrowserProfileName().takeIf {
                supportsBrowserProfiles && prefs.readYouTubeSession().cookie == null
            },
    )
        private set
    private var browserStartUrl = initialUrl
    private var pendingSavedChannel: YouTubeBrowserChannel? = null
    private var googleSessionBeforePrompt = emptyMap<String, String>()

    private fun fail() {
        attempt.stop()
        selection = null
        selected = null
        stage = LoginStage.Failed
    }

    private fun isCurrent(view: WebView, url: String, revision: Long): Boolean {
        if (!sheetIsActive() || browser !== view || !attempt.page.isCurrent(revision) ||
            stage == LoginStage.Finished
        ) return false
        if (view.url == url && getActiveProfile(context) == profile && context.encryptedPreferences === prefs) return true
        fail()
        return false
    }

    private fun open(view: WebView, url: String, channel: YouTubeChannel? = null) {
        attempt.stop()
        devicePromptUrl = null
        val cookies = view.youtubeLoginCookieManager()
        googleSessionBeforePrompt = googleSessionCookies(cookies.getCookie(GOOGLE_ORIGIN))
        attempt.pendingChannel = channel
        selection = null
        selected = null
        stage = if (isYouTubeMusicPage(url) || channel != null) LoginStage.Opening else LoginStage.Browser
        attempt.navigationTimeout = scope.launch(NzikDispatchers.UI) {
            delay(VERIFY_TIMEOUT)
            if (stage == LoginStage.Opening || attempt.pendingChannel != null) fail()
        }
        view.loadUrl(url)
    }

    fun openBrowserAccount(profileName: String?, url: String, channel: YouTubeBrowserChannel? = null) {
        pendingSavedChannel = channel
        resumedGoogleSession = false
        if (profileName == webProfileName) {
            browser?.let { open(it, url) }
            return
        }
        attempt.stop()
        devicePromptUrl = null
        selection = null
        selected = null
        stage = LoginStage.Browser
        browserStartUrl = url
        webProfileName = profileName
    }

    fun signOutBrowserAccount(profileName: String) {
        if (profileName == webProfileName) attempt.stop()
        clearYouTubeBrowserProfile(profileName)
        if (profileName == readActiveYouTubeBrowserAccount(prefs)) clearSavedYouTubeSession(prefs)
        removeYouTubeBrowserAccount(prefs, profileName)
        knownAccounts = knownAccounts.filter { it.profileName != profileName }
        if (profileName == webProfileName) {
            val fallback = knownAccounts.firstOrNull()
            if (fallback == null) openBrowserAccount(newYouTubeBrowserProfileName(), GOOGLE_SIGN_IN)
            else openBrowserAccount(fallback.profileName, MUSIC_HOME)
        }
    }

    fun close() {
        attempt.stop()
        stage = LoginStage.Finished
        browser?.stopLoading()
        cancel()
    }

    fun retry() {
        browser?.let { open(it, initialUrl) }
    }

    private suspend fun validate(
        session: YouTubeSession,
        channel: YouTubeChannel?,
        freshlyCaptured: Boolean,
        current: () -> Boolean,
    ): Boolean {
        val details = withTimeoutOrNull(VERIFY_TIMEOUT) {
            verifyYouTubeChoice(
                session, channel, freshlyCaptured, current,
                fetchAccount = Innertube::verifyYouTubeSession,
                fetchChoices = Innertube::discoverYouTubeChannels,
            )
        } ?: return false
        return saveIfCurrent(session, channel, details, current)
    }

    private suspend fun saveIfCurrent(
        session: YouTubeSession,
        channel: YouTubeChannel?,
        details: YouTubeAccountDetails,
        current: () -> Boolean,
    ): Boolean {
        val cookie = session.cookie ?: return false
        val view = browser ?: return false
        val url = view.url ?: return false
        val cookies = view.youtubeLoginCookieManager()
        if (!current() || cookies.getCookie(url) != cookie) return false
        val account = details.info
        val email = account.email ?: channel?.email ?: fetchEmail(session, details)
        if (!current() || cookies.getCookie(url) != cookie) return false
        saveVerifiedYouTubeSession(prefs, session, account.copy(email = email), webProfileName, knownAccounts)
        stage = LoginStage.Finished
        browser?.stopLoading()
        login(cookie)
        return true
    }

    private suspend fun fetchEmail(session: YouTubeSession, details: YouTubeAccountDetails): String? =
        withTimeoutOrNull(3_000) {
            try {
                Innertube.fetchYouTubeChannelEmail(session, details)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    fun select(view: WebView, source: ChannelSelection, channel: YouTubeChannel) {
        val current = { isCurrent(view, source.pageUrl, source.revision) }
        if (!current()) {
            fail()
            return
        }
        stage = LoginStage.Verifying
        attempt.operation = scope.launch(NzikDispatchers.UI) {
            val session = channel.currentOrDirectSession(source.session)
            val validated = try {
                session != null && validate(session, channel, session == source.session, current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!validated && current()) {
                val url = channel.navigationUrl()
                if (url != null) open(view, url, channel) else fail()
            }
        }
    }

    private fun observeNavigation(url: String?) {
        if (!attempt.page.observe(url)) return
        attempt.operation?.cancel()
        attempt.operation = null
        selection = null
        selected = null
        if (stage != LoginStage.Failed && stage != LoginStage.Finished) stage = LoginStage.Browser
    }

    fun completeSignIn(view: WebView, eventUrl: String?, offered: YouTubeLoginPage? = null) {
        if (browser !== view || !sheetIsActive() || attempt.operation?.isActive == true ||
            !stage.canComplete
        ) return
        val page = attempt.page.claim(eventUrl, view.url, offered) ?: return
        val url = page.url
        val revision = page.revision
        if (!isCurrent(view, url, revision)) return
        val channel = attempt.pendingChannel
        val current = { isCurrent(view, url, revision) }
        attempt.navigationTimeout?.cancel()
        stage = if (channel == null) LoginStage.Discovering else LoginStage.Verifying
        attempt.operation = scope.launch(NzikDispatchers.UI) {
            try {
                capture(view, page, channel, current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) fail()
            }
        }
    }

    private suspend fun capture(
        view: WebView,
        page: YouTubeLoginPage,
        channel: YouTubeChannel?,
        current: () -> Boolean,
    ) {
        val session = view.captureYouTubeSession(page.url, current)
        if (!current()) return
        if (session == null) {
            fail()
            return
        }
        if (channel != null) {
            if (!validate(session, channel, true, current) && current()) fail()
            return
        }
        discover(view, page, session, current)
    }

    private suspend fun discover(
        view: WebView,
        page: YouTubeLoginPage,
        session: YouTubeSession,
        current: () -> Boolean,
    ) {
        val discovered = withTimeoutOrNull(VERIFY_TIMEOUT) {
            Innertube.discoverYouTubeChannels(session)
        }
        if (!current()) return
        if (discovered == null) {
            fail()
            return
        }
        val choices = selectableYouTubeChannels(discovered, session)
        when {
            choices.size > 1 || (changingAccount && choices.size == 1) -> {
                val discoveredChannels = withChannelEmails(session, choices)
                if (current()) offerChannels(view, page, session, discoveredChannels)
            }
            choices.size == 1 -> {
                knownAccounts = rememberYouTubeBrowserAccount(prefs, webProfileName, choices)
                select(view, ChannelSelection(session, page.url, page.revision, choices), choices.single())
            }
            changingAccount -> fail()
            !validate(session, null, true, current) && current() -> fail()
        }
    }

    private suspend fun withChannelEmails(session: YouTubeSession, choices: List<YouTubeChannel>): List<YouTubeChannel> =
        withTimeoutOrNull(3_000) {
            try {
                Innertube.fetchYouTubeChannelEmails(session, choices)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } ?: choices

    private fun offerChannels(
        view: WebView,
        page: YouTubeLoginPage,
        session: YouTubeSession,
        discoveredChannels: List<YouTubeChannel>,
    ) {
        knownAccounts = rememberYouTubeBrowserAccount(prefs, webProfileName, discoveredChannels)
        val channels = knownAccounts.uniqueDiscoveredChannels(webProfileName, discoveredChannels)
        val source = ChannelSelection(session, page.url, page.revision, channels)
        selection = source
        val requested = pendingSavedChannel
        pendingSavedChannel = null
        val matchingChoice = requested?.let { saved -> channels.firstOrNull(saved::matches) }
        if (matchingChoice != null) {
            select(view, source, matchingChoice)
            return
        }
        val storedSession = prefs.readYouTubeSession()
        selected = channels.firstOrNull {
            webProfileName == readActiveYouTubeBrowserAccount(prefs) &&
                it.matchesStoredSession(storedSession)
        }
            ?: channels.firstOrNull { it.selected } ?: channels.firstOrNull()
        stage = LoginStage.Selecting
    }

    suspend fun watchDevicePrompt() {
        val view = browser ?: return
        val promptUrl = devicePromptUrl ?: return
        if (stage != LoginStage.Browser || resumedGoogleSession) return
        val cookies = view.youtubeLoginCookieManager()
        while (waitingForPrompt(promptUrl)) {
            delay(1_000)
            if (view.url != promptUrl) continue
            val current = googleSessionCookies(cookies.getCookie(GOOGLE_ORIGIN))
            if (!sheetIsActive() || view.url != promptUrl || stage != LoginStage.Browser) break
            if (hasNewGoogleSession(googleSessionBeforePrompt, current)) {
                resumedGoogleSession = true
                open(view, GOOGLE_SIGN_IN, attempt.pendingChannel)
                break
            }
        }
    }

    private fun waitingForPrompt(url: String): Boolean =
        sheetIsActive() && stage == LoginStage.Browser && devicePromptUrl == url

    fun release(view: WebView) {
        if (browser === view) {
            attempt.stop()
            browser = null
        }
        view.stopLoading()
        view.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createBrowser(viewContext: Context, boundProfileName: String?): WebView =
        AccountSheetWebView(viewContext).apply {
            setYouTubeBrowserProfile(boundProfileName)
            browser = this
            // Google checks its YouTube sign-in session across origins.
            youtubeLoginCookieManager().setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
            }
            webViewClient = loginClient()
            open(this, browserStartUrl)
        }

    private fun loginClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame && !isYouTubeLoginPage(request.url.toString())

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (browser !== view) return
            attempt.invalidatePage()
            attempt.page.observe(url)
            devicePromptUrl = url?.takeIf(::isGoogleDevicePrompt)
            stage = stage.onNavigation(url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (browser !== view) return
            observeNavigation(url)
            devicePromptUrl = url?.takeIf(::isGoogleDevicePrompt)
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            if (browser === view && view.url == url) observeNavigation(url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            completeSignIn(view, url)
        }

        private fun handlePageError(view: WebView, request: WebResourceRequest) {
            if (browser === view && request.isForMainFrame && view.url == request.url.toString() &&
                stage != LoginStage.Finished
            ) fail()
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) = handlePageError(view, request)

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse,
        ) = handlePageError(view, request)
    }
}
