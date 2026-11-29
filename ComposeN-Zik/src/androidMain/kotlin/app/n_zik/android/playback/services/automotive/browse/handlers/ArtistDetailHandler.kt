package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.ktor.client.call.body
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.BrowseEndpoint
import app.n_zik.innertube.models.GridRenderer
import app.n_zik.innertube.requests.ArtistItemsPage
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.utils.completed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.artistEntryNames
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.isLocal

class ArtistDetailHandler : BrowseHandler {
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
            val artistPage = try {
                YtMusic.getArtistPage(cleanArtistId).getOrElse { error ->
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
            if (artistPage == null) {
                if (parts.size != 2) return emptyList()
                return localItems()
            }
            val sectionItems = mutableListOf<MediaItem>()
            if (parts.size == 2) {
                Timber.tag("ArtistDetailHandler").i("AA artist sections: count=${artistPage.sections.size}")
                artistPage.sections.forEach { section ->
                    val type = when {
                        section.items.all { it is Innertube.SongItem } -> { sectionItems.add(browsableMediaItem("$parentId/${Uri.encode(section.title)}", section.title, null, drawableUri(context, R.drawable.musical_notes), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)); "Songs" }
                        section.items.all { it is Innertube.AlbumItem } -> { sectionItems.add(browsableMediaItem("$parentId/${Uri.encode(section.title)}", section.title, null, drawableUri(context, R.drawable.album), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)); "Albums" }
                        section.items.all { it is Innertube.VideoItem } -> { sectionItems.add(browsableMediaItem("$parentId/${Uri.encode(section.title)}", section.title, null, drawableUri(context, R.drawable.video), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)); "Videos" }
                        section.items.all { it is Innertube.PlaylistItem } -> { sectionItems.add(browsableMediaItem("$parentId/${Uri.encode(section.title)}", section.title, null, drawableUri(context, R.drawable.playlist), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)); "Playlists" }
                        section.items.all { it is Innertube.ArtistItem } -> { sectionItems.add(browsableMediaItem("$parentId/${Uri.encode(section.title)}", section.title, null, drawableUri(context, R.drawable.people), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)); "Artists" }
                        else -> "UNMATCHED"
                    }
                    Timber.tag("ArtistDetailHandler").i("AA section: title=\"${section.title}\" items=${section.items.size} firstType=${section.items.firstOrNull()?.let { it::class.simpleName }} type=$type more=${section.moreEndpoint != null}")
                }
            } else {
                val sectionTitle = Uri.decode(parts[2])
                Timber.tag("ArtistDetailHandler").i("AA browsing section: title=\"$sectionTitle\"")
                val section = artistPage.sections.firstOrNull { it.title == sectionTitle }
                if (section != null) {
                    Timber.tag("ArtistDetailHandler").i("AA section found: items=${section.items.size} more=${section.moreEndpoint?.browseId}")
                    val moreBrowseId = section.moreEndpoint?.browseId
                    val moreParams = section.moreEndpoint?.params
                    val fetched = mutableListOf<Innertube.Item>()
                    val videoSection = section.items.isNotEmpty() && section.items.all { it is Innertube.VideoItem }
                    if (videoSection && moreBrowseId != null) {
                        val page = YtMusic.getArtistItemsPage(BrowseEndpoint(moreBrowseId, moreParams)).completed {
                            getActiveProfile(context) == profile && access.online
                        }
                        currentCoroutineContext().ensureActive()
                        page.onFailure { if (it is CancellationException) throw it }
                        fetched += page.getOrNull()?.items.orEmpty()
                    }
                    if (getActiveProfile(context) != profile || !access.online) return emptyList()
                    if (moreBrowseId != null && fetched.isEmpty()) {
                        try {
                            val response = Innertube.browse(browseId = moreBrowseId, params = moreParams).body<BrowseResponse>()
                            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty()
                            var sectionContent = tabs.mapNotNull { tab -> tab.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull() }.firstOrNull() ?: response.contents?.sectionListRenderer?.contents?.firstOrNull()
                            if (sectionContent == null) {
                                val tabEndpoint = tabs.mapNotNull { it.tabRenderer?.endpoint?.browseEndpoint }.firstOrNull()
                                if (tabEndpoint != null) {
                                    val tabResponse = Innertube.browse(browseId = tabEndpoint.browseId ?: moreBrowseId, params = tabEndpoint.params).body<BrowseResponse>()
                                    val tabTabs = tabResponse.contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty()
                                    sectionContent = tabTabs.mapNotNull { tab -> tab.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull() }.firstOrNull() ?: tabResponse.contents?.sectionListRenderer?.contents?.firstOrNull()
                                }
                            }
                            if (sectionContent != null) {
                                sectionContent.gridRenderer?.items?.mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)?.mapNotNull(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)?.forEach { fetched.add(it) }
                                sectionContent.musicCarouselShelfRenderer?.contents?.mapNotNull { it.musicTwoRowItemRenderer }?.mapNotNull(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)?.forEach { fetched.add(it) }
                                sectionContent.musicShelfRenderer?.contents?.mapNotNull { it.musicResponsiveListItemRenderer?.let { r -> Innertube.SongItem.from(r) } }?.forEach { fetched.add(it) }
                                sectionContent.musicPlaylistShelfRenderer?.contents?.mapNotNull { it.musicResponsiveListItemRenderer?.let { r -> Innertube.SongItem.from(r) } }?.forEach { fetched.add(it) }
                                Timber.tag("ArtistDetailHandler").i("AA browse section: fetched=${fetched.size} grid=${sectionContent.gridRenderer != null} carousel=${sectionContent.musicCarouselShelfRenderer != null} shelf=${sectionContent.musicShelfRenderer != null} playlistShelf=${sectionContent.musicPlaylistShelfRenderer != null}")
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (e: Exception) {
                            Timber.tag("ArtistDetailHandler").w(e, "AA browse section failed")
                        }
                    }
                    if (fetched.isEmpty()) {
                        Timber.tag("ArtistDetailHandler").i("AA fallback to section items: ${section.items.size} items")
                    }
                    val items = if (fetched.isEmpty()) section.items else fetched.distinctBy { it.key }
                    val parentalControl = AutoParentalControl(context)
                    items.forEach { item ->
                        currentCoroutineContext().ensureActive()
                        if (getActiveProfile(context) != profile || !access.online) return emptyList()
                        when (item) {
                            is Innertube.SongItem -> {
                                val song = item.asSong
                                if (!parentalControl.allowsTitle(song.title)) return@forEach
                                AutoSearchState.searchedSongs = (AutoSearchState.searchedSongs + song).distinctBy { it.id }
                                val row = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
                                sectionItems.add(if (videoSection) videoRow(row) else row)
                            }
                            is Innertube.VideoItem -> {
                                val song = item.asSong
                                if (!parentalControl.allowsTitle(song.title)) return@forEach
                                AutoSearchState.searchedVideos = (AutoSearchState.searchedVideos + item).distinctBy { it.key }
                                sectionItems.add(videoRow(CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)))
                            }
                            is Innertube.AlbumItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapAlbumToMediaItem(PlayerServiceModern.ALBUM, item.key, item.info?.name ?: "", item.authors.artistEntryNames().joinToString(", "), item.thumbnail?.url))
                            is Innertube.PlaylistItem -> sectionItems.add(browsableMediaItem("${PlayerServiceModern.PLAYLIST}/${item.key}", item.info?.name ?: "", null, item.thumbnail?.url?.toUri(), MediaMetadata.MEDIA_TYPE_PLAYLIST, parentId))
                            is Innertube.ArtistItem -> sectionItems.add(CancellableAutoMediaItemMapper.mapArtistToMediaItem(PlayerServiceModern.ARTIST, item.key, item.info?.name ?: "", item.thumbnail?.url, item.subscribersCountText, parentId))
                        }
                    }
                } else {
                    Timber.tag("ArtistDetailHandler").w("AA section not found for title=\"$sectionTitle\"")
                }
            }
            return sectionItems.distinctBy { it.mediaId }
        }
    }

    private fun videoRow(item: MediaItem): MediaItem {
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle()).apply { putBoolean("isVideo", true) }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO).setExtras(extras).build()).build()
    }
}
