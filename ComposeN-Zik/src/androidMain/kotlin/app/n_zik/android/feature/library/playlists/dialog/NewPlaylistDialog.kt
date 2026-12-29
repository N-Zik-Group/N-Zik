package app.n_zik.android.feature.library.playlists.dialog

import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushPlaylistKey
import app.n_zik.android.data.sync.getSyncDirection
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.pushNewYouTubePlaylist
import app.n_zik.android.design.dialog.common.input.InputDialogConstraints
import app.n_zik.android.design.dialog.common.input.TextInputDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.session.YouTubeSession

class NewPlaylistDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    private val suggestedNamePrefix: String,
    private val localOnly: Boolean,
    private val onPlaylistCreated: () -> ((Playlist) -> Unit)?,
    private val onCreationPending: (Boolean) -> Unit,
): TextInputDialog(InputDialogConstraints.ALL, focusOnOpen = true), MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(
            localOnly: Boolean = false,
            onPlaylistCreated: ((Playlist) -> Unit)? = null,
        ): NewPlaylistDialog = withCreationState(localOnly, {}, onPlaylistCreated)

        @Composable
        internal fun withCreationState(
            localOnly: Boolean,
            onCreationPending: (Boolean) -> Unit,
            onPlaylistCreated: ((Playlist) -> Unit)?,
        ): NewPlaylistDialog {
            val currentOnCreated = rememberUpdatedState(onPlaylistCreated)
            val currentOnCreationPending = rememberUpdatedState(onCreationPending)
            val suggestedName = stringResource(R.string.playlist_action_create)
            return remember(localOnly, suggestedName) {
                NewPlaylistDialog(
                    mutableStateOf(false),
                    mutableStateOf(TextFieldValue()),
                    suggestedName,
                    localOnly,
                    onPlaylistCreated = { currentOnCreated.value },
                    onCreationPending = { currentOnCreationPending.value(it) },
                )
            }
        }
    }

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val iconId: Int = R.drawable.add_in_playlist
    override val messageId: Int = R.string.playlist_create_dialog_title
    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.playlist_name_input_hint)
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.playlist_action_create )

    override var value: TextFieldValue by valueState
    override var isActive: Boolean by activeState

    private var rendered = false
    private var exit: CompletableDeferred<Unit>? = null

    private fun finishExit() {
        exit?.complete(Unit)
        exit = null
    }

    @Composable
    override fun Render() {
        DisposableEffect(this) {
            rendered = true
            onDispose {
                rendered = false
                finishExit()
            }
        }
        DialogPresence(visible = isActive, onHidden = ::finishExit) { super.Render() }
    }

    override fun onShortClick() = showDialog()

    override fun showDialog() {
        if (isActive || exit != null) return

        val name = "$suggestedNamePrefix ${(1000..9999).random()}"
        value = TextFieldValue(text = name, selection = TextRange(0, name.length))
        errorMessage = ""
        super.showDialog()
    }

    @Composable
    override fun LeadingIcon() = Icon(
        imageVector = Icons.Outlined.Edit,
        tint = colorPalette().accent,
        contentDescription = stringResource(R.string.accessibility_new_playlist_name)
    )

    override fun onSet(newValue: String) {
        if (!isActive) return
        val name = newValue.trim()
        super.onSet(name)
        if (errorMessage.isNotEmpty()) return

        manualPlaylistNameError(name)?.let { message ->
            errorMessage = appTextResources().getString(message)
            return
        }

        val context = appContext()
        val owner = ProfileWorkOwner.capture(context) ?: return
        val createOnYouTube = canPublishPlaylist(context)
        val session = playlistYouTubeAccount()
        val onCreated = onPlaylistCreated()
        val ending = if (rendered && onCreated != null) CompletableDeferred<Unit>().also { exit = it } else null
        onCreationPending(true)
        hideDialog()
        launchCreation(context, owner, session, name, createOnYouTube, ending, onCreated)
    }

    private fun canPublishPlaylist(context: Context): Boolean =
        !localOnly && isYouTubeSyncEnabled() &&
            context.preferences.getBoolean(syncPushPlaylistKey, false) &&
            getSyncDirection() != SyncDirection.YT_TO_APP && isNetworkConnected(context)

    private fun launchCreation(
        context: Context,
        owner: ProfileStorageIdentity,
        session: YouTubeSession,
        name: String,
        createOnYouTube: Boolean,
        ending: CompletableDeferred<Unit>?,
        onCreated: ((Playlist) -> Unit)?,
    ) {
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                var publicationFailed = false
                val playlist = withContext(NzikDispatchers.DATA) {
                    val saved = savePlaylist(context, owner, name) ?: return@withContext null
                    if (createOnYouTube) {
                        publicationFailed = !pushNewYouTubePlaylist(saved.id, owner, session)
                        if (!ProfileWorkOwner.isBound(context, owner)) return@withContext null
                        Database.playlistTable.findById(saved.id).first()
                    } else {
                        saved
                    }
                }
                if (playlist == null) return@launch
                ending?.await()
                if (!ProfileWorkOwner.isBound(context, owner)) return@launch
                if (publicationFailed) Toaster.w(R.string.playlist_saved_locally_publication_pending)
                if (onCreated != null) onCreated(playlist) else if (!publicationFailed) Toaster.done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("NewPlaylistDialog").e(error, "Failed to create playlist or complete its creation action")
                Toaster.e(R.string.common_error_title)
            } finally {
                onCreationPending(false)
            }
        }
    }

    private suspend fun savePlaylist(context: Context, owner: ProfileStorageIdentity, name: String): Playlist? =
        Database.awaitWriteBatch {
            var created: Playlist? = null
            transaction {
                if (!ProfileWorkOwner.isBound(context, owner)) return@transaction
                val draft = Playlist(name = name)
                created = draft.copy(id = playlistTable.insert(draft))
            }
            created
        }
}
