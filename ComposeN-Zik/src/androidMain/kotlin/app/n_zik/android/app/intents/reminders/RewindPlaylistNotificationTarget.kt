package app.n_zik.android.app.intents.reminders

import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe
import kotlinx.coroutines.flow.first

import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.app.intents.entry.rewindPlaylistTargetFromIntent

/** New notifications identify a generated period inside the profile that posted them. */
internal data class RewindPlaylistNotificationTarget(
    val notificationPlaylistId: Long,
    val source: String? = null,
    val owner: ProfileStorageIdentity? = null,
) {
    fun toBundle(): Bundle = Bundle().apply {
        putLong("id", notificationPlaylistId)
        putString("source", source)
        putString("profile", owner?.id)
        putString("generation", owner?.generation)
    }

    companion object {
        fun fromIntent(intent: Intent?): RewindPlaylistNotificationTarget? {
            if (intent == null) return null
            val id = rewindPlaylistTargetFromIntent(intent) ?: return null
            if (!intent.hasExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_TARGET)) {
                return RewindPlaylistNotificationTarget(id)
            }
            return intent.getBundleExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_TARGET)
                ?.let(::fromBundle)?.takeIf { it.notificationPlaylistId == id && it.owner != null }
        }

        fun fromBundle(bundle: Bundle): RewindPlaylistNotificationTarget? {
            val id = bundle.getLong("id").takeIf { it > 0 } ?: return null
            val source = bundle.getString("source")
            val profile = bundle.getString("profile")
            val generation = bundle.getString("generation")
            if (source == null && profile == null && generation == null) return RewindPlaylistNotificationTarget(id)
            if (!RewindPlaylists.isGeneratedSourceId(source) || profile.isNullOrBlank() ||
                !isProfileIdSafe(profile) || generation.isNullOrBlank()
            ) return null
            return RewindPlaylistNotificationTarget(id, source, ProfileStorageIdentity(profile, generation))
        }
    }
}

internal suspend fun resolveRewindPlaylistNotification(
    context: Context,
    target: RewindPlaylistNotificationTarget,
): Long? {
    val owner = target.owner ?: ProfileWorkOwner.capture(context) ?: return null
    if (!ProfileWorkOwner.isBound(context, owner)) return null
    val row = (if (target.source == null) {
        Database.playlistTable.findById(target.notificationPlaylistId).first()
    } else Database.playlistTable.findAllByBrowseId(target.source).singleOrNull()) ?: return null
    return row.id.takeIf {
        ProfileWorkOwner.isBound(context, owner) && RewindPlaylists.isReservedName(row.name) &&
            row.browseId == RewindPlaylists.generatedSourceId(row.name) &&
            RewindPlaylists.visibility(context).visibleInLibrary(row.name)
    }
}
