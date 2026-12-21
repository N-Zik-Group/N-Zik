package app.n_zik.android.feature.library.songs.dialog.lyrics

import java.io.InputStream
import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.LocalRequireNativeDialogWindow
import app.n_zik.android.design.dialog.common.input.InputDialogConstraints
import app.n_zik.android.design.dialog.common.input.TextInputDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.core.coroutines.NzikDispatchers

internal data class LyricsDraftTarget(val song: String, val owner: ProfileStorageIdentity)

/** The player owns the open editor even when the artwork page that opened it leaves composition. */
private class LyricsDialogHost(val scope: CoroutineScope, var restoreTarget: LyricsDraftTarget? = null) {
    var displayed by mutableStateOf<EditLyricsDialog?>(null)
}

private val LocalLyricsDialogHost = staticCompositionLocalOf<LyricsDialogHost?> { null }

@Composable
internal fun PlayerLyricsDialogHost(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val saver = remember(scope) {
        listSaver<LyricsDialogHost, String>(
            save = { host ->
                val target = host.displayed?.saveForRecreation() ?: host.restoreTarget
                target?.let { listOf(it.song, it.owner.id, it.owner.generation) }.orEmpty()
            },
            restore = { saved ->
                val target = if (saved.size == 3) {
                    LyricsDraftTarget(saved[0], ProfileStorageIdentity(saved[1], saved[2]))
                } else null
                LyricsDialogHost(scope, target)
            },
        )
    }
    val host = rememberSaveable(scope, saver = saver) { LyricsDialogHost(scope) }
    CompositionLocalProvider(LocalLyricsDialogHost provides host, content = content)
    host.displayed?.let { dialog ->
        val glass = rememberGlassSettings()
        val sharedMenu = canHostGlassMenuSheet(glass, glassRenderer(glass), LocalGlassMenuHost.current?.backdrop != null)
        CompositionLocalProvider(LocalRequireNativeDialogWindow provides (LocalMenuState.current.isDisplayed && !sharedMenu)) {
            dialog.RenderWindow()
        }
    }
}

/** Offers manual editing and local Lyricsfile transfer for one song. */
class EditLyricsDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    private val mediaId: String,
    private val getLyricsType: () -> LyricsType,
    private val getActiveMode: () -> LyricsType,
    private val getLyrics: () -> Lyrics?,
    private val getTitle: () -> String?,
    private val getArtist: () -> String?,
    private val getEnsureSongInserted: () -> (suspend () -> Unit),
    private val host: LyricsDialogHost?,
    private val scope: CoroutineScope,
    private val context: Context,
    ownerState: MutableState<ProfileStorageIdentity?>,
    private val pendingFileActionState: MutableState<PendingLyricsFileAction?>,
) : TextInputDialog(InputDialogConstraints.ALL) {


    companion object {
        private const val TAG = "EditLyricsDialog"

        private val ownerSaver = listSaver<ProfileStorageIdentity?, String>(
            save = { owner -> owner?.let { listOf(it.id, it.generation) }.orEmpty() },
            restore = { if (it.size == 2) ProfileStorageIdentity(it[0], it[1]) else null },
        )
        private val pendingFileActionSaver = listSaver<MutableState<PendingLyricsFileAction?>, String>(
            save = { state ->
                state.value?.let { listOf(it.songId, it.stagedExportName.orEmpty(), it.documentUri.orEmpty()) }
                    .orEmpty()
            },
            restore = { values ->
                mutableStateOf(
                    if (values.size == 3) {
                        PendingLyricsFileAction(
                            songId = values[0],
                            stagedExportName = values[1].ifEmpty { null },
                            documentUri = values[2].ifEmpty { null }
                        )
                    } else {
                        null
                    }
                )
            }
        )

        /** Row saved when the user confirms an edit; always flagged so automatic fetches keep it (gh-765). */
        internal fun editedLyrics(mediaId: String, lyricsType: LyricsType, newValue: String): Lyrics =
            Lyrics(
                songId = mediaId,
                type = lyricsType.name,
                data = newValue,
                isEdited = true
            )

        @Composable
        operator fun invoke(
            mediaId: String,
            lyricsType: LyricsType,
            getLyrics: () -> Lyrics?,
            ensureSongInserted: suspend () -> Unit,
            title: String? = null,
            artist: String? = null,
            activeMode: LyricsType = lyricsType,
        ): EditLyricsDialog = key(mediaId) {
            val host = LocalLyricsDialogHost.current
            val context = LocalContext.current.applicationContext
            val scope = host?.scope ?: rememberCoroutineScope()
            val currentLyricsType = rememberUpdatedState(lyricsType)
            val currentMode = rememberUpdatedState(activeMode)
            val currentLyrics = rememberUpdatedState(getLyrics)
            val currentEnsureSongInserted = rememberUpdatedState(ensureSongInserted)
            val currentTitle = rememberUpdatedState(title)
            val currentArtist = rememberUpdatedState(artist)
            val pendingAction = rememberSaveable(saver = pendingFileActionSaver) { mutableStateOf<PendingLyricsFileAction?>(null) }
            val owner = rememberSaveable(stateSaver = ownerSaver) { mutableStateOf<ProfileStorageIdentity?>(null) }
            val dialog = remember(host, scope) {
                EditLyricsDialog(
                    activeState = mutableStateOf(false),
                    valueState = mutableStateOf(TextFieldValue()),
                    mediaId = mediaId,
                    getLyricsType = { currentLyricsType.value },
                    getActiveMode = { currentMode.value },
                    getLyrics = { currentLyrics.value() },
                    getTitle = { currentTitle.value },
                    getArtist = { currentArtist.value },
                    getEnsureSongInserted = { currentEnsureSongInserted.value },
                    host = host,
                    scope = scope,
                    context = context,
                    ownerState = owner,
                    pendingFileActionState = pendingAction,
                )
            }
            if (pendingAction.value != null && host != null && host.displayed == null) {
                SideEffect { host.displayed = dialog }
            }
            val target = host?.restoreTarget
            if (host != null && target != null && target.song == mediaId && host.displayed == null) {
                SideEffect {
                    if (host.restoreTarget == target && host.displayed == null) {
                        host.restoreTarget = null
                        dialog.owner = target.owner
                        dialog.offerDraft()
                    }
                }
            }
            dialog
        }

        /** Reads a bounded UTF-8 document without relying on a reported content length. */
        internal fun readLyricsFile(input: InputStream): String {
            return readBoundedLyricsFile(input)
        }

        private fun modeLabel(type: LyricsType): Int = when (type) {
            LyricsType.Auto -> R.string.lyrics_mode_automatic_label
            LyricsType.Karaoke -> R.string.lyrics_mode_karaoke_label
            LyricsType.Synced -> R.string.lyrics_mode_synchronized_label
            LyricsType.Unsynced -> R.string.lyrics_mode_unsynchronized_label
        }
    }

    private var showActions by mutableStateOf(false)
    private var editorLyricsType by mutableStateOf(getLyricsType())
    private var isImportPreview by mutableStateOf(false)
    private var offeredDraft by mutableStateOf<LyricsEditorDrafts.Draft?>(null)
    private var initialText: String? = null
    private var stagingExport = false
    private var saving by mutableStateOf(false)
    private var owner by ownerState
    private var pendingFileAction by pendingFileActionState
    private val fileActionInProgress: Boolean get() = stagingExport || pendingFileAction != null

    private fun releaseInactiveHost() {
        val owner = host ?: return
        if (!isActive && !showActions && offeredDraft == null && !fileActionInProgress && owner.displayed === this) {
            owner.displayed = null
        }
    }

    override var value: TextFieldValue by valueState
    override var isActive: Boolean by activeState

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val dialogTitle: String
        @Composable
        get() = if (isImportPreview) {
            val format = when (editorLyricsType) {
                LyricsType.Karaoke -> R.string.lyrics_provider_format_word_timed
                LyricsType.Synced -> R.string.lyrics_provider_format_line_timed
                LyricsType.Unsynced -> R.string.lyrics_provider_format_plain_text
                LyricsType.Auto -> R.string.lyrics_mode_automatic_label
            }
            stringResource(R.string.lyrics_editor_import_preview, stringResource(format))
        } else {
            stringResource(R.string.lyrics_editor_title)
        }

    /** Opens the three editing actions for the current song. */
    fun onShortClick() {
        if (!isActive && !fileActionInProgress) {
            captureOwner()
            host?.displayed = this
            showActions = true
        }
    }

    override fun showDialog() {
        if (fileActionInProgress || isActive) return
        if (!showActions) captureOwner()
        if (offerDraft()) return
        openEditor(getLyricsType(), currentLyrics()?.data.orEmpty())
    }

    private fun draftStore() = owner?.let { LyricsEditorDrafts(context, it, mediaId) }

    private fun offerDraft(): Boolean {
        if (owner?.let { ProfileWorkOwner.isBound(context, it) } != true) return false
        val draft = draftStore()?.load() ?: return false
        offeredDraft = draft
        showActions = false
        host?.displayed = this
        return true
    }

    internal fun saveForRecreation(): LyricsDraftTarget? {
        val originalOwner = owner ?: return null
        if (!ProfileWorkOwner.isBound(context, originalOwner)) return null
        if (offeredDraft == null) {
            if (!isActive) return null
            if (!isImportPreview && value.text == initialText) {
                draftStore()?.clear()
                return null
            }
            draftStore()?.save(value.text, editorLyricsType, isImportPreview)
        }
        return LyricsDraftTarget(mediaId, originalOwner)
    }

    private fun captureOwner() {
        owner = boundProcessStorageIdentity() ?: ProfileWorkOwner.capture(context)
    }

    private fun checkOwner(expected: ProfileStorageIdentity?) {
        check(expected != null && ProfileWorkOwner.isBound(context, expected)) { "Lyrics editor profile changed" }
    }

    private fun currentLyrics(): Lyrics? = getLyrics()?.takeIf { it.songId == mediaId }

    private fun openEditor(type: LyricsType, text: String, importPreview: Boolean = false) {
        host?.displayed = this
        showActions = false
        editorLyricsType = type
        isImportPreview = importPreview
        initialText = text
        value = TextFieldValue(text)
        errorMessage = ""
        super.showDialog()
    }

    @Composable
    override fun Render() {
        if (host == null) RenderWindow()
    }

    @Composable
    internal fun RenderWindow() = key(mediaId) {
        val context = LocalContext.current

        val activity = remember(context) { context.findActivityNullable() }

        DisposableEffect(activity) {
            onDispose {
                if (activity?.isChangingConfigurations != true) {
                    deleteStagedExport(context, pendingFileAction?.stagedExportName)
                }
            }
        }

        val (onImport, onExport) = rememberLyricsDocumentActions(
            context = context,
            mediaId = mediaId,
            pendingFileActionState = pendingFileActionState,
            fileActionInProgress = { fileActionInProgress },
            onStagingExportChange = { stagingExport = it },
            checkOwner = { checkOwner(owner) },
            releaseInactiveHost = ::releaseInactiveHost,
            openImportPreview = { type, text -> openEditor(type, text, importPreview = true) },
            hideActions = { showActions = false },
            currentLyrics = ::currentLyrics,
            getTitle = getTitle,
            getArtist = getArtist,
        )

        val stage = when {
            offeredDraft != null -> LyricsEditorStage.RestoreDraft
            isActive -> LyricsEditorStage.Editor
            showActions -> LyricsEditorStage.Actions
            else -> null
        }
        DialogPresence(target = stage) { visibleStage ->
            DisposableEffect(this@EditLyricsDialog) { onDispose(::releaseInactiveHost) }
            LyricsEditorStageContent(
                stage = visibleStage,
                restoreSubject = { getTitle()?.takeIf(String::isNotBlank) ?: mediaId },
                onRestoreDismiss = { offeredDraft = null },
                onRestoreDiscard = {
                    draftStore()?.clear()
                    offeredDraft = null
                },
                onRestoreContinue = {
                    offeredDraft?.let { draft ->
                        offeredDraft = null
                        if (owner?.let { ProfileWorkOwner.isBound(context, it) } == true) {
                            openEditor(draft.type, draft.text, draft.importPreview)
                            initialText = null
                        }
                    }
                },
                editor = { super.Render() },
                onActionsDismiss = { showActions = false },
                onModifyText = ::showDialog,
                canExport = { !currentLyrics()?.data.isNullOrBlank() },
                onImport = onImport,
                onExport = onExport,
            )
        }
    }

    @Composable
    override fun DialogBody() {
        LyricsEditorBody(
            getTitle = getTitle,
            isImportPreview = { isImportPreview },
            isSaving = { saving },
            getValue = { value },
            onValueChange = {
                value = it
                errorMessage = ""
            },
            keyboardOption = keyboardOption,
            getErrorMessage = { errorMessage },
        )
    }

    override fun hideDialog() {
        if (!saving && isActive) {
            draftStore()?.clear()
            super.hideDialog()
        }
    }

    @Composable
    override fun Buttons() = ButtonRow(listOf(
        DialogButton(stringResource(R.string.common_action_cancel), ::hideDialog, danger = true, enabled = !saving),
        DialogButton(submitText, { onSet(value.text) }, primary = true, enabled = !saving),
    ))

    override fun onSet(newValue: String) {
        if (!isActive || saving) return
        super.onSet(newValue)
        if (errorMessage.isNotEmpty()) return
        val insertSong = getEnsureSongInserted()
        val originalOwner = owner
        val row = editedLyrics(mediaId, editorLyricsType, newValue)
        val importedModeLabel = modeLabel(editorLyricsType).takeIf {
            isImportPreview && editorLyricsType != getActiveMode()
        }
        saving = true
        scope.launch(NzikDispatchers.UI) {
            try {
                Database.awaitWriteBatch {
                    transaction {
                        checkOwner(originalOwner)
                        insertSong()
                        lyricsTable.upsert(row)
                        checkOwner(originalOwner)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Could not save edited lyrics")
                errorMessage = appTextResources().getString(R.string.lyrics_editor_save_error)
                return@launch
            } finally {
                saving = false
            }
            hideDialog()
            if (importedModeLabel != null) {
                val strings = appTextResources()
                Toaster.s(strings.getString(
                    R.string.lyrics_editor_import_saved_other_mode,
                    strings.getString(importedModeLabel)
                ))
            }
        }
    }
}
