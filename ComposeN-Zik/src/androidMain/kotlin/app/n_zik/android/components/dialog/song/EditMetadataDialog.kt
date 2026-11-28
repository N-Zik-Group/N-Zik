package app.n_zik.android.components.dialog.song

import app.n_zik.android.appTextResources
import android.content.ContentUris
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import app.n_zik.android.components.glass.GlassTextField as TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.glassImageRim
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.InteractiveDialog
import app.n_zik.android.components.dialog.common.InputDialog
import app.n_zik.android.colorPalette
import app.n_zik.android.surfaceColor
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.shimmerEffect
import app.n_zik.android.components.dialog.common.FfmpegPreparation
import app.n_zik.android.modules.ModuleState
import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.cleanPrefix
import app.n_zik.android.hasExplicitPrefix
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.utils.Toaster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import app.n_zik.android.components.glass.GlassDialogOutlinedButton as OutlinedButton
import app.n_zik.android.components.glass.glassDialogButtonBackground
import app.n_zik.android.components.glass.glassDialogButtonBorder
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import app.n_zik.android.appContext
import app.n_zik.android.components.dialog.export.ExportCacheDialog
import androidx.compose.foundation.BorderStroke
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.material3.ButtonDefaults
import androidx.activity.result.IntentSenderRequest
import com.arthenica.ffmpegkit.ReturnCode
import android.app.Activity
import com.arthenica.ffmpegkit.FFprobeKit
import java.nio.ByteOrder
import android.app.RecoverableSecurityException
import java.nio.ByteBuffer
import com.arthenica.ffmpegkit.FFmpegKit
import android.content.Context
import android.util.Base64
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.components.dialog.common.CoverEditTarget
import app.n_zik.android.components.dialog.common.StagedCoverDialog

class EditMetadataDialog internal constructor(
    activeState: MutableState<Boolean>,
    private val getSong: () -> Song?,
    private val context: Context,
    private val coroutineScope: CoroutineScope
) : InteractiveDialog, InputDialog, MenuIcon, Descriptive {

    override var isActive: Boolean by activeState

    private var fields = mutableStateListOf<EditableField>()
    private var isLoading by mutableStateOf(false)
    private var opening by mutableStateOf(false)
    private val ffmpegPreparation = FfmpegPreparation()
    private var filePath by mutableStateOf<String?>(null)
    private var coverArtBytes by mutableStateOf<ByteArray?>(null)
    private var coverChanged = false
    private var dialogSong: Song? = null
    private var dialogProfile: String? = null
    private var generation by mutableStateOf(0)
    private var saveJob by mutableStateOf<Job?>(null)
    private var awaitingWritePermission by mutableStateOf(false)
    private val canEdit get() = isActive && !isLoading && saveJob == null && !awaitingWritePermission
    internal val coverDialog: StagedCoverDialog = object : StagedCoverDialog(
        mutableStateOf(false), mutableStateOf(TextFieldValue()), context, coroutineScope,
        getTarget = {
            generation.takeIf(::currentTarget)?.let {
                CoverEditTarget(it.toString(), null, currentBytes = coverArtBytes)
            }
        },
        applyDraft = { _, uri, isCurrent ->
            val bytes = withContext(NzikDispatchers.DATA) { readCoverArtBytes(context, uri) }
            if (bytes != null && isCurrent()) {
                coverArtBytes = bytes
                coverChanged = true
                true
            } else {
                false
            }
        },
        allowRemoteImport = true,
        savesOwnedArtwork = true,
    ) {
        @Composable
        override fun TextPlaceholder() {
            Text(stringResource(R.string.metadata_cover_url_hint))
        }
    }
    private val pendingWrites = PendingMetadataWriteStore()

    private var writePermissionLauncher: ActivityResultLauncher<IntentSenderRequest>? = null

    override val iconId: Int = R.drawable.cover_edit
    override val messageId: Int = R.string.metadata_action_edit
    override val menuIconTitle: String
        @Composable
        get() = stringResource(messageId)
    override val bodyPadding: PaddingValues get() = PaddingValues(0.dp)

    override val dialogTitle: String
        @Composable
        get() = stringResource(messageId)

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override var value: TextFieldValue
        get() = fields.firstOrNull()?.value ?: TextFieldValue("")
        set(newValue) { if (fields.isNotEmpty()) fields[0] = fields[0].copy(value = newValue) }

    override fun onValueChanged(newValue: String): Boolean = true
    override fun onSet(newValue: String) {}
    override fun onShortClick() = showDialog()

    data class EditableField(
        val key: String,
        val rawId: String,
        val value: TextFieldValue,
        val isStandardTag: Boolean,
        val isCoverArt: Boolean = false,
        val initialText: String = value.text,
    )

    companion object {
        private val mediaStoreWriteMutex = Mutex()
        private val oggExtensions = setOf("ogg", "opus", "oga", "spx")

        val STANDARD_TAGS = listOf(
            "TITLE", "ARTIST", "ALBUM", "GENRE", "DATE", "TRACK", "DISC_NUMBER",
            "ALBUM_ARTIST", "COMPOSER", "COPYRIGHT", "COMMENT", "ENCODER",
            "BPM", "ISRC", "PUBLISHER", "LYRICIST", "CONDUCTOR", "REMIXER", "EXPORTED"
        )

        val FFMPEG_KEY_MAP = mapOf(
            "TITLE" to "title",
            "ARTIST" to "artist",
            "ALBUM" to "album",
            "GENRE" to "genre",
            "DATE" to "date",
            "TRACK" to "track",
            "DISC_NUMBER" to "disc",
            "ALBUM_ARTIST" to "album_artist",
            "COMPOSER" to "composer",
            "COPYRIGHT" to "copyright",
            "COMMENT" to "comment",
            "ENCODER" to "encoder",
            "BPM" to "bpm",
            "ISRC" to "isrc",
            "PUBLISHER" to "publisher",
            "LYRICIST" to "lyricist",
            "CONDUCTOR" to "conductor",
            "REMIXER" to "remixer",
            "EXPORTED" to "EXPORTED"
        )

        private val LABEL_TO_STRING_RES = mapOf(
            "TITLE" to R.string.metadata_title,
            "ARTIST" to R.string.metadata_artist,
            "ALBUM" to R.string.metadata_album,
            "GENRE" to R.string.metadata_genre,
            "DATE" to R.string.metadata_year,
            "TRACK" to R.string.metadata_track,
            "DISC_NUMBER" to R.string.metadata_disc_number,
            "ALBUM_ARTIST" to R.string.metadata_album_artist,
            "COMPOSER" to R.string.metadata_composer,
            "COPYRIGHT" to R.string.metadata_copyright,
            "COMMENT" to R.string.metadata_comment,
            "ENCODER" to R.string.metadata_encoder,
            "BPM" to R.string.metadata_bpm,
            "ISRC" to R.string.metadata_isrc,
            "PUBLISHER" to R.string.metadata_publisher,
            "LYRICIST" to R.string.metadata_lyricist,
            "CONDUCTOR" to R.string.metadata_conductor,
            "REMIXER" to R.string.metadata_remixer,
            "COVERART" to R.string.metadata_cover,
            "EXPORTED" to R.string.metadata_exported
        )

        @Composable
        private fun displayLabel(key: String): String {
            val resId = LABEL_TO_STRING_RES[key]
            return if (resId != null) stringResource(resId) else key
        }

        @Composable
        operator fun invoke(getSong: () -> Song?): EditMetadataDialog {
            val coroutineScope = rememberCoroutineScope()
            val currentSong = rememberUpdatedState(getSong)
            val context = LocalContext.current
            val dialog = remember(context, coroutineScope) {
                EditMetadataDialog(mutableStateOf(false), { currentSong.value() }, context, coroutineScope)
            }
            DisposableEffect(dialog) { onDispose { dialog.hideDialog() } }
            return dialog
        }

        /**
         * Reads the confirmed, bounded editor result. The cover dialog calls this on DATA.
         */
        internal fun readCoverArtBytes(context: Context, uri: Uri): ByteArray? =
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }

    }

    private fun resolveFilePath(context: Context, songId: String): String? {
        val mediaStoreId = songId.substringAfter(LOCAL_KEY_PREFIX).toLongOrNull() ?: return null
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId)
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val path = cursor.getString(0)
                if (!path.isNullOrEmpty()) return path
            }
        }
        return null
    }

    override fun showDialog() {
        generation++
        dialogSong = getSong() ?: return
        dialogProfile = getActiveProfile(context)
        filePath = null
        opening = true
        isLoading = true
        super<InteractiveDialog>.showDialog()
    }

    override fun requestDismiss() {
        if (saveJob == null) hideDialog()
    }

    override fun hideDialog() {
        isActive = false
        ffmpegPreparation.cancel()
        generation++
        coverDialog.hideDialog()
        saveJob?.cancel()
        saveJob = null
        coverArtBytes = null
        coverChanged = false
        filePath = null
        clearPendingWrite()
    }

    private fun clearPendingWrite() {
        pendingWrites.discard()
        awaitingWritePermission = false
    }

    private fun launchSave(block: suspend CoroutineScope.() -> Unit): Job {
        val worker = coroutineScope.launch(NzikDispatchers.DATA, block = block)
        saveJob = worker
        worker.invokeOnCompletion {
            coroutineScope.launch(NzikDispatchers.UI) {
                if (saveJob === worker) saveJob = null
            }
        }
        return worker
    }

    private fun currentTarget(token: Int): Boolean =
        isActive && token == generation && dialogSong?.id == getSong()?.id &&
            dialogProfile == getActiveProfile(context)

    private fun currentTarget(request: MetadataSaveRequest): Boolean = request.matches(
        isActive, generation, getSong()?.id, getActiveProfile(context)
    )

    @Composable
    override fun Render() {
        val song = dialogSong
        LaunchedEffect(isActive, generation) {
            if (!isActive || song == null) return@LaunchedEffect
            // The FFmpeg module (spec-ffmpeg-extension-module) must be ready before
            // ANY FFprobeKit/FFmpegKit touch
            val token = generation
            val moduleState = ffmpegPreparation.awaitReady()
            if (!currentTarget(token)) {
                if (isActive && token == generation) hideDialog()
                return@LaunchedEffect
            }
            if (moduleState !is ModuleState.READY) {
                if (moduleState is ModuleState.FAILED) {
                    Toaster.e(appTextResources().getString(R.string.modules_edit_unavailable, moduleState.message))
                }
                hideDialog()
                return@LaunchedEffect
            }
            opening = false
            fields.clear()
            coverArtBytes = null
            coverChanged = false

            val result = withContext(NzikDispatchers.DATA) { readTagsFromFile(context, song) }
            if (!currentTarget(token)) {
                if (isActive && token == generation) hideDialog()
                return@LaunchedEffect
            }

            filePath = result.path
            result.error?.let { Toaster.e(it) }
            coverArtBytes = result.coverBytes
            fields.clear()
            fields.addAll(orderEditableMetadataFields(result.fields))
            isLoading = false
        }

        if (!opening) super<InteractiveDialog>.Render()
        if (isActive) ffmpegPreparation.Render()
    }

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        coverDialog.Render()

        val writePermLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                performWriteToMediaStore(context)
            } else {
                clearPendingWrite()
            }
        }
        writePermissionLauncher = writePermLauncher

        val scrollState = rememberScrollState()
        val loadingDescription = stringResource(R.string.metadata_loading)

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .heightIn(max = 500.dp)
                .verticalScroll(scrollState).padding(24.dp)
                .then(if (isLoading) Modifier.semantics { stateDescription = loadingDescription } else Modifier)
        ) {
            if (isLoading) {
                CoverArtField(coverBytes = null, enabled = false, onChangeCover = {})
                STANDARD_TAGS.forEach { tag ->
                    EditField(displayLabel(tag), TextFieldValue(), loading = true, onValueChange = {})
                }
            } else {
                fields.forEachIndexed { index, field ->
                    key(field.key) {
                        if (field.isCoverArt) {
                            CoverArtField(
                                coverBytes = coverArtBytes,
                                enabled = canEdit,
                                loading = false,
                                onChangeCover = { if (canEdit) coverDialog.showDialog() }
                            )
                        } else {
                            EditField(
                                label = displayLabel(field.key),
                                fieldValue = field.value,
                                enabled = canEdit,
                                onValueChange = { newValue ->
                                    if (canEdit) fields[index] = fields[index].copy(value = newValue)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    internal fun CoverArtField(
        coverBytes: ByteArray?,
        enabled: Boolean = true,
        loading: Boolean = !enabled,
        onChangeCover: () -> Unit,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(uiRoundnessShape())
                .background(surfaceColor(colorPalette().background1))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (coverBytes != null) {
                ImageCacheFactory.LocalAsyncImage(
                    model = coverBytes,
                    contentDescription = stringResource(R.string.metadata_cover_art),
                    contentScale = ContentScale.Crop,
                    fallback = null,
                    shape = null,
                    modifier = Modifier.size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .glassImageRim(RoundedCornerShape(8.dp)),
                )
            } else if (loading) {
                Spacer(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).shimmerEffect())
            } else {
                Canvas(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(surfaceColor(colorPalette().background2))
                ) {}
            }

            OutlinedButton(
                foregroundFilm = surfaceColor(colorPalette().background2),
                onClick = onChangeCover,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .glassDialogButtonBackground(
                        backgroundColor = Color.Transparent,
                        shape = uiRoundnessShape(),
                        filmColor = surfaceColor(colorPalette().background2)
                    ),
                shape = uiRoundnessShape(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colorPalette().accent
                ),
                border = glassDialogButtonBorder(BorderStroke(1.dp, colorPalette().accent)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(stringResource(R.string.metadata_action_change_cover))
            }
        }
    }

    @Composable
    private fun EditField(
        label: String,
        fieldValue: TextFieldValue,
        loading: Boolean = false,
        enabled: Boolean = !loading,
        onValueChange: (TextFieldValue) -> Unit,
    ) {
        val fieldModifier = Modifier.fillMaxWidth()
        TextField(
            value = fieldValue,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = keyboardOption,
            enabled = enabled,
            modifier = if (loading) fieldModifier.clip(uiRoundnessShape()).shimmerEffect()
                .drawWithContent {}.clearAndSetSemantics {} else fieldModifier,
            colors = InputDialog.defaultTextFieldColors()
        )
    }

    @Composable
    override fun Buttons() = ButtonRow(
        buttons = listOf(
            DialogButton(
                text = stringResource(R.string.common_action_cancel),
                onClick = ::requestDismiss,
                enabled = saveJob == null,
                danger = true
            ),
            DialogButton(
                text = stringResource(R.string.common_action_save),
                onClick = { saveToFile() },
                enabled = canEdit && !coverDialog.isActive && filePath != null,
                primary = true
            )
        )
    )

    internal fun captureSaveRequest(path: String): MetadataSaveRequest? {
        val song = dialogSong ?: return null
        val token = generation
        if (!currentTarget(token) || coverDialog.isActive || !canEdit || pendingWrites.hasPending()) return null
        return MetadataSaveRequest(
            song, dialogProfile ?: return null, token, path, changedMetadataFields(fields), coverArtBytes?.copyOf(),
        )
    }

    private fun saveToFile() {
        if (!canEdit) return
        val path = filePath ?: run { Toaster.e(R.string.metadata_file_path_unavailable); return }
        val request = captureSaveRequest(path) ?: return
        val song = request.song
        val selectedCoverBytes = request.coverBytes
        val replaceCover = coverChanged
        if (!replaceCover && request.fields.isEmpty()) {
            Toaster.done()
            hideDialog()
            return
        }
        launchSave {
            // The FFmpeg module (spec-ffmpeg-extension-module) must be ready before
            // ANY FFprobeKit/FFmpegKit touch
            val moduleState = ffmpegPreparation.awaitReady() ?: return@launchSave
            if (moduleState !is ModuleState.READY) {
                withContext(NzikDispatchers.UI) {
                    val reason = (moduleState as? ModuleState.FAILED)?.message
                        ?: appTextResources().getString(R.string.modules_not_available_arch)
                    Toaster.e(appTextResources().getString(R.string.modules_save_failed, reason))
                }
                return@launchSave
            }
            val context = appContext()
            val cacheDir = context.cacheDir
            val originalFile = File(path)
            val ext = originalFile.extension
            Timber.tag("EditMetadata").i("saveToFile: song=${song.title}, path=$path, ext=$ext")

            val tempExt = if (ext.equals("opus", ignoreCase = true) || ext.equals("ogg", ignoreCase = true)) "ogg" else ext
            val tempId = UUID.randomUUID()
            var tempFile = File(cacheDir, "edit_meta_$tempId.$tempExt")
            var retainedForPermission = false
            val mediaStoreId = song.id.substringAfter(LOCAL_KEY_PREFIX).toLongOrNull()
            val mediaStoreUri = mediaStoreId?.let {
                ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
            }

            var coverFile: File? = null

            try {
                val arguments = mutableListOf("-y", "-nostdin", "-i", originalFile.absolutePath)
                var isOgg = tempExt.lowercase() in oggExtensions

                if (!isOgg) {
                    try {
                        val probeSession = FFprobeKit.getMediaInformation(originalFile.absolutePath)
                        val codec = probeSession.mediaInformation?.streams?.firstOrNull()?.codec
                        Timber.tag("EditMetadata").i("Probed codec: $codec")
                        if (codec?.contains("opus", ignoreCase = true) == true) {
                            isOgg = true
                            tempFile = File(cacheDir, "edit_meta_$tempId.ogg")
                            Timber.tag("EditMetadata").w("Extension mismatch: file contains Opus but ext=$ext. Overriding, tempFile=${tempFile.name}")
                        }
                    } catch (e: Exception) {
                        Timber.tag("EditMetadata").w(e, "Failed to probe file codec, using extension")
                    }
                }

                Timber.tag("EditMetadata").i("isOgg=$isOgg, hasCover=${selectedCoverBytes != null}, mediaStoreUri=$mediaStoreUri")

                if (replaceCover && selectedCoverBytes != null && !isOgg) {
                    val bytes = selectedCoverBytes
                    val imgOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, imgOpts)
                    val imgCodec = when {
                        imgOpts.outMimeType?.contains("png") == true -> "png"
                        imgOpts.outMimeType?.contains("webp") == true -> "webp"
                        else -> "mjpeg"
                    }
                    coverFile = File(cacheDir, "temp_cover_$tempId.jpg")
                    coverFile.writeBytes(bytes)
                    Timber.tag("EditMetadata").i("Cover file created: ${coverFile.absolutePath} (${bytes.size} bytes, codec=$imgCodec)")
                    arguments += listOf("-i", coverFile.absolutePath, "-map", "0:a", "-map", "1:v")
                    arguments += listOf("-c:v", imgCodec, "-disposition:v", "attached_pic")
                } else {
                    arguments += listOf("-map", "0:a")
                    if (!isOgg) {
                        // Preserve attached artwork without copying regular video streams.
                        arguments += listOf("-map", "0:v?", "-map", "-0:V?", "-c:v", "copy")
                    }
                }

                arguments += listOf("-c:a", "copy")
                arguments += metadataTagArguments(request.fields, isOgg)

                if (isOgg && selectedCoverBytes != null) {
                    val flacPicBase64 = ExportCacheDialog.generateFlacPictureBase64(selectedCoverBytes)
                    arguments += listOf("-metadata:s:a", "METADATA_BLOCK_PICTURE=$flacPicBase64")
                }

                arguments += tempFile.absolutePath
                val session = FFmpegKit.executeWithArguments(arguments.toTypedArray())
                val returnCode = session.returnCode
                if (!ReturnCode.isSuccess(returnCode)) {
                    val logs = session.allLogsAsString
                    Timber.tag("EditMetadata").e("FFmpeg failed with return code $returnCode. Logs: $logs")
                    throw Exception("FFmpeg failed to write tags: $logs")
                }
                Timber.tag("EditMetadata").i("FFmpeg success! Tags written to ${tempFile.absolutePath}")

                coroutineContext.ensureActive()
                if (!currentTarget(request)) return@launchSave
                if (mediaStoreUri != null) {
                    Timber.tag("EditMetadata").i("Writing to MediaStore: $mediaStoreUri")
                    try {
                        writeMediaStoreFile(context, mediaStoreUri, tempFile, request)
                        Timber.tag("EditMetadata").i("MediaStore write successful")
                        onWriteSuccess(request)
                    } catch (e: RecoverableSecurityException) {
                        Timber.tag("EditMetadata").w("RecoverableSecurityException, requesting permission")
                        withContext(NzikDispatchers.UI) {
                            if (!currentTarget(request)) return@withContext
                            val launcher = checkNotNull(writePermissionLauncher)
                            pendingWrites.put(PendingMetadataWrite(request, tempFile, mediaStoreUri))
                            awaitingWritePermission = true
                            retainedForPermission = true
                            try {
                                launcher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                            } catch (error: Exception) {
                                clearPendingWrite()
                                throw error
                            }
                        }
                    }
                } else {
                    Timber.tag("EditMetadata").i("No MediaStore URI, writing directly to original file: $path")
                    replaceMetadataFile(originalFile, tempFile, beforeReplace = {
                        coroutineContext.ensureActive()
                        if (!currentTarget(request)) throw CancellationException("Metadata target changed")
                    })
                    Timber.tag("EditMetadata").i("Direct write successful")
                    onWriteSuccess(request)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("EditMetadata").e(e, "Failed to write tags")
                withContext(NzikDispatchers.UI) { Toaster.e(R.string.metadata_save_failed) }
            } finally {
                if (!retainedForPermission) {
                    tempFile.delete()
                }
                coverFile?.delete()
            }
        }
    }

    private fun performWriteToMediaStore(context: Context) {
        val pending = pendingWrites.take() ?: return
        awaitingWritePermission = false
        // The worker owns this file from here; dismissing/reopening can only clear the empty store.
        launchSave {
            try {
                coroutineContext.ensureActive()
                if (!currentTarget(pending.request)) return@launchSave
                writeMediaStoreFile(context, pending.uri, pending.file, pending.request)
                onWriteSuccess(pending.request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("EditMetadata").e(error, "Failed to write after permission")
                withContext(NzikDispatchers.UI) {
                    if (currentTarget(pending.request)) Toaster.e(R.string.metadata_save_failed)
                }
            } finally {
                pending.file.delete()
            }
        }.also { worker ->
            // A scope already cancelled before launch never enters the worker's finally block.
            worker.invokeOnCompletion { pending.file.delete() }
        }
    }

    private suspend fun writeMediaStoreFile(context: Context, uri: Uri, encoded: File, request: MetadataSaveRequest) {
        val writeContext = coroutineContext
        val resolver = context.contentResolver
        val recoveryDirectory = context.noBackupFilesDir
        mediaStoreWriteMutex.withLock {
            writeContext.ensureActive()
            if (!currentTarget(request)) throw CancellationException("Metadata target changed")
            writeMetadataWithRecovery(
                encoded = encoded,
                backupDirectory = recoveryDirectory,
                backupPrefix = "metadata-${uri.lastPathSegment}-",
                openOriginal = { requireNotNull(resolver.openInputStream(uri)) { "Cannot read original media" } },
                openWritable = {
                    val descriptor = requireNotNull(resolver.openFileDescriptor(uri, "rw")) { "Cannot open media destination" }
                    ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
                },
                syncBackupDirectory = {
                    val directory = Os.open(recoveryDirectory.path, OsConstants.O_RDONLY, 0)
                    try {
                        Os.fsync(directory)
                    } finally {
                        Os.close(directory)
                    }
                },
                beforeWrite = {
                    writeContext.ensureActive()
                    if (!currentTarget(request)) throw CancellationException("Metadata target changed")
                },
            )
        }
    }

    private suspend fun onWriteSuccess(request: MetadataSaveRequest) {
        coroutineContext.ensureActive()
        if (!currentTarget(request)) return
        val newTitle = metadataLibraryValue(request.fields, "TITLE")
        val newArtist = metadataLibraryValue(request.fields, "ARTIST")
        if (newTitle != null || newArtist != null) {
            Database.transaction {
                if (!currentTarget(request)) return@transaction
                val songId = request.song.id
                songTable.insertIgnore(request.song)
                if (newTitle != null) {
                    val currentTitle = songTable.findByIdDirect(songId)?.title ?: request.song.title
                    songTable.updateTitle(songId, renamedMetadataTitle(currentTitle, newTitle))
                }
                if (newArtist != null) songTable.updateArtists(songId, "$MODIFIED_PREFIX$newArtist")
            }
        }
        withContext(NzikDispatchers.UI) {
            if (currentTarget(request)) { Toaster.done(); hideDialog() }
        }
    }

    private data class ReadResult(
        val path: String?,
        val coverBytes: ByteArray?,
        val fields: List<EditableField>,
        val error: Int? = null,
    )

    private fun readTagsFromFile(context: Context, song: Song): ReadResult {
        val path = try {
            resolveFilePath(context, song.id)
        } catch (error: SecurityException) {
            Timber.tag("EditMetadata").w(error, "Unable to resolve metadata file")
            null
        } ?: return ReadResult(null, null, emptyList(), R.string.metadata_file_path_unavailable)

        Timber.tag("EditMetadata").i("readTagsFromFile: song=${song.title}, path=$path")

        try {
            val result = mutableListOf<EditableField>()
            var cover: ByteArray? = null
            val seen = mutableSetOf<String>()

            try {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(path)
                    cover = retriever.embeddedPicture
                }
                Timber.tag("EditMetadata").i("Cover art: ${cover?.size?.let { "$it bytes" } ?: "none"}")
            } catch (e: Exception) {
                Timber.tag("EditMetadata").w(e, "Failed to read cover via MediaMetadataRetriever")
            }

            try {
                val session = FFprobeKit.getMediaInformation(path)
                check(ReturnCode.isSuccess(session.returnCode)) { "FFprobe could not read metadata" }
                val info = requireNotNull(session.mediaInformation) { "No media information was returned" }
                val tags = mutableMapOf<String, String>()

                info.tags?.let { json ->
                    Timber.tag("EditMetadata").d("Global tags: ${json.length()} entries")
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        tags[key] = json.optString(key, "")
                    }
                }

                info.streams?.forEach { stream ->
                    stream.tags?.let { json ->
                        Timber.tag("EditMetadata").d("Stream tags: ${json.length()} entries")
                        val keys = json.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            tags[key] = json.optString(key, "")
                        }
                    }
                }

                Timber.tag("EditMetadata").i("Total raw tags from FFprobeKit: ${tags.size}")
                tags.forEach { (key, value) ->
                    if (value.length < 200) {
                        Timber.tag("EditMetadata").d("  [$key] = ${value.take(80)}")
                    } else {
                        Timber.tag("EditMetadata").d("  [$key] = <${value.length} chars, skipped>")
                    }
                }

                val COVER_ART_TAG_KEYS = setOf("METADATA_BLOCK_PICTURE", "COVR", "APIC", "COVERART")
                tags.forEach { (key, value) ->
                    val upperKey = key.uppercase()
                    if (upperKey in COVER_ART_TAG_KEYS) return@forEach
                    val tagKey = when (upperKey) {
                        "TITLE" -> "TITLE"
                        "ARTIST" -> "ARTIST"
                        "ALBUM" -> "ALBUM"
                        "DATE", "YEAR" -> "DATE"
                        "TRACK", "TRACKNUMBER" -> "TRACK"
                        "DISC", "DISCNUMBER", "TPOS", "DISK" -> "DISC_NUMBER"
                        "ALBUMARTIST", "ALBUM_ARTIST", "TPE2" -> "ALBUM_ARTIST"
                        "GENRE" -> "GENRE"
                        "COMPOSER" -> "COMPOSER"
                        "COPYRIGHT" -> "COPYRIGHT"
                        "COMMENT" -> "COMMENT"
                        "ENCODER" -> "ENCODER"
                        "EXPORTED" -> "EXPORTED"
                        "BPM", "TBPM", "TMPO" -> "BPM"
                        "ISRC", "TSRC" -> "ISRC"
                        "PUBLISHER", "LABEL", "TPUB" -> "PUBLISHER"
                        "LYRICIST", "TEXT" -> "LYRICIST"
                        "CONDUCTOR", "TPE3" -> "CONDUCTOR"
                        "REMIXER", "TPE4" -> "REMIXER"
                        else -> upperKey
                    }
                    if (tagKey !in seen && value.isNotEmpty()) {
                        seen += tagKey
                        result.add(EditableField(tagKey, key, TextFieldValue(value), true))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("EditMetadata").e(e, "FFprobeKit failed to read tags")
                return ReadResult(null, null, emptyList(), R.string.common_load_failed)
            }

            if (cover == null) {
                try {
                    if (File(path).extension.lowercase() in oggExtensions) {
                        val session = FFprobeKit.getMediaInformation(path)
                        val mbpTag = session.mediaInformation?.tags?.optString("METADATA_BLOCK_PICTURE", null)
                            ?: session.mediaInformation?.streams?.firstOrNull()?.tags?.optString("METADATA_BLOCK_PICTURE", null)
                        if (mbpTag != null) {
                            val decoded = Base64.decode(mbpTag, Base64.DEFAULT)
                            val buf = ByteBuffer.wrap(decoded).order(ByteOrder.BIG_ENDIAN)
                            if (buf.remaining() < 32) throw Exception("METADATA_BLOCK_PICTURE too short")
                            buf.getInt() // picture type
                            val mimeLen = buf.getInt()
                            if (buf.remaining() < mimeLen + 4) throw Exception("Truncated MIME in METADATA_BLOCK_PICTURE")
                            buf.position(buf.position() + mimeLen) // skip MIME
                            val descLen = buf.getInt()
                            if (buf.remaining() < descLen + 20) throw Exception("Truncated description in METADATA_BLOCK_PICTURE")
                            buf.position(buf.position() + descLen) // skip description
                            buf.getInt() // width
                            buf.getInt() // height
                            buf.getInt() // color depth
                            buf.getInt() // indexed colors
                            val dataLen = buf.getInt()
                            if (buf.remaining() < dataLen) throw Exception("Truncated image data in METADATA_BLOCK_PICTURE")
                            val imgData = ByteArray(dataLen)
                            buf.get(imgData)
                            cover = imgData
                            Timber.tag("EditMetadata").i("Cover art from METADATA_BLOCK_PICTURE: ${imgData.size} bytes")
                        }
                    }
                } catch (e: Exception) {
                    Timber.tag("EditMetadata").w(e, "Failed to extract cover from METADATA_BLOCK_PICTURE")
                }
            }

            result.add(EditableField("COVERART", "covr", TextFieldValue(""), true, isCoverArt = true))

            STANDARD_TAGS.forEach { defaultKey ->
                if (defaultKey !in seen) {
                    val fallback = when (defaultKey) {
                        "TITLE" -> cleanPrefix(song.title)
                        "ARTIST" -> song.artistsText?.let { cleanPrefix(it) } ?: ""
                        "EXPORTED" -> "N-Zik"
                        else -> ""
                    }
                    val ffmpegKey = FFMPEG_KEY_MAP.getValue(defaultKey)
                    result.add(EditableField(defaultKey, ffmpegKey, TextFieldValue(fallback), true))
                }
            }

            Timber.tag("EditMetadata").i("Total fields: ${result.size}")
            result.forEach { Timber.tag("EditMetadata").d("  [${it.key}] ${it.value.text.take(80)}") }

            return ReadResult(path, cover, result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("EditMetadata").e(e, "Failed to read tags")
            return ReadResult(null, null, emptyList(), R.string.common_load_failed)
        }
    }

}

/** Orders fields once per loaded file so changing a value cannot move its editor. */
internal fun orderEditableMetadataFields(
    fields: List<EditMetadataDialog.EditableField>,
): List<EditMetadataDialog.EditableField> = fields.sortedBy { field ->
    when {
        field.isCoverArt -> -2
        field.value.text.isBlank() -> Int.MAX_VALUE
        else -> EditMetadataDialog.STANDARD_TAGS.indexOf(field.key).takeIf { it >= 0 } ?: Int.MAX_VALUE - 1
    }
}

internal fun changedMetadataFields(
    fields: List<EditMetadataDialog.EditableField>,
): List<EditMetadataDialog.EditableField> = fields.filter { !it.isCoverArt && it.value.text != it.initialText }

private val metadataControlCharacters = Regex("[\\x00-\\x08\\x0E-\\x1F]")

private fun metadataFieldValue(field: EditMetadataDialog.EditableField): String = field.value.text.trim()
    .replace('\n', ' ')
    .replace("\r", "")
    .replace(metadataControlCharacters, "")

internal fun metadataTagArguments(
    fields: List<EditMetadataDialog.EditableField>,
    isOgg: Boolean,
): List<String> = buildList {
    fields.forEach { field ->
        val tag = "${field.rawId}=${metadataFieldValue(field)}"
        add("-metadata")
        add(tag)
        if (isOgg) {
            // Ogg muxers merge global defaults into comments on each audio stream.
            add("-metadata:s:a")
            add(tag)
        }
    }
}

internal fun metadataLibraryValue(
    fields: List<EditMetadataDialog.EditableField>,
    key: String,
): String? = fields.firstOrNull { it.key == key }?.let(::metadataFieldValue)?.takeIf { it.isNotEmpty() }

internal fun renamedMetadataTitle(currentTitle: String, newTitle: String): String =
    MODIFIED_PREFIX + (if (currentTitle.hasExplicitPrefix()) EXPLICIT_PREFIX else "") + newTitle
