package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.io.File
import java.util.UUID
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.policy.currentPageNavigationEntry
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewSelection
import app.n_zik.android.components.settings.appearance.preview.submissions.ThemeSubmissionCleanup
import app.n_zik.android.components.settings.appearance.preview.submissions.automaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.mergeCapturedSubmissionPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.optionalAutomaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.prepareSubmissionPreview
import app.n_zik.android.components.settings.appearance.preview.submissions.previewSlotsForMode
import app.n_zik.android.components.settings.appearance.preview.submissions.readSubmissionGifOrNull
import app.n_zik.android.components.settings.appearance.preview.submissions.removeGeneratedSubmissionPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.removeUnusedSubmissionPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.requireDecodableSubmissionGif
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewSizes
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewUris
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewVariantSlots
import app.n_zik.android.components.settings.appearance.preview.submissions.writeSubmissionPreview
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.ThemePreviewActivity
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewFollowsSystem

private val SubmissionPreviewMimeTypes = arrayOf("image/png", "image/jpeg", "image/webp", "image/gif")

@Stable
internal class ThemeSubmissionPreviewState(
    val followsSystem: Boolean,
    val requiredSlots: List<String>,
    val applicablePreviews: List<String>,
    val previewPolicyFailed: Boolean,
    val previewLimit: Int?,
    val reusePublishedPreviews: State<Boolean>,
    val captions: JSONObject,
    val previewSelection: State<String>,
    val previews: Map<String, String>,
    val publishedPreviews: Map<String, StorePreview>,
    val readyPreviews: Set<String>,
    val gallerySlots: List<String>,
    val packagedSlots: List<String>,
    val previewSizes: State<Map<String, Long>?>,
    val importingPreview: State<Boolean>,
    val previewTab: State<Int>,
    private val selectedPreview: State<String?>,
    val expandedPreview: State<String?>,
    val captionFor: (String) -> String,
    val currentPreviewUris: () -> Set<String>,
    val invalidateGenerated: () -> Unit,
    val retryPolicy: () -> Unit,
    val capture: (saveDraft: () -> Unit) -> Unit,
    val changeTab: (Int) -> Unit,
    val select: (slot: String, showPreview: Boolean) -> Unit,
    val dismissViewer: () -> Unit,
    val pick: (String) -> Unit,
    val addExtra: (glass: Boolean) -> Unit,
    val removeExtra: (String) -> Unit,
    val changeCaption: (String, String) -> Unit,
) {
    val variantSlots: List<String> get() = submissionPreviewVariantSlots(gallerySlots, glass = previewTab.value == 1)
    fun selectedSlot(slots: List<String>): String =
        selectedPreview.value?.takeIf { it in slots } ?: slots.first()
}

/** Retains the form's preview slots, picker results and draft-owned files. */
@Composable
internal fun rememberThemeSubmissionPreviewState(
    context: Context,
    scope: CoroutineScope,
    drafts: SharedPreferences,
    draftKey: String,
    draft: JSONObject?,
    appearance: String,
    existing: StoreTheme?,
    manifestSchema: Int,
    localOnly: Boolean,
    catalog: ThemeStoreCatalog,
    step: Int,
): ThemeSubmissionPreviewState {
    val followsSystem = remember(appearance) { themePreviewFollowsSystem(appearance) }
    val requiredSlots = remember(followsSystem) { previewSlotsForMode(requiredPreviews, followsSystem) }
    val optionalSlots = remember(followsSystem) { previewSlotsForMode(optionalAutomaticPreviews, followsSystem) }
    val applicablePreviews = remember(requiredSlots, optionalSlots) { requiredSlots + optionalSlots }
    var previewPolicyRetry by remember { mutableIntStateOf(0) }
    val previewPolicy by rememberSubmissionPreviewPolicy(catalog, localOnly, previewPolicyRetry)
    val previewLimit = if (localOnly) 128 else previewPolicy?.getOrNull()

    val reusePublishedPreviewsState = rememberSaveable(draftKey) {
        mutableStateOf(draft?.optBoolean("reusePublishedPreviews", true) ?: true)
    }
    val reusePublishedPreviews by reusePublishedPreviewsState
    val canReuseAutomaticPreviews = canReusePreviews(reusePublishedPreviews, localOnly, existing, manifestSchema)
    val storedPreviews = rememberSaveable(draftKey) { mutableStateOf(draft?.optJSONObject("previews")?.toString() ?: "{}") }
    val files = remember(context, drafts, storedPreviews, reusePublishedPreviewsState) {
        SubmissionPreviewFiles(context, drafts, storedPreviews, reusePublishedPreviewsState)
    }
    val previewState by storedPreviews
    var captionState by rememberSaveable(draftKey) { mutableStateOf(draft?.optJSONObject("captions")?.toString() ?: "{}") }
    val savedSelection = rememberSaveable(draftKey) {
        mutableStateOf(draft?.optString("previewSelection", "{}") ?: "{}")
    }
    var previewSelectionState by savedSelection
    val previewSelection = remember(previewSelectionState) {
        Json.decodeFromString<SubmissionPreviewSelection>(previewSelectionState)
    }
    val tabState = rememberSaveable(draftKey) { mutableIntStateOf(0) }
    var previewTab by tabState
    val selectedSlotState = rememberSaveable(draftKey) { mutableStateOf<String?>(null) }
    var selectedPreview by selectedSlotState
    val expandedSlotState = remember(draftKey, previewTab) { mutableStateOf<String?>(null) }
    var expandedPreview by expandedSlotState
    val captions = remember(captionState) { JSONObject(captionState) }
    val previews = rememberApplicablePreviews(previewState, previewSelection, applicablePreviews)

    RegisterPreviewCleanup(context, drafts, storedPreviews)
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val importingState = remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val slot = picking
        picking = null
        if (uri != null && slot != null) {
            scope.importPickedPreview(context, drafts, uri, slot, files, importingState, selectedSlotState)
        }
    }
    val captureLimit = rememberSaveable(draftKey) { mutableStateOf<Int?>(null) }
    var capturePreviewLimit by captureLimit
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val received = result.data?.getStringArrayListExtra(ThemePreviewActivity.CapturedFiles)
            .orEmpty().map(::File)
        val limit = previewLimit ?: capturePreviewLimit
        capturePreviewLimit = null
        acceptSubmissionCaptures(
            context, drafts, files, received, limit, previewSelection, existing, canReuseAutomaticPreviews,
            applicablePreviews, requiredSlots, optionalSlots,
        )
    }
    val publishedPreviews = previewSelection.published(existing?.previews.orEmpty(), canReuseAutomaticPreviews)
        .filterKeys { appliesToPreview(it, applicablePreviews) }
    val readyPreviews = publishedPreviews.keys + previews.keys
    val gallerySlots = previewSelection.gallerySlots(publishedPreviews.keys, previews.keys, requiredSlots, optionalSlots)
    val packagedSlots = if (localOnly) gallerySlots.filter { it in readyPreviews } else gallerySlots

    val previewSizes = rememberPreviewSizes(context, catalog, existing, publishedPreviews, previews, packagedSlots, step)
    return ThemeSubmissionPreviewState(
        followsSystem = followsSystem,
        requiredSlots = requiredSlots,
        applicablePreviews = applicablePreviews,
        previewPolicyFailed = previewPolicy?.isFailure == true,
        previewLimit = previewLimit,
        reusePublishedPreviews = reusePublishedPreviewsState,
        captions = captions,
        previewSelection = savedSelection,
        previews = previews,
        publishedPreviews = publishedPreviews,
        readyPreviews = readyPreviews,
        gallerySlots = gallerySlots,
        packagedSlots = packagedSlots,
        previewSizes = previewSizes,
        importingPreview = importingState,
        previewTab = tabState,
        selectedPreview = selectedSlotState,
        expandedPreview = expandedSlotState,
        captionFor = { slot -> captions.optString(slot, publishedPreviews[slot]?.caption.orEmpty()) },
        currentPreviewUris = { submissionPreviewUris(JSONObject(previewState)) },
        invalidateGenerated = files::invalidateGeneratedPreviews,
        retryPolicy = { previewPolicyRetry++ },
        capture = { saveDraft ->
            capturePreviewLimit = previewLimit
            saveDraft()
            capture.launch(ThemePreviewActivity.submissionIntent(context, appearance))
        },
        changeTab = { previewTab = it },
        select = { slot, showPreview ->
            selectedPreview = slot
            if (showPreview) expandedPreview = slot
        },
        dismissViewer = { expandedPreview = null },
        pick = { slot ->
            picking = slot
            picker.launch(SubmissionPreviewMimeTypes)
        },
        addExtra = { glass ->
            val suffix = if (glass) "-glass" else "-normal"
            picking = "extra-${UUID.randomUUID()}$suffix"
            picker.launch(SubmissionPreviewMimeTypes)
        },
        removeExtra = { slot ->
            previewSelectionState = Json.encodeToString(previewSelection.withoutExtra(slot))
            files.replacePreviews(JSONObject(previewState).apply { remove(slot) })
            captionState = JSONObject(captionState).apply { remove(slot) }.toString()
            selectedPreview = null
        },
        changeCaption = { slot, caption ->
            if (caption.themeTextLength <= 160) {
                captionState = JSONObject(captionState).put(slot, caption).toString()
            }
        },
    )
}

@Composable
private fun rememberSubmissionPreviewPolicy(
    catalog: ThemeStoreCatalog,
    localOnly: Boolean,
    previewPolicyRetry: Int,
): State<Result<Int>?> {
    return produceState<Result<Int>?>(null, catalog, localOnly, previewPolicyRetry) {
        value = null
        if (!localOnly) {
            value = try {
                Result.success(catalog.submissionPreviewLimit())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not load the publication preview limit")
                Result.failure(error)
            }
        }
    }
}

private fun appliesToPreview(slot: String, applicablePreviews: List<String>): Boolean =
    slot !in automaticPreviews || slot in applicablePreviews

@Composable
private fun rememberApplicablePreviews(
    previewState: String,
    previewSelection: SubmissionPreviewSelection,
    applicablePreviews: List<String>,
): Map<String, String> {
    return remember(previewState, previewSelection, applicablePreviews) {
        buildMap<String, String> {
            val saved = JSONObject(previewState)
            saved.keys().forEach { slot ->
                if (previewSelection.includes(slot) && appliesToPreview(slot, applicablePreviews)) {
                    put(slot, saved.getString(slot))
                }
            }
        }
    }
}

private class SubmissionPreviewFiles(
    private val context: Context,
    private val drafts: SharedPreferences,
    storedPreviews: MutableState<String>,
    reusePublished: MutableState<Boolean>,
) {
    var previewState by storedPreviews
        private set
    private var reusePublishedPreviews by reusePublished

    fun replacePreviews(updated: JSONObject, unused: Set<String> = emptySet()) {
        val previous = submissionPreviewUris(JSONObject(previewState))
        previewState = updated.toString()
        val retained = submissionPreviewUris(updated)
        removeUnusedSubmissionPreviews(context, drafts, previous + unused - retained, retained)
    }

    fun invalidateGeneratedPreviews() {
        reusePublishedPreviews = false
        replacePreviews(removeGeneratedSubmissionPreviews(JSONObject(previewState)))
    }
}

@Composable
private fun RegisterPreviewCleanup(
    context: Context,
    drafts: SharedPreferences,
    storedPreviews: State<String>,
) {
    val previewState by storedPreviews
    currentPageNavigationEntry()?.let { entry ->
        val cleanup = viewModel<ThemeSubmissionCleanup>(viewModelStoreOwner = entry)
        SideEffect {
            val candidates = submissionPreviewUris(JSONObject(previewState))
            val app = context.applicationContext
            cleanup.onExit = { removeUnusedSubmissionPreviews(app, drafts, candidates) }
        }
    }
}

private suspend fun preparePickedPreview(
    context: Context,
    uri: Uri,
    onStaged: (File) -> Unit,
): File? {
    val gif = withContext(NzikDispatchers.DATA) {
        val source = checkNotNull(context.contentResolver.openInputStream(uri))
        source.use { it.readSubmissionGifOrNull() }?.let { bytes ->
            requireDecodableSubmissionGif(bytes)
            writeSubmissionPreview(context, "gif", bytes).also(onStaged)
        }
    }
    return gif ?: run {
        val edited = PickedImageEditor.edit(context, uri) ?: return null
        edited.use { image ->
            withContext(NzikDispatchers.DATA) {
                prepareSubmissionPreview(context, image.file).also(onStaged)
            }
        }
    }
}

private fun CoroutineScope.importPickedPreview(
    context: Context,
    drafts: SharedPreferences,
    uri: Uri,
    slot: String,
    files: SubmissionPreviewFiles,
    importingState: MutableState<Boolean>,
    selectedSlotState: MutableState<String?>,
) {
    var importingPreview by importingState
    var selectedPreview by selectedSlotState
    importingPreview = true
    launch {
        var staged: File? = null
        try {
            val file = preparePickedPreview(context, uri) { staged = it } ?: return@launch
            files.replacePreviews(JSONObject(files.previewState).put(slot, Uri.fromFile(file).toString()))
            staged = null
            selectedPreview = slot
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not import submission preview")
            Toaster.e(R.string.theme_store_preview_import_error)
        } finally {
            staged?.let { removeUnusedSubmissionPreviews(context, drafts, setOf(Uri.fromFile(it).toString())) }
            importingPreview = false
        }
    }
}

private fun acceptSubmissionCaptures(
    context: Context,
    drafts: SharedPreferences,
    files: SubmissionPreviewFiles,
    received: List<File>,
    limit: Int?,
    previewSelection: SubmissionPreviewSelection,
    existing: StoreTheme?,
    canReuseAutomaticPreviews: Boolean,
    applicablePreviews: List<String>,
    requiredSlots: List<String>,
    optionalSlots: List<String>,
) {
    val updated = JSONObject(files.previewState)
    if (received.isEmpty()) return
    if (limit == null) {
        removeUnusedSubmissionPreviews(context, drafts, received.mapTo(mutableSetOf()) { Uri.fromFile(it).toString() })
        return
    }
    mergeCapturedSubmissionPreviews(
        updated, received, limit,
        previewSelection.published(existing?.previews.orEmpty(), canReuseAutomaticPreviews).keys,
        applicablePreviews, requiredSlots, optionalSlots,
    )
    files.replacePreviews(updated, received.map { Uri.fromFile(it).toString() }.toSet())
}

@Composable
private fun rememberPreviewSizes(
    context: Context,
    catalog: ThemeStoreCatalog,
    existing: StoreTheme?,
    publishedPreviews: Map<String, StorePreview>,
    previews: Map<String, String>,
    packagedSlots: List<String>,
    step: Int,
): State<Map<String, Long>?> {
    return produceState<Map<String, Long>?>(null, step, previews, existing) {
        value = null
        if (step != 2) return@produceState
        value = try {
            withContext(NzikDispatchers.DATA) {
                submissionPreviewSizes(context, catalog, existing, publishedPreviews, previews, packagedSlots)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not calculate preview size")
            emptyMap()
        }
    }
}

private fun canReusePreviews(
    reusePublishedPreviews: Boolean,
    localOnly: Boolean,
    existing: StoreTheme?,
    manifestSchema: Int,
): Boolean {
    return reusePublishedPreviews && (localOnly || existing?.schemaVersion == manifestSchema)
}
