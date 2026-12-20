package app.n_zik.android.playback.services.lifecycle

import android.content.SharedPreferences
import androidx.annotation.MainThread
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.queue.PlaybackPersistentQueue
import app.n_zik.android.components.settings.accounts.useLoginForSearchKey
import app.n_zik.android.utils.pauseSearchHistoryKey
import app.n_zik.android.components.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.core.network.fullOfflineModeKey
import app.n_zik.android.enums.AudioQualityFormat
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.enums.ImageQualityFormat
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.enums.downloadQualityFormatKey
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoEncryptedHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoHomeBrowsePreference
import app.n_zik.android.utils.activeProfileKey
import app.n_zik.android.utils.artistThumbnailRoundnessDpKey
import app.n_zik.android.utils.audioQualityFormatKey
import app.n_zik.android.utils.audioReverbPresetKey
import app.n_zik.android.utils.bassboostEnabledKey
import app.n_zik.android.utils.bassboostLevelKey
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.customColorKey
import app.n_zik.android.utils.customThemeDark_accentKey
import app.n_zik.android.utils.customThemeLight_accentKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.coroutines.runPeriodically
import app.n_zik.android.utils.cropVideoThumbnailsKey
import app.n_zik.android.utils.crossfadeDurationKey
import app.n_zik.android.utils.crossfadeEnabledKey
import app.n_zik.android.utils.crossfadeGaplessKey
import app.n_zik.android.utils.discoverKey
import app.n_zik.android.utils.encryptedPreferences
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.imageQualityFormatKey
import app.n_zik.android.utils.loudnessBaseGainKey
import app.n_zik.android.utils.notificationPlayerFirstIconKey
import app.n_zik.android.utils.notificationPlayerSecondIconKey
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.pauseBetweenSongsKey
import app.n_zik.android.utils.persistentQueueKey
import app.n_zik.android.utils.playbackDurationKey
import app.n_zik.android.utils.playbackPitchKey
import app.n_zik.android.utils.playbackSpeedKey
import app.n_zik.android.utils.playbackVolumeKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.profilePreferences
import app.n_zik.android.utils.queueLoopTypeKey
import app.n_zik.android.utils.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.utils.setGlobalVolume
import app.n_zik.android.utils.skipSilenceKey
import app.n_zik.android.utils.thumbnailRoundnessDpKey
import app.n_zik.android.utils.uiRoundnessDpKey
import app.n_zik.android.utils.volumeBoostLevelKey
import app.n_zik.android.utils.volumeNormalizationKey
import app.n_zik.android.widget.refreshHomeWidgets

@UnstableApi
internal class PlaybackServicePreferences(
    private val service: PlayerServiceModern,
) {
    private val encryptedPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isAutoEncryptedHomeBrowsePreference(key)) {
            service.session.refreshAutomotiveBrowse()
            refreshHomeWidgets(service)
        }
        service.events.discordPresence.onEncryptedPreferenceChanged(key)
        service.events.lastFmScrobbling.onEncryptedPreferenceChanged(key)
    }
    var isPersistentQueueEnabled: Boolean = false

    private var boundSessionPreferences: SharedPreferences? = null

    private val sessionProfileListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == activeProfileKey) {
            service.commands.menuQueueEdits.invalidate()
            service.boundaries.trackBoundaryPause.cancel()
            boundSessionPreferences?.unregisterOnSharedPreferenceChangeListener(service)
            boundSessionPreferences = service.preferences
            boundSessionPreferences?.registerOnSharedPreferenceChangeListener(service)
            service.boundaries.refreshTrackBoundaryPause()
            service.session.refreshSessionAccess()
            service.widgets.refreshArtworkWidgets()
        }
    }

    fun applyPlaybackTuning(source: SharedPreferences, key: String? = null) {
        if (key == null || key == playbackSpeedKey || key == playbackPitchKey) {
            service.player.playbackParameters = PlaybackParameters(
                source.getFloat(playbackSpeedKey, 1f),
                source.getFloat(playbackPitchKey, 1f),
            )
        }
        if (key == null || key == playbackVolumeKey) {
            val volume = source.getFloat(playbackVolumeKey, 1f)
            service.player.setGlobalVolume(volume)
            if (!service.crossfade.isCrossfading) service.player.volume = volume
        }
    }

    fun refreshAutoCardArtwork() {
        service.coroutineScope.launch(NzikDispatchers.UI) {
            val session = service.session
            if (session.hasSession) session.mediaLibrarySessionCallback.refreshChangedArtwork(session.mediaSession)
        }
    }

    fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            colorPaletteModeKey, colorPaletteNameKey, customColorKey, customThemeDark_accentKey, customThemeLight_accentKey ->
                refreshAutoCardArtwork()
        }
        if (isAutoHomeBrowsePreference(key)) service.session.refreshAutomotiveBrowse()
        if (key == useLoginForSearchKey || key == pauseSearchHistoryKey) service.session.refreshAutomotiveSearch()
        if (sharedPreferences != null &&
            (key == null || key == playbackSpeedKey || key == playbackPitchKey || key == playbackVolumeKey)
        ) {
            applyPlaybackTuning(sharedPreferences, key)
        }
        if (key == null || key == playbackDurationKey) service.boundaries.refreshMedley()
        when (key) {
            dynamicThemeRespectBrightnessKey, colorPaletteModeKey,
            uiRoundnessDpKey, thumbnailRoundnessDpKey, artistThumbnailRoundnessDpKey, null -> service.widgets.refreshArtworkWidgets()
            cropVideoThumbnailsKey -> service.coroutineScope.launch(NzikDispatchers.UI) {
                service.widgets.refreshArtworkWidgets()
                service.session.refreshArtwork()
            }
            fullOfflineModeKey -> service.session.refreshSessionAccess()
            pauseBetweenSongsKey -> service.boundaries.refreshTrackBoundaryPause()
            parentalControlEnabledKey -> if (sharedPreferences != null) {
                service.policy.refreshParentalPlaybackPolicy(sharedPreferences.getBoolean(parentalControlEnabledKey, false))
            }
            crossfadeEnabledKey, crossfadeDurationKey, crossfadeGaplessKey -> {
                if (key == crossfadeEnabledKey) service.boundaries.refreshTrackBoundaryPause()
                service.preparation.armCrossfade(reusePendingPreparation = true)
            }
            // Issue #866 (gh-866): the discover state lives in this preference - NZikRadio
            // .toggleDiscover (in-app buttons, AA, notification), the settings toggle, and the
            // showReminderIfNeeded auto-correction all write it in-process, so one listener keeps
            // the discover command button icon (discover / discover_stop) in sync on every path.
            discoverKey, notificationPlayerFirstIconKey, notificationPlayerSecondIconKey ->
                service.notifications.updateDefaultNotification()

            persistentQueueKey -> if (sharedPreferences != null) {
                isPersistentQueueEnabled =
                    sharedPreferences.getBoolean(key, isPersistentQueueEnabled)
            }

            volumeNormalizationKey, loudnessBaseGainKey, volumeBoostLevelKey -> service.audioEffects.maybeNormalizeVolume()

            resumePlaybackWhenDeviceConnectedKey -> service.routes.maybeResumePlaybackWhenDeviceConnected()

            skipSilenceKey -> if (sharedPreferences != null) {
                service.player.skipSilenceEnabled = sharedPreferences.getBoolean(key, false)
            }

            queueLoopTypeKey -> {
                service.player.repeatMode =
                    sharedPreferences?.getEnum(queueLoopTypeKey, QueueLoopType.Default)?.type
                        ?: QueueLoopType.Default.type
            }

            bassboostLevelKey, bassboostEnabledKey -> service.audioEffects.maybeBassBoost()
            audioReverbPresetKey -> service.audioEffects.maybeReverb()
            audioQualityFormatKey -> {
                service.audioQualityFormat = sharedPreferences?.getEnum(audioQualityFormatKey, AudioQualityFormat.Auto)
                    ?: AudioQualityFormat.Auto
                Timber.tag("NZik_Network").i("PlayerServiceModern: Audio Quality CHANGED to: ${service.audioQualityFormat}")

                // Force update UI and internal state
                service.notifications.updateDefaultNotification()
                service.updateWidgets()
            }
            imageQualityFormatKey -> {
                service.imageQualityFormat = sharedPreferences?.getEnum(imageQualityFormatKey, ImageQualityFormat.Auto)
                    ?: ImageQualityFormat.Auto
                Timber.tag("NZik_Network").i("PlayerServiceModern: Image Quality CHANGED to: ${service.imageQualityFormat}")
            }
            downloadQualityFormatKey -> {
                val downloadQuality = sharedPreferences?.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
                    ?: DownloadQualityFormat.Auto
                Timber.tag("NZik_Network").i("PlayerServiceModern: Download Quality CHANGED to: $downloadQuality")
            }
        }
    }

    val persistentQueue = PlaybackPersistentQueue(
        context = service,
        coroutineScope = service.coroutineScope,
        player = { service.player },
        isDestroying = { service.playbackLifecycle.isDestroying },
        isPersistentQueueEnabled = { isPersistentQueueEnabled },
        restoreStartupQueueIfUnowned = { service.session.mediaLibrarySessionCallback.restoreStartupQueueIfUnowned(it) },
        resumePlayback = { service.binder.gracefulPlay() },
    )

    @MainThread
    fun maybeSavePlayerQueue(finalSnapshot: Boolean = false, saveEmpty: Boolean = false) {
        if (!isPersistentQueueEnabled || service.players.currentPlayer == null || (service.playbackLifecycle.isDestroying && !finalSnapshot)) return
        persistentQueue.save(service.player, saveEmpty)
    }

    fun maybeRestorePlayerQueue() {
        if (!isPersistentQueueEnabled) return
        persistentQueue.restore()
    }

    fun registerProfileListeners() {
        boundSessionPreferences = service.preferences
        boundSessionPreferences?.registerOnSharedPreferenceChangeListener(service)
        service.profilePreferences.registerOnSharedPreferenceChangeListener(sessionProfileListener)
    }

    fun registerEncryptedListener() =
        service.encryptedPreferences.registerOnSharedPreferenceChangeListener(encryptedPrefsListener)

    fun unregisterListeners() {
        service.profilePreferences.unregisterOnSharedPreferenceChangeListener(sessionProfileListener)
        boundSessionPreferences?.unregisterOnSharedPreferenceChangeListener(service)
        service.encryptedPreferences.unregisterOnSharedPreferenceChangeListener(encryptedPrefsListener)
    }

    fun readInitialSettings() {
        isPersistentQueueEnabled = service.preferences.getBoolean(persistentQueueKey, false)

        service.audioQualityFormat = service.preferences.getEnum(audioQualityFormatKey, AudioQualityFormat.Auto)
        service.imageQualityFormat = service.preferences.getEnum(imageQualityFormatKey, ImageQualityFormat.Auto)
        Timber.tag("NZik_Network").i("PlayerServiceModern: Initialized with Audio Quality: ${service.audioQualityFormat}, Image Quality: ${service.imageQualityFormat}, Download Quality: ${service.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)}")
    }

    fun schedulePeriodicQueueSave() {
        if (isPersistentQueueEnabled) {
            service.coroutineScope.launch(NzikDispatchers.UI) { runPeriodically(30_000) { maybeSavePlayerQueue() } }
        }
    }
}
