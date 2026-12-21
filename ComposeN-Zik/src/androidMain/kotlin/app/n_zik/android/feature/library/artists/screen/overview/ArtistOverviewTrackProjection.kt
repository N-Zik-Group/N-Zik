package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionTrackRow
import app.n_zik.android.design.collection.collectionTrackRows
import app.n_zik.android.design.collection.trackRows
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.models.Song
import app.n_zik.android.feature.search.components.paging.projectItemsPage
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection

internal data class ArtistOverviewTrackProjection(
    val visibleSongEntriesBySection: Map<ArtistSection, List<IndexedValue<Song>>>,
    val visibleSongsBySection: Map<ArtistSection, List<Song>>,
    val visibleSongs: List<Song>,
    val visibleItemsBySection: Map<ArtistSection, List<Innertube.Item>>,
    val visibleSections: List<ArtistSection>,
)

@Composable
internal fun rememberArtistOverviewSongs(
    artistPage: ArtistPage,
    parentalControlEnabled: Boolean,
): Map<ArtistSection, List<Song>> =
    remember(artistPage, parentalControlEnabled) {
        artistPage.sections
            .associateWith { section ->
                section.items.filterIsInstance<Innertube.SongItem>().map { it.asSong }
                    .filter { !parentalControlEnabled || !it.title.startsWith(EXPLICIT_PREFIX, true) }
            }
    }

@Composable
internal fun rememberArtistOverviewTrackProjection(
    artistPage: ArtistPage,
    songsBySection: Map<ArtistSection, List<Song>>,
    storedSongs: Map<String, Song>,
    query: String,
    parentalControlEnabled: Boolean,
): ArtistOverviewTrackProjection {
    val visibleSongEntriesBySection = remember(songsBySection, storedSongs, query) {
        songsBySection.mapValues { (_, songs) ->
            songs.mapIndexedNotNull { index, item ->
                val song = resolveSongDisplayMetadata(item, storedSongs[item.id])
                IndexedValue(index, song).takeIf { query.isBlank() || song.matchesCollectionSearch(query) }
            }
        }
    }
    val visibleSongsBySection = remember(visibleSongEntriesBySection) {
        visibleSongEntriesBySection.mapValues { (_, songs) -> songs.map { it.value } }
    }
    val visibleSongs = remember(visibleSongsBySection) {
        visibleSongsBySection.values.flatten().distinctBy(Song::id)
    }
    val videoRows = if (parentalControlEnabled) {
        val ids = remember(artistPage.sections) {
            artistPage.sections.asSequence().flatMap { it.items }.filterIsInstance<Innertube.VideoItem>()
                .mapTo(linkedSetOf()) { it.key }
        }
        val scope = rememberItemsPageScope(isSearch = false)
        val artistId = artistPage.artist.info?.endpoint?.browseId ?: artistPage.artist.channelId
        rememberOnlineSearchTrackRows(ids, scope.cacheTag("artist/$artistId/overview"))
    } else null
    val visibleItemsBySection = remember(artistPage.sections, query, videoRows) {
        artistPage.sections.associateWith { section ->
            val items = section.items.filter { it !is Innertube.SongItem && it.matchesCollectionSearch(query) }
            if (videoRows == null) items else projectItemsPage(items, ContentType.All, true, videoRows).visibleItems
        }
    }
    val visibleSections = remember(artistPage.sections, visibleItemsBySection, visibleSongsBySection, query) {
        if (query.isBlank()) artistPage.sections else artistPage.sections.filter { section ->
            visibleSongsBySection[section].orEmpty().isNotEmpty() ||
                visibleItemsBySection[section].orEmpty().isNotEmpty()
        }
    }
    return ArtistOverviewTrackProjection(
        visibleSongEntriesBySection, visibleSongsBySection, visibleSongs, visibleItemsBySection, visibleSections,
    )
}

@Composable
internal fun rememberArtistOverviewTrackRows(
    visibleSections: List<ArtistSection>,
    visibleSongEntriesBySection: Map<ArtistSection, List<IndexedValue<Song>>>,
    smartShuffle: CollectionSmartShuffle,
    query: String,
): Map<ArtistSection, List<CollectionTrackRow<IndexedValue<Song>>>> =
    remember(visibleSections, visibleSongEntriesBySection, smartShuffle.recommendations, query) {
        val recommendationSection = visibleSections.firstOrNull { visibleSongEntriesBySection[it].orEmpty().isNotEmpty() }
        visibleSections.associateWith { section ->
            val original = visibleSongEntriesBySection[section].orEmpty()
            if (section == recommendationSection) smartShuffle.trackRows(original, query)
            else collectionTrackRows(original, emptyList())
        }
    }
