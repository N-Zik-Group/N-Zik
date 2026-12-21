package app.n_zik.android.data.profiles.runtime

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.core.notifications.cancelProfileNotifications
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.data.downloads.services.MyDownloadService
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.saveProfileLastUsed
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity

internal fun executeRegisteredProfileSwitch(profile: String, context: Context): Boolean =
    profileStorageIdentity(context, profile)?.let { executeRegisteredProfileSwitch(it, context) } == true

internal fun executeRegisteredProfileSwitch(profile: ProfileStorageIdentity, context: Context): Boolean =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        if (profileStorageIdentity(context, profile.id) != profile) {
            return@withProfileStorageMutation false
        }
        executeProfileSwitch(profile.id, context)
    }

/** Persists a profile switch before preparing the services and channels for process exit. */
internal fun executeProfileSwitch(profile: String, context: Context): Boolean {
    val leftProfile = getActiveProfile(context)

    if (!flushOutgoingProfile(context)) return false
    if (!setActiveProfile(profile, context)) return false

    // Pending notifications survive process death, so cancel them on the outgoing channels.
    cancelProfileNotifications(context, leftProfile)

    context.saveProfileLastUsed(profile, System.currentTimeMillis(), commit = true)

    context.stopService(context.intent<PlayerServiceModern>())
    context.stopService(context.intent<MyDownloadService>())

    (context as? Activity)?.finishAffinity()

    // The incoming channels must exist before the caller exits the process.
    ensureProfileChannels(context, profile)
    return true
}

private fun flushOutgoingProfile(context: Context): Boolean {
    return try {
        val flushed = context.preferences.edit().commit() &&
            context.encryptedPreferences.edit().commit()
        if (!flushed) Timber.tag("ProfileRuntimeSwitch").w("Unable to flush outgoing profile preferences")
        flushed
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("ProfileRuntimeSwitch").w(error, "Unable to access outgoing profile preferences")
        false
    }
}
