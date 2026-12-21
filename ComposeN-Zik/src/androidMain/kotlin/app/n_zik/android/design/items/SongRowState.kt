package app.n_zik.android.design.items

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import app.n_zik.android.LocalDownloadHelper
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.cache.hasAvailableStreamingEntry
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkAvailableComposable

@Stable
@UnstableApi
internal class SongRowDownloads(
    private val downloads: State<Map<String, Download>>,
    private val progresses: State<Map<String, Float>>,
    private val online: Boolean,
    private val preview: Boolean,
) {
    fun state(id: String): Int = when {
        preview -> Download.STATE_COMPLETED
        !online -> Download.STATE_STOPPED
        else -> rawState(id)
    }

    fun rawState(id: String): Int = downloads.value[id]?.state ?: Download.STATE_STOPPED

    fun completedIds(): Set<String> = downloads.value.values
        .filter { it.state == Download.STATE_COMPLETED }
        .mapTo(HashSet()) { it.request.id }

    fun progress(id: String): Float = progresses.value[id] ?: 0f

    fun isDownloaded(id: String): Boolean = downloads.value[id]?.state == Download.STATE_COMPLETED

    fun mediaState(id: String, cached: Boolean): DownloadedStateMedia = when {
        isDownloaded(id) && cached -> DownloadedStateMedia.CACHED_AND_DOWNLOADED
        isDownloaded(id) -> DownloadedStateMedia.DOWNLOADED
        cached -> DownloadedStateMedia.CACHED
        else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    }
}

@UnstableApi
internal val LocalSongRowDownloads = compositionLocalOf<SongRowDownloads?> { null }

internal val LocalSongRowCachedIds = compositionLocalOf<Set<String>?> { null }

@Composable
@UnstableApi
internal fun rememberSongRowDownloads(): SongRowDownloads {
    val preview = LocalThemePreview.current != null
    if (preview) return remember {
        SongRowDownloads(mutableStateOf(emptyMap()), mutableStateOf(emptyMap()), online = false, preview = true)
    }
    val downloader = LocalDownloadHelper.current
    val online = isNetworkAvailableComposable()
    val downloads = downloader.visibleDownloads.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val progress = downloader.progresses.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    return remember(downloads, progress, online) { SongRowDownloads(downloads, progress, online, preview = false) }
}

@Composable
@UnstableApi
internal fun rememberSongRowCache(ids: List<String>, refreshKey: Int = 0): State<Set<String>> {
    val binder = LocalPlayerServiceBinder.current.takeIf { LocalThemePreview.current == null }
    return remember(binder, ids, refreshKey) {
        if (binder == null || ids.isEmpty()) flowOf(emptySet())
        else binder.streamingCacheTotals.map { snapshot ->
            if (snapshot == null) emptySet()
            else {
                val cache = binder.cache
                ids.filterTo(HashSet()) { id ->
                    binder.streamingCacheTotals.value != null && cache.hasAvailableStreamingEntry(id)
                }
            }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptySet(), context = NzikDispatchers.DATA)
}

@Composable
internal fun rememberSongRowMetadata(ids: List<String>): State<Map<String, Song>> =
    rememberSongRowMetadataFlow(ids).collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

@Composable
internal fun rememberSongRowMetadataFlow(ids: List<String>): Flow<Map<String, Song>> {
    val preview = LocalThemePreview.current
    return remember(ids, preview) {
        if (preview != null || ids.isEmpty()) flowOf(emptyMap())
        else combine(ids.chunked(500).map { Database.songTable.findByIds(it) }) { batches ->
            batches.asSequence().flatMap { it.asSequence() }.associateBy(Song::id)
        }.distinctUntilChanged()
    }
}

/** Collects track-linked artist rows alongside a list's existing metadata query. */
@Composable
internal fun rememberSongRowArtistCredits(ids: List<String>): State<Map<String, List<Info>>> {
    val preview = LocalThemePreview.current
    return remember(ids, preview) {
        if (preview != null || ids.isEmpty()) flowOf(emptyMap())
        else combine(ids.distinct().chunked(500).map(Database.songTable::findArtistCredits)) { batches ->
            batches.asSequence().flatten().groupBy({ it.songId }, { Info(it.artistId, it.name) })
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
}

internal fun Song.rowLikeState(): Boolean? = when {
    likedAt == -1L -> false
    (likedAt ?: 0L) > 0L -> true
    else -> null
}
