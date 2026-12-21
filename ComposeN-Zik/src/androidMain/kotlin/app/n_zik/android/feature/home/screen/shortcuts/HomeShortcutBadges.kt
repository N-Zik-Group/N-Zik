package app.n_zik.android.feature.home.screen.shortcuts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.design.menu.entries.MenuBookmarkBadge
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.home.screen.activity.allowedTitle
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.database.mappings.playlistBookmarkAliases
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.NowPlayingSongIndicator
import app.n_zik.android.design.items.RenderThumbnail
import app.n_zik.android.design.items.ThumbnailRenderer
import app.n_zik.android.design.items.rememberPlaylistSongThumbnails
import app.n_zik.android.design.items.rememberPlaylistThumbnail
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.player.components.controls.getLikedIcon
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutDestinations

@Immutable
internal data class ShortcutBadges(
    val likes: Map<String, Boolean?> = emptyMap(),
    val artists: Map<String, Boolean?> = emptyMap(),
    val albums: Map<String, Boolean?> = emptyMap(),
    val bookmarks: Map<String, Boolean> = emptyMap(),
    val playlists: Map<Long, PlaylistPreview> = emptyMap(),
) {
    fun bookmark(shortcut: HomeShortcut): Boolean? = when (shortcut.type) {
        "artist" -> artists[shortcut.id]
        "album" -> albums[shortcut.id]
        "youtubePlaylist", "podcast" -> true.takeIf { bookmarks[shortcut.id] == true }
        else -> true.takeIf { isPlaylistBookmarked(shortcut.localPlaylistId?.let { playlists[it]?.playlist }) }
    }
}

private val HomeShortcut.localPlaylistId: Long?
    get() = if (type == "playlist" || type == "rewindPlaylist") id.toLongOrNull() else null

internal fun shortcutBadgesFlow(pool: List<HomeShortcut>): Flow<ShortcutBadges> = flow {
    fun ids(vararg types: String) = pool.filter { it.type in types }.map { it.id }
    val localIds = pool.mapNotNull { it.localPlaylistId }.toSet()
    val playlists = if (localIds.isEmpty()) flowOf(emptyMap<Long, PlaylistPreview>())
    else Database.playlistTable.allAsPreview().map { rows ->
        rows.filter { it.playlist.id in localIds }.associateBy { it.playlist.id }
    }
    emitAll(combine(
        LikeStateManager.getLikeStates(ids("track", "episode", "quickPick")),
        BookmarkStateManager.getArtistBookmarkStates(ids("artist")),
        BookmarkStateManager.getAlbumBookmarkStates(ids("album")),
        BookmarkStateManager.getPlaylistBookmarkStates(ids("youtubePlaylist", "podcast")),
        playlists,
    ) { likes, artists, albums, bookmarks, previews ->
        ShortcutBadges(likes, artists, albums, bookmarks, previews)
    })
}.catch { error ->
    Timber.tag("HomeShortcuts").w("Cannot load badges: %s", error.javaClass.simpleName)
    emit(ShortcutBadges())
}

@Composable
internal fun rememberShortcutBadges(pool: List<HomeShortcut>): ShortcutBadges {
    if (LocalThemePreview.current != null || LocalContext.current.applicationContext !is MainApplication) {
        return ShortcutBadges()
    }
    val profile = ImageCacheFactory.rememberArtworkProfile()
    return key(profile, pool.map { it.key }) {
        val state by remember {
            shortcutBadgesFlow(pool)
        }.collectAsStateWithLifecycle(ShortcutBadges(), context = NzikDispatchers.DATA)
        state
    }
}

@Composable
internal fun HomeShortcut.coverShape() = if (type == "artist") artistThumbnailShape() else thumbnailShape()

private fun <T> HomeShortcut.coverValue(values: Map<String, T>): T? {
    values[key]?.let { return it }
    if (type != "youtubePlaylist") return null
    return playlistBookmarkAliases(id).firstNotNullOfOrNull { values["$type:$it"] }
}

internal fun HomeShortcut.coverPlaylistId(options: ShortcutOptions?) =
    localPlaylistId ?: options?.let { coverValue(it.linkedPlaylistIds) }

internal fun HomeShortcut.coverUrl(options: ShortcutOptions?): String? {
    if (type in shortcutDestinations) return null
    return artwork?.takeIf { it.isNotBlank() } ?: options?.let { coverValue(it.suggestedArtwork) }
}

internal fun parentalShortcutCovers(songs: List<Song>): List<String> = songs.mapNotNull { song ->
    song.thumbnailUrl?.takeIf { it.isNotBlank() && allowedTitle(song.title, parental = true) }
}

@Composable
private fun rememberShortcutCovers(playlistId: Long, parental: Boolean): List<String>? = key(playlistId, parental) {
    val custom = rememberPlaylistThumbnail(playlistId)
    when {
        !custom.isNullOrBlank() -> listOf(custom)
        !parental -> rememberPlaylistSongThumbnails(playlistId)?.filter { it.isNotBlank() }
        else -> {
            val covers by remember {
                Database.songPlaylistMapTable.coverThumbnailSongs(playlistId)
                    .map { parentalShortcutCovers(it) }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
            covers
        }
    }
}

@Composable
internal fun ShortcutCover(
    shortcut: HomeShortcut,
    shape: Shape,
    badges: ShortcutBadges? = null,
    trending: Boolean = false,
    activePlayer: Player? = null,
    options: ShortcutOptions? = null,
    parental: Boolean = options?.parental == true,
) {
    val playlistId = shortcut.coverPlaylistId(options)
    val artwork = shortcut.coverUrl(options)
    val preview = playlistId?.let { badges?.playlists?.get(it) }
    val edge = Dimensions.thumbnails.song
    val palette = colorPalette()
    val bookmark = badges?.bookmark(shortcut)
    Box(Modifier.size(edge)) {
        BoxWithConstraints(Modifier.matchParentSize().clip(shape).glassImageRim(shape).background(palette.background4)) {
            val covers = playlistId?.let { rememberShortcutCovers(it, parental) }
            when {
                !covers.isNullOrEmpty() -> ThumbnailRenderer(covers)
                artwork != null -> RenderThumbnail(
                    artwork, shortcut.title, ContentScale.Crop, Modifier.matchParentSize(),
                )
                else -> {
                    val featured = shortcut.type == "favorites" || shortcut.type == "downloaded"
                    val base = Modifier.matchParentSize()
                    Icon(
                        painterResource(if (shortcut.type == "favorites") getLikedIcon() else shortcutIcon(shortcut.type)),
                        shortcut.title,
                        modifier = (if (featured) base.background(palette.accent) else base).padding(12.dp),
                        tint = when (shortcut.type) {
                            "downloaded" -> Color.White
                            "favorites" -> palette.onAccent
                            else -> palette.text
                        },
                    )
                }
            }
            if (activePlayer != null) NowPlayingSongIndicator(shortcut.id, activePlayer)
            if (preview != null) {
                if (maxWidth >= 48.dp) Box(Modifier.matchParentSize().background(palette.overlay))
                val playlist = preview.playlist
                val rewind = RewindPlaylists.iconForPlaylist(playlist.cleanName())
                val icon = when {
                    rewind != null -> rewind
                    playlist.name.startsWith(PINNED_PREFIX, true) -> R.drawable.pin_filled
                    isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist) -> R.drawable.ytmusic
                    else -> R.drawable.ic_launcher
                }
                Icon(
                    painterResource(icon), stringResource(R.string.accessibility_origin_indicator),
                    Modifier.align(Alignment.TopStart).padding(4.dp).size(18.dp)
                        .background(palette.overlay, CircleShape).padding(2.dp),
                    tint = when (icon) {
                        R.drawable.ic_launcher -> Color.Unspecified
                        R.drawable.ytmusic -> Color.Red
                        else -> palette.accent
                    },
                )
                if (!canEditPlaylistMembership(playlist)) {
                    Icon(
                        painterResource(R.drawable.locked), stringResource(R.string.playlist_add_destination_locked),
                        Modifier.align(Alignment.BottomStart).padding(4.dp).size(16.dp)
                            .background(palette.text, CircleShape).padding(3.dp),
                        tint = Color.Red,
                    )
                }
                if (maxWidth >= 48.dp) {
                    BasicText(
                        preview.songCount.toString(),
                        Modifier.align(Alignment.BottomEnd).padding(4.dp)
                            .background(palette.overlay, uiRoundnessShape()).padding(horizontal = 3.dp, vertical = 1.dp),
                        style = typography().xxs.semiBold.copy(color = palette.onOverlay),
                        maxLines = 1,
                    )
                }
            }
        }
        if (bookmark != null) MenuBookmarkBadge(bookmark)
        val song = shortcut.type == "track" || shortcut.type == "episode"
        if (song && trending) {
            Icon(
                painterResource(R.drawable.star_brilliant), stringResource(R.string.recommendations_quick_picks_title),
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(15.dp),
                tint = palette.accent,
            )
        }
        if (song && badges?.likes?.get(shortcut.id) == true) {
            Icon(
                painterResource(getLikedIcon()), stringResource(R.string.library_favorites_title),
                Modifier.align(Alignment.BottomStart).offset(x = (-8).dp).padding(2.dp).size(12.dp),
                tint = palette.favoritesIcon,
            )
        }
    }
}
