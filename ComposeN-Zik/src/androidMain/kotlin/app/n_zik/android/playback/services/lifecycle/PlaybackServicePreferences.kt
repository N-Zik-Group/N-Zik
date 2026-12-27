package app.n_zik.android.playback.services.lifecycle

import android.content.SharedPreferences
import androidx.annotation.MainThread
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.audioReverbPresetKey
import app.n_zik.android.data.settings.bassboostEnabledKey
import app.n_zik.android.data.settings.bassboostLevelKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.crossfadeDurationKey
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.crossfadeGaplessKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.customThemeLight_accentKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.imageQualityFormatKey
import app.n_zik.android.data.settings.loudnessBaseGainKey
import app.n_zik.android.data.settings.notificationPlayerFirstIconKey
import app.n_zik.android.data.settings.notificationPlayerSecondIconKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseBetweenSongsKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.playbackDurationKey
import app.n_zik.android.data.settings.playbackPitchKey
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.playbackVolumeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.data.settings.skipSilenceKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.volumeBoostLevelKey
import app.n_zik.android.data.settings.volumeNormalizationKey
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoEncryptedHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoHomeBrowsePreference
import app.n_zik.android.playback.services.queue.PlaybackPersistentQueue
import app.n_zik.android.playback.audio.setGlobalVolume
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.coroutines.runPeriodically
import app.n_zik.android.integration.widgets.refreshHomeWidgets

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
            refreshMediaVisibility()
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

    private fun refreshMediaVisibility() {
        service.coroutineScope.launch(NzikDispatchers.UI) {
            MediaVisibility.bind(service)
            service.events.discordPresence.refreshArtworkVisibility()
            service.widgets.refreshArtworkWidgets()
            if (service.session.hasSession) {
                service.session.refreshArtwork()
                service.notifications.updateDefaultNotification()
            }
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
            uiRoundnessDpKey, thumbnailRoundnessDpKey, artistThumbnailRoundnessDpKey -> service.widgets.refreshArtworkWidgets()
            hideMediaKey, null -> refreshMediaVisibility()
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
