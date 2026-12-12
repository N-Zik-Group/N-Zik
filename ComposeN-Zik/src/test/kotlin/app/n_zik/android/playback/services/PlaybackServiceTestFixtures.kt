package app.n_zik.android.playback.services

import io.mockk.spyk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import org.robolectric.Robolectric

internal inline fun <reified T : Any> playbackField(owner: T, name: String) =
    T::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }

internal inline fun <reified T : Any> invokePlaybackMethod(owner: T, name: String) =
    T::class.java.getDeclaredMethod(name).apply { isAccessible = true }.invoke(owner)

internal fun playbackServiceSpy(testScope: CoroutineScope? = null): PlayerServiceModern {
    val service = spyk(Robolectric.buildService(PlayerServiceModern::class.java).get(), recordPrivateCalls = true)
    if (testScope != null) {
        service.coroutineScope.cancel()
        playbackField(service, "coroutineScope").set(service, testScope)
    }

    // MockK copies the service's fields. Recreate the owners so their callbacks target the spy.
    fun install(name: String, owner: Any) = playbackField(service, name).set(service, owner)
    val lifecycle = spyk(PlaybackServiceLifecycle(service) {
        invokePlaybackMethod(service, "installNotificationProvider")
    })
    install("playbackLifecycle", lifecycle)
    install("storage", PlaybackServiceCache(service))
    install("players", spyk(PlaybackServicePlayers(service)))
    install("session", PlaybackServiceSession(service, lifecycle.playbackReady))
    install("boundaries", PlaybackTrackBoundaryControls(service))
    install("recovery", spyk(PlaybackServiceRecovery(service)))
    install("policy", PlaybackServicePolicy(service))
    install("preferencesOwner", PlaybackServicePreferences(service))
    install("routes", PlaybackServiceRoutes(service))
    install("events", PlaybackServiceEvents(service))
    install("widgets", PlaybackServiceWidgets(service))
    install("commands", PlaybackServiceCommands(service))
    install("restart", PlaybackServiceSettingsRestart(service))
    val retiredPlayer = PlaybackRetiredSessionPlayer(service)
    install("retiredPlayer", retiredPlayer)
    val crossfade = PlaybackCrossfadeHandoff(service)
    install("crossfade", crossfade)
    install("preparation", PlaybackCrossfadePreparation(
        service,
        isCrossfading = { crossfade.isCrossfading },
        hasRetiredPlayer = { retiredPlayer.pendingSessionPlayerRelease != null },
        commit = crossfade::commitPreparedCrossfade,
    ))
    install("notifications", PlaybackServiceNotifications(service))
    service.binder = service.Binder()
    return service
}
