package app.n_zik.android.feature.library.albums.dialog

import java.util.UUID

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.linkTrackAlbumManually
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSave
import app.n_zik.android.design.dialog.common.browseid.BrowseIdSearchContent
import app.n_zik.android.design.dialog.common.browseid.rememberBrowseIdSearch
import app.n_zik.android.design.dialog.common.browseid.saveEntityBrowseId
import app.n_zik.android.design.dialog.common.browseid.saveTrackBrowseId
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.InteractiveDialog
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.trackAlbumSearchQuery
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.utils.from

class ChangeAlbumBrowseIdDialog private constructor(
    activeState: MutableState<Boolean>,
    private val menuState: MenuState?,
    private val targetTrack: Song?,
    private val initialQuery: String?,
    private val getAlbum: () -> Album?,
    private val editTarget: MutableState<Album?>,
    private val save: BrowseIdSave,
) : InteractiveDialog, MenuIcon, Descriptive {

    override var isActive: Boolean by activeState

    companion object {
        @Composable
        operator fun invoke(
            menuState: MenuState? = null,
            targetTrack: Song? = null,
            initialQuery: String? = null,
            getAlbum: () -> Album?,
        ): ChangeAlbumBrowseIdDialog =
            ChangeAlbumBrowseIdDialog(
                remember { mutableStateOf(false) },
                menuState,
                targetTrack,
                initialQuery,
                getAlbum,
                remember { mutableStateOf(null) },
                remember { BrowseIdSave() },
            )
    }

    override val iconId: Int = R.drawable.title_edit
    override val isEnabled: Boolean get() = !save.saving && (getAlbum() != null || targetTrack != null)
    override val messageId: Int = R.string.metadata_album_action_change_browse_id
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override fun onShortClick() {
        if (!isEnabled) return
        editTarget.value = getAlbum()
        showDialog()
    }

    private suspend fun changeAlbumId(album: Album, newId: String, reset: Boolean = false): Boolean {
        val track = targetTrack
        if (track != null) {
            return saveTrackBrowseId(track.id, album.id, newId, reset) {
                val selected = album.copy(id = newId, isYoutubeAlbum = false, bookmarkedAt = null, dislikedAt = null)
                Database.linkTrackAlbumManually(track, selected, album.id)
            }
        }
        return saveEntityBrowseId(album.id, newId, reset) {
            Database.updateAlbumId(
                album.id,
                newId,
                fallbackAlbum = album.takeUnless { reset },
            )
        }
    }

    @Composable
    override fun DialogBody() {
        val album = editTarget.value
        val track = targetTrack
        val startingQuery = album?.title ?: (initialQuery ?: trackAlbumSearchQuery(null, targetTrack?.title, targetTrack?.artistsText))
        val search = rememberBrowseIdSearch(cleanPrefix(startingQuery.orEmpty())) { query ->
            Innertube.searchPage<Innertube.AlbumItem>(
                query = query, params = Innertube.SearchFilter.Album.value,
                fromMusicShelfRendererContent = { Innertube.AlbumItem.from(it) },
            )?.map { page -> page?.items.orEmpty().distinctBy { it.key } }
        }
        BrowseIdSearchContent(
            search = search,
            contentType = "album",
            saving = save.saving,
            subtitle = { it.authors?.joinToString { author -> author.name ?: "" }.orEmpty() },
        ) { item, newId ->
            save.submit(this@ChangeAlbumBrowseIdDialog, menuState) {
                if (track == null) return@submit album != null && changeAlbumId(album, newId)
                val selected = Album(
                    id = newId,
                    title = album?.title?.takeIf { it.startsWith(MODIFIED_PREFIX) } ?: item.title,
                    thumbnailUrl = album?.thumbnailUrl?.takeIf { it.startsWith(MODIFIED_PREFIX) } ?: item.thumbnail?.url,
                    authorsText = album?.authorsText?.takeIf { it.startsWith(MODIFIED_PREFIX) }
                        ?: item.authors?.mapNotNull { it.name }?.joinToString(", "),
                )
                saveTrackBrowseId(track.id, album?.id, newId, reset = false) {
                    Database.linkTrackAlbumManually(track, selected, album?.id)
                }
            }
        }
    }

    override fun requestDismiss() {
        if (!save.saving) super.requestDismiss()
    }

    @Composable
    override fun Buttons() {
        val album = editTarget.value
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
                if (album == null) return@buildList
                if (album.id.startsWith(MODIFIED_PREFIX) || album.id.startsWith("LOCAL_ALBUM_")) {
                    add(
                        DialogButton(
                            text = stringResource(R.string.common_action_reset),
                            enabled = !save.saving,
                            onClick = {
                                save.submit(this@ChangeAlbumBrowseIdDialog, menuState) {
                                    val oldId = targetTrack?.let { trackBrowseIdOrigin(it.id, album.id) }
                                        ?: appContext().preferences.getString("old_browse_id_${album.id}", null)
                                    val cleanId = oldId ?: album.id.removePrefix(MODIFIED_PREFIX)
                                    changeAlbumId(album, cleanId, reset = true)
                                }
                            }
                        )
                    )
                }
                add(
                    DialogButton(
                        text = stringResource(R.string.common_action_unlink),
                        enabled = !save.saving,
                        onClick = {
                            save.submit(this@ChangeAlbumBrowseIdDialog, menuState) {
                                changeAlbumId(album, "LOCAL_ALBUM_${UUID.randomUUID()}")
                            }
                        },
                        primary = true
                    )
                )
            }
        )
    }
}
