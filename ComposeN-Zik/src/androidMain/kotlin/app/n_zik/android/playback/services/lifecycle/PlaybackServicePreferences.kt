package app.n_zik.android.playback.services.lifecycle

import android.content.SharedPreferences
import androidx.annotation.MainThread
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.components.settings.accounts.useLoginForSearchKey
import app.n_zik.android.components.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.core.network.fullOfflineModeKey
import app.n_zik.android.core.profiles.activeProfileKey
import app.n_zik.android.core.profiles.profilePreferences
import app.n_zik.android.core.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.core.settings.audioQualityFormatKey
import app.n_zik.android.core.settings.audioReverbPresetKey
import app.n_zik.android.core.settings.bassboostEnabledKey
import app.n_zik.android.core.settings.bassboostLevelKey
import app.n_zik.android.core.settings.colorPaletteModeKey
import app.n_zik.android.core.settings.colorPaletteNameKey
import app.n_zik.android.core.settings.cropVideoThumbnailsKey
import app.n_zik.android.core.settings.crossfadeDurationKey
import app.n_zik.android.core.settings.crossfadeEnabledKey
import app.n_zik.android.core.settings.crossfadeGaplessKey
import app.n_zik.android.core.settings.customColorKey
import app.n_zik.android.core.settings.customThemeDark_accentKey
import app.n_zik.android.core.settings.customThemeLight_accentKey
import app.n_zik.android.core.settings.discoverKey
import app.n_zik.android.core.settings.encryptedPreferences
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.imageQualityFormatKey
import app.n_zik.android.core.settings.loudnessBaseGainKey
import app.n_zik.android.core.settings.notificationPlayerFirstIconKey
import app.n_zik.android.core.settings.notificationPlayerSecondIconKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.pauseBetweenSongsKey
import app.n_zik.android.core.settings.pauseSearchHistoryKey
import app.n_zik.android.core.settings.persistentQueueKey
import app.n_zik.android.core.settings.playbackDurationKey
import app.n_zik.android.core.settings.playbackPitchKey
import app.n_zik.android.core.settings.playbackSpeedKey
import app.n_zik.android.core.settings.playbackVolumeKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.queueLoopTypeKey
import app.n_zik.android.core.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.core.settings.skipSilenceKey
import app.n_zik.android.core.settings.thumbnailRoundnessDpKey
import app.n_zik.android.core.settings.uiRoundnessDpKey
import app.n_zik.android.core.settings.volumeBoostLevelKey
import app.n_zik.android.core.settings.volumeNormalizationKey
import app.n_zik.android.enums.media.AudioQualityFormat
import app.n_zik.android.enums.media.DownloadQualityFormat
import app.n_zik.android.enums.media.ImageQualityFormat
import app.n_zik.android.enums.player.QueueLoopType
import app.n_zik.android.enums.media.downloadQualityFormatKey
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoEncryptedHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoHomeBrowsePreference
import app.n_zik.android.playback.services.queue.PlaybackPersistentQueue
import app.n_zik.android.playback.utils.setGlobalVolume
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.coroutines.runPeriodically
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
