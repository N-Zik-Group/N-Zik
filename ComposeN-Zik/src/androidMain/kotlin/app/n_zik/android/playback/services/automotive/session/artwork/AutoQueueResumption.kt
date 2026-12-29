package app.n_zik.android.playback.services.automotive.session.artwork

import java.util.concurrent.atomic.AtomicLong

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.guava.future
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.artwork.PersistentQueueArtwork
import app.n_zik.android.playback.services.artwork.visibleSessionItem
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.selection.retainAvailableLocalTracks
import app.n_zik.android.playback.services.isLocal

/** One sequential restore owns this lookup. Cache misses too, but never a failed read. */
internal fun queueThumbnailLookup(read: suspend (String) -> String?): suspend (String) -> String? {
    val byId = mutableMapOf<String, String?>()
    return { id ->
        if (id in byId) byId[id] else read(id).also { byId[id] = it }
    }
}

@UnstableApi
internal fun loadAutoQueueResumption(
    context: Context,
    database: Database,
    scope: CoroutineScope,
    playbackReady: Deferred<Unit>?,
    accessEpoch: AtomicLong,
    accessPolicy: () -> AutoAccessPolicy,
    maxSongs: Int,
    metadataOnly: Boolean,
): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
    val defaultResult = MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
    return scope.future(NzikDispatchers.DATA) {
        playbackReady?.await()
        if (!context.preferences.getBoolean(persistentQueueKey, false)) return@future defaultResult
        val requestProfile = getActiveProfile(context)
        val epoch = accessEpoch.get()
        try {
            val queued = database.readSavedQueue()
            if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get()) {
                throw CancellationException("Automotive queue read invalidated")
            }
            val idx = queued.indexOfFirst { it.position != null }.coerceAtLeast(0)
            val startPos = queued.getOrNull(idx)?.position ?: 0L
            // Keep each occurrence's metadata and playback position independent.
            val thumbnail = queueThumbnailLookup { id -> database.songTable.findByIdDirect(id)?.thumbnailUrl }
            val mediaItems = queued.map { item ->
                val restored = PersistentQueueArtwork.restore(context, requestProfile, item.mediaItem) { thumbnail(it) }
                mapResumedItem(restored, context, requestProfile)
            }
            val available = retainAvailableLocalTracks(context, accessPolicy().eligible(mediaItems))
            val credited = refreshAutoArtistCredits(context, database, requestProfile, available.map { it.value })
            if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get()) {
                Timber.tag("AutoSessionCallback").w("Access changed before automotive resumption publication")
                throw CancellationException("Automotive resumption publication invalidated")
            } else {
                val retainedIndex = available.indexOfFirst { it.index == idx }
                val queue = AutoParentalControl(context).permittedQueue(credited, retainedIndex, startPos).limitQueue(maxSongs)
                if (metadataOnly) queue.visibleResumptionMetadata() else queue
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Timber.tag("AutoSessionCallback").w(exception, "Unable to resume automotive playback")
            defaultResult
        }
    }
}

@UnstableApi
private suspend fun mapResumedItem(
    restored: MediaItem,
    context: Context,
    requestProfile: String,
): MediaItem {
    val original = PersistentQueueArtwork.originalSource(restored)
    val song = resumedSong(restored, context, requestProfile, original)
    val mapped = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, true, song.isLocal)
    val extras = Bundle(restored.mediaMetadata.extras ?: Bundle()).apply {
        mapped.mediaMetadata.extras?.let(::putAll)
        if (original != null) putString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA, original)
    }
    val metadata = mapped.mediaMetadata.buildUpon()
        .setAlbumTitle(restored.mediaMetadata.albumTitle)
        .setTrackNumber(restored.mediaMetadata.trackNumber)
        .setMediaType(restored.mediaMetadata.mediaType ?: mapped.mediaMetadata.mediaType)
        .setExtras(extras)
        .build()
    return mapped.buildUpon().setMediaMetadata(metadata).build().withPodcastSource(restored.podcastBrowseId)
}

@UnstableApi
private fun resumedSong(
    restored: MediaItem,
    context: Context,
    requestProfile: String,
    original: String?,
): Song {
    val song = restored.asSong
    val backedCustomCover = restored.mediaMetadata.artworkUri?.authority == ArtworkContentProvider.AUTHORITY
    val modified = restored.mediaMetadata.extras?.getBoolean("isCoverModified") == true
    val coverFile = if (!MediaVisibility.hidden && backedCustomCover && modified) {
        PersistentQueueArtwork.backingCoverFile(context, requestProfile, song.thumbnailUrl, song.id)
    } else null
    return if (coverFile != null) {
        song.copy(thumbnailUrl = MODIFIED_PREFIX + Uri.fromFile(coverFile))
    } else if (backedCustomCover || modified) song else {
        original?.let { song.copy(thumbnailUrl = it) } ?: song
    }
}

/** A metadata query bypasses the session player. Keep original sources on real playback restores. */
@UnstableApi
internal fun MediaSession.MediaItemsWithStartPosition.visibleResumptionMetadata(): MediaSession.MediaItemsWithStartPosition =
    if (!MediaVisibility.hidden) this else MediaSession.MediaItemsWithStartPosition(
        mediaItems.map { it.visibleSessionItem() }, startIndex, startPositionMs,
    )

internal fun Context.autoQueueLimit(): Int =
    preferences.getEnum(maxSongsInQueueAndroidAutoKey, MaxSongs.Unlimited)
        .takeUnless { it == MaxSongs.Unlimited }?.toInt() ?: Int.MAX_VALUE

@UnstableApi
internal fun MediaSession.MediaItemsWithStartPosition.limitQueue(maxSongs: Int): MediaSession.MediaItemsWithStartPosition {
    if (mediaItems.size <= maxSongs) return this
    val start = maxOf(0, startIndex - maxSongs / 2)
    val end = minOf(mediaItems.size, start + maxSongs)
    val adjustedStart = maxOf(0, end - maxSongs)
    return MediaSession.MediaItemsWithStartPosition(
        mediaItems.subList(adjustedStart, end),
        startIndex - adjustedStart,
        startPositionMs,
    )
}

/** Keeps the selected occurrence and its offset when an identity edit excludes another row. */
@UnstableApi
internal fun AutoParentalControl.permittedQueue(
    items: List<MediaItem>,
    selectedIndex: Int,
    positionMs: Long,
): MediaSession.MediaItemsWithStartPosition {
    if (selectedIndex !in items.indices || !allowsItem(items[selectedIndex])) {
        return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
    }
    if (!enabled) return MediaSession.MediaItemsWithStartPosition(items, selectedIndex, positionMs)
    val permitted = items.withIndex().filter { allowsItem(it.value) }
    return MediaSession.MediaItemsWithStartPosition(
        permitted.map { it.value }, permitted.indexOfFirst { it.index == selectedIndex }, positionMs,
    )
}
