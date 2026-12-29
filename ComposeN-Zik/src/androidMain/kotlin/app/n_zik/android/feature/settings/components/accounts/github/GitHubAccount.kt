package app.n_zik.android.feature.settings.components.accounts.github

import java.net.URI
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.settings.accounts.GitHubAccountStorage
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.creators.prepareCreatorThemeStoreFork

private const val clientId = "Ov23lidRTeOCWplQz9iZ"
internal const val GITHUB_SETTINGS_SIGN_IN_TARGET = "embedded.github.account_login"
internal const val GITHUB_BACKGROUND_CHECKS_KEY = "githubBackgroundAccountChecks"
private const val GITHUB_ACCOUNT_USAGE_ENABLED_KEY = "githubAccountUsageEnabled"
internal const val GITHUB_SETTINGS_BACKGROUND_CHECKS_TARGET = "embedded.github.background_checks"
internal const val GITHUB_SETTINGS_SIGN_OUT_TARGET = "embedded.github.account_logout"
internal const val GITHUB_SETTINGS_APP_INSTALLATION_TARGET = "embedded.github.app_installation"

internal fun githubSettingsSearchFallback(requestedTarget: String, targetAvailable: (String) -> Boolean): String? {
    if (requestedTarget != GITHUB_SETTINGS_SIGN_OUT_TARGET && requestedTarget != GITHUB_SETTINGS_APP_INSTALLATION_TARGET &&
        requestedTarget != GITHUB_SETTINGS_BACKGROUND_CHECKS_TARGET
    ) {
        return null
    }
    return GITHUB_SETTINGS_SIGN_IN_TARGET.takeIf(targetAvailable)
}

internal fun confirmedGitHubInstallationAccount(url: String, notice: String): String? {
    val location = runCatching { URI(url) }.getOrNull() ?: return null
    if (location.scheme != "https" || location.host != "github.com" ||
        !Regex("(?:/organizations/[A-Za-z0-9-]+)?/settings/installations/[0-9]+/?").matches(location.path.orEmpty())
    ) return null
    return Regex("Okay, N-Zik Sign In was installed on the @([A-Za-z0-9-]{1,39}) account[.]")
        .find(notice)?.groupValues?.get(1)
}

internal fun isPersonalInstallationPage(url: String): Boolean {
    val location = runCatching { URI(url) }.getOrNull() ?: return false
    return location.scheme == "https" && location.host == "github.com" &&
        Regex("/settings/installations/[0-9]+/?").matches(location.path.orEmpty())
}

/** Reads saved repository access, excluding an unsaved change to the installation form. */
internal fun githubInstallationAccessScript(expectedLogin: String): String = """
    (() => {
        const login = document.querySelector('meta[name="user-login"]')?.content?.toLowerCase();
        const main = document.querySelector('main') || document.body;
        const lines = main.innerText.toLowerCase().split(/\n/).map(line => line.trim());
        const allRepositories = Array.from(main.querySelectorAll('input[type="radio"][value="all"]'))
            .some(input => input.checked && input.defaultChecked);
        return {
            login: login || '',
            application: lines.includes('n-zik sign in'),
            fork: lines.includes(${JSONObject.quote(expectedLogin.lowercase() + "/n-zik-theme-store")}),
            allRepositories
        };
    })()
""".trimIndent()

internal fun confirmedGitHubInstallationAccess(url: String, expectedLogin: String, pageState: String): String? {
    if (!isPersonalInstallationPage(url)) return null
    val state = runCatching { JSONObject(pageState) }.getOrNull() ?: return null
    if (!state.optString("login").equals(expectedLogin, ignoreCase = true) || !state.optBoolean("application")) return null
    return expectedLogin.takeIf { state.optBoolean("fork") || state.optBoolean("allRepositories") }
}

internal fun nextGitHubPoll(interval: Int, error: String): Int? = when (error) {
    "authorization_pending" -> interval
    "slow_down" -> interval + 5
    else -> null
}

internal class GitHubPollSchedule(initialInterval: Int, now: Long) {
    private var interval = initialInterval.coerceAtLeast(5)
    var nextPollAt = now
        private set

    fun retry(error: String, startedAt: Long, elapsed: () -> Long) {
        interval = checkNotNull(nextGitHubPoll(interval, error))
        val intervalStart = if (error == "slow_down") elapsed() else startedAt
        nextPollAt = intervalStart + interval * 1000L
    }
}

internal class GitHubInstallationSetup(
    private val scope: CoroutineScope,
    private val prepareFork: suspend (GitHubAccount.SetupSession) -> Unit,
    private val onFailure: (Exception) -> Unit,
) {
    internal data class State(val preparing: Boolean = false, val session: GitHubAccount.SetupSession? = null)

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()
    private var preparation: Job? = null
    private var generation = 0L

    fun prepare(session: GitHubAccount.SetupSession) {
        cancel()
        val operation = generation
        mutableState.value = State(preparing = true)
        preparation = scope.launch {
            try {
                prepareFork(session)
                currentCoroutineContext().ensureActive()
                if (generation == operation) mutableState.value = State(session = session)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == operation) {
                    mutableState.value = State()
                    onFailure(error)
                }
            } finally {
                if (generation == operation) preparation = null
            }
        }
    }

    fun consume(session: GitHubAccount.SetupSession): Boolean {
        if (state.value.session !== session) return false
        cancel()
        return true
    }

    fun cancel() {
        generation++
        preparation?.cancel()
        preparation = null
        mutableState.value = State()
    }
}

internal object GitHubAccount {
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)
    private var attempt: Job? = null
    val installation = GitHubInstallationSetup(
        scope,
        prepareFork = { prepareCreatorThemeStoreFork(it.id, it.login, it.token) },
        onFailure = {
            Timber.tag("GitHubAccount").w(it, "Could not prepare Theme Store fork")
            Toaster.e(R.string.github_app_installation_fork_lookup_failed)
        },
    )
    val login = MutableStateFlow<String?>(null)
    private val mutableSavedLogin = MutableStateFlow<String?>(null)
    val savedLogin = mutableSavedLogin.asStateFlow()
    val awaiting = MutableStateFlow(false)
    val code = MutableStateFlow<String?>(null)
    val publicationAuthorization = GitHubPublicationAuthorization()
    private var accountStorage: Pair<Context, GitHubAccountStorage>? = null

    @Synchronized
    private fun storage(context: Context): GitHubAccountStorage {
        val app = context.applicationContext
        accountStorage?.let { (owner, storage) -> if (owner === app) return storage }
        return GitHubAccountStorage(
            activeProfile = { getActiveProfile(app) },
            identityStore = { app.getSharedPreferences("github_account_profile_$it", Context.MODE_PRIVATE) },
            encryptedStore = { profile -> profileSecurePrefs(app, profile) },
            legacyIdentityStore = app.getSharedPreferences("github_account", Context.MODE_PRIVATE),
        ).also { accountStorage = app to it }
    }

    fun tokenFor(context: Context, id: Long): String? =
        if (usageEnabled(context)) storage(context).tokenFor(id) else null
    fun clearPublicationToken(context: Context) = storage(context).clearPublicationToken()
    fun requireWorkflowAuthorization(context: Context) = storage(context).requireWorkflow()
    fun userId(context: Context): Long? = if (usageEnabled(context)) storage(context).userId() else null
    fun accountLogin(context: Context): String? = if (usageEnabled(context)) storage(context).login() else null
    private fun usageEnabled(context: Context): Boolean =
        context.preferences.getBoolean(GITHUB_ACCOUNT_USAGE_ENABLED_KEY, true)

    fun backgroundChecksEnabled(context: Context): Boolean =
        usageEnabled(context) && context.preferences.getBoolean(GITHUB_BACKGROUND_CHECKS_KEY, true)

    fun read(context: Context) {
        val saved = storage(context).login()
        login.value = saved.takeIf { usageEnabled(context) }
        mutableSavedLogin.value = saved
    }

    @Synchronized
    internal fun disableUsage(context: Context) {
        cancel()
        context.preferences.edit().putBoolean(GITHUB_ACCOUNT_USAGE_ENABLED_KEY, false).apply()
        read(context)
    }

    @Synchronized
    internal fun resumeSavedAccount(context: Context): Boolean {
        if (usageEnabled(context) || storage(context).login() == null) return false
        context.preferences.edit().putBoolean(GITHUB_ACCOUNT_USAGE_ENABLED_KEY, true).apply()
        read(context)
        return login.value != null
    }

    fun restoreIdentity(context: Context, identity: String, profile: String = getActiveProfile(context)) {
        if (getActiveProfile(context) == profile) cancel()
        storage(context).restoreIdentity(identity, profile)
        if (getActiveProfile(context) == profile) read(context)
    }

    internal class SetupSession(val id: Long, val login: String, val token: String, val expires: Long, val profile: String = "default")

    fun start(context: Context, expectedId: Long? = null) =
        authorize(context, expectedId, onSetup = null)

    fun startSetup(context: Context) =
        authorize(context, expectedId = null, onSetup = installation::prepare)

    @Synchronized
    fun startPublicationAuthorization(context: Context, expectedId: Long?): String? {
        if (!canAuthorize(context)) return null
        val key = publicationAuthorization.begin(getActiveProfile(context))
        authorize(context, expectedId, onSetup = null, publicationRequest = key)
        return key
    }

    private fun canAuthorize(context: Context): Boolean =
        !awaiting.value && !installation.state.value.preparing && installation.state.value.session == null &&
            !OfflineMode.enabled(context)

    @Synchronized
    private fun authorize(
        context: Context,
        expectedId: Long?,
        onSetup: ((SetupSession) -> Unit)?,
        publicationRequest: String? = null,
    ) {
        if (!canAuthorize(context)) return
        val app = context.applicationContext
        val profileId = getActiveProfile(app)
        val needsWorkflow = (expectedId ?: userId(app))?.let { storage(app).needsWorkflow(it) } == true
        val requestedScopes = if (needsWorkflow) "public_repo workflow" else "public_repo"
        awaiting.value = true
        attempt = scope.launch {
            try {
                val device = withContext(NzikDispatchers.DATA) {
                    request("https://github.com/login/device/code", mapOf("client_id" to clientId, "scope" to requestedScopes))
                }
                val userCode = device.getString("user_code")
                check(userCode.matches(Regex("[A-Z0-9]{4}-[A-Z0-9]{4}")))
                val deviceCode = device.getString("device_code")
                val deadline = SystemClock.elapsedRealtime() + device.getInt("expires_in") * 1000L
                val schedule = GitHubPollSchedule(device.optInt("interval", 5), SystemClock.elapsedRealtime())
                code.value = userCode
                val result = pollAuthorization(app, profileId, deviceCode, deadline, schedule)
                completeAuthorization(app, profileId, result, expectedId, needsWorkflow, onSetup, publicationRequest)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toaster.e(R.string.github_account_login_failed)
            } finally {
                code.value = null
                awaiting.value = false
                publicationRequest?.let(publicationAuthorization::finish)
            }
        }
    }

    private suspend fun pollAuthorization(
        app: Context,
        profileId: String,
        deviceCode: String,
        deadline: Long,
        schedule: GitHubPollSchedule,
    ): JSONObject {
        var result: JSONObject
        do {
            delay((schedule.nextPollAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            check(SystemClock.elapsedRealtime() < deadline && !OfflineMode.enabled(app) && getActiveProfile(app) == profileId)
            val pollStartedAt = SystemClock.elapsedRealtime()
            result = withContext(NzikDispatchers.DATA) {
                request("https://github.com/login/oauth/access_token", mapOf(
                    "client_id" to clientId,
                    "device_code" to deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                ))
            }
            val token = result.optString("access_token")
            if (token.isEmpty()) {
                schedule.retry(result.optString("error"), pollStartedAt, SystemClock::elapsedRealtime)
            }
        } while (token.isEmpty())
        return result
    }

    private suspend fun completeAuthorization(
        app: Context,
        profileId: String,
        result: JSONObject,
        expectedId: Long?,
        needsWorkflow: Boolean,
        onSetup: ((SetupSession) -> Unit)?,
        publicationRequest: String?,
    ) {
        val token = result.optString("access_token")
        // The browser has served its purpose once GitHub returns a token.
        if (onSetup == null) code.value = null
        val profile = withContext(NzikDispatchers.DATA) {
            request("https://api.github.com/user", token = token)
        }
        val id = profile.getLong("id")
        if (expectedId != null && expectedId != id) {
            Toaster.e(R.string.theme_store_creator_publisher_account)
            return
        }
        val grantedScopes = result.optString("scope").split(',').map(String::trim)
        check("public_repo" in grantedScopes && (!needsWorkflow || "workflow" in grantedScopes))
        val handle = profile.getString("login")
        check(id > 0 && handle.matches(Regex("[A-Za-z0-9-]{1,39}")))
        val blockedMessage = githubContributionBlock(id)
        check(getActiveProfile(app) == profileId)
        if (blockedMessage != null) {
            disconnect(app)
            Toaster.e(blockedMessage, Toast.LENGTH_LONG)
            return
        }
        val expiresIn = result.optLong("expires_in", 0)
        val expires = if (expiresIn > 0) System.currentTimeMillis() + expiresIn * 1000L else Long.MAX_VALUE
        currentCoroutineContext().ensureActive()
        check(getActiveProfile(app) == profileId)
        val session = SetupSession(id, handle, token, expires, profileId)
        publishAuthorization(app, session, onSetup, publicationRequest)
    }

    private suspend fun publishAuthorization(
        app: Context,
        session: SetupSession,
        onSetup: ((SetupSession) -> Unit)?,
        publicationRequest: String?,
    ) {
        val profileId = session.profile
        val authorizationJob = checkNotNull(currentCoroutineContext()[Job])
        if (onSetup != null) {
            synchronized(this@GitHubAccount) {
                if (authorizationJob.isActive && getActiveProfile(app) == profileId) onSetup(session)
            }
        } else {
            if (!saveAuthorizedSession(app, session, authorizationJob)) {
                if (authorizationJob.isActive && getActiveProfile(app) == profileId) {
                    Toaster.e(R.string.github_account_login_failed)
                }
                return
            }
            Toaster.s(R.string.github_account_connected)
            publicationRequest?.let { publicationAuthorization.authorize(it, profileId) }
        }
    }

    @Synchronized
    fun completeSetup(context: Context, session: SetupSession): Boolean {
        if (!installation.consume(session) || getActiveProfile(context) != session.profile) return false
        val saved = saveSession(context.applicationContext, session)
        if (!saved) Toaster.e(R.string.github_account_login_failed)
        return saved
    }

    // Share the reset and cancellation lock so they can invalidate an in-flight authorization.
    @Synchronized
    internal fun saveAuthorizedSession(context: Context, session: SetupSession, authorizationJob: Job): Boolean =
        authorizationJob.isActive && saveSession(context, session)

    private fun saveSession(context: Context, session: SetupSession): Boolean {
        if (getActiveProfile(context) != session.profile ||
            !storage(context).save(session.id, session.login, session.token, session.expires, session.profile) ||
            getActiveProfile(context) != session.profile
        ) return false

        profileDataPrefs(context, session.profile).edit().putBoolean(GITHUB_ACCOUNT_USAGE_ENABLED_KEY, true).apply()
        read(context)
        return true
    }

    @Synchronized
    fun cancel() {
        attempt?.cancel()
        installation.cancel()
        publicationAuthorization.cancel()
    }

    @Synchronized
    fun disconnect(context: Context) {
        cancel()
        storage(context).disconnect()
        read(context)
    }

    private fun request(url: String, form: Map<String, String>? = null, token: String? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "N-Zik Sign In")
            token?.let { connection.setRequestProperty("Authorization", "Bearer " + it) }
            if (form != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                val payload = form.entries.joinToString("&") { (key, value) -> key + "=" + URLEncoder.encode(value, "UTF-8") }
                connection.outputStream.use { it.write(payload.toByteArray()) }
            }
            check(connection.responseCode == 200)
            return connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        } finally {
            connection.disconnect()
        }
    }
}
