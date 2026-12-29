package app.n_zik.android.feature.library.playlists.local.screen.tracks

import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.feature.library.playlists.actions.supportsInsertionPosition
import app.n_zik.android.feature.library.playlists.dialog.canChangePlaylistBrowseId
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistCoverActions
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistDeletionAction
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistMatchAction
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistMetadataActions
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched

/** Actions that change the playlist itself, independent of the current selection. */
internal class PlaylistToolbarItems(
    private val search: Button,
    private val canEditPositions: () -> Boolean,
    private val positionLock: Button,
    private val renumberDialog: Button,
    private val metadata: PlaylistMetadataTools,
    private val tracks: PlaylistTrackTools,
    private val downloads: PlaylistDownloadTools,
    private val source: PlaylistSourceTools,
) {
    fun item(id: String, hasUnmatchedSongs: Boolean, favorites: Button?): Button? = when (id) {
        "search" -> search
        "position_lock" -> if (canEditPositions()) positionLock else null
        "renumber" -> if (canEditPositions()) renumberDialog else null
        "add_to_favorite" -> favorites
        else -> metadata.item(id)
            ?: tracks.item(id, hasUnmatchedSongs)
            ?: downloads.item(id, source.online)
            ?: source.item(id)
    }
}

internal class PlaylistMetadataTools(
    private val playlist: Playlist?,
    private val forceOnDevice: Boolean,
    isRewindPlaylist: Boolean,
    private val metadataActions: LocalPlaylistMetadataActions,
    private val coverActions: LocalPlaylistCoverActions,
    private val deleteDialog: LocalPlaylistDeletionAction,
    private val insertionDialog: Button,
    private val pin: Button,
) {
    private val canPinPlaylist = !forceOnDevice && !isRewindPlaylist &&
        playlist?.name?.startsWith(MONTHLY_PREFIX, ignoreCase = true) == false
    private val canEditPlaylistMetadata = playlist != null && !forceOnDevice && !isRewindPlaylist
    private val sourceKind = playlistLinkKind(playlist?.browseId)

    fun item(id: String): Button? = when (id) {
        "insertion_position" -> if (!forceOnDevice && playlist?.supportsInsertionPosition() == true) insertionDialog else null
        "pin" -> if (canPinPlaylist) pin else null
        "delete" -> if (!forceOnDevice) deleteDialog.toolbarAction() else null
        "thumbnail_picker" -> if (!forceOnDevice) coverActions.thumbnailPicker else null
        "reset_thumbnail" -> if (!forceOnDevice) coverActions.resetThumbnail else null
        else -> metadata(id)
    }

    // Rewind playlists preserve their language-neutral names.
    private fun metadata(id: String): Button? {
        if (!canEditPlaylistMetadata) return null
        return when (id) {
            "rename" -> metadataActions.renameDialog
            "rename_author" -> if (sourceKind != PlaylistLinkKind.Local) metadataActions.renameAuthorDialog else null
            "change_browse_id" -> if (canChangePlaylistBrowseId(playlist)) metadataActions.changeBrowseIdDialog else null
            else -> null
        }
    }
}

internal class PlaylistTrackTools(
    private val itemSelector: ItemSelector<Song>,
    private val getSongs: () -> List<Song>,
    private val matchAction: LocalPlaylistMatchAction,
    private val onDeviceOnly: Boolean,
    private val membershipEditable: () -> Boolean,
    private val offlineMode: () -> Boolean,
    private val playNext: MenuIcon,
    private val enqueue: MenuIcon,
) {
    private val hasEligibleSelection = { getSongs().isNotEmpty() }

    fun item(id: String, hasUnmatchedSongs: Boolean): Button? = when (id) {
        "match" -> match(hasUnmatchedSongs)
        "item_selector" -> itemSelector.guard(itemSelector) { itemSelector.isActive || hasEligibleSelection() }
        "play_next" -> itemSelector.guard(playNext, hasEligibleSelection)
        "enqueue" -> itemSelector.guard(enqueue, hasEligibleSelection)
        else -> null
    }

    private fun match(hasUnmatchedSongs: Boolean): Button? {
        if (!matchingAvailable(onDeviceOnly, matchAction.isRunning, membershipEditable(), offlineMode(), hasUnmatchedSongs)) {
            return null
        }
        return itemSelector.guard(matchAction.button) { matchAction.isRunning || getSongs().any(Song::isUnmatched) }
    }
}

internal class PlaylistDownloadTools(
    private val itemSelector: ItemSelector<Song>,
    getSongs: () -> List<Song>,
    private val downloadAllDialog: MenuIcon,
    private val deleteDownloadsDialog: MenuIcon,
    private val updateSongsDialog: MenuIcon,
    onDeviceOnly: Boolean,
    deviceOnlyPlaylist: Boolean,
    items: List<Song>,
) {
    private val canManageDownloads = !onDeviceOnly && !deviceOnlyPlaylist && items.any { !it.isLocal }
    private val canDownloadAction = { getSongs().any { !it.isLocal } }

    fun item(id: String, online: Boolean): Button? = when (id) {
        "download_all" -> if (canManageDownloads) {
            downloadAllDialog.withMenuClick(canDownloadAction, downloadAllDialog::onShortClick)
        } else null
        "delete_downloads" -> if (canManageDownloads) {
            deleteDownloadsDialog.withMenuClick(canDownloadAction, deleteDownloadsDialog::onShortClick)
        } else null
        "update" -> if (online) itemSelector.guard(updateSongsDialog, canDownloadAction) else null
        else -> null
    }
}

internal class PlaylistSourceTools(
    private val playlist: Playlist?,
    private val onDeviceOnly: Boolean,
    private val offlineMode: () -> Boolean,
    private val syncComponent: Button,
    private val refreshOnOpen: Button,
    private val listenOnYT: Button?,
) {
    val online get() = !onDeviceOnly && !offlineMode()

    fun item(id: String): Button? = when (id) {
        "sync" -> if (online && canRefreshPlaylist(playlist)) syncComponent else null
        "refresh_on_open" -> if (!onDeviceOnly && canRefreshPlaylist(playlist)) refreshOnOpen else null
        "listen_on_yt" -> if (online) listenOnYT else null
        else -> null
    }
}

internal class PlaylistDeviceControls(
    preview: ThemePreviewSession?,
    forceOnDevice: Boolean,
    onlyDeviceTracks: Boolean,
    libraryAvailable: Boolean,
    hasDeviceTracks: Boolean,
) {
    val showBadge = preview == null && (forceOnDevice || onlyDeviceTracks)
    val showChips = preview == null && !forceOnDevice && libraryAvailable && hasDeviceTracks

    fun select(value: Boolean, current: Boolean, selector: ItemSelector<Song>, update: (Boolean) -> Unit) {
        if (current == value) return
        selector.clear()
        update(value)
    }
}
