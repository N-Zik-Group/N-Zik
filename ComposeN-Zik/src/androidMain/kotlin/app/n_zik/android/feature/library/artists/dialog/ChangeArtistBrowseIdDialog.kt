package app.n_zik.android.feature.library.artists.dialog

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
import app.n_zik.android.data.database.mappings.linkTrackArtistManually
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
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.utils.from

class ChangeArtistBrowseIdDialog private constructor(
    activeState: MutableState<Boolean>,
    private val menuState: MenuState?,
    private val allowInsert: Boolean,
    private val targetTrack: Song?,
    private val getArtist: () -> Artist?,
    private val editTarget: MutableState<Artist?>,
    private val save: BrowseIdSave,
) : InteractiveDialog, MenuIcon, Descriptive {

    override var isActive: Boolean by activeState

    companion object {
        @Composable
        operator fun invoke(
            menuState: MenuState? = null,
            allowInsert: Boolean = false,
            targetTrack: Song? = null,
            getArtist: () -> Artist?,
        ): ChangeArtistBrowseIdDialog =
            ChangeArtistBrowseIdDialog(
                remember { mutableStateOf(false) },
                menuState,
                allowInsert,
                targetTrack,
                getArtist,
                remember { mutableStateOf(null) },
                remember { BrowseIdSave() },
            )
    }

    override val iconId: Int = R.drawable.title_edit
    override val isEnabled: Boolean get() = !save.saving && (getArtist() != null || targetTrack != null)
    override val messageId: Int = R.string.metadata_artist_action_change_browse_id
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override fun onShortClick() {
        if (!isEnabled) return
        editTarget.value = getArtist()
        showDialog()
    }

    private suspend fun changeArtistId(artist: Artist, newId: String, reset: Boolean = false): Boolean {
        val track = targetTrack
        if (track != null) {
            return saveTrackBrowseId(track.id, artist.id, newId, reset) {
                val selected = artist.copy(id = newId, isYoutubeArtist = false, bookmarkedAt = null, dislikedAt = null)
                Database.linkTrackArtistManually(track, selected, artist.id)
            }
        }
        return saveEntityBrowseId(artist.id, newId, reset) {
            Database.updateArtistId(
                artist.id,
                newId,
                fallbackArtist = artist.takeIf { allowInsert && !reset },
            )
        }
    }

    @Composable
    override fun DialogBody() {
        val artist = editTarget.value
        val track = targetTrack
        val startingQuery = artist?.name ?: targetTrack?.artistsText
        val search = rememberBrowseIdSearch(cleanPrefix(startingQuery.orEmpty())) { query ->
            Innertube.searchPage<Innertube.ArtistItem>(
                query = query, params = Innertube.SearchFilter.Artist.value,
                fromMusicShelfRendererContent = { Innertube.ArtistItem.from(it) },
            )?.map { page -> page?.items.orEmpty().distinctBy { it.key } }
        }
        BrowseIdSearchContent(
            search = search,
            contentType = "artist",
            saving = save.saving,
            subtitle = { it.subscribersCountText.orEmpty() },
            artworkShape = { artistThumbnailShape() },
        ) { item, newId ->
            save.submit(this@ChangeArtistBrowseIdDialog, menuState) {
                if (track == null) return@submit artist != null && changeArtistId(artist, newId)
                val selected = Artist(
                    id = newId,
                    name = artist?.name?.takeIf { it.startsWith(MODIFIED_PREFIX) } ?: item.title,
                    thumbnailUrl = artist?.thumbnailUrl?.takeIf { it.startsWith(MODIFIED_PREFIX) } ?: item.thumbnail?.url,
                )
                saveTrackBrowseId(track.id, artist?.id, newId, reset = false) {
                    Database.linkTrackArtistManually(track, selected, artist?.id)
                }
            }
        }
    }

    override fun requestDismiss() {
        if (!save.saving) super.requestDismiss()
    }

    @Composable
    override fun Buttons() {
        val artist = editTarget.value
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
                if (artist == null) return@buildList
                // Reset Button
                if (artist.id.startsWith(MODIFIED_PREFIX) || artist.id.startsWith("LOCAL_ARTIST_")) {
                    add(
                        DialogButton(
                            text = stringResource(R.string.common_action_reset),
                            enabled = !save.saving,
                            onClick = {
                                save.submit(this@ChangeArtistBrowseIdDialog, menuState) {
                                    val oldId = targetTrack?.let { trackBrowseIdOrigin(it.id, artist.id) }
                                        ?: appContext().preferences.getString("old_browse_id_${artist.id}", null)
                                    val cleanId = oldId ?: artist.id.removePrefix(MODIFIED_PREFIX)
                                    changeArtistId(artist, cleanId, reset = true)
                                }
                            }
                        )
                    )
                }
                // Unlink Button
                add(
                    DialogButton(
                        text = stringResource(R.string.common_action_unlink),
                        enabled = !save.saving,
                        onClick = {
                            save.submit(this@ChangeArtistBrowseIdDialog, menuState) {
                                changeArtistId(artist, "LOCAL_ARTIST_${UUID.randomUUID()}")
                            }
                        },
                        primary = true
                    )
                )
            }
        )
    }
}
