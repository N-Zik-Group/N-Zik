package app.n_zik.android.playback.services.automotive.browse

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.graphics.Color
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.ui.screens.home.activity.asShortcut
import app.n_zik.android.components.ui.screens.home.activity.homeActivityFlow
import app.n_zik.android.components.ui.screens.home.auto.AutoHomeRail
import app.n_zik.android.components.ui.screens.home.auto.autoCard
import app.n_zik.android.components.ui.screens.home.auto.autoHomeShelves
import app.n_zik.android.components.ui.screens.home.feed.sections.homeSectionOrder
import app.n_zik.android.components.ui.screens.home.playback.moodTracks
import app.n_zik.android.components.ui.screens.home.playback.resolveShelf
import app.n_zik.android.components.ui.screens.home.playback.shortcutSongsParent
import app.n_zik.android.components.ui.screens.home.playback.shortcutTracks
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutIcon
import app.n_zik.android.components.ui.screens.home.shortcuts.widgetShortcuts
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.models.Mood
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.artwork.AutoPlaylistArtwork
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.recommendations.QuickPicksRepository
import app.n_zik.android.ui.screens.history.activity.displaySourceTitle
import app.n_zik.android.core.settings.pauseListenHistoryKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.quickPicksSectionOrderKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.browseCategory

internal const val HOME_GROUP = "app.n_zik.home.group"
internal const val HOME_MOOD = "home-mood/"

internal fun MediaItem.inHomeGroup(key: String, title: String): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putString(HOME_GROUP, key)
        putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

private fun HomeShortcut.row(context: Context, playlistCover: Uri? = null): MediaItem? {
    val icon = playlistCover ?: artwork?.takeIf(String::isNotBlank)?.let(Uri::parse)
        ?: AutoMediaItemMapper.drawableUri(context, shortcutIcon(type))
    if (type == "track" || type == "episode") {
        return MediaItem.Builder().setMediaId(id).setUri(id).setCustomCacheKey(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtworkUri(icon)
                .setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build())
            .build()
    }
    val parent = when (type) {
        "album" -> "${PlayerServiceModern.ALBUM}/$id"
        "artist" -> "${PlayerServiceModern.ARTIST}/$id"
        "playlist", "rewindPlaylist", "youtubePlaylist", "podcast" -> "${PlayerServiceModern.PLAYLIST}/$id"
        "mood" -> HOME_MOOD + Uri.encode(id)
        else -> shortcutSongsParent(type) ?: return null
    }
    val kind = when (type) {
        "artist" -> MediaMetadata.MEDIA_TYPE_ARTIST
        "album" -> MediaMetadata.MEDIA_TYPE_ALBUM
        else -> MediaMetadata.MEDIA_TYPE_PLAYLIST
    }
    val item = AutoMediaItemMapper.browsableMediaItem(parent, title, null, icon, kind)
    val extras = Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putString("home.type", type)
        putString("home.id", id)
    }
    return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

internal suspend fun autoMoodGrid(context: Context, parent: String): List<MediaItem> {
    if (!NetworkQualityHelper.isNetworkConnected(context)) return emptyList()
    val key = Uri.decode(parent.removePrefix(HOME_MOOD))
    val parental = AutoParentalControl(context).enabled
    val page = Innertube.browseCategory(key.substringBefore('?'), Uri.decode(key.substringAfter('?')))?.getOrElse {
        if (it is CancellationException) throw it
        null
    } ?: return emptyList()
    return page.items.flatMap { it.items }.mapNotNull { it.autoCard(parental)?.row(context) }
}

internal fun visibleHomeSections(prefs: SharedPreferences): List<String> {
    val defs = buildSectionDefs()
    return homeSectionOrder(prefs.getString(quickPicksSectionOrderKey, null).orEmpty()).filter { id ->
        defs[id]?.let { prefs.getBoolean(it.preferenceKey, it.defaultValue) } == true
    }
}

private val offlineHomeSections = setOf("quick_access", "tips", "history", "my_top", "rewind")

internal suspend fun autoHomeGrid(context: Context, picks: List<MediaItem>): List<MediaItem> {
    if (OfflineMode.enabled(context)) return emptyList()
    val online = NetworkQualityHelper.isNetworkConnected(context)
    val prefs = context.preferences
    val defs = buildSectionDefs()
    val order = visibleHomeSections(prefs).filter { online || it in offlineHomeSections }
    if (order.isEmpty()) return emptyList()
    val shelves = autoHomeShelves(context)
    val playlistCovers = mutableMapOf<Long, Uri?>()
    val parental = AutoParentalControl(context).enabled
    return buildList {
        for (id in order) {
            val def = defs[id] ?: continue
            val title = context.getString(def.labelRes)
            val rails = when (id) {
                "tips" -> {
                    val songs = if (online) picks else QuickPicksRepository.widgetSongs(context).map { song ->
                        CancellableAutoMediaItemMapper.mapSongToMediaItem(
                            song, AutoSessionConstants.ID_QUICK_PICKS, loadArtwork = song.isLocal,
                        )
                    }
                    songs.filterNot { AutoMediaIdContract.isQueueAction(it.mediaId) }.forEach { add(it.inHomeGroup(id, title)) }
                    continue
                }
                "quick_access" -> listOf(AutoHomeRail(title, widgetShortcuts(context, recommendationsOnly = false, refresh = true)))
                "history" -> {
                    if (prefs.getBoolean(pauseListenHistoryKey, false)) continue
                    val recent = homeActivityFlow(context, false, false, parental, ShortcutConfig()).first().recent
                    val cards = recent.mapNotNull { activity ->
                        val song = activity.songs.firstOrNull()?.asShortcut() ?: return@mapNotNull null
                        val type = activity.sourceType ?: return@mapNotNull song
                        val source = HomeShortcut(type, activity.sourceId.orEmpty(),
                            activity.displaySourceTitle(context) ?: song.title, activity.sourceThumbnail ?: song.artwork)
                        if (source.valid() && source.row(context) != null) source else song
                    }.distinctBy { it.key }.take(12)
                    listOf(AutoHomeRail(title, cards))
                }
                else -> shelves[id].orEmpty()
            }
            rails.forEachIndexed { index, rail ->
                rail.cards.forEach { card ->
                    val playlistId = if (card.type == "playlist" || card.type == "rewindPlaylist") card.id.toLongOrNull() else null
                    if (playlistId != null && playlistId !in playlistCovers) {
                        playlistCovers[playlistId] = AutoPlaylistArtwork.uri(context, Database, playlistId)
                    }
                    card.row(context, playlistId?.let(playlistCovers::get))?.let { add(it.inHomeGroup("$id:$index", rail.title)) }
                }
            }
        }
    }
}

internal fun homeRailActions(context: Context, rail: List<MediaItem>): List<MediaItem> {
    val extras = rail.firstOrNull()?.mediaMetadata?.extras ?: return rail
    val key = extras.getString(HOME_GROUP) ?: return rail
    val title = extras.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE) ?: return rail
    if (rail.all { it.mediaMetadata.extras?.getString("home.type") == "disliked" }) return rail
    return listOf(
        AutoSessionConstants.playAllItem(context, "HOME_PLAY_ALL").inHomeGroup(key, title),
        AutoSessionConstants.shuffleItem(context, "HOME_SHUFFLE").inHomeGroup(key, title),
    ) + rail
}

// Resolve collections only after a scoped user action. Browsing Home must not fetch every album.
internal suspend fun resolveHomeRail(rows: List<MediaItem>, binder: PlayerServiceModern.Binder?): List<MediaItem> =
    resolveShelf(rows) { row ->
        if (row.mediaMetadata.isPlayable == true) return@resolveShelf listOf(row)
        val extras = row.mediaMetadata.extras ?: return@resolveShelf emptyList()
        val type = extras.getString("home.type") ?: return@resolveShelf emptyList()
        val id = extras.getString("home.id") ?: return@resolveShelf emptyList()
        val title = row.mediaMetadata.title.toString()
        if (type == "mood") {
            moodTracks(listOf(Mood(title, Color.Transparent, id.substringBefore('?'), Uri.decode(id.substringAfter('?')))))
        } else {
            shortcutTracks(listOf(HomeShortcut(type, id, title)), binder)
        }
    }
