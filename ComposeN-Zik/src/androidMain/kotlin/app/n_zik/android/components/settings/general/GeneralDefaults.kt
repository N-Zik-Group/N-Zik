package app.n_zik.android.components.settings.general

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import app.n_zik.android.components.dialog.settings.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.settings.DEFAULT_LOUDNESS_BASE_GAIN
import app.n_zik.android.core.settings.audioReverbPresetKey
import app.n_zik.android.core.settings.autoLoadSongsInQueueKey
import app.n_zik.android.core.settings.bassboostEnabledKey
import app.n_zik.android.core.settings.bassboostLevelKey
import app.n_zik.android.core.settings.closeWithBackButtonKey
import app.n_zik.android.core.settings.closebackgroundPlayerKey
import app.n_zik.android.core.settings.crossfadeDurationKey
import app.n_zik.android.core.settings.crossfadeEnabledKey
import app.n_zik.android.core.settings.crossfadeGaplessKey
import app.n_zik.android.core.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.core.settings.discoverKey
import app.n_zik.android.core.settings.enablePictureInPictureAutoKey
import app.n_zik.android.core.settings.enablePictureInPictureKey
import app.n_zik.android.core.settings.excludeDislikedAlbumsKey
import app.n_zik.android.core.settings.excludeDislikedArtistsKey
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.core.settings.handleAudioFocusEnabledKey
import app.n_zik.android.core.settings.isPauseOnVolumeZeroEnabledKey
import app.n_zik.android.core.settings.jumpPreviousKey
import app.n_zik.android.core.settings.keepPlayerMinimizedKey
import app.n_zik.android.core.settings.languageAppKey
import app.n_zik.android.core.settings.loudnessBaseGainKey
import app.n_zik.android.core.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.minimumSilenceDurationKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.pauseBetweenSongsKey
import app.n_zik.android.core.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.core.settings.persistentQueueKey
import app.n_zik.android.core.settings.pipModuleKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.putEnum
import app.n_zik.android.core.settings.resumePlaybackOnStartKey
import app.n_zik.android.core.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.core.settings.skipMediaOnErrorKey
import app.n_zik.android.core.settings.skipSilenceKey
import app.n_zik.android.core.settings.useVolumeKeysToChangeSongKey
import app.n_zik.android.core.settings.volumeBoostLevelKey
import app.n_zik.android.core.settings.volumeNormalizationKey
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.enums.preferences.DurationInMinutes
import app.n_zik.android.enums.preferences.Languages
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.enums.player.PauseBetweenSongs
import app.n_zik.android.enums.player.PipModule
import app.n_zik.android.enums.media.PresetsReverb
import app.n_zik.android.utils.configuration.shouldRecreateActivity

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
    putBoolean(crossfadeEnabledKey, false)
    putInt(crossfadeDurationKey, 3000)
    putBoolean(crossfadeGaplessKey, false)
    putEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
    putBoolean(discoverKey, false)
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
