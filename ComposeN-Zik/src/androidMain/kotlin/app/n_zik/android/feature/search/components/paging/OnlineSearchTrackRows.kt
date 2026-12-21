package app.n_zik.android.feature.search.components.paging

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.resolveExplicitMarker
import app.n_zik.android.design.items.rememberSongRowMetadataFlow
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube

@Immutable
internal data class OnlineSearchTrackRows(val readyIds: Set<String>, val rows: Map<String, Song>) {
    fun hasPendingTracks(items: List<Innertube.Item>): Boolean = items.any { item ->
        (item is Innertube.SongItem || item is Innertube.VideoItem) && item.key !in readyIds
    }
}

internal fun List<Innertube.Item>.onlineSearchTrackIds(): Set<String> =
    mapNotNullTo(linkedSetOf()) { item ->
        when (item) {
            is Innertube.SongItem, is Innertube.VideoItem -> item.key
            else -> null
        }
    }

@Composable
internal fun rememberOnlineSearchTrackRows(ids: Set<String>, query: String): OnlineSearchTrackRows {
    val confirmed = remember(query) { mutableStateOf(OnlineSearchTrackRows(emptySet(), emptyMap())) }
    if (ids.isEmpty()) return OnlineSearchTrackRows(emptySet(), emptyMap())
    return key(query, ids) {
        val batchIds = remember(ids) { ids.toList() }
        val rows by rememberSongRowMetadataFlow(batchIds)
            .collectAsStateWithLifecycle<Map<String, Song>?>(initialValue = null, context = NzikDispatchers.DATA)
        val loaded = rows
        if (loaded == null) {
            confirmed.value
        } else {
            val latest = OnlineSearchTrackRows(ids, loaded)
            SideEffect { confirmed.value = latest }
            latest
        }
    }
}

internal fun Innertube.SearchSuggestions.visibleRecommendations(rows: OnlineSearchTrackRows): Innertube.SearchSuggestions {
    val tracks = listOfNotNull<Innertube.Item>(recommendedSong, recommendedVideo)
    val visible = projectItemsPage(tracks, ContentType.All, parentalControl = true, searchTrackRows = rows).visibleItems
    return copy(
        recommendedSong = recommendedSong?.takeIf { it in visible },
        recommendedVideo = recommendedVideo?.takeIf { it in visible },
    )
}

internal data class ItemsPageProjection<T : Innertube.Item>(
    val visibleItems: List<T>,
    val waitingForTrackRows: Boolean,
)

internal fun <T : Innertube.Item> projectItemsPage(
    items: List<T>,
    contentType: ContentType,
    parentalControl: Boolean,
    searchTrackRows: OnlineSearchTrackRows?,
): ItemsPageProjection<T> {
    val waitingForTrackRows = parentalControl && searchTrackRows?.hasPendingTracks(items) == true
    val visibleItems = items.filter { item ->
        val userGenerated = when (item) {
            is Innertube.SongItem -> item.isUserGeneratedContent
            is Innertube.VideoItem -> item.isUserGeneratedContent
            else -> return@filter true
        }
        if (parentalControl) {
            if (searchTrackRows != null && item.key !in searchTrackRows.readyIds) return@filter false
            val provisional = when (item) {
                is Innertube.SongItem -> item.explicit
                is Innertube.VideoItem -> item.explicit
                else -> false
            }
            val committed = searchTrackRows?.rows?.get(item.key)?.title?.committedExplicitMarker()
            if (resolveExplicitMarker(committed) { provisional } == true) return@filter false
        }
        when (contentType) {
            ContentType.All -> true
            ContentType.Official -> !userGenerated
            ContentType.UserGenerated -> userGenerated
        }
    }.distinctBy { item -> "${item::class.simpleName}_${item.key.ifEmpty { System.identityHashCode(item) }}" }
    return ItemsPageProjection(visibleItems, waitingForTrackRows)
}
