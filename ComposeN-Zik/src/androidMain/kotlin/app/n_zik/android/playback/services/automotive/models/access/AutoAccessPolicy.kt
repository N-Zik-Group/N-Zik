package app.n_zik.android.playback.services.automotive.models.access

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.runInterruptible

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.sabr.downloadAvailable
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.streaming.probeCacheEntry
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences

/** Effective connectivity and click-time eligibility shared by automotive entry points. */
class AutoAccessPolicy(
    private val context: Context,
    private val database: Database,
    private val downloadHelper: MyDownloadHelper,
    private val binder: PlayerServiceModern.Binder?,
) {
    val online: Boolean get() = NetworkQualityHelper.isNetworkConnected(context)

    /** Remote actions cannot initiate work while physical or profile-forced offline. */
    fun allowsCommand(action: String): Boolean = when (action) {
        AutoSessionConstants.ACTION_START_RADIO ->
            binder?.isRadioActive == true || (online && binder?.player?.currentMediaItem?.isLocal == false)
        in NETWORK_COMMANDS -> online
        else -> true
    }

    /** Local files, completed downloads and known-length complete cache spans need no network. */
    private suspend fun offlineIds(candidates: List<String>): Set<String> {
        val downloads = downloadHelper.downloads.value
        return runInterruptible(NzikDispatchers.DATA) {
            val streaming = binder?.cache
            candidates.asSequence().distinct().filter { id ->
                val download = downloads[id]
                (download?.state == Download.STATE_COMPLETED &&
                    (binder?.downloadCache ?: downloadHelper.boundDownloadCache())?.downloadAvailable(download) != false) ||
                    streaming != null && probeCacheEntry(streaming, id) {
                        streaming.verifiedCompleteStreamingLength(id, streaming.streamingRendition(id), DigestUse.Availability)
                    }
            }.toSet()
        }
    }

    /** Keeps folder counts and origin filters consistent with the playable rows when offline. */
    internal suspend fun availableSongs(songs: List<Song>): List<Song> {
        if (online || songs.isEmpty()) return songs
        val available = offlineIds(songs.filterNot { it.isLocal }.map { it.id }.distinct())
        return songs.filter { it.isLocal || it.id in available }
    }

    /** Filters content policy while preserving the original occurrence of each track. */
    internal suspend fun permitted(items: List<MediaItem>, parentId: String? = null): List<IndexedValue<MediaItem>> {
        val excluded = if (parentId != null && reappliesExclusions(parentId)) {
            DislikedExclusion.excludedSongIds(context, database)
        } else emptySet()
        val parentalControl = AutoParentalControl(context)
        val sourceCandidates = items.withIndex().filter { (_, item) ->
            canonicalId(item) !in excluded && parentalControl.allowsItem(item)
        }
        return if (parentalControl.enabled && sourceCandidates.isNotEmpty()) {
            val profile = getActiveProfile(context)
            if (Database.FILE_NAME != Database.fileNameForProfile(profile)) return emptyList()
            val blockedIds = mutableSetOf<String>()
            sourceCandidates.map { canonicalId(it.value) }.distinct().chunked(500).forEach { ids ->
                database.songTable.findByIdsDirect(ids).filterNot { parentalControl.allowsTitle(it.title) }
                    .mapTo(blockedIds, Song::id)
            }
            if (getActiveProfile(context) != profile) return emptyList()
            sourceCandidates.filterNot { canonicalId(it.value) in blockedIds }
        } else sourceCandidates
    }

    internal suspend fun availableForPlayback(candidates: List<IndexedValue<MediaItem>>): List<IndexedValue<MediaItem>> {
        if (candidates.isEmpty() || online) return candidates
        val available = offlineIds(candidates.asSequence()
            .map { it.value }.filterNot { it.isLocal }.map(::canonicalId).toList())
        return candidates.filter { (_, item) -> item.isLocal || canonicalId(item) in available }
    }

    /** Keeps unavailable taps and duplicate occurrences unambiguous during playback. */
    suspend fun eligible(items: List<MediaItem>, parentId: String? = null): List<IndexedValue<MediaItem>> =
        availableForPlayback(permitted(items, parentId))

    companion object {
        fun canonicalId(item: MediaItem): String = item.localConfiguration?.customCacheKey
            ?: item.mediaId.substringAfterLast('/')

        private val NETWORK_COMMANDS = setOf(
            AutoSessionConstants.ACTION_TOGGLE_DOWNLOAD,
            AutoSessionConstants.ACTION_START_RADIO,
            AutoSessionConstants.ACTION_SEARCH,
            AutoSessionConstants.ACTION_TOGGLE_DISCOVER,
        )
        private val FILTERED_CATEGORIES = setOf(
            AutoSessionConstants.ID_SEARCH_SONGS,
            AutoSessionConstants.ID_SONGS_ALL,
            AutoSessionConstants.ID_SONGS_FAVORITES,
            AutoSessionConstants.ID_SONGS_DOWNLOADED,
            AutoSessionConstants.ID_SONGS_CACHED,
            AutoSessionConstants.ID_SONGS_TOP,
            AutoSessionConstants.ID_SONGS_HISTORY,
            AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS,
            AutoSessionConstants.ID_SONGS_ONDEVICE,
            AutoSessionConstants.ID_ALBUMS_LIBRARY,
            AutoSessionConstants.ID_ALBUMS_HISTORY,
            AutoSessionConstants.ID_ALBUMS_FAVORITES,
            AutoSessionConstants.ID_ARTISTS_LIBRARY,
            AutoSessionConstants.ID_ARTISTS_HISTORY,
            AutoSessionConstants.ID_ARTISTS_FAVORITES,
            AutoSessionConstants.ID_PLAYLISTS_LOCAL,
            AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE,
            AutoSessionConstants.ID_PLAYLISTS_YT,
            AutoSessionConstants.ID_PLAYLISTS_YT_ALL,
            AutoSessionConstants.ID_PLAYLISTS_YT_PLAYLISTS,
            AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS,
            AutoSessionConstants.ID_PLAYLISTS_HISTORY,
            AutoSessionConstants.ID_PLAYLISTS_PINNED,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR,
            PlayerServiceModern.SONG,
            PlayerServiceModern.SEARCHED,
        )

        /** Direct detail, Disliked and Quick Picks retain their deliberately separate policies. */
        fun reappliesExclusions(parentId: String): Boolean = autoOriginParent(parentId.removeSuffix("_SHUFFLE").removeSuffix("_PLAY_ALL").substringBefore('/')) in FILTERED_CATEGORIES
    }
}

/** Reads the active profile's parental policy for a browse or playback operation. */
internal class AutoParentalControl(context: Context) {
    val enabled = context.preferences.getBoolean(parentalControlEnabledKey, false)

    fun allowsTitle(title: String): Boolean =
        !enabled || (!title.hasExplicitPrefix() && !title.startsWith(EXPLICIT_PREFIX, ignoreCase = true))

    fun allowsItem(item: MediaItem): Boolean =
        !enabled || (!item.isExplicit && allowsTitle(item.mediaMetadata.title?.toString().orEmpty()))
}
