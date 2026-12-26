package app.n_zik.android.feature.library.playlists.dialog

import java.util.UUID

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.app.navigation.graph.RETIRED_PLAYLIST_BROWSE_KEY_PREFIX
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.UNLINKED_PLAYLIST_ID_PREFIX
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSave
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSearchContent
import app.n_zik.android.design.dialog.common.browseid.rememberBrowseIdSearch
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.InteractiveDialog
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.actions.changeStoredPlaylistBrowseId
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.utils.from

class ChangePlaylistBrowseIdDialog private constructor(
    activeState: MutableState<Boolean>,
    private val menuState: MenuState?,
    private val getPlaylist: () -> Playlist?,
    private val editTarget: MutableState<EditTarget?>,
    private val save: BrowseIdSave,
) : InteractiveDialog, MenuIcon, Descriptive {

    private data class EditTarget(val playlist: Playlist, val owner: ProfileStorageIdentity)

    override var isActive: Boolean by activeState

    companion object {
        @Composable
        operator fun invoke( menuState: MenuState? = null, getPlaylist: () -> Playlist? ): ChangePlaylistBrowseIdDialog {
            val current = rememberUpdatedState(getPlaylist)
            return ChangePlaylistBrowseIdDialog(
                remember { mutableStateOf(false) },
                menuState,
                { current.value() },
                remember { mutableStateOf(null) },
                remember { BrowseIdSave() },
            )
        }
    }

    override val iconId: Int = R.drawable.title_edit
    override val messageId: Int = R.string.metadata_playlist_action_change_browse_id
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override val isEnabled: Boolean get() = !save.saving && getPlaylist() != null

    override fun onShortClick() = showDialog()

    override fun showDialog() {
        if (isActive || save.saving) return
        val playlist = getPlaylist() ?: return
        val context = appContext()
        val owner = ProfileWorkOwner.capture(context)
        if (owner == null || !ProfileWorkOwner.isBound(context, owner)) {
            Toaster.e(R.string.metadata_save_failed)
            return
        }
        editTarget.value = EditTarget(playlist, owner)
        super.showDialog()
    }

    private fun changePlaylistId(target: EditTarget, newId: String?, reset: Boolean = false) {
        if (!isActive || editTarget.value !== target || save.saving) return
        val playlist = target.playlist
        save.submit(this, menuState) {
            val current = getPlaylist() ?: return@submit false
            if (current.id != playlist.id || current.browseId != playlist.browseId) return@submit false
            changeStoredPlaylistBrowseId(playlist.id, newId, target.owner, playlist) { previous ->
                val preferences = profileDataPrefs(appContext(), target.owner.id)
                val origin = readPlaylistBrowseIdOrigin(previous, preferences)
                preferences.edit().apply {
                    val previousId = previous.browseId?.takeIf { it != newId }
                    if (previousId != null) putLong("$RETIRED_PLAYLIST_BROWSE_KEY_PREFIX$previousId", playlist.id)
                    if (reset) remove(playlistBrowseIdOriginKey(playlist.id))
                    else if (origin != null) putString(playlistBrowseIdOriginKey(playlist.id), origin.id.orEmpty())
                    apply()
                }
            }
        }
    }

    @Composable
    override fun DialogBody() {
        val target = editTarget.value ?: return
        val playlist = target.playlist
        val search = rememberBrowseIdSearch(cleanPrefix(playlist.name)) { query ->
            Innertube.searchPage<Innertube.PlaylistItem>(
                query = query, params = Innertube.SearchFilter.CommunityPlaylist.value,
                fromMusicShelfRendererContent = { Innertube.PlaylistItem.from(it) },
            )?.map { page -> page?.items.orEmpty().distinctBy { it.key } }
        }
        BrowseIdSearchContent(
            search = search,
            contentType = "playlist",
            saving = save.saving,
            subtitle = { it.channel?.name.orEmpty() },
        ) { _, newId -> changePlaylistId(target, newId) }
    }

    override fun requestDismiss() {
        if (!save.saving) super.requestDismiss()
    }

    @Composable
    override fun Buttons() {
        val target = editTarget.value ?: return
        val playlist = target.playlist
        val currentId = playlist.browseId
        val origin = currentId?.takeIf {
            it.startsWith(MODIFIED_PREFIX) || it.startsWith(UNLINKED_PLAYLIST_ID_PREFIX)
        }?.let { readPlaylistBrowseIdOrigin(playlist, profileDataPrefs(appContext(), target.owner.id)) }
        ButtonRow(
            buttons = buildList {
                add(
                    DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = ::requestDismiss,
                        enabled = !save.saving,
                        danger = true
                    )
                )
                if (origin != null) {
                    add(
                        DialogButton(
                            text = stringResource(R.string.common_action_reset),
                            enabled = !save.saving,
                            onClick = {
                                changePlaylistId(target, origin.id, reset = true)
                            }
                        )
                    )
                }
                if (playlistLinkKind(currentId) != PlaylistLinkKind.Local) {
                    add(
                        DialogButton(
                            text = stringResource(R.string.common_action_unlink),
                            enabled = !save.saving,
                            onClick = {
                                changePlaylistId(target, "$UNLINKED_PLAYLIST_ID_PREFIX${UUID.randomUUID()}")
                            },
                            primary = true
                        )
                    )
                }
            }
        )
    }
}
