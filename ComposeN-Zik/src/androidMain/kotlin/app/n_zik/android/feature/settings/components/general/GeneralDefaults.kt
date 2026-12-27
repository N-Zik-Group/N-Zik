package app.n_zik.android.feature.settings.components.general

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import app.n_zik.android.feature.settings.dialog.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.DEFAULT_LOUDNESS_BASE_GAIN
import app.n_zik.android.data.settings.audioReverbPresetKey
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.bassboostEnabledKey
import app.n_zik.android.data.settings.bassboostLevelKey
import app.n_zik.android.data.settings.closeWithBackButtonKey
import app.n_zik.android.data.settings.closebackgroundPlayerKey
import app.n_zik.android.data.settings.crossfadeDurationKey
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.crossfadeGaplessKey
import app.n_zik.android.data.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.enablePictureInPictureAutoKey
import app.n_zik.android.data.settings.enablePictureInPictureKey
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.handleAudioFocusEnabledKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.isPauseOnVolumeZeroEnabledKey
import app.n_zik.android.data.settings.jumpPreviousKey
import app.n_zik.android.data.settings.keepPlayerMinimizedKey
import app.n_zik.android.data.settings.languageAppKey
import app.n_zik.android.data.settings.loudnessBaseGainKey
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.minimumSilenceDurationKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseBetweenSongsKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.pipModuleKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.resumePlaybackOnStartKey
import app.n_zik.android.data.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.data.settings.skipMediaOnErrorKey
import app.n_zik.android.data.settings.skipSilenceKey
import app.n_zik.android.data.settings.useVolumeKeysToChangeSongKey
import app.n_zik.android.data.settings.volumeBoostLevelKey
import app.n_zik.android.data.settings.volumeNormalizationKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.DefaultPlaybackFadeDuration
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.player.options.PauseBetweenSongs
import app.n_zik.android.feature.player.options.PipModule
import app.n_zik.android.core.media.options.PresetsReverb
import app.n_zik.android.core.configuration.shouldRecreateActivity

/** Restores General settings without touching saved queue contents or account data. */
internal fun applyGeneralDefaults(context: Context, resetLocales: Boolean = true) {
    context.preferences.edit {
        applyPlaybackQueueDefaults()
        putEnum(languageAppKey, Languages.System)
        putBoolean(closebackgroundPlayerKey, false)
        putBoolean(closeWithBackButtonKey, true)
        putBoolean(skipSilenceKey, false)
        putBoolean(volumeNormalizationKey, false)
        putFloat(volumeBoostLevelKey, 0f)
        putBoolean(keepPlayerMinimizedKey, true)
        putBoolean(disableClosingPlayerSwipingDownKey, false)
        putBoolean(useVolumeKeysToChangeSongKey, false)
        putLong(minimumSilenceDurationKey, 2_000_000L)
        putFloat(loudnessBaseGainKey, DEFAULT_LOUDNESS_BASE_GAIN)
        putBoolean(bassboostEnabledKey, false)
        putFloat(bassboostLevelKey, 0f)
        putEnum(audioReverbPresetKey, PresetsReverb.NONE)
        putBoolean(handleAudioFocusEnabledKey, true)
        putBoolean(enablePictureInPictureKey, false)
        putBoolean(enablePictureInPictureAutoKey, false)
        putEnum(pipModuleKey, PipModule.Cover)
    }
    if (resetLocales) resetGeneralApplicationLocales()
    AppShortcutsSettingsDialog.reset(context)
}

internal fun resetGeneralApplicationLocales() {
    if (shouldRecreateActivity(Database.isClosed) && !AppCompatDelegate.getApplicationLocales().isEmpty) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    }
}

/** Restores the three cards shown under Playback without changing other categories. */
internal fun applyPlaybackDefaults(context: Context) {
    context.preferences.edit {
        applyPlaybackQueueDefaults()
        putBoolean(parentalControlEnabledKey, false)
    }
}

private fun SharedPreferences.Editor.applyPlaybackQueueDefaults() {
    putBoolean(persistentQueueKey, false)
    putBoolean(resumePlaybackOnStartKey, false)
    putBoolean(resumePlaybackWhenDeviceConnectedKey, false)
    putBoolean(skipMediaOnErrorKey, false)
    putEnum(pauseBetweenSongsKey, PauseBetweenSongs.`0`)
    putEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
    putEnum(maxSongsInQueueAndroidAutoKey, MaxSongs.Unlimited)
    putEnum(playbackFadeAudioDurationKey, DefaultPlaybackFadeDuration)
    putBoolean(crossfadeEnabledKey, false)
    putInt(crossfadeDurationKey, 3000)
    putBoolean(crossfadeGaplessKey, false)
    putEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
    putBoolean(discoverKey, false)
    putBoolean(miniPlayerQualityKey, true)
    putBoolean(playerMenuQualityKey, true)
    putBoolean(playerTimelineQualityKey, true)
    putBoolean(isPauseOnVolumeZeroEnabledKey, false)
    putBoolean(pauseOnHeadphoneDisconnectKey, true)
    putEnum(excludeDislikedSongsKey, DislikeMode.Enabled)
    putEnum(excludeDislikedArtistsKey, DislikeMode.Enabled)
    putEnum(excludeDislikedAlbumsKey, DislikeMode.Enabled)
    putBoolean(autoLoadSongsInQueueKey, true)
    putString(jumpPreviousKey, "3")
}

/** Compatibility entry for the category reset, retaining its synchronous writes. */
@Composable
fun DefaultGeneralSettings(context: Context) {
    applyGeneralDefaults(context)
}
