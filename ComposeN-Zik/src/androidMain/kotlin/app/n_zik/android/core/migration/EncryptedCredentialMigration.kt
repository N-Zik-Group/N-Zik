package app.n_zik.android.core.migration

import android.content.Context
import timber.log.Timber

import app.n_zik.android.core.settings.discordAvatarKey
import app.n_zik.android.core.settings.discordPersonalAccessTokenKey
import app.n_zik.android.core.settings.discordUsernameKey
import app.n_zik.android.core.settings.enableYouTubeLoginKey
import app.n_zik.android.core.settings.enableYouTubeSyncKey
import app.n_zik.android.core.settings.encryptedPreferences
import app.n_zik.android.core.settings.isDiscordBrowsingEnabledKey
import app.n_zik.android.core.settings.isDiscordPresenceEnabledKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.useYtLoginOnlyForBrowseKey
import app.n_zik.android.core.settings.ytAccountChannelHandleKey
import app.n_zik.android.core.settings.ytAccountEmailKey
import app.n_zik.android.core.settings.ytAccountNameKey
import app.n_zik.android.core.settings.ytAccountThumbnailKey
import app.n_zik.android.core.settings.ytAuthUserKey
import app.n_zik.android.core.settings.ytCookieKey
import app.n_zik.android.core.settings.ytDataSyncIdKey
import app.n_zik.android.core.settings.ytVisitorDataKey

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
