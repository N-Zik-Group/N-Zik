package app.n_zik.android.app.intents.library

import kotlin.system.exitProcess
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.feature.home.screen.initialShortcutAction
import app.n_zik.android.data.profiles.runtime.executeRegisteredProfileSwitch
import app.n_zik.android.feature.listentogether.session.invite.inviteAwareShortcutAction
import app.n_zik.android.feature.listentogether.session.invite.listenTogetherInviteUri
import app.n_zik.android.feature.listentogether.session.invite.parseListenTogetherInvite
import app.n_zik.android.feature.listentogether.session.invite.saveListenTogetherInvite
import app.n_zik.android.MainActivity
import app.n_zik.android.MainActivity.Companion.action_debug_open_updater
import app.n_zik.android.MainActivity.Companion.action_profiles
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.app.intents.entry.DeferredLibraryIntents
import app.n_zik.android.app.intents.entry.PendingLibraryNavigation
import app.n_zik.android.app.intents.entry.consumeOpenPlayerExtras
import app.n_zik.android.app.intents.entry.initialLibraryUri
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.app.intents.entry.isSelfConsumedShortcutAction
import app.n_zik.android.app.intents.entry.openPlayerTokenFromIntent
import app.n_zik.android.app.intents.reminders.RewindPlaylistNotificationTarget
import app.n_zik.android.app.intents.reminders.consumeRewindReminderIntent
import app.n_zik.android.app.intents.shortcuts.consumeColdProfileShortcut
import app.n_zik.android.app.intents.shortcuts.consumeWarmProfileShortcut

@UnstableApi
internal class MainActivityLibraryIntentCoordinator(private val activity: MainActivity) {
    private var intentUriData by mutableStateOf<Uri?>(null)

    // The launcher action is delivered once, including across activity recreation.
    var shortcutIntentAction by mutableStateOf<String?>(null)

    var rewindDeckTarget by mutableStateOf<Pair<Int, Int>?>(null)

    var rewindPlaylistTarget by mutableStateOf<RewindPlaylistNotificationTarget?>(null)

    var openProfilesShortcut by mutableStateOf(false)

    var openUpdaterShortcut by mutableStateOf(false)

    // A cold notification tap is validated against the live service token before deployment.
    var openPlayerColdToken by mutableStateOf<Long?>(null)

    var openPlayerFromNotificationWarm by mutableStateOf(false)

    private val deferredLaunchIntents = DeferredLibraryIntents()
    private var waitingColdLaunch = false
    private var awaitingDeferredNavigation = false
    var libraryIntentDelivery by mutableStateOf(0L)
        private set
    private var savedLibraryNavigation: Bundle? = null

    fun restore(savedInstanceState: Bundle?) {
        val savedNavigation = readSavedLibraryNavigation(savedInstanceState)
        savedNavigation.deferredLaunchIntents.forEach(deferredLaunchIntents::offer)
        waitingColdLaunch = savedNavigation.waitingColdLaunch
        awaitingDeferredNavigation = savedNavigation.awaitingDeferredNavigation
        libraryIntentDelivery = savedNavigation.libraryIntentDelivery
        savedLibraryNavigation = savedNavigation.navigation
    }

    fun awaitStartup(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) {
            waitingColdLaunch = true
        }
        awaitingDeferredNavigation = true
    }

    fun isRestoredInstance(savedInstanceState: Bundle?) = savedInstanceState != null && !waitingColdLaunch

    fun prepareColdNavigation(savedInstanceState: Bundle?, isRestoredInstance: Boolean): PendingLibraryNavigation? {
        val intent = activity.intent
        val restoredNavigation = savedLibraryNavigation
            ?.takeIf { isRestoredInstance }?.let(PendingLibraryNavigation::fromBundle)
        savedLibraryNavigation = null
        intentUriData = restoredNavigation?.uri ?: if (restoredNavigation == null) {
            initialLibraryUri(intent, savedInstanceState, waitingColdLaunch)
        } else null
        return restoredNavigation
    }

    fun restoreColdTargets(intent: Intent, restoredNavigation: PendingLibraryNavigation?, isRestoredInstance: Boolean) {
        consumeProfileShortcut(intent)
        // The kept action is redelivered on recreation. Only restore unfinished navigation.
        openProfilesShortcut = restoredNavigation?.openProfiles ?: (!isRestoredInstance && intent.action == action_profiles)
        openUpdaterShortcut = restoredNavigation?.openUpdater
            ?: (!isRestoredInstance && intent.opensUpdater())
        if (restoredNavigation != null) {
            shortcutIntentAction = restoredNavigation.shortcut
            rewindDeckTarget = restoredNavigation.rewindDeck
            rewindPlaylistTarget = restoredNavigation.rewindPlaylist
            openPlayerColdToken = restoredNavigation.coldPlayerToken
            openPlayerFromNotificationWarm = restoredNavigation.openWarmPlayer
            if (restoredNavigation.hasPending) awaitingDeferredNavigation = true
        }
    }

    fun consumeColdDeepLinks(intent: Intent, restoredNavigation: PendingLibraryNavigation?) {
        if (restoredNavigation != null) return
        consumeRewindDeepLinks(intent)
        consumeOpenPlayerDeepLink(intent, cold = true)
    }

    fun prepareInitialShortcut(intent: Intent, isRestoredInstance: Boolean) {
        if (!isRestoredInstance) {
            shortcutIntentAction = initialShortcutAction(inviteAwareShortcutAction(intent), isRestoredInstance)
                ?.takeUnless { isSelfConsumedShortcutAction(it) }
        }
    }

    fun consumeRewindDeepLinks(intent: Intent?) {
        activity.consumeRewindReminderIntent(
            intent,
            onDeck = { rewindDeckTarget = it },
            onPlaylist = { rewindPlaylistTarget = it },
        )
    }

    /** Strip a tap from the kept intent even if its token was rejected. */
    fun consumeOpenPlayerDeepLink(intent: Intent?, cold: Boolean) {
        val token = openPlayerTokenFromIntent(intent)
        if (token != null) {
            if (cold) {
                openPlayerColdToken = token
            } else {
                openPlayerFromNotificationWarm = true
            }
            Timber.tag("MainActivity").i("Notification tap: open-player token $token consumed (${if (cold) "cold" else "warm"})")
        }
        consumeOpenPlayerExtras(intent)
    }

    /** Selects the tapped profile before storage binds, or runs the normal profile handoff. */
    fun consumeProfileShortcut(intent: Intent?, handoff: (String) -> Unit = ::handoffProfileShortcut) =
        consumeColdProfileShortcut(activity, intent, handoff)

    fun consumeProfileShortcutWarm(intent: Intent?) =
        consumeWarmProfileShortcut(activity, intent, ::handoffProfileShortcut)

    fun handoffProfileShortcut(profileId: String) {
        if (!executeRegisteredProfileSwitch(profileId, activity)) return
        Timber.tag("MainActivity").i("Profile shortcut: switched to $profileId, exiting the process")
        exitProcess(0)
    }

    @Composable
    fun DeliverPendingNavigation(navController: NavController, onRouteChanged: () -> Unit) {
        DrainDeferredLibraryIntents(
            lifecycle = activity.lifecycle,
            navController = navController,
            navigationReady = activity.onboardingStep == null,
            queue = deferredLaunchIntents,
            awaitRestoredNavigation = {
                if (awaitingDeferredNavigation) {
                    snapshotFlow(::libraryIntentConsumersIdle).first { it }
                    awaitingDeferredNavigation = false
                }
            },
            consumersIdle = ::libraryIntentConsumersIdle,
            dispatch = ::consumeNewLibraryIntent,
        )
        DeliverLibraryUri(
            lifecycle = activity.lifecycle,
            navController = navController,
            uri = intentUriData,
            delivery = libraryIntentDelivery,
            navigationReady = activity.onboardingStep == null,
            isStillPending = { uri, delivery -> intentUriData == uri && libraryIntentDelivery == delivery },
            open = {
                val oldRoute = navController.currentBackStackEntry?.id
                activity.openLibraryUri(navController, it) { activity.binder }
                if (navController.currentBackStackEntry?.id != oldRoute) onRouteChanged()
            },
            onDelivered = { intentUriData = null },
        )
    }

    fun save(outState: Bundle, libraryUiStarted: Boolean) {
        saveListenTogetherInvite(outState, intentUriData)
        val navigation = if (libraryUiStarted) {
            PendingLibraryNavigation(
                uri = intentUriData,
                shortcut = shortcutIntentAction,
                rewindDeck = rewindDeckTarget,
                rewindPlaylist = rewindPlaylistTarget,
                coldPlayerToken = openPlayerColdToken,
                openWarmPlayer = openPlayerFromNotificationWarm,
                openProfiles = openProfilesShortcut,
                openUpdater = openUpdaterShortcut,
            ).toBundle()
        } else savedLibraryNavigation
        writeSavedLibraryNavigation(
            outState, navigation, deferredLaunchIntents,
            waitingColdLaunch = if (libraryUiStarted) null else waitingColdLaunch,
            awaitingDeferredNavigation = awaitingDeferredNavigation,
            libraryIntentDelivery = libraryIntentDelivery,
        )
    }

    fun receiveWarmIntent(intent: Intent, libraryUiStarted: Boolean) {
        if (!libraryUiStarted || awaitingDeferredNavigation || !libraryIntentConsumersIdle() || deferredLaunchIntents.hasPending) {
            deferredLaunchIntents.offer(intent)
            return
        }
        consumeNewLibraryIntent(intent)
    }

    private fun Intent.opensUpdater(): Boolean =
        (BuildConfig.DEBUG && action == action_debug_open_updater) ||
            (BuildConfig.IS_AUTOUPDATE && action == UpdateDownloadManager.OPEN_DOWNLOADED_UPDATE_ACTION)

    private fun libraryIntentConsumersIdle(): Boolean =
        intentUriData == null && shortcutIntentAction == null &&
            rewindDeckTarget == null && rewindPlaylistTarget == null &&
            !openProfilesShortcut && !openUpdaterShortcut && !openPlayerFromNotificationWarm

    private fun consumeNewLibraryIntent(intent: Intent) {
        // Identical consecutive payloads still need a fresh effect, even if Compose coalesces the clear.
        libraryIntentDelivery++
        intentUriData = listenTogetherInviteUri(intent)
            ?: (intent.data ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.toUri())
                ?.takeUnless { parseListenTogetherInvite(it) != null }
        shortcutIntentAction = inviteAwareShortcutAction(intent)?.takeUnless { isSelfConsumedShortcutAction(it) }
        openProfilesShortcut = openProfilesShortcut || (intent.action == action_profiles)
        openUpdaterShortcut = openUpdaterShortcut ||
            intent.opensUpdater()
        consumeProfileShortcutWarm(intent)
        consumeRewindDeepLinks(intent)
        // "Now playing" notification tap (spec-notification-click-opens-player): consume
        // the fresh intent's open-player token BEFORE keeping it as the current intent -
        // app ON path, same contract as onCreate: a positive token arms the warm
        consumeOpenPlayerDeepLink(intent, cold = false)
        activity.setIntent(intent)
    }
}
