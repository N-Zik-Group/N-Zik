package app.n_zik.android.components.dialog.artist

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.browseid.BrowseIdSave
import app.n_zik.android.components.dialog.common.browseid.BrowseIdSearchResultRow
import app.n_zik.android.components.dialog.common.browseid.rememberBrowseIdSearch
import app.n_zik.android.components.dialog.common.browseid.saveEntityBrowseId
import app.n_zik.android.components.dialog.common.browseid.saveTrackBrowseId
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.InteractiveDialog
import app.n_zik.android.components.dialog.common.input.InputDialog
import app.n_zik.android.components.glass.controls.GlassTextField
import app.n_zik.android.components.glass.dialog.GlassDialogIconButton as IconButton
import app.n_zik.android.components.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.components.ui.loading.LazyShimmer
import app.n_zik.android.components.ui.loading.rememberShimmerRows
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.linkTrackArtistManually
import app.n_zik.android.core.database.trackBrowseIdOrigin
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.ui.styling.artistThumbnailShape
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.searchPage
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
                            BrowseIdSearchResultRow(artworkShape = artistThumbnailShape(), loading = true)
                        }
                    }
                } else if (results?.isEmpty() == true) {
                    item(key = "empty") { Spacer(Modifier.height(160.dp)) }
                } else if (results != null) {
                    items(results, key = { it.key }, contentType = { "artist" }) { item ->
                        BrowseIdSearchResultRow(
                            artworkShape = artistThumbnailShape(),
                            thumbnailUrl = item.thumbnail?.url,
                            title = item.title.orEmpty(),
                            subtitle = item.subscribersCountText.orEmpty(),
                            modifier = rowFade.modifier(0).animateItem(fadeInSpec = null).clickable(enabled = !save.saving) {
                                val browseId = item.key.takeIf(String::isNotBlank) ?: return@clickable
                                val newId = "$MODIFIED_PREFIX$browseId"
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
