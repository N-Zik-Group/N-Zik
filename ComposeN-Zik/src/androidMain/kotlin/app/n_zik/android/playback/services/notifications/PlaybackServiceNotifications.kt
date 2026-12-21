package app.n_zik.android.playback.services.notifications

import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.services.MyDownloadService
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.data.settings.preferences

@UnstableApi
internal class PlaybackServiceNotifications(
    private val service: PlayerServiceModern,
) {
    /**
     * Issue #866 (gh-866): transient "shuffle registered" confirmation - when any shuffle
     * button is pressed (Android Auto / media notification / in-app UI), every shuffle
     * button's icon shows `R.drawable.shuffle_ok` for one second, then the base
     * icon is restored. Compose state so the in-app buttons re-render reactively; the AA /
     * notification path re-renders explicitly via `updateDefaultNotification()`.
     */
    val shuffleOkFlashActive = mutableStateOf(false)
    private var shuffleOkFlashJob: Job? = null

    private val currentSong = notificationSongStates(service.currentMediaItem.changes) { songId ->
        Database.songTable.findById(songId)
    }.stateIn(service.coroutineScope, SharingStarted.Lazily, NotificationSongState(null, null))

    var manager: NotificationManager? = null

    private lateinit var actionReceiver: PlayerServiceModern.NotificationActionReceiver

    /** Flashes shuffle confirmation in the app, notification and Android Auto overflow (issue #866). */
    fun triggerShuffleOkFlash() {
        shuffleOkFlashJob?.cancel()
        shuffleOkFlashActive.value = true
        shuffleOkFlashJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            delay(1000L)
            shuffleOkFlashActive.value = false
            shuffleOkFlashJob = null
            updateDefaultNotification()
        }
    }

    fun updateDefaultNotification() {
        publishPlaybackNotification(
            coroutineScope = service.coroutineScope,
            session = { service.session.mediaSession },
            preferences = { service.preferences },
            currentMediaItem = { service.currentMediaItem.value },
            currentSong = { currentSong.value },
            allowDownload = { !service.recovery.currentMediaIsLocal },
            player = { service.player },
            shuffleFlashActive = { shuffleOkFlashActive.value },
            radio = { service.radioOrNull },
            accessPolicy = { AutoAccessPolicy(service, Database, MyDownloadHelper, service.binder) },
        )
    }

    fun observeNotificationState() {
        observePlaybackNotificationState(
            coroutineScope = service.coroutineScope,
            currentSong = { currentSong },
            mediaItems = service.currentMediaItem.changes,
            publish = ::updateDefaultNotification,
            refreshWidgets = service::updateWidgets,
            refreshDownloadState = ::updateDownloadedState,
        )
    }

    /** Refreshes download presentation even when the current track has no Room row. */
    fun updateDownloadedState() {
        service.currentSongStateDownload.value = playbackNotificationDownloadState(service.currentMediaItem.value)
        updateDefaultNotification()
    }

    fun initializeProvider() {
        manager = service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    fun createProvider(): PlaybackNotificationProvider =
        PlaybackNotificationProvider(service, PlayerServiceModern.NotificationChannelId).apply {
            setSmallIcon(R.drawable.ic_launcher_monochrome)
        }

    fun prepareActionReceiver() {
        actionReceiver = service.NotificationActionReceiver()
    }

    fun registerActionReceiver() {
        ContextCompat.registerReceiver(
            service,
            actionReceiver,
            notificationActionFilter(),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun unregisterActionReceiver() {
        try {
            service.unregisterReceiver(actionReceiver)
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").e("onDestroy unregisterReceiver notificationActionReceiver " + e.stackTraceToString())
        }
    }

    fun clearPublishedNotifications() {
        manager?.cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        manager?.cancel(PlayerServiceModern.SleepTimerNotificationId)
        manager = null
    }

    fun cancelFlash() {
        shuffleOkFlashJob?.cancel()
        shuffleOkFlashJob = null
    }
}

internal fun dismissPlaybackNotification(context: Context) {
    kotlin.runCatching {
        context.stopService(context.intent<MyDownloadService>())
    }.onFailure {
        Timber.tag("PlayerServiceModern").e("NotificationDismissReceiver stopService (MyDownloadService) ${it.stackTraceToString()}")
    }
    kotlin.runCatching {
        context.stopService(context.intent<PlayerServiceModern>())
    }.onFailure {
        Timber.tag("PlayerServiceModern").e("NotificationDismissReceiver stopService (PlayerServiceModern) ${it.stackTraceToString()}")
    }
}
