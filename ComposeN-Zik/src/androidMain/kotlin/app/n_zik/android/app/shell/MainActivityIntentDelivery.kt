package app.n_zik.android.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope

import app.n_zik.android.MainActivity
import app.n_zik.android.design.dialog.common.confirmation.triggerSamsungStorageAdvice
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.intents.library.DeliverHomeTabShortcut
import app.n_zik.android.app.intents.library.DeliverOpenPlayerFromNotification
import app.n_zik.android.app.intents.library.DeliverRewindTargets
import app.n_zik.android.app.intents.library.DeliverSettingsShortcut
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState

@Composable
internal fun MainActivity.DeliverActivityIntents(
    navController: NavController,
    openTabFromShortcut: Int,
    currentRoute: String?,
    coroutineScope: CoroutineScope,
    playerSheetState: PlayerSheetState,
    restoreHiddenBars: () -> Unit,
) {
    DeliverHomeTabShortcut(navController, shortcutIntentAction, openTabFromShortcut, libraryIntentDelivery, currentRoute) {
        shortcutIntentAction = null
    }
    DeliverRewindTargets(
        lifecycle = lifecycle,
        navController = navController,
        deck = rewindDeckTarget,
        playlist = rewindPlaylistTarget,
        delivery = libraryIntentDelivery,
        navigationReady = onboardingStep == null,
        onDeckDelivered = { rewindDeckTarget = null },
        onPlaylistDelivered = { rewindPlaylistTarget = null },
    )

    DeliverOpenPlayerFromNotification(
        pending = openPlayerFromNotificationWarm,
        delivery = libraryIntentDelivery,
        navigationReady = onboardingStep == null,
        coroutineScope = coroutineScope,
        playerSheetState = playerSheetState,
        canDeliverNow = { onboardingStep == null && openPlayerFromNotificationWarm },
        onConsumed = { openPlayerFromNotificationWarm = false },
        onPresent = { restoreHiddenBars() },
    )

    DeliverSettingsShortcut(
        lifecycle, navController, NavRoutes.profiles, openProfilesShortcut, libraryIntentDelivery, onboardingStep == null,
    ) { openProfilesShortcut = false }
    DeliverSettingsShortcut(
        lifecycle, navController, NavRoutes.updater, openUpdaterShortcut, libraryIntentDelivery, onboardingStep == null,
    ) { openUpdaterShortcut = false }

    // Recheck once onboarding ends. The persisted shown flag prevents duplicate advice.
    LaunchedEffect(onboardingStep == null) {
        if (onboardingStep != null) return@LaunchedEffect
        triggerSamsungStorageAdvice(applicationContext)
    }
}
