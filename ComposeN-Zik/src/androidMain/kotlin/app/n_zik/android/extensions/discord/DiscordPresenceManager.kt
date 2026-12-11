package app.n_zik.android.extensions.discord

import android.content.Context
import androidx.media3.common.MediaItem
import app.n_zik.android.core.network.utils.isNetworkAvailable
import app.n_zik.android.R
import app.n_zik.android.core.utils.Toaster
import com.metrolist.music.discordrpc.DiscordRpcConnection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.core.network.client.NetworkClientFactory
import com.metrolist.music.discordrpc.SuperProperties
import android.os.Build
import java.util.Locale


class DiscordPresenceManager(
    private val context: Context,
    private val getToken: () -> String?,
    private val getAdvancedSettings: () -> DiscordAdvancedSettings = { DiscordAdvancedSettings.read(context) },
    private val externalScope: CoroutineScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA),
    private val connectionFactory: (String) -> DiscordRpcConnection = { defaultConnection(it) },
    private val tokenValidator: (suspend (String) -> Boolean?)? = null,
    /**
     * Item 8: refresh tick interval. `null` = production: the effective interval is
     * re-read from the advanced settings at every tick (hot apply — a settings change
     * takes effect on the next tick without re-creating the manager); a fixed value =
     * test override.
     */
    private val refreshIntervalMs: Long? = null,
    /**
     * gh-881 (Phase 3, Fix D): the dispatcher the live player-state providers must be
     * invoked on — ExoPlayer state is main-thread only (`verifyApplicationThread`).
     * Production = [NzikDispatchers].UI; tests inject their own.
     */
    private val playerStateDispatcher: CoroutineDispatcher = NzikDispatchers.UI
) {
    companion object {
        /**
         * Debounce delay for presence updates.
         * When the user skips songs rapidly, each skip resets this timer.
         * Only after 5 seconds of stability does the update actually fire.
         * This prevents RPC spam, wrong-song flashes, and false "paused" states.
         */
        private const val DEBOUNCE_DELAY_MS = 5000L

        /** Default RPC connection (production); tests inject their own factory. */
        internal fun defaultConnection(token: String): DiscordRpcConnection = DiscordRpcConnection(
            token = token,
            os = "Android",
            browser = "Discord Android",
            device = Build.DEVICE,
            userAgent = SuperProperties.userAgent,
            superPropertiesBase64 = SuperProperties.superPropertiesBase64
        )
    }

    private val tag = "DiscordPresence"
    private var rpc: DiscordRpcConnection? = null
    private var lastToken: String? = null
    private var lastMediaItem: MediaItem? = null
    // Issue #881 (gh-881), Phase 3 Fix D (review patch): written on the main thread (refresh
    // tick / onPlaybackParametersChanged) and read from the Discord scope (IO) — make the
    // cross-thread handoff explicit.
    @Volatile
    private var lastPosition: Long = 0L
    private var lastDuration: Long = 0L
    private var lastPlaybackSpeed: Float = 1f
    private var lastIsPlaying = false
    private var lastGetCurrentPosition: (() -> Long)? = null
    private var lastIsPlayingProvider: (() -> Boolean)? = null
    private var isStopped = false
    private val discordScope = externalScope
    private var refreshJob: Job? = null
    private var debounceJob: Job? = null
    private var reconnectWatchJob: Job? = null
    private var terminalWatchJob: Job? = null

    /**
     * Item 7: the idle 10-min timer closed the connection, which is terminal inside the
     * module (closed = true). The next event must create a fresh DiscordRpcConnection —
     * same pattern as the token change.
     */
    private var connectionNeedsRecreation = false
    private val inactivityTimers = DiscordInactivityTimers(
        scope = discordScope,
        tag = tag,
        isStopped = { isStopped },
        isPausedWithTrack = { lastMediaItem != null && !lastIsPlaying },
        getAdvancedSettings = getAdvancedSettings,
        clearActivity = { rpc?.clearActivity() },
        closeConnection = {
            rpc?.closeDirect()
            connectionNeedsRecreation = true
        },
    )

    // Lazy: the OkHttp client is only needed by validateToken. Building it eagerly in
    // the constructor makes JVM unit tests (no Robolectric) hit android.util.Log
//
    // "not mocked" during OkHttp platform detection.
    private val client by lazy { NetworkClientFactory.getClientWithTimeout(10L, 10L) }

    /**
     * Watches the gateway's reconnection budget: once it gives up after the maximum
     * number of automatic retries, the RPC stays offline (a manual reconnect or a new
     * token/media event re-creates the connection). Surface that to the user.
     */
    private fun watchReconnectAbandonment(connection: DiscordRpcConnection) {
        reconnectWatchJob?.cancel()
        reconnectWatchJob = discordScope.launch {
            connection.reconnectAbandoned.collect { abandoned ->
                if (abandoned) {
                    Timber.tag(tag).w("Discord RPC gave up reconnecting (max attempts reached)")
                    // Item 9: durable error, not only a toast (settings banner).
                    DiscordRpcErrorState.set(DiscordRpcError.RECONNECT_FAILED)
                    withContext(NzikDispatchers.UI) {
                        Toaster.e(R.string.discord_rpc_reconnect_failed)
                    }
                }
            }
        }
    }

    /**
     * Item 9: watches the gateway's terminal close code (4004 = invalid token). The
     * gateway does not reconnect after a 4004, so the error is surfaced durably for
     * the settings banner (the toast is not enough: it disappears in seconds).
     */
    private fun watchTerminalClose(connection: DiscordRpcConnection) {
        terminalWatchJob?.cancel()
        terminalWatchJob = discordScope.launch {
            connection.terminalCloseCode.collect { code ->
                if (code == 4004) {
                    Timber.tag(tag).e("Gateway closed with 4004 (invalid token) — surfacing durable error")
                    DiscordRpcErrorState.set(DiscordRpcError.INVALID_TOKEN)
                } else {
                    // connect() resets the flow to null (a fresh attempt) — the moment the
                    // terminal error no longer applies (item 9: clear on the new attempt /
//
                    // session established). A failed retry re-sets it on the next 4004.
                    DiscordRpcErrorState.clear()
                }
            }
        }
    }

    /** Item 9: clears the durable error when a fresh connection is created for a new token (or after the idle close) — a (re)established session is the moment the banner can safely disappear. */
    private fun onConnectionRecreated() {
        DiscordRpcErrorState.clear()
    }

    /**
     * Validate the token
     */
    internal suspend fun validateToken(token: String): Boolean? =
        validateDiscordToken(context, token, tag) { client }

    /**
     * Entry point for every player event (media change, play/pause, seek/skip).
     *
     * [playbackSpeed] is the effective playback speed (item 5): the timestamps are
     * adjusted by it and the details carry a " [1.50x]"-style suffix when it is not 1.0.
     * [getCurrentPosition] / [isPlayingProvider] are live providers (item 8): the
     * refresh tick reads them every tick (default ~5 s, configurable in the advanced
     * options) so the Discord progress bar animates. They read ExoPlayer state, which
     * ExoPlayer only allows on the main thread (`verifyApplicationThread`): this manager
     * guarantees they are always INVOKED on the main thread, even though its own loops
     * run on the DATA (IO) scope (gh-881 Phase 3, Fix D).
     */
    fun onPlayingStateChanged(
        mediaItem: MediaItem?,
        isPlaying: Boolean,
        position: Long = 0L,
        duration: Long = 0L,
        now: Long = System.currentTimeMillis(),
        playbackSpeed: Float = 1f,
        getCurrentPosition: (() -> Long)? = null,
        isPlayingProvider: (() -> Boolean)? = null
    ) {
        if (isStopped) return

        // Update the player state BEFORE any conditional return below: a transient
        // token/network condition must never leave lastMediaItem stale, otherwise later
//
        // events (pause clear, re-sync) would act on an outdated player state.
        lastMediaItem = mediaItem
        lastPosition = position
        lastDuration = duration
        lastPlaybackSpeed = speedOrOne(playbackSpeed)
        lastIsPlaying = isPlaying
        lastGetCurrentPosition = getCurrentPosition
        lastIsPlayingProvider = isPlayingProvider

        // Item 8: the refresh tick keeps running even while the network is down — each
        // tick re-checks isNetworkAvailable and re-arms the send on return (state is
//
        // kept in lastMediaItem/lastPosition). It only runs while actively playing;
        // a pause or onStop stops it.
        if (mediaItem != null && isPlaying) {
            startRefreshLoop()
        } else {
            stopRefreshLoop()
        }

        val token = getToken() ?: return
        if (token.isEmpty()) return

        if (!context.isNetworkAvailable) {
            return
        }

        if (token != lastToken || connectionNeedsRecreation) {
            connectionNeedsRecreation = false
            rpc?.closeDirect()
            val connection = connectionFactory(token)
            rpc = connection
            lastToken = token
            // Item 10: a new account must never inherit the previous account's uploaded
            // asset mappings (fork addition — the cache is process-wide).
            connection.clearArtworkCache()
            watchReconnectAbandonment(connection)
            watchTerminalClose(connection)
            onConnectionRecreated()
        }

        if (mediaItem == null) {
            // No media item = no music at all → clear the activity.
            debounceJob?.cancel()
            discordScope.launch { rpc?.clearActivity() }
            // Item 7: any event re-arms both inactivity timers.
            inactivityTimers.arm()
            return
        }

        // Item 7: any media event re-arms both inactivity timers (60 s pause clear,
        // 10 min idle close).
        inactivityTimers.arm()

        // Cancel any pending debounced update — a new event supersedes it.
        debounceJob?.cancel()

        // Debounce: wait DEBOUNCE_DELAY_MS before actually sending the presence update.
        // If another event arrives before the delay elapses, this job is cancelled
//
        // and a new one starts. This prevents RPC spam during rapid skipping.
        debounceJob = discordScope.launch {
            delay(DEBOUNCE_DELAY_MS)
            if (isStopped) return@launch
            // Media item exists → always show music status (playing or paused)
            if (isPlaying) {
                sendPlayingPresence(mediaItem, position, duration, lastPlaybackSpeed)
            } else {
                sendPausedPresence(duration, now, position)
            }
        }
    }

    private val presenceTimestamps = DiscordPresenceTimestamps()

    /**
     * Send the "Paused" presence with the frozen time.
     * Item 6: in advanced mode the details line is rendered from the dedicated pause
     * template (default: "⏸︎ Paused: {song.name}" = current behavior).
     */
    private suspend fun sendPausedPresence(duration: Long, now: Long, pausedPosition: Long) {
        if (isStopped) return
        val mediaItem = lastMediaItem ?: return
        val mediaId = mediaItem.mediaId
        val frozenTimestamp = presenceTimestamps.paused(mediaId, now, pausedPosition)

        val settings = getAdvancedSettings()
        // PW-3: the pause presence is optional — when disabled, no paused update is
        // sent (the last presence stays as-is; the 60 s pause-clear timer still applies).
        if (!settings.pausePresenceEnabled) {
            Timber.tag(tag).d("Pause presence disabled — skipping the paused update")
            return
        }
        val info = mediaInfo(mediaItem)
        if (isStopped || lastIsPlaying || lastMediaItem?.mediaId != mediaId) return
        // Name/state/buttons follow the current mode; only the details line is
        // templatized for the paused state (the frozen progress bar is kept).
        val str = discordStrings()
        val content = DiscordActivityBuilder.buildForPlaying(info, settings, str)
            .copy(details = DiscordActivityBuilder.buildPausedLine(info, settings, str))

        discordScope.launch {
            if (isStopped || lastIsPlaying || lastMediaItem?.mediaId != mediaId) return@launch
            sendActivity(
                content = content,
                info = info,
                start = frozenTimestamp,
                end = frozenTimestamp,
                mediaItem = mediaItem,
                settings = settings
            )
        }
    }

    /**
     * Send a custom discord activity.
     *
     * Item 6: [content] is pre-rendered (normal identity or advanced templates); the
     * selected activity type is resolved here, the status is fixed to "online"
     * (the user-status selector was removed) and `since = 0` is carried by every
     * presence update (Discord manages the "online since" itself — we never reset it).
     */
    private suspend fun sendActivity(
        content: DiscordPresenceContent,
        info: DiscordMediaInfo,
        start: Long,
        end: Long,
        mediaItem: MediaItem?,
        settings: DiscordAdvancedSettings
    ) {
        if (isStopped) return
        val token = getToken() ?: return
        if (token.isEmpty()) return

        if (token != lastToken || connectionNeedsRecreation) {
            val validate = tokenValidator ?: { validateToken(it) }
            when (validate(token)) {
                false -> {
                    Timber.tag(tag).e("Invalid token, stopping presence updates")
                    // Item 9: durable error (settings banner), not only a toast.
                    DiscordRpcErrorState.set(DiscordRpcError.INVALID_TOKEN)
                    withContext(NzikDispatchers.UI) {
                        Toaster.e(R.string.discord_token_text_invalid)
                    }
                    return
                }
                null -> {
                    Timber.tag(tag).w("Network error while updating presence, skipping.")
                    return
                }
                true -> { /* Token is valid, continue */ }
            }

            connectionNeedsRecreation = false
            rpc?.closeDirect()
            val connection = connectionFactory(token)
            rpc = connection
            lastToken = token
            connection.clearArtworkCache()
            watchReconnectAbandonment(connection)
            watchTerminalClose(connection)
            onConnectionRecreated()
        }

        val visuals = DiscordActivityBuilder.buildVisuals(
            rawUri = mediaItem?.mediaMetadata?.artworkUri?.toString(),
            content = content,
            info = info,
            start = start,
            end = end,
            settings = settings,
            strings = ::discordStrings,
        )

        runCatching {
            rpc?.let { connection ->
                connection.publishPlaybackActivity(content, settings, visuals)
            }
        }.onFailure {
            Timber.tag(tag).w("Error setting Discord activity: ${it.message}")
        }
    }

    private fun speedOrOne(speed: Float): Float = if (speed > 0f) speed else 1f

    /** Item 6: re-syncs the live presence when an advanced setting changes (upstream parity notifySettingsChanged) — the module's 500 ms limit prevents spam. */
    fun onAdvancedSettingsChanged() {
        if (isStopped) return
        Timber.tag(tag).d("Advanced settings changed — re-syncing presence")
        inactivityTimers.arm()
        lastMediaItem?.let { media ->
            if (lastIsPlaying) {
                discordScope.launch {
                    sendPlayingPresence(media, lastPosition, lastDuration, lastPlaybackSpeed)
                }
            } else {
                discordScope.launch { sendPausedPresence(lastDuration, System.currentTimeMillis(), lastPosition) }
            }
        }
    }

    /**
     * Item 5: re-sends the playing presence after a playback speed change so the
     * timestamps and the " [1.50x]" suffix reflect the new speed. The service caller
     * guarantees ~1 s delay + playWhenReady && STATE_READY (upstream parity MS L2884-2897).
     */
    fun onPlaybackSpeedChanged(speed: Float) {
        if (isStopped) return
        lastPlaybackSpeed = speedOrOne(speed)
        lastMediaItem?.let { media ->
            if (lastIsPlaying && context.isNetworkAvailable) {
                Timber.tag(tag).d("Re-sending presence after speed change (${lastPlaybackSpeed}x)")
                // gh-881 (Phase 3, Fix D): the live position provider reads ExoPlayer state
                // — main thread only. The caller runs on the DATA scope, so hop before reading.
                discordScope.launch {
                    val position = withContext(playerStateDispatcher) { lastGetCurrentPosition?.invoke() ?: lastPosition }
                    sendPlayingPresence(media, position, lastDuration, lastPlaybackSpeed)
                }
            }
        }
    }

    /**
     * Close the discord presence (STOP)
     */
    fun onStop() {
        isStopped = true
        debounceJob?.cancel()
        refreshJob?.cancel()
        reconnectWatchJob?.cancel()
        terminalWatchJob?.cancel()
        inactivityTimers.cancel()
        rpc?.closeDirect()
        discordScope.cancel()
    }

    /**
     * Item 8: while the media is playing, re-sends the playing presence every refresh
     * tick through the live providers, so Discord's progress bar animates. The tick
     * interval is settings-driven (advanced option, default ~5 s — re-read at every
     * tick, so a change applies on the next tick without re-creating this manager).
     * Each tick re-checks isNetworkAvailable (a down network just skips the tick; the
     * next tick re-arms the send). Stopped by a pause or onStop.
     */
    private fun startRefreshLoop() {
        refreshJob?.cancel()
        refreshJob = discordScope.launch {
            while (isActive && !isStopped) {
                // Settings-driven: a fixed test override wins; in production the
                // effective interval comes from the advanced settings at every tick.
                delay(refreshIntervalMs ?: getAdvancedSettings().refreshIntervalMs)
                if (isStopped) break
                // A pause (or media removed) stops the loop — the presence is frozen.
                // Callers must pass the live providers: without isPlayingProvider the
//
                // tick cannot tell the playback state, so the loop stops here (warned).
                val isPlayingProvider = lastIsPlayingProvider
                if (isPlayingProvider == null) {
                    Timber.tag(tag).w("Refresh tick: no live isPlaying provider — stopping the refresh loop")
                    break
                }
                // gh-881 (Phase 3, Fix D): the live providers read ExoPlayer state, which
                // ExoPlayer only allows on the main thread (verifyApplicationThread). This
//
                // loop runs on the DATA (IO) scope — hop to the player-state dispatcher
                // around the calls (an off-main read throws IllegalStateException and
//
                // killed the tick).
                if (!withContext(playerStateDispatcher) { isPlayingProvider() }) break
                val media = lastMediaItem ?: break
                lastPosition = withContext(playerStateDispatcher) { lastGetCurrentPosition?.invoke() ?: lastPosition }
                // Activity keeps the connection alive: re-arm the 10-min idle close.
                inactivityTimers.armIdleClose()
                if (!context.isNetworkAvailable) {
                    Timber.tag(tag).w("Network unavailable — refresh tick skipped, re-armed on the next tick")
                    continue
                }
                Timber.tag(tag).d("Refresh tick: re-sending playing presence (position=${lastPosition}ms, speed=${lastPlaybackSpeed})")
                sendPlayingPresence(media, lastPosition, lastDuration, lastPlaybackSpeed)
            }
        }
    }

    private fun stopRefreshLoop() {
        refreshJob?.cancel()
        refreshJob = null
    }

    /**
     * Get the version name of the app
     */
    fun getVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    private suspend fun sendPlayingPresence(mediaItem: MediaItem, position: Long, duration: Long, speed: Float) {
        val safeSpeed = speedOrOne(speed)
        val currentTime = System.currentTimeMillis()
        val mediaId = mediaItem.mediaId
        val timestamps = presenceTimestamps.playing(mediaId, currentTime, position, duration, safeSpeed)

        val baseInfo = mediaInfo(mediaItem)
        if (isStopped || !lastIsPlaying || lastMediaItem?.mediaId != mediaId) return
        // Add the speed suffix for the activity while image tooltips use the base track title.
        val title = if (safeSpeed != 1.0f) {
            "${baseInfo.title} [${String.format(Locale.US, "%.2fx", safeSpeed)}]"
        } else {
            baseInfo.title
        }
        val settings = getAdvancedSettings()
        val info = baseInfo.copy(title = title)
        val content = DiscordActivityBuilder.buildForPlaying(info, settings, discordStrings())
        discordScope.launch {
            if (isStopped || !lastIsPlaying || lastMediaItem?.mediaId != mediaId) return@launch
            sendActivity(
                content = content,
                info = baseInfo,
                start = timestamps.start,
                end = timestamps.end,
                mediaItem = mediaItem,
                settings = settings
            )
        }
    }

    /**
     * Media info for template rendering (title may carry the speed suffix).
     */
    private suspend fun mediaInfo(mediaItem: MediaItem): DiscordMediaInfo =
        discordMediaInfo(context, mediaItem)

    /** Localized strings for the presence content (item 6): resolved from strings.xml so no user-facing text is hardcoded in the builder (translatable per locale). */
    private fun discordStrings() = discordPresenceStrings(context, ::getVersionName)
}
