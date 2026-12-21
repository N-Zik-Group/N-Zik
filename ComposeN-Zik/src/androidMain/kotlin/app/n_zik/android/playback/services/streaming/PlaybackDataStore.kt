package app.n_zik.android.playback.services.streaming

import java.util.Collections

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileDataPrefs

internal const val PLAYBACK_METADATA_LIMIT = 128

internal fun <T> playbackMetadataCache(): MutableMap<String, T> =
    Collections.synchronizedMap(object : LinkedHashMap<String, T>(PLAYBACK_METADATA_LIMIT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>): Boolean =
            size > PLAYBACK_METADATA_LIMIT
    })

/** Legacy playback_data rows have no verifiable owner and cannot be restored. */
internal object PlaybackDataStore {
    private val ProfileStorageIdentity.key get() = "playback_clients_$generation"

    fun saveStreamClient(context: Context, videoId: String, streamClient: String) {
        val owner = boundProcessStorageIdentity() ?: return
        if (!isCurrentProcessStorageProfile(context, owner)) return
        save(context, owner, videoId, streamClient)
    }

    @Synchronized
    internal fun save(context: Context, owner: ProfileStorageIdentity, videoId: String, streamClient: String) {
        runCatching {
            val clients = loadStreamClients(context, owner).toMutableMap()
            clients.remove(videoId)
            clients[videoId] = streamClient
            while (clients.size > PLAYBACK_METADATA_LIMIT) clients.remove(clients.keys.first())
            profileDataPrefs(context, owner.id).edit { putString(owner.key, Json.encodeToString(clients)) }
        }.onFailure { Timber.tag("PlaybackDataStore").w(it, "Could not persist stream clients") }
    }

    @Synchronized
    fun clearStreamClients(context: Context) {
        val owner = boundProcessStorageIdentity() ?: return
        profileDataPrefs(context, owner.id).edit { remove(owner.key) }
    }

    @Synchronized
    fun loadStreamClients(context: Context, owner: ProfileStorageIdentity): Map<String, String> =
        runCatching {
            val encoded = profileDataPrefs(context, owner.id).getString(owner.key, null) ?: return emptyMap()
            Json.decodeFromString<Map<String, String>>(encoded).toList().takeLast(PLAYBACK_METADATA_LIMIT).toMap()
        }.getOrElse {
            Timber.tag("PlaybackDataStore").w("Could not read stream clients (%s)", it.javaClass.simpleName)
            emptyMap()
        }
}
