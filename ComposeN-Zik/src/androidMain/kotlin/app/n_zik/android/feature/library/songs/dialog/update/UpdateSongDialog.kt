package app.n_zik.android.feature.library.songs.dialog.update

import java.util.Optional

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.progress.InProgressDialogContent
import app.n_zik.android.design.dialog.common.selection.CheckboxDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile

/** Presents the selectable metadata and reset actions for one song or a batch. */
@UnstableApi
class UpdateSongDialog private constructor(
    activeState: MutableState<Boolean>,
    private val binder: PlayerServiceModern.Binder?,
    var song: Optional<Song>,
    private val batchTargets: (() -> List<Song>)? = null
) : CheckboxDialog(activeState), MenuIcon, Descriptive {

    companion object {
        private const val TITLE_CHECKBOX_ID = "title"
        private const val AUTHORS_CHECKBOX_ID = "authors"
        private const val THUMBNAIL_CHECKBOX_ID = "thumbnail"
        private const val PLAYTIME_CHECKBOX_ID = "playtime"
        private const val CACHE_CHECKBOX_ID = "cache"
        private const val FAVORITE_CHECKBOX_ID = "favorite"
        private const val OFFLINE_DOWNLOAD_CHECKBOX_ID = "offline_download"

        /** Keeps active checkbox choices while same-song metadata changes. */
        @Composable
        operator fun invoke(song: Song): UpdateSongDialog {
            val binder = LocalPlayerServiceBinder.current
            val dialog = remember(song.id, binder) {
                UpdateSongDialog(mutableStateOf(false), binder, Optional.of(song))
            }
            SideEffect { dialog.song = Optional.of(song) }
            return dialog
        }

        /** Keeps checkbox state across recompositions while reading the latest targets when opened. */
        @Composable
        operator fun invoke( batchTargets: () -> List<Song> ): UpdateSongDialog {
            val binder = LocalPlayerServiceBinder.current
            val currentTargets = rememberUpdatedState(batchTargets)
            return remember( binder ) {
                UpdateSongDialog(
                    mutableStateOf( false ),
                    binder,
                    Optional.empty(),
                    { currentTargets.value() }
                )
            }
        }
    }

    init {
        val updateTitle = object : Item() {
            override val id: String = TITLE_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource( R.string.metadata_action_refresh_title_from_youtube )
        }
        items.add( updateTitle )

        val updateAuthors = object : Item() {
            override val id: String = AUTHORS_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource( R.string.metadata_action_refresh_artists_from_youtube )
        }
        items.add( updateAuthors )

        val updateThumbnail = object : Item() {
            override val id: String = THUMBNAIL_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource( R.string.metadata_action_refresh_cover_from_youtube )
        }
        items.add( updateThumbnail )

        val resetPlaytime = object : Item() {
            override val id: String = PLAYTIME_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource( R.string.song_play_time_action_reset )
        }
        items.add( resetPlaytime )

        val resetCache = object : Item() {
            override val id: String = CACHE_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource(R.string.song_update_action_clear_playback_cache)
        }
        items.add( resetCache )

        val resetFavorite = object : Item() {
            override val id: String = FAVORITE_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource(R.string.song_like_status_action_reset)
        }
        items.add(resetFavorite)

        val removeOfflineDownload = object : Item() {
            override val id: String = OFFLINE_DOWNLOAD_CHECKBOX_ID
            override val menuIconTitle: String
                @Composable
                get() = stringResource(R.string.song_update_action_remove_offline_download)
        }
        items.add(removeOfflineDownload)

    }

    override val iconId: Int = R.drawable.refresh
    override val messageId: Int = R.string.song_metadata_update_action_open
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.common_action_update )
    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override fun onShortClick() = showDialog()

    /** Batch progress written only from the UI dispatcher. */
    private var batchProgress by mutableStateOf<Pair<Int, Int>?>(null)

    private var batchStop by mutableStateOf<CompletableDeferred<Unit>?>(null)
    private var confirmedBatch: Pair<String, List<Song>>? = null

    override fun showDialog() {
        if (isActive) return
        confirmedBatch = batchTargets?.let { getActiveProfile(appContext()) to remoteTargets(it()).toList() }
        batchStop = null
        batchProgress = null
        super.showDialog()
    }

    override fun onConfirm() {
        if (batchProgress != null) return
        val selection = readSelection()

        // A no-op needs no toast.
        if( !selection.isAnySelected ) {
            Timber.tag("Database").d( "update skipped: no box ticked" )
            hideDialog()
            return
        }
        val requestProfile = getActiveProfile(appContext())

        if( batchTargets != null ) {
            val batch = confirmedBatch
            if (batch == null || batch.first != requestProfile || batch.second.isEmpty()) {
                hideDialog()
                return
            }
            val remote = batch.second
            // The dialog stays open in progress mode until the batch is done
            // (or the cancel button stops it between songs).
            batchProgress = 0 to remote.size
            val stop = CompletableDeferred<Unit>()
            batchStop = stop
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                try {
                    runSongUpdateBatch(binder, remote, selection, requestProfile, stop = stop) { done, total ->
                        withContext( NzikDispatchers.UI ) { batchProgress = done to total }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch( e: Exception ) {
                    Timber.tag("Database").e( e, "update batch failed" )
                } finally {
                    withContext(NonCancellable + NzikDispatchers.UI) {
                        hideDialog()
                    }
                }
            }
            return
        }

        if( song.isEmpty ) {
            hideDialog()
            return
        }
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            runSongUpdate( binder, song.get(), selection, requestProfile )
        }
        hideDialog()
    }

    @Composable
    override fun visibleItems(): List<Item> =
        if (OfflineMode.rememberEnabled().value) items.filterNot { it.id in remoteItemIds } else items

    private val remoteItemIds = setOf(TITLE_CHECKBOX_ID, AUTHORS_CHECKBOX_ID, THUMBNAIL_CHECKBOX_ID)

    private fun readSelection(): SongUpdateSelection {
        val allowNetwork = !OfflineMode.enabled(appContext())
        return SongUpdateSelection(
            title = allowNetwork && items.first { it.id == TITLE_CHECKBOX_ID }.selected,
            authors = allowNetwork && items.first { it.id == AUTHORS_CHECKBOX_ID }.selected,
            thumbnail = allowNetwork && items.first { it.id == THUMBNAIL_CHECKBOX_ID }.selected,
            playtime = items.first { it.id == PLAYTIME_CHECKBOX_ID }.selected,
            cache = items.first { it.id == CACHE_CHECKBOX_ID }.selected,
            favorite = items.first { it.id == FAVORITE_CHECKBOX_ID }.selected,
            offlineDownload = items.first { it.id == OFFLINE_DOWNLOAD_CHECKBOX_ID }.selected,
        )
    }

    @Composable
    override fun DialogBody() {
        val progress = batchProgress
        if (progress == null) {
            super.DialogBody()
        } else {
            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                InProgressDialogContent(total = progress.second, done = progress.first)
            }
        }
    }

    @Composable
    override fun Buttons() {
        if (batchProgress == null) super.Buttons()
        else ButtonRow(listOf(DialogButton(
            text = stringResource(if (batchStop == null) R.string.song_update_batch_stopping else R.string.common_action_cancel),
            onClick = ::onCancelBatch,
            danger = true,
            enabled = batchStop != null,
        )))
    }

    override fun requestDismiss() {
        if (batchProgress == null) super.requestDismiss()
    }

    private fun onCancelBatch() {
        batchStop?.complete(Unit)
        batchStop = null
    }
}
