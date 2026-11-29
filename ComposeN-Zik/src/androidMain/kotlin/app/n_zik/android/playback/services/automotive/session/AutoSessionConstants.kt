package app.n_zik.android.playback.services.automotive.session

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import app.n_zik.android.R
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper

object AutoSessionConstants {
    const val ID_QUICK_PICKS = "QUICK_PICKS"
    const val ID_LUCKY_SHUFFLE = "LUCKY_SHUFFLE"
    const val ID_SONG_SHUFFLE = "SONG_SHUFFLE"
    const val ID_ALBUM_SHUFFLE = "ALBUM_SHUFFLE"
    const val ID_ARTIST_SHUFFLE = "ARTIST_SHUFFLE"
    const val ID_SEARCH_SONGS = "SEARCH_SONGS"
    const val ID_SEARCH_ARTISTS = "SEARCH_ARTISTS"
    const val ID_SEARCH_ALBUMS = "SEARCH_ALBUMS"
    const val ID_SEARCH_VIDEOS = "SEARCH_VIDEOS"
    const val ID_SEARCH_PLAYLISTS = "SEARCH_PLAYLISTS"
    const val ID_SEARCH_FEATURED = "SEARCH_FEATURED"
    const val ID_SEARCH_PODCASTS = "SEARCH_PODCASTS"
    const val ID_FAVORITES = "FAVORITES"

    const val ID_CACHED = "CACHED"
    const val ID_DOWNLOADED = "DOWNLOADED"
    const val ID_TOP = "TOP"
    const val ID_ONDEVICE = "ONDEVICE"
    const val ID_ALBUMS_ONDEVICE = "ALBUMS_ONDEVICE"
    const val ID_ALBUMS_LIBRARY = "ALBUMS_LIBRARY"
    const val ID_ALBUMS_FAVORITES = "ALBUMS_FAVORITES"
    const val ID_ALBUMS_LIBRARY_SHUFFLE = "ALBUMS_LIBRARY_SHUFFLE"
    const val ID_ALBUMS_FAVORITES_SHUFFLE = "ALBUMS_FAVORITES_SHUFFLE"
    const val ID_SONGS_ALL = "SONGS_ALL"
    const val ID_SONGS_FAVORITES = "SONGS_FAVORITES"
    const val ID_SONGS_DOWNLOADED = "SONGS_DOWNLOADED"
    const val ID_SONGS_ONDEVICE = "SONGS_ONDEVICE"
    const val ID_SONGS_CACHED = "SONGS_CACHED"
    const val ID_SONGS_TOP = "SONGS_TOP"
    const val ID_SONGS_HISTORY = "SONGS_HISTORY"
    const val ID_SONGS_DEVICE_FOLDERS = "SONGS_DEVICE_FOLDERS"
    const val ID_SONGS_ALL_SHUFFLE = "SONGS_ALL_SHUFFLE"
    const val ID_SONGS_FAVORITES_SHUFFLE = "SONGS_FAVORITES_SHUFFLE"
    const val ID_SONGS_DOWNLOADED_SHUFFLE = "SONGS_DOWNLOADED_SHUFFLE"
    const val ID_SONGS_ONDEVICE_SHUFFLE = "SONGS_ONDEVICE_SHUFFLE"
    const val ID_SONGS_CACHED_SHUFFLE = "SONGS_CACHED_SHUFFLE"
    const val ID_SONGS_TOP_SHUFFLE = "SONGS_TOP_SHUFFLE"
    const val ID_PLAYLISTS_LOCAL = "PLAYLISTS_LOCAL"
    const val ID_PLAYLISTS_ON_DEVICE = "PLAYLISTS_ON_DEVICE"
    const val ID_PLAYLISTS_YT = "PLAYLISTS_YT"
    const val ID_PLAYLISTS_YT_ALL = "PLAYLISTS_YT_ALL"
    const val ID_PLAYLISTS_YT_PLAYLISTS = "PLAYLISTS_YT_PLAYLISTS"
    const val ID_PLAYLISTS_YT_PODCASTS = "PLAYLISTS_YT_PODCASTS"
    const val ID_PLAYLISTS_PINNED = "PLAYLISTS_PINNED"
    const val ID_PLAYLISTS_LOCAL_SHUFFLE = "PLAYLISTS_LOCAL_SHUFFLE"
    const val ID_PLAYLISTS_YT_SHUFFLE = "PLAYLISTS_YT_SHUFFLE"
    const val ID_PLAYLISTS_YT_ALL_SHUFFLE = "PLAYLISTS_YT_ALL_SHUFFLE"
    const val ID_PLAYLISTS_YT_PLAYLISTS_SHUFFLE = "PLAYLISTS_YT_PLAYLISTS_SHUFFLE"
    const val ID_PLAYLISTS_YT_PODCASTS_SHUFFLE = "PLAYLISTS_YT_PODCASTS_SHUFFLE"
    const val ID_PLAYLISTS_PINNED_SHUFFLE = "PLAYLISTS_PINNED_SHUFFLE"
    // Rewind section: root folder + 3 sub-groups (All/Month/Year) + one shuffle per sub-group.
    const val ID_PLAYLISTS_REWIND = "PLAYLISTS_REWIND"
    const val ID_PLAYLISTS_REWIND_ALL = "PLAYLISTS_REWIND_ALL"
    const val ID_PLAYLISTS_REWIND_MONTH = "PLAYLISTS_REWIND_MONTH"
    const val ID_PLAYLISTS_REWIND_YEAR = "PLAYLISTS_REWIND_YEAR"
    const val ID_PLAYLISTS_REWIND_ALL_SHUFFLE = "PLAYLISTS_REWIND_ALL_SHUFFLE"
    const val ID_PLAYLISTS_REWIND_MONTH_SHUFFLE = "PLAYLISTS_REWIND_MONTH_SHUFFLE"
    const val ID_PLAYLISTS_REWIND_YEAR_SHUFFLE = "PLAYLISTS_REWIND_YEAR_SHUFFLE"
    // Disliked category: songs folder + its shuffle item.
    const val ID_SONGS_DISLIKED = "SONGS_DISLIKED"
    const val ID_SONGS_DISLIKED_SHUFFLE = "SONGS_DISLIKED_SHUFFLE"
    // Unlike (disliked) categories: albums + artists folders, each with its shuffle
    // (songs of the disliked albums/artists) — always shown, never filtered.
    const val ID_ALBUMS_DISLIKED = "ALBUMS_DISLIKED"
    const val ID_ALBUMS_DISLIKED_SHUFFLE = "ALBUMS_DISLIKED_SHUFFLE"
    const val ID_ARTISTS_DISLIKED = "ARTISTS_DISLIKED"
    const val ID_ARTISTS_DISLIKED_SHUFFLE = "ARTISTS_DISLIKED_SHUFFLE"
    const val ID_PLAYLIST_SHUFFLE = "PLAYLIST_SHUFFLE"
    const val ID_SONGS_OTHERS = "SONGS_OTHERS"
    const val ID_ARTISTS_ONDEVICE = "ARTISTS_ONDEVICE"
    const val ID_ARTISTS_LIBRARY = "ARTISTS_LIBRARY"
    const val ID_ARTISTS_FAVORITES = "ID_ARTISTS_FAVORITES"
    const val ID_ARTISTS_LIBRARY_SHUFFLE = "ARTISTS_LIBRARY_SHUFFLE"
    const val ID_ARTISTS_FAVORITES_SHUFFLE = "ARTISTS_FAVORITES_SHUFFLE"

    @OptIn(UnstableApi::class)
    fun shuffleItem(context: Context, id: String) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(context.getString(R.string.player_action_shuffle))
                .setArtworkUri(AutoMediaItemMapper.drawableUri(context, R.drawable.random))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()
        
    @OptIn(UnstableApi::class)
    fun playAllItem(context: Context, id: String) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(context.getString(R.string.automotive_action_play_all))
                .setArtworkUri(AutoMediaItemMapper.drawableUri(context, R.drawable.play))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()
    const val ACTION_TOGGLE_DOWNLOAD = "TOGGLE_DOWNLOAD"
    const val ACTION_TOGGLE_LIKE = "TOGGLE_LIKE"
    const val ACTION_TOGGLE_SHUFFLE = "TOGGLE_SHUFFLE"
    const val ACTION_TOGGLE_REPEAT_MODE = "TOGGLE_REPEAT_MODE"
    const val ACTION_START_RADIO = "START_RADIO"
    const val ACTION_SEARCH = "ACTION_SEARCH"
    // Issue #866 (gh-866): discover command button (notification + AA overflow) — toggles the
    // discover filter (NZikRadio.toggleDiscover, guest-guarded).
    const val ACTION_TOGGLE_DISCOVER = "TOGGLE_DISCOVER"
    // Unlike (dislike) the container AA is currently displaying: toggles the phone's
    // album/artist dislike flag — the source of the triple-filter exclusion.
    const val ACTION_REMOVE_CONTAINER_DISLIKE = "REMOVE_CONTAINER_DISLIKE"
    val CommandRemoveContainerDislike = SessionCommand(ACTION_REMOVE_CONTAINER_DISLIKE, Bundle.EMPTY)

    @OptIn(UnstableApi::class)
    fun removeContainerDislikeButton(context: Context): CommandButton =
        CommandButton.Builder(CommandButton.ICON_THUMB_DOWN_UNFILLED)
            .setIconUri(AutoMediaItemMapper.drawableUri(context, R.drawable.heart_dislike))
            .setDisplayName(context.getString(R.string.library_dislikes_action_remove))
            .setSessionCommand(CommandRemoveContainerDislike)
            .build()

    const val ACTION_DISLIKE_ALBUM = "DISLIKE_ALBUM"
    const val ACTION_DISLIKE_ARTIST = "DISLIKE_ARTIST"
    val CommandToggleDownload = SessionCommand(ACTION_TOGGLE_DOWNLOAD, Bundle.EMPTY)
    val CommandToggleLike = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)
    val CommandToggleShuffle = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
    val CommandToggleRepeatMode = SessionCommand(ACTION_TOGGLE_REPEAT_MODE, Bundle.EMPTY)
    val CommandStartRadio = SessionCommand(ACTION_START_RADIO, Bundle.EMPTY)
    val CommandSearch = SessionCommand(ACTION_SEARCH, Bundle.EMPTY)
    val CommandToggleDiscover = SessionCommand(ACTION_TOGGLE_DISCOVER, Bundle.EMPTY)
    val CommandDislikeAlbum = SessionCommand(ACTION_DISLIKE_ALBUM, Bundle.EMPTY)
    val CommandDislikeArtist = SessionCommand(ACTION_DISLIKE_ARTIST, Bundle.EMPTY)
}
