package app.n_zik.android.feature.onboarding.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.glass.menu.CustomModalBottomSheet
import app.n_zik.android.design.glass.menu.SampledMenuSheet
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.feature.settings.components.accounts.LastFmLoginContent
import app.n_zik.android.feature.settings.components.accounts.isYouTubeLoggedIn
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.ytAccountName
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.discord.DiscordLoginAndGetToken
import app.n_zik.android.integration.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.integration.lastfm.lastfmUsernameKey
import app.n_zik.android.integration.youtubelogin.YouTubeLogin
import app.n_zik.android.integration.youtubelogin.clearSavedYouTubeSession
import app.n_zik.android.integration.youtubelogin.restoreVerifiedYouTubeLogin
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.discordAvatarKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.lastfm.LastFm

/** First-composition behavior of the accounts step, as a pure mapping (unit-tested in [OnboardingAccountsStepActionTest]). */
enum class OnboardingAccountsStepAction {
    /** Show the step as usual. */
    SHOW,

    /** Auto-advance: all three accounts are already connected, nothing left to connect. */
    AUTO_ADVANCE
}

/** Imported credentials can make the optional accounts step redundant. */
fun accountsStepInitialAction(
    youtubeConnected: Boolean,
    lastFmConnected: Boolean,
    discordConnected: Boolean,
): OnboardingAccountsStepAction =
    if (youtubeConnected && lastFmConnected && discordConnected) OnboardingAccountsStepAction.AUTO_ADVANCE
    else OnboardingAccountsStepAction.SHOW

/** Connects optional accounts between import and profile setup. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingAccountsScreen(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit,
) {
    // YouTube state - the same secure prefs as the Accounts tab card
    var loginYoutube by remember { mutableStateOf(false) }
    // Imported credentials may already be available at first composition.
    var ytLoggedIn by remember { mutableStateOf(isYouTubeLoggedIn()) }
    var ytName by remember { mutableStateOf(if (ytLoggedIn) ytAccountName() else "") }

    // Last.fm state - the same encrypted prefs as the Accounts tab card
    var lastfmSession by rememberEncryptedPreference(lastfmSessionKey, "")
    var lastfmUsername by rememberEncryptedPreference(lastfmUsernameKey, "")
    var lastfmAvatarUrl by rememberEncryptedPreference(lastfmAvatarUrlKey, "")
    var loginLastfm by remember { mutableStateOf(false) }
    val lastfmCardScope = rememberCoroutineScope()

    // Discord state - the same encrypted prefs as the Accounts tab card
    var discordToken by rememberEncryptedPreference(discordPersonalAccessTokenKey, "")
    var discordUsername by rememberEncryptedPreference(discordUsernameKey, "")
    var discordAvatar by rememberEncryptedPreference(discordAvatarKey, "")
    var loginDiscord by remember { mutableStateOf(false) }

    // Like the Accounts tab card: render nothing for Last.fm when the API keys
    // are not configured
    val lastfmConfigured =
        !BuildConfig.LASTFM_API_KEY.isEmpty() && !BuildConfig.LASTFM_API_SECRET.isEmpty()

    // Onboarding sign-out preserves previously synced data.
    fun logOffYouTube() {
        clearSavedYouTubeSession(appContext().encryptedPreferences)
        appContext().preferences.edit().remove(ytCookieExpiredKey).apply()
        MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
        ytLoggedIn = false
        ytName = ""
        Timber.tag("Onboarding").i("YouTube logged off from onboarding")
    }

    // Skip redundant setup when all accounts were restored.
    LaunchedEffect(Unit) {
        if (
            accountsStepInitialAction(ytLoggedIn, lastfmSession.isNotEmpty(), discordToken.isNotEmpty()) ==
            OnboardingAccountsStepAction.AUTO_ADVANCE
        ) {
            Timber.tag("Onboarding").i("All accounts already connected, auto-skipping the accounts step")
            onComplete()
            RestartAppDialog.showDialog()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorPalette().background0)
            // Match AppNavigation insets while onboarding owns the window.
            .statusBarsPadding()
            // Small screens / enlarged fonts: header + cards + the skip button can exceed
            // the viewport - the whole step scrolls instead of clipping
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            // drawable (PNG) instead of mipmap: the adaptive-icon XML wins on device and
            // Compose painterResource only supports vectors/rasters
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            tint = null,
            modifier = Modifier.size(64.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.onboarding_accounts_title),
            style = typography().l,
            fontWeight = FontWeight.SemiBold,
            color = colorPalette().text
        )

        // No screen-level description: the three cards each carry their own, and the
        // removed one predates the YouTube card (it only listed Last.fm + Discord)
        Spacer(modifier = Modifier.height(24.dp))

        // Plain Column: three cards at most, no recycling needed - and the screen
        // column scrolls, so a nested lazy list would fight it for the gesture
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OnboardingActionCard(
                icon = R.drawable.logo_youtube,
                title = stringResource(R.string.onboarding_accounts_youtube),
                description = if (ytLoggedIn && ytName.isNotBlank()) {
                    stringResource(R.string.onboarding_accounts_youtube_account, ytName)
                } else {
                    stringResource(R.string.onboarding_accounts_youtube_description)
                },
                action = {
                    OnboardingAccountActionButton(
                        label = stringResource(onboardingAccountButtonResId(ytLoggedIn)),
                        onClick = {
                            if (ytLoggedIn) logOffYouTube() else loginYoutube = true
                        }
                    )
                }
            )

            if (lastfmConfigured) {
                OnboardingActionCard(
                    icon = R.drawable.logo_lastfm,
                    title = stringResource(R.string.settings_lastfm_title),
                    description = if (lastfmSession.isNotEmpty()) {
                        stringResource(R.string.lastfm_connected)
                    } else {
                        stringResource(R.string.settings_lastfm_scrobbling_description)
                    },
                    action = {
                        OnboardingAccountActionButton(
                            label = stringResource(onboardingAccountButtonResId(lastfmSession.isNotEmpty())),
                            onClick = {
                                if (lastfmSession.isNotEmpty()) {
                                    lastfmSession = ""
                                    lastfmUsername = ""
                                    lastfmAvatarUrl = ""
                                    LastFm.sessionKey = null
                                    Timber.tag("Onboarding").i("Last.fm account disconnected, card reset")
                                } else {
                                    loginLastfm = true
                                }
                            }
                        )
                    }
                )
            }

            OnboardingActionCard(
                icon = R.drawable.logo_discord,
                title = stringResource(R.string.settings_discord_title),
                description = if (discordToken.isNotEmpty()) {
                    stringResource(R.string.discord_connected_to_discord_account)
                } else {
                    stringResource(R.string.onboarding_accounts_discord_description)
                },
                action = {
                    OnboardingAccountActionButton(
                        label = stringResource(onboardingAccountButtonResId(discordToken.isNotEmpty())),
                        onClick = {
                            if (discordToken.isNotEmpty()) {
                                discordToken = ""
                                discordUsername = ""
                                discordAvatar = ""
                                // No restart prompt here either - the user leaves the step
                                // with the skip button, which re-evaluates the token state
                                Timber.tag("Onboarding").i("Discord account disconnected, card reset")
                            } else {
                                loginDiscord = true
                            }
                        }
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // The skip button is the last child: it re-applies the nav inset the column
        // dropped, so the final text stays clear of the system nav buttons
        OnboardingPrimaryButton(
            onClick = {
                // Persist the profile step before a possible Discord restart.
                Timber.tag("Onboarding").i(
                    if (discordToken.isNotEmpty()) {
                        "Accounts step skipped with Discord connected, restart requested"
                    } else {
                        "Accounts step skipped"
                    }
                )
                onComplete()
                if (discordToken.isNotEmpty()) RestartAppDialog.showDialog()
            },
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Text(
                // "Skip" while nothing is connected, "I'm done" once at least one
                // account is logged in - the user leaves the step either way
                stringResource(
                    if (ytLoggedIn || lastfmSession.isNotEmpty() || discordToken.isNotEmpty()) R.string.onboarding_accounts_done
                    else R.string.onboarding_accounts_skip
                )
            )
        }
    }

    // YouTube login sheet - the same wrapper as the old name step's sheet
    CustomModalBottomSheet(
        showSheet = loginYoutube,
        onDismissRequest = {
            loginYoutube = false
        },
        containerColor = colorPalette().background0,
        contentColor = colorPalette().background0,
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = uiRoundnessShape(),
        dragHandle = {
            MenuSheetDragHandle()
        }
    ) {
        YouTubeLogin(
            onLogin = {
                loginYoutube = false
                appContext().preferences.restoreVerifiedYouTubeLogin()
                ytLoggedIn = true
                ytName = ytAccountName()
                Toaster.i(R.string.account_youtube_login_success)
            },
            onCancel = { loginYoutube = false },
            isActive = { loginYoutube },
        )
    }

    // Last.fm login sheet - the same wrapper as the Accounts tab card
    if (lastfmConfigured) {
        SampledMenuSheet(
            showSheet = loginLastfm,
            onDismissRequest = {
                loginLastfm = false
            },
            containerColor = Color.Transparent,
            modifier = Modifier.statusBarsPadding(),
            // The keyboard can cover fields at the fixed half-height anchor.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
                RoundedCornerShape(
                    topStart = it.topStart,
                    topEnd = it.topEnd,
                    bottomStart = CornerSize(0.dp),
                    bottomEnd = CornerSize(0.dp)
                )
            } ?: uiRoundnessShape(),
        ) {
            // Cap the content at ~50% of the screen so the sheet keeps its
            // half-screen look and its anchor stays content-driven
            val screenHeightDp = LocalConfiguration.current.screenHeightDp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (screenHeightDp * 0.5f).dp)
            ) {
                ListMenu.Menu(title = stringResource(R.string.settings_lastfm_title)) {
                    LastFmLoginContent(
                        onConnected = { sessionKey, username ->
                            loginLastfm = false
                            lastfmSession = sessionKey
                            lastfmUsername = username
                            lastfmAvatarUrl = ""
                            Timber.tag("Onboarding").i("Last.fm account connected")
                            // Connecting updates the card without advancing the step.
                            lastfmCardScope.launch {
                                val avatarUrl = LastFm.getUserPicture(username).getOrNull().orEmpty()
                                if (avatarUrl.isNotEmpty()) lastfmAvatarUrl = avatarUrl
                            }
                        }
                    )
                }
            }
        }
    }

    // Discord login sheet - the same wrapper as the Accounts tab card
    CustomModalBottomSheet(
        showSheet = loginDiscord,
        onDismissRequest = {
            loginDiscord = false
        },
        containerColor = colorPalette().background0,
        contentColor = colorPalette().background0,
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = uiRoundnessShape(),
        dragHandle = {
            MenuSheetDragHandle()
        }
    ) {
        DiscordLoginAndGetToken(
            navController = rememberNavController(),
            onGetToken = { token, username, avatar ->
                loginDiscord = false
                discordToken = token
                discordUsername = username
                discordAvatar = avatar
                Timber.tag("Onboarding").i(
                    "Discord account connected${if (username.isNotEmpty()) " as $username" else ""}"
                )
                Toaster.i(R.string.discord_connected_to_discord_account)
                // Defer restart until the user leaves this step.
            }
        )
    }

}

/** Action button of an onboarding account card (same look as the other onboarding buttons): the label is bounded by [OnboardingActionLabel] so it can never push the card off-screen on small screens / large fonts. */
@Composable
private fun OnboardingAccountActionButton(label: String, onClick: () -> Unit) {
    OnboardingPrimaryButton(
        onClick = onClick,
    ) {
        OnboardingActionLabel(label)
    }
}
