package app.n_zik.android.feature.settings.components.accounts.youtube

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MainApplication
import app.n_zik.android.MainApplication.CookieStatus
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.quickPicsDiscoverPageKey
import app.n_zik.android.data.settings.quickPicsHomePageKey
import app.n_zik.android.data.settings.quickPicsYtmQuickPicksKey
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytAccountChannelHandleKey
import app.n_zik.android.data.settings.ytAccountEmailKey
import app.n_zik.android.data.settings.ytAccountNameKey
import app.n_zik.android.data.settings.ytAccountThumbnailKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.sync.cancelAllSyncs
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.menu.CustomModalBottomSheet
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.stream.invalidateStreamSettings
import app.n_zik.android.integration.youtubelogin.YouTubeLogin
import app.n_zik.android.integration.youtubelogin.clearSavedYouTubeSession
import app.n_zik.android.integration.youtubelogin.isUsableYouTubeSession
import app.n_zik.android.integration.youtubelogin.isYouTubeLoginEnabled
import app.n_zik.android.integration.youtubelogin.removableYouTubeProfile
import app.n_zik.android.integration.youtubelogin.resetYouTubeSyncChoices
import app.n_zik.android.integration.youtubelogin.restoreVerifiedYouTubeLogin
import app.n_zik.android.integration.youtubelogin.supportsYouTubeBrowserProfiles
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
internal fun AccountsYouTubeCard(search: Search) {
    val context = LocalContext.current
    val requestPlayerRestart = settingsPlayerRestartRequest()
    val accountPreferences = remember(context, encryptedPreferencesUpdateTrigger) { context.encryptedPreferences }
    val cookie = accountPreferences.getString(ytCookieKey, null)
    val logoutDialog = remember(accountPreferences, cookie) { mutableStateOf(false) }
    var showLogoutDialog by logoutDialog
    val accountName = accountPreferences.getString(ytAccountNameKey, "").orEmpty()
    val accountEmail = accountPreferences.getString(ytAccountEmailKey, "").orEmpty()
    val accountChannelHandle = accountPreferences.getString(ytAccountChannelHandleKey, "").orEmpty()
    val accountThumbnail = accountPreferences.getString(ytAccountThumbnailKey, "").orEmpty()
    val hasSavedCookie = !cookie.isNullOrBlank()
    val cookieExpired by rememberPreference(ytCookieExpiredKey, false)
    val isLoggedIn = isUsableYouTubeSession(cookie, cookieExpired)

    AnimatedVisibility(
        visible = true,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            title = stringResource(R.string.settings_youtube_music_title),
            icon = R.drawable.ytmusic,
            content = {

                var isYouTubeLoginEnabled by key(encryptedPreferencesUpdateTrigger) {
                    rememberEncryptedPreference(enableYouTubeLoginKey, false)
                }
                var loginYouTube by remember { mutableStateOf(false) }
                var changingAccount by remember { mutableStateOf(false) }
                val binder = LocalPlayerServiceBinder.current

                if (search.matchesSetting(R.string.settings_youtube_login_enabled_label)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.youtube_music.enable_youtube_music_login"),
                        title = stringResource(R.string.settings_youtube_login_enabled_label),
                        text = stringResource(R.string.account_youtube_login_enabled_description),
                        isChecked = isYouTubeLoginEnabled,
                        onCheckedChange = {
                            isYouTubeLoginEnabled = it
                            if (it) restoreLoginPreferences(context)
                            else suspendYouTubeLogin(context, accountPreferences)
                            invalidateStreamSettings(binder)
                            requestPlayerRestart()
                        },
                        icon = R.drawable.ytmusic
                    )
                }

                val accountAction: @Composable () -> Unit = {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget(if (hasSavedCookie) "accounts.youtube_music.account_logoff" else "accounts.youtube_music.account_login"),
                        title = if (hasSavedCookie) stringResource(R.string.account_action_logout) else stringResource(R.string.account_action_login),
                        text = stringResource(R.string.account_youtube_login_description),
                        icon = if (hasSavedCookie) R.drawable.logout else R.drawable.person,
                        onClick = {
                            if (hasSavedCookie) {
                                showLogoutDialog = true
                            } else {
                                changingAccount = false
                                loginYouTube = true
                            }
                        }
                    )
                }
                if (!isYouTubeLoginEnabled && hasSavedCookie) accountAction()

                SettingsEntryVisibility(visible = isYouTubeLoginEnabled) {
                    Column {
                        YouTubeSessionSummary(
                            isLoggedIn = isLoggedIn,
                            hasSavedCookie = hasSavedCookie,
                            accountName = accountName,
                            accountEmail = accountEmail,
                            accountChannelHandle = accountChannelHandle,
                            accountThumbnail = accountThumbnail,
                        )

                        if (isYouTubeLoginEnabled) accountAction()

                        YouTubeChangeAccountEntry(search, hasSavedCookie) {
                            changingAccount = true
                            loginYouTube = true
                        }

                        CustomModalBottomSheet(
                            showSheet = loginYouTube,
                            onDismissRequest = {
                                loginYouTube = false
                            },
                            containerColor = colorPalette().background0,
                            contentColor = colorPalette().background0,
                            modifier = Modifier.fillMaxWidth().statusBarsPadding(),
                            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                            shape = uiRoundnessShape(),
                            dragHandle = {
                                MenuSheetDragHandle(minTouchHeight = 48.dp)
                            }
                        ) {
                            YouTubeLogin(
                                onLogin = {
                                    loginYouTube = false
                                    clearYouTubeSuggestions(context)
                                    context.preferences.restoreVerifiedYouTubeLogin()
                                    Toaster.i(context.getString(R.string.account_youtube_login_success))
                                },
                                onCancel = { loginYouTube = false },
                                changingAccount = changingAccount,
                                isActive = { loginYouTube },
                            )
                        }

                        if (isYouTubeLoginEnabled) {
                            AuthenticatedBrowseEntry(search, isLoggedIn) { disableYouTubeSync(context, accountPreferences) }
                        }
                        YtSearchAccountToggle(isYouTubeLoginEnabled = isYouTubeLoginEnabled, isLoggedIn = isLoggedIn, searchQuery = search.inputValue)

                    }
                }
            }
        )
    }

    YouTubeLogoutDialog(
        context = context,
        accountPreferences = accountPreferences,
        cookie = cookie,
        logoutDialog = logoutDialog,
        requestPlayerRestart = requestPlayerRestart,
    )
}

@AndroidOptIn(UnstableApi::class)
private fun disableYouTubeSync(context: Context, accountPreferences: SharedPreferences) {
    accountPreferences.edit { putBoolean(enableYouTubeSyncKey, false) }
    context.preferences.resetYouTubeSyncChoices()
    cancelAllSyncs()
    encryptedPreferencesUpdateTrigger++
}

@AndroidOptIn(UnstableApi::class)
private fun restoreLoginPreferences(context: Context) {
    encryptedPreferencesUpdateTrigger++
    val savedCookie = context.encryptedPreferences.getString(ytCookieKey, null)
    val expired = context.preferences.getBoolean(ytCookieExpiredKey, false)
    val canUseSession = isUsableYouTubeSession(savedCookie, expired)
    if (canUseSession) Store.initSession(context)
    applyUseLoginForSearch(context, isLoginEnabled = canUseSession)
    Innertube.useLoginForBrowse = canUseSession &&
        context.preferences.getBoolean(useLoginForBrowseKey, true)
    MainApplication.cookieStatus = when {
        canUseSession -> CookieStatus.VALID
        savedCookie.isNullOrBlank() -> CookieStatus.NOT_LOGGED_IN
        expired -> CookieStatus.EXPIRED
        else -> CookieStatus.INVALID
    }
}

@AndroidOptIn(UnstableApi::class)
private fun suspendYouTubeLogin(context: Context, accountPreferences: SharedPreferences) {
    // Keep the saved account available for reconnecting.
    Store.setSession(YouTubeSession(null, null, null, null))
    Innertube.useLoginForBrowse = false
    Innertube.useLoginForSearch = false
    MainApplication.cookieStatus = CookieStatus.NOT_LOGGED_IN
    disableYouTubeSync(context, accountPreferences)
    clearYouTubeSuggestions(context)
}

private fun clearYouTubeSuggestions(context: Context) {
    context.preferences.edit {
        remove(quickPicsHomePageKey)
        remove(quickPicsYtmQuickPicksKey)
        remove(quickPicsDiscoverPageKey)
    }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun YouTubeSessionSummary(
    isLoggedIn: Boolean,
    hasSavedCookie: Boolean,
    accountName: String,
    accountEmail: String,
    accountChannelHandle: String,
    accountThumbnail: String,
) {
    if (isLoggedIn) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .padding(start = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_account_information_label),
                    color = colorPalette().text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 5.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (accountThumbnail.isNotEmpty()) {
                        ImageCacheFactory.AsyncImage(
                            mediaArtwork = false,
                            shape = thumbnailShape(),
                            thumbnailUrl = accountThumbnail,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 5.dp, top = 8.dp, bottom = 8.dp)
                                .size(50.dp)
                                .clip(thumbnailShape())
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.person),
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 5.dp, top = 8.dp, bottom = 8.dp)
                                .size(50.dp)
                                .clip(thumbnailShape()),
                            tint = colorPalette().textSecondary
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = accountName,
                                color = colorPalette().text,
                                modifier = Modifier.padding(start = 5.dp),
                                style = typography().m
                            )
                            if (accountChannelHandle.isNotEmpty()) {
                                Text(
                                    text = accountChannelHandle,
                                    color = colorPalette().textSecondary,
                                    modifier = Modifier.padding(start = 5.dp),
                                    style = typography().xs
                                )
                            }
                            if (accountEmail.isNotEmpty()) {
                                Text(
                                    text = accountEmail,
                                    color = colorPalette().textSecondary,
                                    modifier = Modifier.padding(start = 5.dp),
                                    style = typography().xs
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (hasSavedCookie && !isLoggedIn) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.information),
                contentDescription = null,
                tint = colorPalette().textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.account_youtube_cookie_invalid),
                color = colorPalette().textSecondary,
                modifier = Modifier.padding(start = 8.dp),
                style = typography().xs
            )
        }
    }
}

@Composable
private fun YouTubeChangeAccountEntry(
    search: Search,
    hasSavedCookie: Boolean,
    onChange: () -> Unit,
) {
    val changeAccountLabel = stringResource(R.string.account_youtube_change_account)
    val changeAccountDescription = stringResource(R.string.account_youtube_change_account_description)
    if (hasSavedCookie && (search.inputValue.isBlank() ||
            changeAccountLabel.contains(search.inputValue, ignoreCase = true) ||
            changeAccountDescription.contains(search.inputValue, ignoreCase = true))
    ) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("accounts.youtube_music.change_account"),
            title = changeAccountLabel,
            text = changeAccountDescription,
            icon = R.drawable.person,
            onClick = onChange,
        )
    }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun AuthenticatedBrowseEntry(
    search: Search,
    isLoggedIn: Boolean,
    disableYouTubeSync: () -> Unit,
) {
    var useLoginForBrowse by rememberPreference(useLoginForBrowseKey, true)
    if (search.matchesSetting(R.string.settings_youtube_authenticated_browsing_label)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("accounts.youtube_music.login_for_browse"),
            title = stringResource(R.string.settings_youtube_authenticated_browsing_label),
            text = if (!isLoggedIn) stringResource(R.string.settings_youtube_connection_required_description) else stringResource(R.string.settings_youtube_authenticated_browsing_description),
            isChecked = isLoggedIn && useLoginForBrowse,
            enabled = isLoggedIn,
            onCheckedChange = updateBrowse@{
                if (!isLoggedIn) return@updateBrowse
                useLoginForBrowse = it
                Innertube.useLoginForBrowse = it
                if (!it) {
                    disableYouTubeSync()
                }
            },
            icon = R.drawable.person
        )
    }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun YouTubeLogoutDialog(
    context: Context,
    accountPreferences: SharedPreferences,
    cookie: String?,
    logoutDialog: MutableState<Boolean>,
    requestPlayerRestart: () -> Unit,
) {
    var showLogoutDialog by logoutDialog
    DialogPresence(visible = showLogoutDialog) {
        val removableProfile = remember(accountPreferences, cookie) {
            accountPreferences.removableYouTubeProfile(supportsYouTubeBrowserProfiles())
        }
        var forgetProfile by remember(showLogoutDialog, removableProfile) { mutableStateOf(false) }
        DefaultDialog(
            title = stringResource(R.string.account_action_logout),
            onDismiss = { showLogoutDialog = false },
            footer = {
                ButtonRow(listOf(
                    DialogButton(stringResource(R.string.common_action_cancel), { showLogoutDialog = false }),
                    DialogButton(stringResource(R.string.account_action_logout), primary = true, onClick = {
                        if (showLogoutDialog) {
                            showLogoutDialog = false
                            clearSavedYouTubeSession(accountPreferences, removableProfile.takeIf { forgetProfile })
                            MainApplication.cookieStatus = CookieStatus.NOT_LOGGED_IN
                            context.preferences.edit { remove(ytCookieExpiredKey) }
                            requestPlayerRestart()
                            Toaster.done()
                        }
                    })
                ))
            }
        ) {
            BasicText(
                text = stringResource(R.string.settings_youtube_logout_confirmation),
                style = typography().s.copy(color = colorPalette().text)
            )
            if (removableProfile != null) {
                OtherSwitchSettingEntry(
                    title = stringResource(R.string.settings_youtube_logout_forget),
                    text = stringResource(R.string.settings_youtube_logout_forget_description),
                    isChecked = forgetProfile,
                    onCheckedChange = { forgetProfile = it },
                    icon = R.drawable.logout
                )
            }
            if (!forgetProfile) {
                BasicText(
                    text = stringResource(R.string.settings_youtube_logout_browser_retained),
                    style = typography().s.copy(color = colorPalette().text),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}
