package app.n_zik.android.feature.settings.components.accounts.github

import android.R as AndroidR
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import app.n_zik.android.R
import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.ThemeStoreAlertWorker
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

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
    LaunchedEffect(context, login, offline, backgroundChecks) {
        checkGitHubAccount(context, offline) { backgroundChecks }
    }
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var showInstallationManagement by rememberSaveable { mutableStateOf(false) }
    val installationState by GitHubAccount.installation.state.collectAsStateWithLifecycle()
    val pendingSetup = installationState.session
    val checkingFork = installationState.preparing
    LaunchedEffect(context) { GitHubAccount.read(context) }
    val content: @Composable () -> Unit = {
        GitHubLoginEntry(login, code, offline, awaiting, shimmer) {
            when {
                login != null -> {
                    showInstallationManagement = false
                    GitHubAccount.disconnect(context)
                }
                GitHubAccount.resumeSavedAccount(context) -> Unit
                else -> {
                    showLogin = true
                    if (!awaiting) {
                        if (showAppInstallation) GitHubAccount.startSetup(context) else GitHubAccount.start(context)
                    }
                }
            }
        }
        GitHubAccountOptions(
            context = context,
            connectedLogin = login,
            saved = savedLogin,
            backgroundChecks = backgroundChecks,
            onBackgroundChecks = { backgroundChecks = it },
            showAppInstallation = showAppInstallation,
            installationModifier = installationModifier,
            onManage = { showInstallationManagement = true },
            checkingFork = checkingFork,
            offline = offline,
            awaiting = awaiting,
            shimmer = shimmer,
        )
    }
    val title = stringResource(R.string.common_brand_github)
    if (horizontalPadding == null) {
        SettingsSectionCard(title = title, icon = R.drawable.github_icon, content = { content() })
    } else {
        SettingsSectionCard(title = title, icon = R.drawable.github_icon, horizontalPadding = horizontalPadding, content = { content() })
    }
    GitHubAccountPages(
        context = context,
        code = code,
        showLogin = showLogin,
        pendingSetup = pendingSetup,
        managementPage = showInstallationManagement && login != null && !offline,
        checkingFork = checkingFork,
        offline = offline,
        close = {
            showInstallationManagement = false
            showLogin = false
        },
    )
    LaunchedEffect(awaiting, checkingFork, pendingSetup) {
        if (!awaiting && !checkingFork && pendingSetup == null) showLogin = false
    }
}

private suspend fun checkGitHubAccount(
    context: Context,
    offline: Boolean,
    backgroundChecks: () -> Boolean,
) {
    val id = GitHubAccount.userId(context) ?: return
    if (!offline && backgroundChecks()) {
        try {
            val message = githubContributionBlock(id)
            if (message != null && GitHubAccount.backgroundChecksEnabled(context) && GitHubAccount.userId(context) == id) {
                GitHubAccount.disconnect(context)
                Toaster.e(message, Toast.LENGTH_LONG)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Publication and new connections check the policy independently.
        }
    }
}

@Composable
private fun GitHubLoginEntry(
    login: String?,
    code: String?,
    offline: Boolean,
    awaiting: Boolean,
    shimmer: Boolean,
    onClick: () -> Unit,
) {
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
        onClick = onClick,
    )
}

@Composable
private fun GitHubAccountOptions(
    context: Context,
    connectedLogin: String?,
    saved: String?,
    backgroundChecks: Boolean,
    onBackgroundChecks: (Boolean) -> Unit,
    showAppInstallation: Boolean,
    installationModifier: Modifier,
    onManage: () -> Unit,
    checkingFork: Boolean,
    offline: Boolean,
    awaiting: Boolean,
    shimmer: Boolean,
) {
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
            onBackgroundChecks(enabled)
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
        onClick = onManage,
    )
    if (awaiting) OtherSettingsEntry(
        title = stringResource(AndroidR.string.cancel),
        text = "",
        icon = R.drawable.github_icon,
        onClick = GitHubAccount::cancel,
        shimmer = shimmer,
    )
}

@Composable
private fun GitHubAccountPages(
    context: Context,
    code: String?,
    showLogin: Boolean,
    pendingSetup: GitHubAccount.SetupSession?,
    managementPage: Boolean,
    checkingFork: Boolean,
    offline: Boolean,
    close: () -> Unit,
) {
    val userCode = code
    val installationPage = showLogin && pendingSetup != null && !offline
    val loginPage = showLogin && (userCode != null || checkingFork)
    if (installationPage || managementPage || loginPage) {
        if (showLogin && userCode != null) CopyGitHubDeviceCode(userCode)
        GitHubWebView(
            when {
                installationPage -> GITHUB_APP_INSTALLATION_PAGE
                managementPage -> GITHUB_PERSONAL_INSTALLATIONS_PAGE
                else -> GITHUB_DEVICE_PAGE
            },
            preparingInstallation = checkingFork,
            installationLogin = if (installationPage) pendingSetup?.login else null,
            onInstallationConfirmed = if (installationPage) { account ->
                close()
                finishGitHubInstallation(context, pendingSetup, account)
            } else null,
        ) {
            close()
            GitHubAccount.cancel()
        }
    }
}

private fun finishGitHubInstallation(
    context: Context,
    pendingSetup: GitHubAccount.SetupSession,
    account: String,
) {
    if (account.equals(pendingSetup.login, ignoreCase = true)) {
        if (GitHubAccount.completeSetup(context, pendingSetup)) {
            Toaster.s(R.string.github_app_installation_confirmed)
        }
    } else {
        GitHubAccount.cancel()
        Toaster.e(context.getString(R.string.github_app_installation_other_account, account))
    }
}
