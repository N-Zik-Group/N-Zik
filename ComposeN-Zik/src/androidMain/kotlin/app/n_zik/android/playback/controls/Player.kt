package app.n_zik.android.playback.controls

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.ui.util.fastDistinctBy
import androidx.compose.ui.util.fastMap
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.metadata.launchStoredDurationSelection
import app.n_zik.android.playback.services.streaming.upsertSongInfo
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.playback.audio.restoreGlobalVolume
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.cleaned
import app.n_zik.android.core.media.withPlaybackAlbum

val Player.currentWindow: Timeline.Window?
    get() = if (mediaItemCount == 0) null else currentTimeline.getWindow(currentMediaItemIndex, Timeline.Window())

val Timeline.mediaItems: List<MediaItem>
    get() = List(windowCount) {
        getWindow(it, Timeline.Window()).mediaItem
    }

inline val Timeline.windows: List<Timeline.Window>
    get() = List(windowCount) {
        getWindow(it, Timeline.Window())
    }

val Player.shouldBePlaying: Boolean
    get() = !(playbackState == Player.STATE_ENDED || !playWhenReady)

fun Player.removeMediaItems(range: IntRange) = removeMediaItems(range.first, range.last + 1)

fun Player.shuffleQueue(): Boolean = Shuffler.queue(this)

fun Player.forcePlay(mediaItem: MediaItem) {
    setMediaItem(mediaItem.cleaned, true)
    prepare()
    restoreGlobalVolume()
    playWhenReady = true
}

fun Player.playAtIndex(mediaItemIndex: Int) {
    seekTo(mediaItemIndex, C.TIME_UNSET)
    prepare()
    restoreGlobalVolume()
    playWhenReady = true
}

@SuppressLint("Range")
@UnstableApi
fun Player.forcePlayAtIndex(mediaItems: List<MediaItem>, mediaItemIndex: Int) {
    launchForcePlayAtIndex(mediaItems, mediaItemIndex)
}

@SuppressLint("Range")
@UnstableApi
internal fun Player.launchForcePlayAtIndex(
    mediaItems: List<MediaItem>,
    mediaItemIndex: Int,
    canApplyQueue: () -> Boolean = { true },
    onQueueApplied: () -> Unit = {},
): Job? {
    if (mediaItems.isEmpty()) return null

    // This will prevent UI from freezing up during conversion
    return launchStoredDurationSelection(this) { selection ->
        val cleanedMediaItems = mediaItems.fastMap(MediaItem::cleaned).fastDistinctBy(MediaItem::mediaId)
        // Use the cleaned mediaId for lookup to ensure consistent comparison
        val targetMediaId = mediaItems.getOrNull(mediaItemIndex)?.cleaned?.mediaId
        val foundIndex = if (targetMediaId != null) {
            cleanedMediaItems.indexOfFirst { it.mediaId == targetMediaId }
        } else {
            -1
        }
        val newIndex = if (foundIndex >= 0) {
            foundIndex
        } else {
            Timber.tag("Player").w("forcePlayAtIndex: target index $mediaItemIndex not found after dedup, falling back to 0")
            0
        }

        // Only the selected item needs its stored length before playback can start.
        // The queue duration UI and the identity observer fill remaining lengths asynchronously.
        val selectedItem = cleanedMediaItems[newIndex]
        val enrichedSelectedItem = selection.enrich(listOf(selectedItem)).single()
        val playbackItems = if (enrichedSelectedItem === selectedItem) cleanedMediaItems
            else cleanedMediaItems.toMutableList().apply { this[newIndex] = enrichedSelectedItem }
        var applied = false
        selection.publish {
            if (!canApplyQueue()) return@publish
            setMediaItems(playbackItems, newIndex, C.TIME_UNSET)
            prepare()
            restoreGlobalVolume()
            playWhenReady = true
            applied = true
            onQueueApplied()
        }
        if (!applied) return@launchStoredDurationSelection

        // Pre-fetch full metadata (with browse IDs) asynchronously.
        // This ensures the UI shows the correct artist names + browse IDs without delaying playback.
        val targetItem = playbackItems.getOrNull(newIndex)
        if (targetItem != null) {
            val videoId = targetItem.mediaId.substringAfterLast('/')
            val explicitAlbumId = targetItem.mediaMetadata.extras?.getString("albumId")?.takeIf(String::isNotBlank)
            val exactTrackAlbum = if (targetItem.isLocal) null else try {
                upsertSongInfo(videoId, explicitAlbumId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag("PlayerPrefetch").w(error, "Metadata prefetch failed for $videoId")
                null
            }
            // The service observes the committed artist and title. Keep the verified exact
            // endpoint as an album hint when several stored editions make it ambiguous.
            if (explicitAlbumId == null && exactTrackAlbum != null) {
                withContext(NzikDispatchers.UI) {
                    selection.ensureCurrent()
                    for (index in 0 until mediaItemCount) {
                        val queued = getMediaItemAt(index)
                        if (queued.mediaId == targetItem.mediaId && queued.mediaMetadata.extras?.getString("albumId").isNullOrBlank()) {
                            replaceMediaItem(index, queued.withPlaybackAlbum(exactTrackAlbum.id, exactTrackAlbum.title, derived = true))
                            break
                        }
                    }
                }
            }
        }
    }
}

@UnstableApi
fun Player.forcePlayFromBeginning(mediaItems: List<MediaItem>) =
    forcePlayAtIndex(mediaItems, 0)

fun Player.playNext() {
    seekToNextMediaItem()
    prepare()
    restoreGlobalVolume()
    playWhenReady = true
}

fun Player.playPrevious() {
    seekToPreviousMediaItem()
    prepare()
    restoreGlobalVolume()
    playWhenReady = true
}

@UnstableApi
fun Player.addNext(mediaItem: MediaItem, context: Context? = null) {
    if (context != null && excludeMediaItem(mediaItem, context)) return

    val itemIndex = findMediaItemIndexById(mediaItem.mediaId)
    if (itemIndex >= 0) removeMediaItem(itemIndex)

    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
        forcePlay(mediaItem)
    } else {
        addMediaItem(currentMediaItemIndex + 1, mediaItem.cleaned)
    }
}

@UnstableApi
fun Player.addNext(mediaItems: List<MediaItem>, context: Context? = null) {
    val filteredMediaItems = if (context != null) excludeMediaItems(mediaItems, context)
    else mediaItems
    if (filteredMediaItems.isEmpty()) return

    removeNextOccurrences(filteredMediaItems)

    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
        setMediaItems(filteredMediaItems.map { it.cleaned })

        if( playbackState == Player.STATE_IDLE )
            prepare()

        play()
    } else {
        addMediaItems(currentMediaItemIndex + 1, filteredMediaItems.map { it.cleaned })
    }

}

fun Player.enqueue(mediaItem: MediaItem, context: Context? = null) {
     if (context != null && excludeMediaItem(mediaItem, context)) return

    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
        forcePlay(mediaItem)
    } else {
        addMediaItem(mediaItemCount, mediaItem.cleaned)
    }
}

@UnstableApi
fun Player.enqueue(mediaItems: List<MediaItem>, context: Context? = null) {
    val filteredMediaItems = if (context != null) excludeMediaItems(mediaItems, context)
    else mediaItems
    if (filteredMediaItems.isEmpty()) return

    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
        forcePlayFromBeginning(filteredMediaItems)
    } else {
        addMediaItems(mediaItemCount, filteredMediaItems.map { it.cleaned })
    }
}

private fun Player.removeNextOccurrences(items: List<MediaItem>) {
    if (items.size == 1) {
        val index = findMediaItemIndexById(items.first().mediaId)
        if (index >= 0) removeMediaItem(index)
        return
    }

    val requested = items.map { it.mediaId.substringAfterLast('/') }
    val size = mediaItemCount
    if (size == 0) return
    val positions = requested.toSet().associateWith { ArrayDeque<Int>() }
    for (index in 0 until size) {
        val id =
            try {
                getMediaItemAt(index).mediaId.substringAfterLast('/')
            } catch (error: Exception) {
                Timber.tag("Player").e(error, "Error accessing media item at index $index")
                continue
            }
        positions[id]?.addLast(index)
    }

    // A Fenwick tree counts earlier removals so Media3 sees the original request order,
    // including the same transitions when a removal targets the current item.
    val removed = IntArray(size + 1)
    for (id in requested) {
        val original = positions.getValue(id).removeFirstOrNull() ?: continue
        var live = original
        var index = original
        while (index > 0) {
            live -= removed[index]
            index -= index and -index
        }
        removeMediaItem(live)
        index = original + 1
        while (index <= size) {
            removed[index]++
            index += index and -index
        }
    }
}

fun Player.findMediaItemIndexById(mediaId: String): Int {
    val cleanSearchId = mediaId.substringAfterLast('/')
    // Search the entire queue, not just from currentMediaItemIndex
    for (i in 0 until mediaItemCount) {
        try {
            val item = getMediaItemAt(i)
            val cleanItemId = item.mediaId.substringAfterLast('/')
            if (cleanItemId == cleanSearchId) {
                return i
            }
        } catch (e: Exception) {
            // Index might be out of bounds if queue changed during iteration
            Timber.tag("Player").e(e, "Error accessing media item at index $i")
            continue
        }
    }
    return -1
}

internal fun MediaItem.isExcludedByDuration(limit: DurationInMinutes): Boolean {
    val duration = mediaMetadata.extras?.getString("durationText")?.let(::durationTextToMillis) ?: return false
    return duration >= limit.asMillis
}

fun Player.excludeMediaItems(
    mediaItems: List<MediaItem>,
    context: Context,
    reportAllExcluded: Boolean = false,
): List<MediaItem> {
    var filteredMediaItems = mediaItems
    var excludedByDuration = 0
    runCatching {
        val preferences = context.preferences
        val excludeSongWithDurationLimit =
            preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)

        if (excludeSongWithDurationLimit != DurationInMinutes.Disabled) {
            filteredMediaItems = filteredMediaItems.filterNot { it.isExcludedByDuration(excludeSongWithDurationLimit) }

            excludedByDuration = mediaItems.size - filteredMediaItems.size
        }

        // Filter disliked songs if setting is enabled
        val excludeDislikedSongs = preferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedSongs.isEnabled) {
            // runBlocking justified: excludeMediaItems is a public non-suspend API with 11+ callers; the Room query runs on the named dispatcher while the caller thread waits (gh-606)
            val dislikedSongIds = runBlocking(NzikDispatchers.DATA) {
                Database.songTable.getAllDislikedIds()
            }
            if (dislikedSongIds.isNotEmpty()) {
                val beforeCount = filteredMediaItems.size
                filteredMediaItems = filteredMediaItems.filter {
                    !dislikedSongIds.contains(it.mediaId)
                }
                val excludedDisliked = beforeCount - filteredMediaItems.size
                if (excludedDisliked > 0)
                    Timber.tag("Player").d("Excluded $excludedDisliked disliked songs")
            }
        }

        // Filter songs from disliked artists if setting is enabled
        val excludeDislikedArtists = preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedArtists.isEnabled) {
            // runBlocking justified: excludeMediaItems is a public non-suspend API with 11+ callers; the Room query runs on the named dispatcher while the caller thread waits (gh-606)
            val dislikedArtistSongIds = runBlocking(NzikDispatchers.DATA) {
                Database.songTable.getSongsByDislikedArtists()
            }
            if (dislikedArtistSongIds.isNotEmpty()) {
                val beforeCount = filteredMediaItems.size
                filteredMediaItems = filteredMediaItems.filter {
                    !dislikedArtistSongIds.contains(it.mediaId)
                }
                val excludedDisliked = beforeCount - filteredMediaItems.size
                if (excludedDisliked > 0)
                    Timber.tag("Player").d("Excluded $excludedDisliked songs from disliked artists")
            }
        }

        // Filter songs from disliked albums if setting is enabled
        val excludeDislikedAlbums = preferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedAlbums.isEnabled) {
            // runBlocking justified: excludeMediaItems is a public non-suspend API with 11+ callers; the Room query runs on the named dispatcher while the caller thread waits (gh-606)
            val dislikedAlbumSongIds = runBlocking(NzikDispatchers.DATA) {
                Database.songTable.getSongsByDislikedAlbums()
            }
            if (dislikedAlbumSongIds.isNotEmpty()) {
                val beforeCount = filteredMediaItems.size
                filteredMediaItems = filteredMediaItems.filter {
                    !dislikedAlbumSongIds.contains(it.mediaId)
                }
                val excludedDisliked = beforeCount - filteredMediaItems.size
                if (excludedDisliked > 0)
                    Timber.tag("Player").d("Excluded $excludedDisliked songs from disliked albums")
            }
        }
    }.onFailure {
        Timber.tag("Player").e(it.message)
    }

    val excludedCount = if (reportAllExcluded && filteredMediaItems.isEmpty()) mediaItems.size else excludedByDuration
    if (excludedCount > 0) Toaster.n(R.string.player_excluded_song_count_format, formatArgs = arrayOf(excludedCount))
    return filteredMediaItems
}
fun Player.excludeMediaItem(mediaItem: MediaItem, context: Context): Boolean {
    runCatching {
        val preferences = context.preferences
        val excludeSongWithDurationLimit =
            preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
        if (excludeSongWithDurationLimit != DurationInMinutes.Disabled) {
            val excludedSong = mediaItem.isExcludedByDuration(excludeSongWithDurationLimit)

            if (excludedSong)
                Toaster.n(R.string.player_excluded_song_count_format, formatArgs = arrayOf(1))

            return excludedSong
        }
    }.onFailure {
        Timber.tag("Player").e(it.message)
        return false
    }

    return false

}

val Player.mediaItems: List<MediaItem>
    get() = object : AbstractList<MediaItem>() {
        override val size: Int
            get() = mediaItemCount

        override fun get(index: Int): MediaItem = getMediaItemAt(index)
    }

fun Player.toggleRepeatMode() {
    repeatMode = when (repeatMode) {
        REPEAT_MODE_OFF -> REPEAT_MODE_ALL
        REPEAT_MODE_ALL -> REPEAT_MODE_ONE
        REPEAT_MODE_ONE -> REPEAT_MODE_OFF
        else -> throw IllegalStateException()
    }
}
