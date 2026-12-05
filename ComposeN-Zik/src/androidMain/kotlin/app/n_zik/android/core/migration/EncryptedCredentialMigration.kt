package app.n_zik.android.core.migration

import android.content.Context
import timber.log.Timber

import app.n_zik.android.utils.discordAvatarKey
import app.n_zik.android.utils.discordPersonalAccessTokenKey
import app.n_zik.android.utils.discordUsernameKey
import app.n_zik.android.utils.enableYouTubeLoginKey
import app.n_zik.android.utils.enableYouTubeSyncKey
import app.n_zik.android.utils.encryptedPreferences
import app.n_zik.android.utils.isDiscordBrowsingEnabledKey
import app.n_zik.android.utils.isDiscordPresenceEnabledKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.useYtLoginOnlyForBrowseKey
import app.n_zik.android.utils.ytAccountChannelHandleKey
import app.n_zik.android.utils.ytAccountEmailKey
import app.n_zik.android.utils.ytAccountNameKey
import app.n_zik.android.utils.ytAccountThumbnailKey
import app.n_zik.android.utils.ytAuthUserKey
import app.n_zik.android.utils.ytCookieKey
import app.n_zik.android.utils.ytDataSyncIdKey
import app.n_zik.android.utils.ytVisitorDataKey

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
