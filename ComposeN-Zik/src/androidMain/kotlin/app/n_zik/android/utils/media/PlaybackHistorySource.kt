package app.n_zik.android.utils.media

import android.os.Bundle
import androidx.media3.common.MediaItem
import app.n_zik.android.R
import app.n_zik.android.models.Event
import app.n_zik.android.utils.string

/** Stable keys only. Never persist search terms or translated screen labels. */
internal enum class PlaybackSurface(val label: Int) {
    OnlineSearch(R.string.search_history_online),
    LocalSearch(R.string.search_history_local),
    Recognition(R.string.permissions_feature_music_recognition),
    Home(R.string.home_title),
    QuickPicks(R.string.recommendations_quick_picks_title),
    Charts(R.string.recommendations_charts_title),
    History(R.string.library_history_title),
    Statistics(R.string.statistics_title),
    Songs(R.string.library_songs_title),
    Downloads(R.string.library_downloaded_title),
    Cached(R.string.library_cached_title),
    Disliked(R.string.library_disliked_title),
    Top(R.string.playlist_top),
    Device(R.string.library_on_device_title),
    Uploads(R.string.library_yt_uploads),
    Moods(R.string.recommendations_moods_title),
    Link(R.string.search_youtube_action_open_url),
    Radio(R.string.player_mini_button_radio),
    Video(R.string.player_video_mode),
}

internal fun String.historySourceType(): String = if (this == "rewindPlaylist") "playlist" else this

private const val HOME_PREFIX = "nzik:home:"
private const val REMOTE_PREFIX = "nzik:text:"

internal fun localHomeSection(id: String): String = HOME_PREFIX + id

internal fun remoteHomeSection(title: String): String = title.trim().let {
    if (it.startsWith(HOME_PREFIX) || it.startsWith(REMOTE_PREFIX)) REMOTE_PREFIX + it else it
}

internal fun String.homeSectionId(): String? = takeIf { it.startsWith(HOME_PREFIX) }?.removePrefix(HOME_PREFIX)

internal fun String.remoteSectionTitle(): String = removePrefix(REMOTE_PREFIX)

internal fun MediaItem.fromSurface(surface: PlaybackSurface, section: String? = null): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putString(HISTORY_PAGE, surface.name)
        putString(HISTORY_SECTION, section?.trim()?.takeIf(String::isNotEmpty))
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

private const val HISTORY_PAGE = "nzik.history.page"
private const val HISTORY_SECTION = "nzik.history.section"
private const val HISTORY_TYPE = "nzik.history.type"
private const val HISTORY_ID = "nzik.history.id"
private const val HISTORY_TITLE = "nzik.history.title"
private const val HISTORY_THUMBNAIL = "nzik.history.thumbnail"

internal fun MediaItem.hasHistorySource(type: String, id: String): Boolean {
    val extras = mediaMetadata.extras ?: return false
    return extras.getString(HISTORY_TYPE) == type && extras.getString(HISTORY_ID) == id
}

internal fun MediaItem.withHistorySource(
    type: String,
    id: String?,
    title: String?,
    thumbnail: String? = null,
): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putString(HISTORY_TYPE, type)
        putString(HISTORY_ID, id)
        putString(HISTORY_TITLE, title)
        putString(HISTORY_THUMBNAIL, thumbnail?.takeIf(String::isNotBlank))
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

internal fun MediaItem.historyEvent(songId: String, timestamp: Long, playTime: Long, privateSession: Boolean): Event {
    val extras = mediaMetadata.extras.takeUnless { privateSession }
    return Event(
        songId = songId,
        timestamp = timestamp,
        playTime = playTime,
        sourceType = extras?.getString(HISTORY_TYPE)?.historySourceType(),
        sourceId = extras?.getString(HISTORY_ID),
        sourceTitle = extras?.getString(HISTORY_TITLE),
        sourceThumbnail = extras?.getString(HISTORY_THUMBNAIL),
        sourcePage = extras?.getString(HISTORY_PAGE),
        sourceSection = extras?.getString(HISTORY_SECTION),
    )
}
