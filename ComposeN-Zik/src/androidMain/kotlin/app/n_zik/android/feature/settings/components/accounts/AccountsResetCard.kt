package app.n_zik.android.feature.settings.components.accounts

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.playback.services.streaming.clearStreamCaches
import app.n_zik.android.data.sync.cancelAllSyncs
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.isDiscordPresenceEnabledKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount

/** Disable account usage while retaining the saved sign-in, provider settings and sync cursors. */
internal fun applyAccountsDefaults(context: Context) {
    context.encryptedPreferences.edit {
        putBoolean(enableYouTubeLoginKey, false)
        putBoolean(enableYouTubeSyncKey, false)
        putBoolean(isDiscordPresenceEnabledKey, false)
        putBoolean(isLastfmScrobblingEnabledKey, false)
    }
    cancelAllSyncs()
    GitHubAccount.disableUsage(context)
    Innertube.useLoginForBrowse = false
    Innertube.useLoginForSearch = false
    if (Innertube.cookie != null) {
        // Drop the runtime session while keeping the saved account available for re-enabling.
        Store.setSession(YouTubeSession(null, null, null, null))
        clearStreamCaches()
    }
    MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
    encryptedPreferencesUpdateTrigger++
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
internal fun AccountsResetCard(search: Search) {
    val context = LocalContext.current
    val searchCtx_Reset = search.inputValue.isBlank() || stringResource(R.string.settings_reset).contains(search.inputValue, true) || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true)
    AnimatedVisibility(
        visible = searchCtx_Reset,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            title = stringResource(R.string.settings_reset),
            icon = R.drawable.refresh,
            content = {

                if (search.inputValue.isBlank() || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true) || stringResource(R.string.settings_reset).contains(search.inputValue, true)) {
                        SettingsResetEntry(
                            scopeLabel = R.string.settings_accounts_title,
                        modifier = Modifier.settingsSearchTarget("accounts.settings_reset.settings_reset"),
                            description = stringResource(R.string.settings_reset_account_usage_notice),
                            onReset = {
                            applyAccountsDefaults(context)
                            Toaster.done()
                        }
                    )
                }
            }
        )
    }
}
