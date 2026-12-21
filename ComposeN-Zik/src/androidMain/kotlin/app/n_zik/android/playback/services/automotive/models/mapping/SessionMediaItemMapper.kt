package app.n_zik.android.playback.services.automotive.models.mapping

import java.io.File

import android.content.ContentUris
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants.EXTRAS_KEY_IS_EXPLICIT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.artwork.LocalArtworkRules
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkBitmapDecoder
import app.n_zik.android.playback.services.automotive.models.artwork.SessionArtworkLoader
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.session.SessionDurationMetadata
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks
import app.n_zik.android.playback.services.streaming.setStoredModifiedTitleMarker
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.withPodcastSource

@UnstableApi
object SessionMediaItemMapper {

    const val ORIGINAL_ARTWORK_SOURCE_EXTRA = "app.n_zik.android.automotive.ORIGINAL_ARTWORK_SOURCE"

    @Volatile
    private var serializedFallbackBytes: ByteArray? = null

    // Sample toward the target before allocation; the final resize enforces the strict bound.
    internal fun computeInSampleSize(reqWidth: Int, reqHeight: Int, targetMaxSide: Int): Int {
        if (reqWidth <= 0 || reqHeight <= 0 || targetMaxSide <= 0) return 1
        val maxSide = maxOf(reqWidth, reqHeight)
        if (maxSide <= targetMaxSide) return 1
        var sampleSize = 1
        while (maxSide.toLong() / (sampleSize.toLong() * 2) >= targetMaxSide) sampleSize *= 2
        return sampleSize
    }

    internal fun isFallbackArtwork(bytes: ByteArray?): Boolean =
        bytes != null && serializedFallbackBytes?.contentEquals(bytes) == true

    @Synchronized
    internal fun fallbackArtworkBytes(): ByteArray? {
        serializedFallbackBytes?.let { return it }
        return try {
            ArtworkBitmapDecoder.decode {
                appContext().resources.openRawResource(R.drawable.ic_launcher_box)
            }?.let { ArtworkBitmapDecoder.jpeg(it, square = true) }
                ?.also { serializedFallbackBytes = it }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Timber.tag("AutoArtwork").w(exception, "Could not decode fallback artwork")
            null
        }
    }

    /** AA metadata parity without the legacy converter's eager full-resolution decode. */
    fun baseMediaItem(song: Song): MediaItem = baseMediaItem(song, getActiveProfile(appContext()))

    private fun baseMediaItem(song: Song, profile: String): MediaItem {
        val explicit = song.title.hasExplicitPrefix()
        val local = song.isLocal
        val titleTag = cleanPrefix(song.title)
        val artistTag = cleanPrefix(song.artistsText.orEmpty())
        fun decorateTitle(title: String) = if (explicit) "\uD83C\uDD74 $title" else title
        val title = if (local) localTrackTag(titleTag)?.let(::decorateTitle)
            else decorateTitle(titleTag).takeUnless { it == "null" }.orEmpty()
        val artist = if (local) localTrackTag(artistTag) else artistTag.takeUnless { it == "null" }.orEmpty()
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setDurationMs(SessionDurationMetadata.fromDurationText(song.durationText))
            .setExtras(bundleOf(
                "durationText" to song.durationText,
                EXPLICIT_BUNDLE_TAG to explicit,
                EXTRAS_KEY_IS_EXPLICIT to explicit,
                "isCoverModified" to (song.thumbnailUrl?.startsWith(MODIFIED_PREFIX, true) == true),
                "isTitleModified" to song.title.startsWith(MODIFIED_PREFIX, true),
                "isArtistModified" to (song.artistsText?.startsWith(MODIFIED_PREFIX, true) == true)
            ).apply {
                setStoredModifiedTitleMarker(song.title)
                song.thumbnailUrl?.let { putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, it) }
            })
            .setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        setArtworkUri(metadata, song, bestArtworkSource(song.thumbnailUrl), profile)
        val built = metadata.build()
        applyMetadataFallbacks(metadata, built)
        return MediaItem.Builder().setMediaId(song.id)
            .setUri(if (song.isLocal) ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                song.id.substringAfter(LOCAL_KEY_PREFIX).toLong()) else song.id.toUri())
            .setCustomCacheKey(song.id).setMediaMetadata(metadata.build()).build()
            .withPodcastSource(song.podcastBrowseId)
    }

    /** Embeds the placeholder so the head unit can render tracks without artwork. */
    private suspend fun setSerializedFallback(metadataBuilder: MediaMetadata.Builder, songId: String, profile: String) {
        metadataBuilder.setArtworkUri(ArtworkContentProvider.scopedUriFor(appContext(), profile, songId))
        val fallback = runInterruptible(NzikDispatchers.DATA) { fallbackArtworkBytes() }
        if (fallback != null) {
            metadataBuilder.setArtworkData(fallback, MediaMetadata.PICTURE_TYPE_ILLUSTRATION)
        }
    }

    // Java URI resolution also preserves Windows drive paths in host-side tests.
    internal fun resolveArtworkFile(url: String, barePath: String): File =
        try {
            java.nio.file.Paths.get(java.net.URI(url)).toFile()
        } catch (_: Exception) {
            File(barePath)
        }

    private suspend fun loadArtworkBytes(url: String?): ByteArray? = SessionArtworkLoader.load(url)

    // Resize only remote provider URLs; local artwork sources must retain their identity.
    private fun bestArtworkSource(source: String?): String? = source?.let(::cleanPrefix)?.let { clean ->
        if (clean.toUri().scheme in setOf("http", "https")) clean.thumbnail(1200) else clean
    }

    private fun setArtworkUri(metadata: MediaMetadata.Builder, song: Song, source: String?, profile: String) {
        val context = appContext()
        val candidate = source?.takeUnless { it.isBlank() }?.toUri()
        val file = candidate?.takeIf { it.scheme == "file" || source?.startsWith("/") == true }
            ?.let { resolveArtworkFile(it.toString(), it.path.orEmpty()) }
        val artwork = when {
            file?.exists() == true -> ArtworkContentProvider.uriForSource(context, profile, song.id, file)
            candidate != null && candidate.authority == ArtworkContentProvider.AUTHORITY ->
                ArtworkContentProvider.bindLocalRequestUri(context, profile, candidate)
            LocalArtworkRules.needsProviderArtwork(song.id, source, ArtworkContentProvider.AUTHORITY) ->
                ArtworkContentProvider.scopedUriFor(context, profile, song.id)
            candidate == null || file != null -> null
            candidate.scheme in setOf("http", "https") -> ArtworkContentProvider.uriForRemote(
                candidate.toString(), profile, context.preferences.getBoolean(cropVideoThumbnailsKey, true),
                ImageCacheFactory.artworkSourceRevision(candidate.toString(), profile),
            )
            else -> candidate
        }
        metadata.setArtworkUri(artwork ?: drawableUri(context, R.drawable.ic_launcher_box))
    }

    /** Uses localized labels for missing title and artist tags. */
    private fun applyMetadataFallbacks(metadataBuilder: MediaMetadata.Builder, metadata: MediaMetadata) {
        val needsTitle = SessionMetadataFallbacks.needsFallback(metadata.title)
        val needsArtist = SessionMetadataFallbacks.needsFallback(metadata.artist)
        if (!needsTitle && !needsArtist) return
        val labels = appTextResources()
        if (needsTitle) metadataBuilder.setTitle(labels.getString(R.string.metadata_unknown_title))
        if (needsArtist) metadataBuilder.setArtist(labels.getString(R.string.metadata_unknown_artist))
        metadataBuilder.setExtras(Bundle(metadata.extras ?: Bundle()).apply {
            if (needsTitle) putBoolean(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA, true)
            if (needsArtist) putBoolean(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA, true)
        })
    }

    /** Restores display labels after refreshing an item's stored metadata. */
    internal fun withMetadataFallbacks(item: MediaItem): MediaItem {
        val metadata = item.mediaMetadata
        if (!SessionMetadataFallbacks.needsFallback(metadata.title) &&
            !SessionMetadataFallbacks.needsFallback(metadata.artist)
        ) return item
        val builder = metadata.buildUpon()
        applyMetadataFallbacks(builder, metadata)
        return item.buildUpon().setMediaMetadata(builder.build()).build()
    }

    /** Applies a profile's edited cover to a remote listing while preserving the published media ID. */
    internal fun withStoredCustomArtwork(item: MediaItem, song: Song, profile: String): MediaItem {
        val source = song.thumbnailUrl?.takeIf { it.startsWith(MODIFIED_PREFIX, ignoreCase = true) } ?: return item
        val existing = item.mediaMetadata
        if (existing.extras?.getString(ORIGINAL_ARTWORK_SOURCE_EXTRA) == source &&
            existing.extras?.getBoolean("isCoverModified") == true && existing.artworkUri != null) return item
        val extras = Bundle(existing.extras ?: Bundle()).apply {
            putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, source)
            putBoolean("isCoverModified", true)
        }
        val updated = existing.buildUpon().setArtworkData(null, null).setExtras(extras)
        setArtworkUri(updated, song, bestArtworkSource(source), profile)
        return item.buildUpon().setMediaMetadata(updated.build()).build()
    }

    fun mapArtistToMediaItem(
        parentId: String,
        id: String,
        name: String,
        thumbnailUrl: String?,
        subtext: String? = null,
        searchPath: String = "",
        loadArtwork: Boolean = false
    ): MediaItem {
        if (loadArtwork) return blockingArtworkBridge {
            mapArtistWithArtwork(parentId, id, name, thumbnailUrl, subtext, searchPath)
        }
        val iconUri = bestArtworkSource(thumbnailUrl)?.toUri()
        val item = browsableMediaItem(
            id = "$parentId/$id",
            title = name,
            subtitle = subtext,
            iconUri = iconUri,
            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
            path = searchPath.ifEmpty { parentId }
        )
        return item
    }

    fun mapAlbumToMediaItem(
        parentId: String,
        id: String,
        title: String,
        authorsText: String?,
        thumbnailUrl: String?,
        searchPath: String = "",
        loadArtwork: Boolean = false
    ): MediaItem {
        if (loadArtwork) return blockingArtworkBridge {
            mapAlbumWithArtwork(parentId, id, title, authorsText, thumbnailUrl, searchPath)
        }
        val iconUri = bestArtworkSource(thumbnailUrl)?.toUri()
        val item = browsableMediaItem(
            id = "$parentId/$id",
            title = title,
            subtitle = authorsText,
            iconUri = iconUri,
            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
            path = searchPath.ifEmpty { parentId }
        )
        return item
    }

    fun mapSongToMediaItem(song: Song, path: String, loadArtwork: Boolean = false): MediaItem {
        if (loadArtwork) return blockingArtworkBridge { mapSongWithArtwork(song, path) }
        return contextualMediaItem(baseMediaItem(song), song.id, path)
    }

    private fun contextualMediaItem(baseItem: MediaItem, songId: String, path: String): MediaItem {
        val metadataBuilder = baseItem.mediaMetadata.buildUpon()
        return if (path.contains(AutoSessionConstants.ID_SEARCH_VIDEOS)) {
            baseItem.buildUpon()
                .setMediaId("$path/$songId")
                .setMediaMetadata(metadataBuilder.setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO).build())
                .build()
        } else {
            baseItem.buildUpon()
                .setMediaId("$path/$songId")
                .setMediaMetadata(metadataBuilder.build())
                .build()
        }
    }

    fun mapSongToMediaItem(song: Song, isFromPersistentQueue: Boolean = false, loadArtwork: Boolean = false): MediaItem {
        if (loadArtwork) return blockingArtworkBridge { mapSongWithArtwork(song, isFromPersistentQueue) }
        return queueMediaItem(baseMediaItem(song), isFromPersistentQueue)
    }

    private fun queueMediaItem(mediaItem: MediaItem, isFromPersistentQueue: Boolean): MediaItem {
        val existingExtras = mediaItem.mediaMetadata.extras ?: Bundle()
        val bundle = Bundle(existingExtras).apply {
            putBoolean(persistentQueueKey, isFromPersistentQueue)
        }

        val metadataBuilder = mediaItem.mediaMetadata
            .buildUpon()
            .setExtras(bundle)
        return mediaItem.buildUpon().setMediaMetadata(metadataBuilder.build()).build()
    }

    // Non-AA callers expose synchronous APIs. Keep their compatibility bridge here only;
    // automobile callers use the suspend variants below and never block a DATA worker.
    private fun blockingArtworkBridge(load: suspend () -> MediaItem): MediaItem = runBlocking(NzikDispatchers.DATA) { load() }

    internal suspend fun mapArtistWithArtwork(
        parentId: String, id: String, name: String, thumbnailUrl: String?,
        subtext: String? = null, searchPath: String = "",
    ): MediaItem = attachBrowsableArtwork(
        mapArtistToMediaItem(parentId, id, name, thumbnailUrl, subtext, searchPath), thumbnailUrl,
    )

    internal suspend fun mapAlbumWithArtwork(
        parentId: String, id: String, title: String, authorsText: String?, thumbnailUrl: String?,
        searchPath: String = "",
    ): MediaItem = attachBrowsableArtwork(
        mapAlbumToMediaItem(parentId, id, title, authorsText, thumbnailUrl, searchPath), thumbnailUrl,
    )

    internal suspend fun attachBrowsableArtwork(item: MediaItem, thumbnailUrl: String?): MediaItem {
        val bytes = loadArtworkBytes(thumbnailUrl?.let(::cleanPrefix)) ?: return item
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
            .setArtworkUri(null)
            .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_ILLUSTRATION).build()).build()
    }

    internal suspend fun mapSongWithArtwork(song: Song, path: String): MediaItem {
        val profile = getActiveProfile(appContext())
        return attachSongArtwork(contextualMediaItem(baseMediaItem(song, profile), song.id, path), song, profile)
    }

    internal suspend fun mapSongWithArtwork(song: Song, isFromPersistentQueue: Boolean = false): MediaItem {
        val profile = getActiveProfile(appContext())
        val item = queueMediaItem(baseMediaItem(song, profile), isFromPersistentQueue)
        val source = song.thumbnailUrl?.let(::cleanPrefix)
        // Queue mapping historically embeds only local or file art; browse mapping loads remote art too.
        return if (song.isLocal || source?.startsWith("file:") == true || source?.startsWith("/") == true) {
            attachSongArtwork(item, song, profile)
        } else item
    }

    private suspend fun attachSongArtwork(item: MediaItem, song: Song, profile: String): MediaItem {
        val metadata = item.mediaMetadata.buildUpon()
        val source = song.thumbnailUrl?.let(::cleanPrefix)
        val local = source?.toUri()?.takeIf { it.authority == ArtworkContentProvider.AUTHORITY }
        if (local != null && ArtworkContentProvider.bindLocalRequestUri(appContext(), profile, local) == null) return item
        val bytes = SessionArtworkLoader.load(source, requestProfile = profile)
        if (profile != getActiveProfile(appContext())) return item
        if (bytes != null) metadata.setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_ILLUSTRATION)
        else setSerializedFallback(metadata, song.id, profile)
        return item.buildUpon().setMediaMetadata(metadata.build()).build()
    }

}
