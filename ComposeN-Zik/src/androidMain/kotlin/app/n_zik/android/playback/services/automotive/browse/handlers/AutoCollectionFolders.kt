package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

import app.n_zik.android.R
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey
import app.n_zik.android.data.settings.showOnDeviceArtistsKey
import app.n_zik.android.feature.settings.dialog.home.albumsDefaultOrder
import app.n_zik.android.feature.settings.dialog.home.artistsDefaultOrder
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

internal enum class AutoCollectionFolders(
    private val library: String,
    private val favorites: String,
    private val disliked: String,
    private val history: String,
    private val onDevice: String,
    private val libraryIcon: Int,
    private val mediaType: Int,
    private val showDeviceKey: String,
    private val orderKey: String,
    private val defaultOrder: List<String>,
) {
    ALBUMS(
        AutoSessionConstants.ID_ALBUMS_LIBRARY,
        AutoSessionConstants.ID_ALBUMS_FAVORITES,
        AutoSessionConstants.ID_ALBUMS_DISLIKED,
        AutoSessionConstants.ID_ALBUMS_HISTORY,
        AutoSessionConstants.ID_ALBUMS_ONDEVICE,
        R.drawable.album, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
        showOnDeviceAlbumsKey, homeAlbumsOrderKey, albumsDefaultOrder,
    ),
    ARTISTS(
        AutoSessionConstants.ID_ARTISTS_LIBRARY,
        AutoSessionConstants.ID_ARTISTS_FAVORITES,
        AutoSessionConstants.ID_ARTISTS_DISLIKED,
        AutoSessionConstants.ID_ARTISTS_HISTORY,
        AutoSessionConstants.ID_ARTISTS_ONDEVICE,
        R.drawable.artist, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
        showOnDeviceArtistsKey, homeArtistsOrderKey, artistsDefaultOrder,
    );

    /** Keeps hidden collections out of both the count queries and the returned folders. */
    suspend fun children(
        context: Context,
        deviceCount: suspend () -> Int,
        count: suspend (String) -> Int,
    ): List<MediaItem> {
        val showFavorites = autoHomeCollectionVisible(context, favorites)
        val showDisliked = autoHomeCollectionVisible(context, disliked)
        val local = if (context.isDeviceLibraryEnabled() && context.preferences.getBoolean(showDeviceKey, true)) {
            deviceCount()
        } else null

        fun folder(id: String, title: Int, icon: Int, subtitle: String?) =
            browsableMediaItem(id, context.getString(title), subtitle, drawableUri(context, icon), mediaType)

        suspend fun counted(id: String, title: Int, icon: Int) =
            folder(id, title, icon, countAutoFolder(id) { count(id) })

        val categories = mutableMapOf("all" to counted(library, R.string.common_option_all, libraryIcon))
        if (showFavorites) categories["favorites"] = counted(favorites, R.string.library_favorites_title, R.drawable.heart)
        if (showDisliked) categories["disliked"] = counted(disliked, R.string.library_disliked_title, R.drawable.heart_dislike)
        if (autoHomeCollectionVisible(context, history)) {
            categories["history"] = counted(history, R.string.library_history_title, R.drawable.history)
        }
        if (local != null) {
            categories["on_device"] = folder(onDevice, R.string.library_on_device_title, R.drawable.folder, local.toString())
        }
        return homeCategoryOrder(context, orderKey, defaultOrder).mapNotNull(categories::get)
    }
}
