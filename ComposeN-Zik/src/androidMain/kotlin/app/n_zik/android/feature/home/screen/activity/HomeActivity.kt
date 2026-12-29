package app.n_zik.android.feature.home.screen.activity

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.feature.history.screen.activity.historyActivities
import app.n_zik.android.feature.home.screen.feed.state.HomeShelfMemory
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

// Limit complete daily contexts, never individual tracks within one playlist.
private const val RECENT_LIMIT = 100

@Immutable
internal data class HomeActivityData(
    val recent: List<HistoryActivity> = emptyList(),
    val library: List<HomeShortcut> = emptyList(),
    val pinnedSongs: List<HomeShortcut> = emptyList(),
    val linkedPlaylistIds: Map<String, Long> = emptyMap(),
    val resolvedConfig: ShortcutConfig? = null,
)

@Composable
internal fun rememberHomeActivity(
    profile: String,
    memory: HomeShelfMemory,
    manualRevision: Int,
    access: Boolean,
    history: Boolean,
    parental: Boolean,
    config: ShortcutConfig,
): HomeActivityData? {
    val paused by key(profile) { rememberPreference(pauseListenHistoryKey, false) }
    if (!access && (!history || paused)) {
        SideEffect { memory.recent = null }
        return HomeActivityData()
    }
    val context = LocalContext.current
    val owner = listOf(profile, access, paused, parental, context.resources.configuration.locales)
    return key(memory, owner, manualRevision) {
        val latestConfig by rememberUpdatedState(config)
        val data by remember {
            homeActivityFlow(context, access, paused, parental, snapshotFlow { latestConfig }).catch { error ->
                Timber.tag("HomeFeed").w(error, "Could not read recent activity")
                emit(HomeActivityData())
            }
        }.collectAsStateWithLifecycle(initialValue = memory.recent.takeIf { memory.scope == owner }, context = NzikDispatchers.DATA)
        SideEffect {
            memory.scope = owner
            memory.recent = data
        }
        data
    }
}

internal fun homeActivityFlow(
    context: Context,
    access: Boolean,
    paused: Boolean,
    parental: Boolean,
    config: ShortcutConfig,
    selecting: Boolean = false,
): Flow<HomeActivityData> = homeActivityFlow(context, access, paused, parental, flowOf(config), selecting)

// Publish the new order and its resolved songs together, keeping the previous grid while Room reads.
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<ShortcutConfig>.resolvePins(
    lookup: (List<String>) -> Flow<List<Song>>,
): Flow<Pair<ShortcutConfig, List<Song>>> = flatMapLatest { config ->
    val ids = config.pins.filter { it.type == "track" || it.type == "episode" }.map { it.id }
    val tracks = if (ids.isEmpty()) flowOf(emptyList()) else lookup(ids).catch { error ->
        Timber.tag("HomeFeed").w(error, "Could not read pinned tracks")
        emit(emptyList())
    }
    tracks.map { config to it }
}

private fun homeActivityFlow(
    context: Context,
    access: Boolean,
    paused: Boolean,
    parental: Boolean,
    configs: Flow<ShortcutConfig>,
    selecting: Boolean = false,
): Flow<HomeActivityData> = flow {
    val activities = if (paused) flowOf(emptyList<HistoryActivity>()) else combine(
        Database.eventTable.recentWithSong(RECENT_LIMIT),
        Database.historyAdditions(RECENT_LIMIT),
    ) { plays, additions ->
        historyActivities(plays, additions, parental = parental).take(RECENT_LIMIT)
    }
    val favoritesTitle = context.getString(R.string.library_favorites_title)
    val limit = if (selecting) Int.MAX_VALUE else 32
    val library = if (!access) flowOf(HomeActivityData()) else combine(
        Database.playlistTable.allAsPreview(),
        Database.albumTable.allBookmarked(limit),
        Database.artistTable.allFollowing(limit),
        Database.songTable.allFavorites(32),
    ) { playlists, albums, artists, favorites ->
        val visibility = RewindPlaylists.visibility(context)
        val linkedPlaylistIds = mutableMapOf<String, Long>()
        val entries = buildList {
            if (favorites.any { allowedTitle(it.title, parental) }) {
                add(HomeShortcut("favorites", "", favoritesTitle))
            }
            addPlaylistShortcuts(playlists, context, parental, selecting, linkedPlaylistIds, visibility)
            albums.asReversed().forEach {
                add(HomeShortcut("album", it.id, it.title.orEmpty(), it.thumbnailUrl))
            }
            artists.asReversed().forEach {
                add(HomeShortcut("artist", it.id, it.name.orEmpty(), it.thumbnailUrl))
            }
        }
        HomeActivityData(library = entries, linkedPlaylistIds = linkedPlaylistIds)
    }
    val songs: Flow<Pair<ShortcutConfig?, List<Song>>> = when {
        selecting -> Database.songTable.all().map { null to it }
        !access -> flowOf(null to emptyList<Song>())
        else -> configs.resolvePins { Database.songTable.findByIds(it) }
    }
    combine(activities, library, songs) { recent, entries, (resolved, tracks) ->
        entries.copy(recent = recent, pinnedSongs = tracks.map { it.asShortcut() }, resolvedConfig = resolved)
    }.collect { emit(it) }
}

private fun MutableList<HomeShortcut>.addPlaylistShortcuts(
    playlists: List<PlaylistPreview>,
    context: Context,
    parental: Boolean,
    selecting: Boolean,
    linkedPlaylistIds: MutableMap<String, Long>,
    visibility: RewindPlaylists.Visibility,
) {
    playlists.asReversed().forEach { (playlist, count) ->
        if (!allowedTitle(playlist.name, parental)) return@forEach
        val id = playlist.id.toString()
        val name = playlist.cleanName()
        val linked = playlist.browseId?.removePrefix(MODIFIED_PREFIX)
        val podcast = isPodcastBrowseId(linked)
        if (podcast || (selecting && playlistLinkKind(linked) == PlaylistLinkKind.YouTubePlaylist)) {
            val shortcut = HomeShortcut(if (podcast) "podcast" else "youtubePlaylist", linked.orEmpty(), name)
            add(shortcut)
            if (selecting) linkedPlaylistIds.putIfAbsent(shortcut.key, playlist.id)
        }
        when {
            podcast || count < 1 -> return@forEach
            RewindPlaylists.isReservedName(playlist.name) -> if (visibility.visibleInLibrary(name)) {
                add(HomeShortcut("rewindPlaylist", id, context.rewindDisplayName(name)))
            }
            else -> add(HomeShortcut("playlist", id, name))
        }
    }
}

internal fun Song.asShortcut() =
    HomeShortcut(if (isPodcastBrowseId(podcastBrowseId)) "episode" else "track", id, title, thumbnailUrl)

internal fun allowedTitle(title: String, parental: Boolean) =
    !parental || !title.isExplicitPlaybackTitle()

internal fun homeSuggestions(page: HomePage?): List<HomeShortcut> =
    page?.sections.orEmpty().asSequence().flatMap { it.items.asSequence() }.mapNotNull { item ->
        val candidate = item ?: return@mapNotNull null
        val type = when (candidate) {
            is Innertube.PlaylistItem -> if (isPodcastBrowseId(candidate.key)) "podcast" else "youtubePlaylist"
            is Innertube.ArtistItem -> "artist"
            is Innertube.AlbumItem -> "album"
            else -> return@mapNotNull null
        }
        HomeShortcut(type, candidate.key, candidate.title.orEmpty(), candidate.thumbnail?.url)
    }.distinctBy { it.key }.take(32).toList()

internal fun homeShortcuts(
    data: HomeActivityData,
    suggestions: List<HomeShortcut>,
    online: Boolean,
    parental: Boolean,
): List<HomeShortcut> {
    val library = data.library.associateBy { it.key }
    val recent = data.recent.mapNotNull { activity ->
        val type = activity.sourceType ?: return@mapNotNull null
        val id = if (type == "favorites") "" else activity.sourceId.orEmpty()
        val local = library["$type:$id"] ?: if (type == "playlist") library["rewindPlaylist:$id"] else null
        when {
            type == "youtubePlaylist" -> local ?: if (online) {
                suggestions.firstOrNull { it.type == type && it.id == id }
            } else null
            local != null -> local.copy(artwork = local.artwork ?: activity.sourceThumbnail)
            online && type in setOf("album", "artist") ->
                HomeShortcut(type, id, activity.sourceTitle.orEmpty(), activity.sourceThumbnail)
            else -> null
        }
    }
    val tracks = data.recent.filter { it.sourceType == null }.mapNotNull { it.songs.firstOrNull()?.asShortcut() }
    return (recent + data.library + tracks + if (online) suggestions else emptyList())
        .filter { (it.id.isNotBlank() || it.type == "favorites") && it.title.isNotBlank() && allowedTitle(it.title, parental) }
        .distinctBy { it.key }
}
