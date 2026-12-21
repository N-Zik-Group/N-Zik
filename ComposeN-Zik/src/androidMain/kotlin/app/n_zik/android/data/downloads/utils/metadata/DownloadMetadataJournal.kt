package app.n_zik.android.data.downloads.utils.metadata

import app.n_zik.android.data.downloads.utils.startup.hasOwnedAttemptKey
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey
import app.n_zik.android.data.downloads.utils.submission.hasPublishedAttemptKey

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import timber.log.Timber

import app.n_zik.android.data.downloads.services.ProfileDownloadCommands

internal enum class DownloadMetadataStage {
    LYRICS, ARTWORK, ARTWORK_RETRY, ARTWORK_LAST_TRY;

    fun retry(): DownloadMetadataStage? = when (this) {
        ARTWORK -> ARTWORK_RETRY
        ARTWORK_RETRY -> ARTWORK_LAST_TRY
        else -> null
    }
}

/** Only an admitted attempt in the same profile generation may consume a checkpoint. */
@UnstableApi
internal class DownloadMetadataJournal(context: Context, owner: ProfileDownloadCommands) {
    private val prefs = context.getSharedPreferences(
        "download_metadata_${owner.consumer.id}", Context.MODE_PRIVATE,
    )
    private val prefix = "${owner.consumer.generation}:${owner.owner.id}:${owner.owner.generation}:"

    private fun key(songId: String, token: String) = "$prefix$token:$songId"

    fun checkpoint(songId: String, token: String, stage: DownloadMetadataStage) {
        if (!prefs.edit().putString(key(songId, token), stage.name).commit()) {
            Timber.tag("DownloadMetadata").w("Unable to persist the download metadata stage")
        }
    }

    fun clear(songId: String, token: String, durable: Boolean = false) {
        val editor = prefs.edit().remove(key(songId, token))
        if (!durable) editor.apply()
        else if (!editor.commit()) Timber.tag("DownloadMetadata").w("Unable to clear the download metadata stage")
    }

    fun reconcile(
        requests: Collection<DownloadRequest>,
        isRegistered: (String, String) -> Boolean,
        restore: (DownloadRequest, String, DownloadMetadataStage) -> Unit,
    ) {
        val remaining = prefs.all.toMutableMap()
        if (remaining.isEmpty()) return
        for (request in requests) {
            val token = downloadAddToken(request.data) ?: continue
            if (!isCanonicalDownloadId(request.id) || !request.hasPublishedAttemptKey()) continue
            if (request.hasOwnedAttemptKey() && request.cacheKey != downloadAttemptCacheKey(request.id, token)) continue
            val key = key(request.id, token)
            val value = remaining[key] ?: continue
            val stage = DownloadMetadataStage.entries.firstOrNull { it.name == value } ?: continue
            remaining.remove(key)
            restore(request, token, stage)
        }
        // A submission may register before Media3 opens its index and before its add reaches the worker.
        val editor = prefs.edit()
        for (key in remaining.keys) {
            if (key.startsWith(prefix)) {
                val attempt = key.removePrefix(prefix)
                if (isRegistered(attempt.substringAfter(':'), attempt.substringBefore(':'))) continue
            }
            editor.remove(key)
        }
        editor.apply()
    }
}

private val canonicalVideoId = Regex("[A-Za-z0-9_-]{11}")

internal fun isCanonicalDownloadId(id: String): Boolean = id.matches(canonicalVideoId)
