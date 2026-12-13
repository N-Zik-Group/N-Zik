package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber

import app.n_zik.android.MainApplication
import app.n_zik.android.PINNED_PREFIX
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.menu.MenuBookmarkBadge
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.BookmarkStateManager
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.canEditPlaylistMembership
import app.n_zik.android.core.database.isPlaylistBookmarked
import app.n_zik.android.core.database.isYouTubePlaylistSource
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.typography
import app.n_zik.android.ui.items.RenderThumbnail
import app.n_zik.android.ui.items.ThumbnailRenderer
import app.n_zik.android.ui.items.rememberPlaylistSongThumbnails
import app.n_zik.android.ui.items.rememberPlaylistThumbnail
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.components.glass.glassImageRim
import app.n_zik.android.ui.styling.onOverlay
import app.n_zik.android.ui.styling.overlay
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getLikedIcon
import app.n_zik.android.utils.semiBold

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
internal fun ShortcutCover(shortcut: HomeShortcut, shape: Shape, badges: ShortcutBadges, trending: Boolean) {
    val playlistId = shortcut.localPlaylistId
    val preview = playlistId?.let { badges.playlists[it] }
    val edge = Dimensions.thumbnails.song
    val palette = colorPalette()
    val bookmark = badges.bookmark(shortcut)
    Box(Modifier.size(edge)) {
        BoxWithConstraints(Modifier.matchParentSize().clip(shape).glassImageRim(shape).background(palette.background4)) {
            val covers = if (playlistId == null) null else {
                rememberPlaylistThumbnail(playlistId)?.let(::listOf) ?: rememberPlaylistSongThumbnails(playlistId)
            }
            when {
                !covers.isNullOrEmpty() -> ThumbnailRenderer(covers)
                !shortcut.artwork.isNullOrBlank() -> RenderThumbnail(
                    shortcut.artwork, shortcut.title, ContentScale.Crop, Modifier.matchParentSize(),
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
        if (song && badges.likes[shortcut.id] == true) {
            Icon(
                painterResource(getLikedIcon()), stringResource(R.string.library_favorites_title),
                Modifier.align(Alignment.BottomStart).size(12.dp),
                tint = palette.accent,
            )
        }
    }
}
