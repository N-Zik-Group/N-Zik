package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.utils.completed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueCheckpointStore
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueScope
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.isLocal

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
        suspend fun localItems(): List<MediaItem> {
            val songs = database.songArtistMapTable.allSongsBy(artistId).first()
            val parentalControl = AutoParentalControl(context)
            return songs.filter { parentalControl.allowsTitle(it.title) }.map { song ->
                CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
            }
        }
        // A remote section cannot be represented by the artist's complete local song list.
        if (!online && !localArtist && parts.size != 2) return emptyList()
        if (!online || localArtist) {
            return localItems()
        } else {
            val cleanArtistId = artistId.removePrefix(MODIFIED_PREFIX)
            val sectionItems = mutableListOf<MediaItem>()
            if (parts.size == 2) {
                val artistPage = loadArtistPage(cleanArtistId)
                currentCoroutineContext().ensureActive()
                if (!canLoad()) return emptyList()
                if (artistPage == null) return localItems()
                Timber.tag("ArtistDetailHandler").i("AA artist sections: count=${artistPage.sections.size}")
                artistPage.sections.forEachIndexed { index, section ->
                    val id = Uri.encode(artistPage.sections.sectionId(index))
                    val type = when {
                        section.items.all { it is Innertube.SongItem } -> { sectionItems.add(browsableMediaItem("$parentId/$id", section.title, null, drawableUri(context, R.drawable.musical_notes), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)); "Songs" }
                        section.items.all { it is Innertube.AlbumItem } -> { sectionItems.add(browsableMediaItem("$parentId/$id", section.title, null, drawableUri(context, R.drawable.album), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)); "Albums" }
                        section.items.all { it is Innertube.VideoItem } -> { sectionItems.add(browsableMediaItem("$parentId/$id", section.title, null, drawableUri(context, R.drawable.video), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)); "Videos" }
                        section.items.all { it is Innertube.PlaylistItem } -> { sectionItems.add(browsableMediaItem("$parentId/$id", section.title, null, drawableUri(context, R.drawable.playlist), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)); "Playlists" }
                        section.items.all { it is Innertube.ArtistItem } -> { sectionItems.add(browsableMediaItem("$parentId/$id", section.title, null, drawableUri(context, R.drawable.people), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)); "Artists" }
                        else -> "UNMATCHED"
                    }
                    Timber.tag("ArtistDetailHandler").i("AA section: title=\"${section.title}\" items=${section.items.size} firstType=${section.items.firstOrNull()?.let { it::class.simpleName }} type=$type more=${section.moreEndpoint != null}")
                }
            } else {
                val sectionTitle = Uri.decode(parts[2])
                Timber.tag("ArtistDetailHandler").i("AA browsing section: title=\"$sectionTitle\"")
                val source = onlineCheckpoints.load(
                    AutoCatalogueScope(profile, generation), parentId, ::canLoad,
                    { it.takeIf { resumed -> resumed.page?.canResume == true } },
                ) { checkpoint ->
                    loadArtistSection(cleanArtistId, sectionTitle, checkpoint, ::canLoad)
                }
                currentCoroutineContext().ensureActive()
                if (!canLoad()) return emptyList()
                val section = source?.section
                if (section != null) {
                    Timber.tag("ArtistDetailHandler").i("AA section found: items=${section.items.size} more=${section.moreEndpoint?.browseId}")
                    val previewTypes = section.items.map { it::class }.toSet()
                    val videoSection = previewTypes == setOf(Innertube.VideoItem::class)
                    val expanded = source?.page
                    if (expanded?.continuation != null) {
                        Timber.tag("ArtistDetailHandler").w("AA artist section continuation did not finish")
                    }
                    val expandedItems = expanded?.items.orEmpty().filter { item ->
                        item::class in previewTypes || videoSection && item is Innertube.SongItem
                    }
                    val items = expandedItems.ifEmpty { section.items }.distinctBy { it.key }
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
                            is Innertube.AlbumItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapAlbumToMediaItem(PlayerServiceModern.ALBUM, item.key, item.info?.name ?: "", item.authors.artistEntryNames().joinToString(", "), item.thumbnail?.url))
                            is Innertube.PlaylistItem -> sectionItems.add(browsableMediaItem("${PlayerServiceModern.PLAYLIST}/${item.key}", item.info?.name ?: "", null, item.thumbnail?.url?.toUri(), MediaMetadata.MEDIA_TYPE_PLAYLIST, parentId))
                            is Innertube.ArtistItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapArtistToMediaItem(PlayerServiceModern.ARTIST, item.key, item.info?.name ?: "", item.thumbnail?.url, item.subscribersCountText, parentId))
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (!canLoad()) return emptyList()
                    AutoSearchState.searchedSongs = (AutoSearchState.searchedSongs + searchableSongs).distinctBy { it.id }
                    AutoSearchState.searchedVideos = (AutoSearchState.searchedVideos + searchableVideos).distinctBy { it.key }
                } else {
                    Timber.tag("ArtistDetailHandler").w("AA section not found for title=\"$sectionTitle\"")
                }
            }
            return sectionItems.distinctBy { it.mediaId }
        }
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
