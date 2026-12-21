package app.n_zik.android.data.migration

import android.content.Context
import timber.log.Timber

import app.n_zik.android.data.settings.discordAvatarKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.isDiscordBrowsingEnabledKey
import app.n_zik.android.data.settings.isDiscordPresenceEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.useYtLoginOnlyForBrowseKey
import app.n_zik.android.data.settings.ytAccountChannelHandleKey
import app.n_zik.android.data.settings.ytAccountEmailKey
import app.n_zik.android.data.settings.ytAccountNameKey
import app.n_zik.android.data.settings.ytAccountThumbnailKey
import app.n_zik.android.data.settings.ytAuthUserKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.ytDataSyncIdKey
import app.n_zik.android.data.settings.ytVisitorDataKey

internal fun Context.migrateCredentialsToEncrypted() {
    val keysToMigrateString = listOf(
        ytCookieKey, ytVisitorDataKey, ytDataSyncIdKey, ytAuthUserKey, ytAccountNameKey, ytAccountEmailKey,
        ytAccountChannelHandleKey, ytAccountThumbnailKey, discordPersonalAccessTokenKey,
        discordAvatarKey, discordUsernameKey
    )
    val keysToMigrateBoolean = listOf(
        enableYouTubeLoginKey, enableYouTubeSyncKey, useYtLoginOnlyForBrowseKey,
        isDiscordPresenceEnabledKey, isDiscordBrowsingEnabledKey
    )

    val edit = preferences.edit()
    val encryptedEdit = encryptedPreferences.edit()
    var migrated = false

    for (key in keysToMigrateString) {
        if (preferences.contains(key)) {
            val value = preferences.getString(key, null)
            if (value != null) {
                encryptedEdit.putString(key, value)
                edit.remove(key)
                migrated = true
            }
        }
    }

    for (key in keysToMigrateBoolean) {
        if (preferences.contains(key)) {
            val value = preferences.getBoolean(key, false)
            encryptedEdit.putBoolean(key, value)
            edit.remove(key)
            migrated = true
        }
    }

    if (migrated) {
        encryptedEdit.commit()
        edit.commit()
        Timber.tag("MainApplication").i("Migrated credentials to encryptedPreferences")
    }
}
