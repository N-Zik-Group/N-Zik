package app.n_zik.android.feature.settings.components.common.reset

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.rewind.data.scheduleRewindWork
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.checkBetaUpdatesKey
import app.n_zik.android.data.settings.checkUpdateStateKey
import app.n_zik.android.data.settings.exoPlayerMinTimeForEventKey
import app.n_zik.android.data.settings.otherLanguageAppUpdateKey
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.playbackDurationKey
import app.n_zik.android.data.settings.playbackPitchKey
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.playbackVolumeKey
import app.n_zik.android.data.settings.playerBackdropKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.options.ExoPlayerMinTimeForEvent
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.core.privacy.blockScreenCaptureKey

private val additionalProfileSettingKeys = setOf(
    checkUpdateStateKey, checkBetaUpdatesKey, otherLanguageAppUpdateKey, "updateTranslationActive",
    // Player menu controls are profile settings; leave the device's physical volume alone.
    playbackSpeedKey, playbackPitchKey, playbackVolumeKey, playbackDurationKey, playerBackdropKey,
)

// DataStoreUtils declares first-run read defaults for these controls. Deep-link consumption
// markers and onboarding flags in the same global store are user/session state, not settings.
private val rewindSettingKeys = setOf(
    DataStoreUtils.KEY_REWIND_ENABLED, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED,
    DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, DataStoreUtils.KEY_REWIND_GLOBAL_ENABLED,
    DataStoreUtils.KEY_REWIND_MONTHLY_NOTIF_ENABLED, DataStoreUtils.KEY_REWIND_YEARLY_NOTIF_ENABLED,
    DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED,
    DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED,
    DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_NOTIF_ENABLED,
    DataStoreUtils.KEY_REWIND_BGM_ENABLED, DataStoreUtils.KEY_REWIND_BGM_VOLUME,
)

private val listenTogetherSettingKeys = setOf(
    ListenTogetherClient.PREF_AUTO_APPROVAL, ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS,
    ListenTogetherClient.PREF_HISTORY, ListenTogetherManager.PREF_SYNC_HOST_VOLUME,
)

/** Restores controls outside the historical category resets using their first-run read defaults. */
internal fun resetAdditionalSettingsDefaults(context: Context) {
    context.preferences.removeSettings(additionalProfileSettingKeys)
    resetRewindSettingsDefaults(context)
    resetListenTogetherSettingsDefaults(context)
}

internal fun resetRewindSettingsDefaults(context: Context) {
    DataStoreUtils.prefs(context).removeSettings(rewindSettingKeys)
    scheduleRewindWork(context)
}

internal fun applyPrivacyDefaults(preferences: SharedPreferences) {
    preferences.edit {
        putBoolean(pauseSearchHistoryKey, false)
        putBoolean(pauseListenHistoryKey, false)
        putEnum(exoPlayerMinTimeForEventKey, ExoPlayerMinTimeForEvent.`20s`)
        SearchHistoryStore.pages.forEach { page -> remove(SearchHistoryStore.enabledKey(page)) }
        remove(blockScreenCaptureKey)
        remove(PermissionUsageJournal.PAUSED_KEY)
    }
}

/** Restores device-wide room controls while preserving the server, session and blocklist. */
internal fun resetListenTogetherSettingsDefaults(context: Context) {
    DataStoreUtils.prefs(context).removeSettings(listenTogetherSettingKeys)
    ListenTogetherManager.getInstance()?.refreshSyncHostVolumePreference()
}

private fun SharedPreferences.removeSettings(keys: Set<String>) {
    val editor = edit()
    keys.forEach { key -> editor.remove(key) }
    editor.apply()
}
