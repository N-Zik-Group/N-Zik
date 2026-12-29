package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueCheckpointStore
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueScope
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.selection.AutoSearchState
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.utils.completed

class ArtistDetailHandler : BrowseHandler {
    private data class SectionPage(val section: ArtistSection, val page: ArtistItemsPage?)

    private val onlineCheckpoints = AutoCatalogueCheckpointStore<SectionPage>()

    override fun invalidateAccess() = onlineCheckpoints.clear()

    override fun handles(parentId: String): Boolean {
        if (!parentId.startsWith("${PlayerServiceModern.ARTIST}/")) return false
        val parts = parentId.split("/")
        return parts.size >= 2
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        if (!handles(parentId)) return emptyList()
        val parts = parentId.split("/", limit = 3)
        val artistId = parts[1]
        if (artistId.isBlank()) return emptyList()

        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        val online = access.online
        val profile = getActiveProfile(context)
        val generation = Innertube.browseSessionGeneration.value
        fun canLoad() = getActiveProfile(context) == profile &&
            Innertube.browseSessionGeneration.value == generation && access.online
        val localArtist = artistId.startsWith(LOCAL_KEY_PREFIX) || artistId.startsWith("LOCAL_ARTIST_")
        // A remote section cannot be represented by the artist's complete local song list.
        if (!online && !localArtist && parts.size != 2) return emptyList()
        if (!online || localArtist) return localArtistItems(database, artistId, context, parentId)
        val cleanArtistId = artistId.removePrefix(MODIFIED_PREFIX)
        if (parts.size == 2) {
            val artistPage = loadArtistPage(cleanArtistId)
            currentCoroutineContext().ensureActive()
            if (!canLoad()) return emptyList()
            if (artistPage == null) return localArtistItems(database, artistId, context, parentId)
            return artistFolders(context, parentId, artistPage)
        }
        return artistSectionItems(
            context, parentId, cleanArtistId, Uri.decode(parts[2]), AutoCatalogueScope(profile, generation), ::canLoad,
        )
    }

    private suspend fun localArtistItems(
        database: Database,
        artistId: String,
        context: Context,
        parentId: String,
    ): List<MediaItem> {
        val songs = database.songArtistMapTable.allSongsBy(artistId).first()
        val parentalControl = AutoParentalControl(context)
        return songs.filter { parentalControl.allowsTitle(it.title) }.map { song ->
            CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
        }
    }

    private fun artistFolders(context: Context, parentId: String, artistPage: ArtistPage): List<MediaItem> {
        val sectionItems = mutableListOf<MediaItem>()
        Timber.tag("ArtistDetailHandler").i("AA artist sections: count=${artistPage.sections.size}")
        artistPage.sections.forEachIndexed { index, section ->
            val id = Uri.encode(artistPage.sections.sectionId(index))
            val folder = sectionFolder(section)
            val type = folder?.type ?: "UNMATCHED"
            if (folder != null) {
                sectionItems.add(browsableMediaItem(
                    "$parentId/$id", section.title, null, drawableUri(context, folder.icon), folder.mediaType,
                ))
            }
            Timber.tag("ArtistDetailHandler").i("AA section: items=${section.items.size} firstType=${section.items.firstOrNull()?.let { it::class.simpleName }} type=$type more=${section.moreEndpoint != null}")
        }
        return sectionItems.distinctBy { it.mediaId }
    }

    private data class ArtistFolder(val type: String, val icon: Int, val mediaType: Int)

    private fun sectionFolder(section: ArtistSection): ArtistFolder? = when {
        section.items.all { it is Innertube.SongItem } ->
            ArtistFolder("Songs", R.drawable.musical_notes, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        section.items.all { it is Innertube.AlbumItem } ->
            ArtistFolder("Albums", R.drawable.album, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
        section.items.all { it is Innertube.VideoItem } ->
            ArtistFolder("Videos", R.drawable.video, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        section.items.all { it is Innertube.PlaylistItem } ->
            ArtistFolder("Playlists", R.drawable.playlist, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
        section.items.all { it is Innertube.ArtistItem } ->
            ArtistFolder("Artists", R.drawable.people, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
        else -> null
    }

    private suspend fun artistSectionItems(
        context: Context,
        parentId: String,
        cleanArtistId: String,
        sectionTitle: String,
        scope: AutoCatalogueScope,
        canLoad: () -> Boolean,
    ): List<MediaItem> {
        Timber.tag("ArtistDetailHandler").i("AA browsing artist section")
        val source = onlineCheckpoints.load(
            scope, parentId, canLoad,
            { it.takeIf { resumed -> resumed.page?.canResume == true } },
        ) { checkpoint ->
            loadArtistSection(cleanArtistId, sectionTitle, checkpoint, canLoad)
        }
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        if (source == null) {
            Timber.tag("ArtistDetailHandler").w("AA artist section not found")
            return emptyList()
        }
        val section = source.section
        Timber.tag("ArtistDetailHandler").i("AA section found: items=${section.items.size} more=${section.moreEndpoint != null}")
        val previewTypes = section.items.map { it::class }.toSet()
        val videoSection = previewTypes == setOf(Innertube.VideoItem::class)
        val expanded = source.page
        if (expanded?.continuation != null) {
            Timber.tag("ArtistDetailHandler").w("AA artist section continuation did not finish")
        }
        val expandedItems = expanded?.items.orEmpty().filter { item ->
            item::class in previewTypes || videoSection && item is Innertube.SongItem
        }
        val items = expandedItems.ifEmpty { section.items }.distinctBy { it.key }
        return mapSectionItems(context, parentId, items, videoSection, canLoad)
    }

    private suspend fun mapSectionItems(
        context: Context,
        parentId: String,
        items: List<Innertube.Item>,
        videoSection: Boolean,
        canLoad: () -> Boolean,
    ): List<MediaItem> {
        val sectionItems = mutableListOf<MediaItem>()
        val searchableSongs = mutableListOf<Song>()
        val searchableVideos = mutableListOf<Innertube.VideoItem>()
        val parentalControl = AutoParentalControl(context)
        items.forEach { item ->
            currentCoroutineContext().ensureActive()
            if (!canLoad()) return emptyList()
            when (item) {
                is Innertube.SongItem -> {
                    val song = item.asSong
                    if (!parentalControl.allowsTitle(song.title)) return@forEach
                    searchableSongs += song
                    val row = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
                    sectionItems.add(if (videoSection) videoRow(row) else row)
                }
                is Innertube.VideoItem -> {
                    val song = item.asSong
                    if (!parentalControl.allowsTitle(song.title)) return@forEach
                    searchableVideos += item
                    sectionItems.add(videoRow(CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)))
                }
                is Innertube.AlbumItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapAlbumToMediaItem(
                    PlayerServiceModern.ALBUM, item.key, item.info?.name ?: "",
                    item.authors.artistEntryNames().joinToString(", "), item.thumbnail?.url,
                ))
                is Innertube.PlaylistItem -> sectionItems.add(browsableMediaItem(
                    "${PlayerServiceModern.PLAYLIST}/${item.key}", item.info?.name ?: "", null,
                    item.thumbnail?.url?.toUri(), MediaMetadata.MEDIA_TYPE_PLAYLIST,
                ))
                is Innertube.ArtistItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapArtistToMediaItem(
                    PlayerServiceModern.ARTIST, item.key, item.info?.name ?: "", item.thumbnail?.url, item.subscribersCountText,
                ))
            }
        }
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        AutoSearchState.searchedSongs = (AutoSearchState.searchedSongs + searchableSongs).distinctBy { it.id }
        AutoSearchState.searchedVideos = (AutoSearchState.searchedVideos + searchableVideos).distinctBy { it.key }
        return sectionItems.distinctBy { it.mediaId }
    }

    private suspend fun loadArtistPage(artistId: String): ArtistPage? = try {
        YtMusic.getArtistPage(artistId).getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("ArtistDetailHandler").w(error, "AA artist page unavailable")
            null
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Timber.tag("ArtistDetailHandler").w(error, "AA artist page failed")
        null
    }

    private suspend fun loadArtistSection(
        artistId: String,
        sectionTitle: String,
        checkpoint: SectionPage?,
        canLoad: () -> Boolean,
    ): SectionPage? {
        val section = checkpoint?.section
            ?: loadArtistPage(artistId)?.sections?.let { rows ->
                rows.indices.singleOrNull { rows.sectionId(it) == sectionTitle }?.let(rows::get)
            }
            ?: return null
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return null
        val endpoint = section.moreEndpoint
        val browseId = endpoint?.browseId
        val firstPage = when {
            checkpoint?.page != null -> Result.success(checkpoint.page)
            browseId != null -> YtMusic.getArtistItemsPage(BrowseEndpoint(browseId, endpoint?.params))
            section.continuation != null -> Result.success(ArtistItemsPage(section.title, section.items, section.continuation))
            else -> null
        }
        val expanded = firstPage?.completed(canLoad)?.onFailure { error ->
            Timber.tag("ArtistDetailHandler").w(error, "AA artist section unavailable")
        }?.getOrNull()
        return SectionPage(section, expanded ?: checkpoint?.page)
    }

    private fun videoRow(item: MediaItem): MediaItem {
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle()).apply { putBoolean("isVideo", true) }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO).setExtras(extras).build()).build()
    }
}

internal fun List<ArtistSection>.sectionId(index: Int): String {
    val section = this[index]
    if (count { it.title == section.title } == 1) return section.title
    val endpoint = section.moreEndpoint
    val destination = listOf(section.title, endpoint?.browseId, endpoint?.params)
    val duplicate = take(index).count {
        listOf(it.title, it.moreEndpoint?.browseId, it.moreEndpoint?.params) == destination
    }
    return "section:$duplicate:" + destination.joinToString("") { "${it?.length ?: -1}:$it" }
}
