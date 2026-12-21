package app.n_zik.android.feature.library.playlists.dialog

import java.util.UUID
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSave
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSearchResultRow
import app.n_zik.android.design.dialog.common.browseid.rememberBrowseIdSearch
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.InteractiveDialog
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField
import app.n_zik.android.design.glass.dialog.GlassDialogIconButton as IconButton
import app.n_zik.android.design.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.graph.RETIRED_PLAYLIST_BROWSE_KEY_PREFIX
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.UNLINKED_PLAYLIST_ID_PREFIX
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.playlists.actions.changeStoredPlaylistBrowseId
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
        val results = search.results

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassTextField(
                    value = search.query,
                    onValueChange = { search.query = it },
                    placeholder = { Text(stringResource(R.string.search_title)) },
                    modifier = Modifier.weight(1f),
                    colors = InputDialog.defaultTextFieldColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { search.submit() }
                    ),
                    singleLine = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = search::submit,
                    modifier = Modifier.glassDialogButtonBackground(
                        backgroundColor = Color.Transparent,
                        shape = uiRoundnessShape(),
                        filmColor = surfaceColor(colorPalette().background2)
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.search),
                        contentDescription = stringResource(R.string.search_title),
                        tint = colorPalette().text,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            val rowFade = rememberShimmerRows(search.isSearching, 0)
            search.Feedback()
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                if (search.isSearching) {
                    items(5, key = { "browse-id-loading-$it" }, contentType = { "loading" }) {
                        LazyShimmer(rowFade) {
                            BrowseIdSearchResultRow(artworkShape = thumbnailShape(), loading = true)
                        }
                    }
                } else if (results?.isEmpty() == true) {
                    item(key = "empty") { Spacer(Modifier.height(160.dp)) }
                } else if (results != null) {
                    items(results, key = { it.key }, contentType = { "playlist" }) { item ->
                        BrowseIdSearchResultRow(
                            artworkShape = thumbnailShape(),
                            thumbnailUrl = item.thumbnail?.url,
                            title = item.title.orEmpty(),
                            subtitle = item.channel?.name.orEmpty(),
                            modifier = rowFade.modifier(0).animateItem(fadeInSpec = null).clickable(enabled = !save.saving) {
                                val browseId = item.key.takeIf(String::isNotBlank) ?: return@clickable
                                val newId = "$MODIFIED_PREFIX$browseId"
                                changePlaylistId(target, newId)
                            },
                        )
                    }
                }
            }
        }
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
                // Reset Button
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
                // Unlink Button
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
