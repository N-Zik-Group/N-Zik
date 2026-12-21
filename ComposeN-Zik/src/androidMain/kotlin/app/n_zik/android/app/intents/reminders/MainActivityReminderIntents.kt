package app.n_zik.android.app.intents.reminders

import android.content.Context
import android.content.Intent

import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.app.intents.entry.consumeRewindDeckExtras
import app.n_zik.android.app.intents.entry.consumeRewindPlaylistExtras
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.app.intents.entry.rewindDeckTargetFromIntent
import app.n_zik.android.app.intents.entry.rewindDeckTargetMarker

/** The saved markers also reject repeated delivery from Android's task record. */
internal fun Context.consumeRewindReminderIntent(
    intent: Intent?,
    onDeck: (Pair<Int, Int>) -> Unit,
    onPlaylist: (RewindPlaylistNotificationTarget) -> Unit,
) {
    val deck = rewindDeckTargetFromIntent(
        intent,
        DataStoreUtils.getInt(this, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0),
    )
    if (deck != null) {
        onDeck(deck)
        DataStoreUtils.saveInt(
            this,
            DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED,
            rewindDeckTargetMarker(deck.first, deck.second),
        )
    }

    val playlist = RewindPlaylistNotificationTarget.fromIntent(intent)
    if (playlist != null) {
        val owner = playlist.owner
        if (owner == null) {
            val lastId = DataStoreUtils.getLong(this, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED)
            if (playlist.notificationPlaylistId != lastId) {
                onPlaylist(playlist)
                DataStoreUtils.saveLong(this, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, playlist.notificationPlaylistId)
            }
        } else if (ProfileWorkOwner.isBound(this, owner)) {
            val key = "${DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED}_${owner.id}"
            val marker = "${owner.generation}:${playlist.notificationPlaylistId}:${playlist.source}"
            if (DataStoreUtils.getString(this, key) != marker) {
                onPlaylist(playlist)
                DataStoreUtils.saveString(this, key, marker)
            }
        }
    }

    consumeRewindDeckExtras(intent)
    consumeRewindPlaylistExtras(intent)
}
