package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.design.collection.CollectionTrackRow
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.artist.ArtistSection

internal fun artistOverviewSongListIndex(
    mediaId: String,
    hasInformation: Boolean,
    sections: List<Pair<List<String>, Int>>,
): Int {
    // Header, actions and search are fixed. Each section starts with its heading.
    var rowsBeforeSection = if (hasInformation) 4 else 3
    for ((songIds, carouselCount) in sections) {
        val trackIndex = songIds.indexOf(mediaId)
        if (trackIndex >= 0) return rowsBeforeSection + 1 + trackIndex
        rowsBeforeSection += 1 + songIds.size + carouselCount
    }
    return -1
}


@Composable
internal fun artistOverviewLocator(
    lazyListState: LazyListState,
    query: String,
    visibleSections: List<ArtistSection>,
    visibleItemsBySection: Map<ArtistSection, List<Innertube.Item>>,
    sectionTrackRows: Map<ArtistSection, List<CollectionTrackRow<IndexedValue<Song>>>>,
) =
    Locator.forList(lazyListState) { mediaId ->
        if (mediaId == null) -1 else artistOverviewSongListIndex(
            mediaId = mediaId,
            hasInformation = query.isBlank(),
            sections = visibleSections.map { section ->
                val rows = visibleItemsBySection.getValue(section)
                val carouselCount = listOf(
                    rows.any { it is Innertube.AlbumItem },
                    rows.any { it is Innertube.ArtistItem },
                    rows.any { it is Innertube.PlaylistItem },
                    rows.any { it is Innertube.VideoItem },
                ).count { it }
                sectionTrackRows.getValue(section).mapNotNull { it.recommendation?.id ?: it.original?.value?.value?.id } to carouselCount
            },
        )
    }
