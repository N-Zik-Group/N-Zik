package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.util.UUID

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.rememberHeaderProfileFace
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.takeThemeText
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.submissions.draftPreviewUris
import app.n_zik.android.components.settings.appearance.preview.submissions.removeUnusedSubmissionPreviews
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.cleanup.withPreviewWrites
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogButtonPlacement
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.accounts.github.rememberGitHubPublicationAuthorization
import app.n_zik.android.feature.settings.components.appearance.preview.archive.cacheThemeArchivePreviews
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationBlocked
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationProfileRequired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationSessionExpired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationWorkflowPermission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.notifyCreatorSubmissionSent
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.creators.submitCreatorProfile
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.localThemeAppearanceForVersion
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.selectThemeAppearanceCategories
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceForPublication
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearancePublicationMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchema
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchemaFor
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSchemaMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSubmissionCapability
import app.n_zik.android.feature.settings.components.appearance.preview.store.FirstThemeStoreVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.store.canonicalStoreTag
import app.n_zik.android.feature.settings.components.appearance.preview.store.canonicalStoreTags
import app.n_zik.android.feature.settings.components.appearance.preview.store.reservedStoreTags
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

internal fun submissionMinimumVersionCode(input: String, current: Int, previous: Int?, requiredMinimum: Int = FirstThemeStoreVersionCode): Int? =
    input.trim().toIntOrNull()?.takeIf { code ->
        code >= requiredMinimum && maxOf(FirstThemeStoreVersionCode, current) >= requiredMinimum &&
            (code == previous || code <= maxOf(FirstThemeStoreVersionCode, current))
    }

/** Untouched defaults follow selected content; manual and legacy draft inputs retain ownership. */
internal fun submissionMinimumVersionInput(
    input: String,
    automatic: Boolean,
    requiredMinimum: Int,
    previous: Int?,
): String = if (automatic) maxOf(requiredMinimum, submissionDefaultMinimumVersionCode(previous)).toString() else input

internal fun submissionDefaultMinimumVersionCode(previous: Int?): Int =
    maxOf(FirstThemeStoreVersionCode, previous ?: FirstThemeStoreVersionCode)

internal class ThemeSubmissionTags(input: String, catalog: List<String>, localOnly: Boolean, canUseReservedTags: Boolean) {
    val values: List<String>
    val hasDuplicates: Boolean
    val hasReserved: Boolean
    val valid: Boolean
    val entered: List<String>
    val suggestions: List<String>

    init {
        val raw = input.split(',').map(String::trim).filter(String::isNotEmpty)
        values = raw.canonicalStoreTags()
        hasDuplicates = values.size != raw.size
        hasReserved = !localOnly && !canUseReservedTags && values.any { it in reservedStoreTags }
        valid = !hasDuplicates && !hasReserved && values.size <= 8 && values.all { it.themeTextLength <= 30 }
        val query = canonicalStoreTag(input.substringAfterLast(','))
        entered = (if (',' in input) input.substringBeforeLast(',').split(',') else emptyList()).canonicalStoreTags()
        suggestions = catalog.filter { tag ->
            tag !in entered && (canUseReservedTags || tag !in reservedStoreTags) && tag.contains(query)
        }
    }
}

private fun submissionAppearance(draft: JSONObject?, initial: String?, current: () -> String): String =
    draft?.optString("fullAppearance")?.takeIf(String::isNotBlank)
        ?: draft?.optString("appearance") ?: initial ?: current()

internal fun submissionSchemaMinimum(
    archiveMinimum: Int,
    appearanceSchema: Int,
    appearance: String,
    localOnly: Boolean,
    currentVersionCode: Int,
): Int {
    val localLegacyMinimum = if (localOnly && appearanceSchema == 1 &&
        currentVersionCode >= ThemeAppearanceV2MinimumVersionCode
    ) ThemeAppearanceV2MinimumVersionCode else 0
    return maxOf(archiveMinimum, localLegacyMinimum, themeAppearancePublicationMinimumVersionCode(appearance))
}

private val ThemeSubmissionPreviewState.withinPreviewLimit: Boolean
    get() = previewLimit?.let { packagedSlots.size <= it } == true

@Composable
internal fun ThemeSubmissionForm(
    existing: StoreTheme?,
    revision: Int,
    published: List<StoreTheme>,
    padding: PaddingValues,
    localOnly: Boolean,
    localTheme: SavedTheme?,
    canPublish: Boolean,
    initialAppearance: String?,
    currentAppearance: () -> String,
    onLocalSaved: (SavedTheme) -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val catalog = remember(context, localOnly) { themeStoreCatalog(context, localOnly) }
    val accountId = signedInCreatorId()
    val id = if (localOnly) accountId ?: 0L else accountId ?: return
    val account by GitHubAccount.login.collectAsStateWithLifecycle()
    val login = account?.takeIf { id > 0 } ?: if (localOnly) "local" else return
    val localCreator = if (localOnly) {
        account?.takeIf { id > 0 }
            ?: rememberHeaderProfileFace().name.takeThemeText(100)
    } else null
    val scope = rememberCoroutineScope()
    val drafts = remember { context.getSharedPreferences("theme_submission_drafts", 0) }
    val key = when {
        localTheme != null -> "edit-local:${getActiveProfile(context)}:${localTheme.id}"
        localOnly -> "new-local:${getActiveProfile(context)}"
        else -> "$id:${existing?.themeId ?: "new"}"
    }
    val storedDraft = remember(key, published) {
        drafts.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    }
    val obsoleteDraft = existing == null && storedDraft != null &&
        published.any { it.themeId == storedDraft.optString("id") }
    fun discardDraft(activePreviewUris: Set<String> = emptySet()) {
        val savedPreviews = draftPreviewUris(drafts.getString(key, null))
        drafts.edit().remove(key).apply()
        removeUnusedSubmissionPreviews(context, drafts, savedPreviews + activePreviewUris)
    }
    LaunchedEffect(key, obsoleteDraft) {
        if (obsoleteDraft) discardDraft()
    }
    var useDraft by rememberSaveable(key) { mutableStateOf<Boolean?>(null) }
    if (storedDraft != null && !obsoleteDraft && useDraft == null) {
        ThemeStoreDraftDialog(dismiss, onDiscard = {
            discardDraft()
            useDraft = false
        }, onContinue = { useDraft = true })
        return
    }
    val draft = storedDraft.takeIf { !obsoleteDraft && useDraft == true }
    val themeId = rememberSaveable(key) { existing?.themeId ?: draft?.optString("id") ?: UUID.randomUUID().toString() }
    var title by rememberSaveable(key) { mutableStateOf(draft?.optString("title") ?: existing?.title.orEmpty()) }
    var description by rememberSaveable(key) { mutableStateOf(draft?.optString("description") ?: existing?.description.orEmpty()) }
    var tags by rememberSaveable(key) { mutableStateOf(draft?.optString("tags") ?: existing?.tags?.joinToString(", ").orEmpty()) }
    val canUseReservedTags by produceState(false, catalog, id, localOnly) {
        if (!localOnly) {
            try {
                value = id in catalog.verifiedCreatorIds()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not verify creator tags")
            }
        }
    }
    val catalogTags = remember(published) { published.flatMap { it.tags }.canonicalStoreTags().sorted() }
    val submissionTags = ThemeSubmissionTags(tags, catalogTags, localOnly, canUseReservedTags)
    var storedAppearance by rememberSaveable(key) {
        mutableStateOf(submissionAppearance(draft, initialAppearance, currentAppearance))
    }
    val compatibleAppearance = remember(storedAppearance) {
        compatibleThemeSubmissionDraftAppearance(storedAppearance)
    }
    val fullAppearance = remember(storedAppearance, compatibleAppearance) {
        compatibleAppearance ?: """{"schemaVersion":2,"categories":{}}"""
    }
    var usingCurrentAppearance by rememberSaveable(key) {
        mutableStateOf(compatibleAppearance == null ||
            draft?.optBoolean("usingCurrentAppearance") ?: (initialAppearance == null))
    }
    val availableSettings = remember(fullAppearance) { parseThemeAppearance(fullAppearance, allowEmptyCategories = true) }
    val availableCategories = availableSettings.keys
    var expandedCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var expandedReviewCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var selection by rememberSaveable(key) {
        mutableIntStateOf(draft?.optInt("categorySelection", -1) ?: -1)
    }
    val included = availableCategories.filter { selection and (1 shl it.ordinal) != 0 }
    val currentVersionCode = themeSubmissionCapability(BuildConfig.VERSION_CODE, localOnly, BuildConfig.DEBUG)
    val selectedAppearance = remember(fullAppearance, selection) {
        selectThemeAppearanceCategories(fullAppearance, included.toSet())
    }
    val appearanceForSave = remember(selectedAppearance, localOnly, currentVersionCode) {
        if (localOnly) localThemeAppearanceForVersion(selectedAppearance, BuildConfig.VERSION_CODE)
        else themeAppearanceForPublication(selectedAppearance, themeAppearanceSchemaFor(currentVersionCode))
    }
    val appearance = appearanceForSave ?: selectedAppearance
    val previousMinimum = existing?.compatibility?.minVersionCode
    val appearanceSchema = remember(appearance) {
        requireNotNull(themeAppearanceSchema(Json.parseToJsonElement(appearance).jsonObject))
    }
    val manifestSchema = if (localOnly) appearanceSchema else themeAppearanceSchemaFor(currentVersionCode)
    val archiveMinimum = themeSchemaMinimumVersionCode(manifestSchema)
    val schemaMinimum = remember(archiveMinimum, appearance, localOnly, currentVersionCode) {
        submissionSchemaMinimum(archiveMinimum, appearanceSchema, appearance, localOnly, currentVersionCode)
    }
    var minimumVersionManualInput by rememberSaveable(key) {
        mutableStateOf(draft?.takeIf { it.has("minVersionCode") }?.optString("minVersionCode")
            ?.let(::submissionDraftMinimumVersionInput).orEmpty())
    }
    var minimumVersionAutomatic by rememberSaveable(key) {
        mutableStateOf(draft?.takeIf { it.has("minVersionCode") }?.optBoolean("minimumVersionAutomatic", false) ?: true)
    }
    val minimumVersionInput = submissionMinimumVersionInput(
        minimumVersionManualInput, minimumVersionAutomatic, schemaMinimum, previousMinimum,
    )
    val minimumVersionCode = submissionMinimumVersionCode(minimumVersionInput, currentVersionCode, previousMinimum, schemaMinimum)
    val minimumVersionLabel = when (minimumVersionCode) {
        BuildConfig.VERSION_CODE -> stringResource(R.string.theme_store_submission_version_with_code,
            BuildConfig.VERSION_NAME.substringBefore('-'), BuildConfig.VERSION_CODE)
        null -> ""
        else -> stringResource(R.string.theme_store_submission_version_code, minimumVersionCode)
    }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val preview = rememberThemeSubmissionPreviewState(
        context, scope, drafts, key, draft, appearance, existing, manifestSchema, localOnly, catalog, step,
    )
    val importingPreview by preview.importingPreview
    var rights by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val awaiting by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    fun saveDraft() {
        val previous = draftPreviewUris(drafts.getString(key, null))
        val data = JSONObject().put("id", themeId).put("title", title).put("description", description)
            .put("minVersionCode", minimumVersionInput)
            .put("minimumVersionAutomatic", minimumVersionAutomatic)
            .put("tags", tags).put("appearance", appearance).put("previews", JSONObject(preview.previews.toMap()))
            .put("captions", preview.captions)
            .put("previewSelection", preview.previewSelection.value)
            .put("fullAppearance", compatibleAppearance ?: storedAppearance).put("categorySelection", selection)
            .put("usingCurrentAppearance", usingCurrentAppearance)
            .put("reusePublishedPreviews", preview.reusePublishedPreviews.value)
        drafts.edit().putString(key, data.toString()).apply()
        useDraft = true
        removeUnusedSubmissionPreviews(context, drafts, previous)
    }
    suspend fun packageTheme(): Pair<StoreTheme, Map<String, ByteArray>> = withContext(NzikDispatchers.DATA) {
        require(submissionTags.valid)
        require(compatibleAppearance != null && appearanceForSave != null) { "Unsupported theme draft appearance" }
        require(currentVersionCode >= schemaMinimum) {
            "This theme requires Android version code $schemaMinimum"
        }
        val compatibility = StoreCompatibility(checkNotNull(minimumVersionCode))
        createThemeSubmissionPackage(
            context, appearance, compatibility, preview.packagedSlots, preview.previews, preview.publishedPreviews,
            existing, catalog, preview.previewLimit, preview.captionFor,
        ) { appearanceFile, gallery ->
            StoreTheme(manifestSchema, themeId, revision, title.trim(), description.trim(),
                if (login == "local") StoreAuthor(0, login) else StoreAuthor(id, login), submissionTags.values,
                compatibility, appearanceFile, gallery,
                localCreatorName = localCreator)
        }
    }
    fun saveLocalTheme() {
        busy = true
        scope.launch {
            try {
                val (theme, files) = packageTheme()
                withPreviewWrites {
                    withContext(NzikDispatchers.DATA) {
                        cacheThemeArchivePreviews(context, theme) { files.getValue(it) }
                    }
                    onLocalSaved(SavedTheme(theme.title, files.getValue(theme.appearance.path).decodeToString(), theme, imported = true, storeOrigin = localTheme?.storeOrigin))
                }
                discardDraft(preview.currentPreviewUris())
                Toaster.s(R.string.theme_store_local_saved)
                dismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not update local theme")
                Toaster.e(R.string.theme_store_local_save_failed)
            } finally {
                busy = false
            }
        }
    }
    val submit = {
        busy = true
        Toaster.i(R.string.theme_store_submission_sending)
        scope.launch {
            try {
                val token = checkNotNull(GitHubAccount.tokenFor(context, id))
                val (theme, files) = packageTheme()
                val url = submitCreatorProfile(token, id, files.mapKeys { theme.directory + it.key }, theme)
                val number = url.substringAfterLast('/').toInt()
                context.getSharedPreferences("theme_creator_submissions", 0).edit().putString("$id:$number", "open").apply()
                discardDraft(preview.currentPreviewUris())
                notifyCreatorSubmissionSent(context, id, number, R.string.theme_store_theme_submitted)
                Toaster.s(R.string.theme_store_theme_submitted)
                dismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (blocked: CreatorPublicationBlocked) {
                Toaster.e(blocked.publicMessage, Toast.LENGTH_LONG)
            } catch (_: CreatorPublicationProfileRequired) {
                Toaster.e(R.string.theme_store_published_creator_required)
            } catch (_: CreatorPublicationWorkflowPermission) {
                GitHubAccount.requireWorkflowAuthorization(context)
                Toaster.i(R.string.theme_store_creator_workflow_authorization)
            } catch (expired: CreatorPublicationSessionExpired) {
                GitHubAccount.clearPublicationToken(context)
                Toaster.i(R.string.theme_store_creator_session_expired)
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Theme submission failed")
                Toaster.e(R.string.theme_store_theme_submit_error)
            } finally {
                busy = false
            }
        }
        Unit
    }
    val authorizePublication = rememberGitHubPublicationAuthorization(submit)
    fun publish() {
        if (!canPublish) {
            Toaster.e(R.string.theme_store_published_creator_required)
            return
        }
        saveDraft()
        if (GitHubAccount.tokenFor(context, id) != null) submit()
        else authorizePublication(id)
    }
    val informationValid = title.isNotBlank() && description.isNotBlank() && included.isNotEmpty() && submissionTags.valid &&
        compatibleAppearance != null && appearanceForSave != null && minimumVersionCode != null
    val footerGlass = rememberGlassSettings()
    val footerBackdrop = rememberLayerBackdrop()
    val captureFooter = footerGlass.usesGlassMaterial(GlassArea.SettingsCards) &&
        glassRenderer(footerGlass) != GlassRenderer.Tint
    fun navigateBack() {
        if (step > 0) {
            step--
        } else {
            removeUnusedSubmissionPreviews(context, drafts, preview.currentPreviewUris())
            dismiss()
        }
    }
    BackHandler { if (!busy && !importingPreview) navigateBack() }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colorPalette().background0,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            SubmissionFooter(
                backdrop = footerBackdrop.takeIf { captureFooter },
                backLabel = if (step == 0) R.string.common_action_cancel else R.string.theme_submission_back,
                continueLabel = when {
                    step < 2 -> R.string.theme_submission_continue
                    localOnly -> R.string.theme_store_local_save
                    else -> R.string.theme_submission_submit_for_review
                },
                onBack = ::navigateBack,
                onContinue = {
                    when {
                        step < 2 -> step++
                        localOnly -> saveLocalTheme()
                        else -> publish()
                    }
                },
                backEnabled = !busy && !importingPreview,
                continueEnabled = when (step) {
                    0 -> informationValid
                    1 -> !importingPreview && (localOnly || preview.readyPreviews.containsAll(preview.requiredSlots)) &&
                        preview.withinPreviewLimit
                    else -> informationValid && !busy && preview.withinPreviewLimit &&
                        (localOnly || (!awaiting && rights && canPublish))
                },
            )
        },
    ) { footerPadding ->
        Column(
            Modifier.fillMaxSize()
                .background(colorPalette().background0)
                .then(if (captureFooter) Modifier.layerBackdrop(footerBackdrop) else Modifier)
                .padding(top = padding.calculateTopPadding()),
        ) {
            if (!localOnly && !canPublish) {
                SettingsDescription(stringResource(R.string.theme_store_published_creator_required))
            }
            SubmissionStepper(step)
            key(step) {
                Column(
                    Modifier.weight(1f).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = footerPadding.calculateBottomPadding() + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (step) {
                        0 -> {
                            ThemeSubmissionInformationStep(
                                title = title,
                                description = description,
                                tags = tags,
                                hasDuplicateTags = submissionTags.hasDuplicates,
                                hasReservedTags = submissionTags.hasReserved,
                                suggestedTags = submissionTags.suggestions,
                                enteredTags = submissionTags.entered,
                                localOnly = localOnly,
                                login = login,
                                minimumVersionInput = minimumVersionInput,
                                invalidMinimumVersion = minimumVersionCode == null,
                                schemaMinimum = schemaMinimum,
                                currentVersionCode = currentVersionCode,
                                onTitleChanged = { if (it.themeTextLength <= 100) title = it },
                                onDescriptionChanged = { if (it.themeTextLength <= 1000) description = it },
                                onTagsChanged = { tags = it },
                                onMinimumVersionChanged = { value ->
                                    if (value.length <= 10 && value.all { it in '0'..'9' }) {
                                        minimumVersionManualInput = value
                                        minimumVersionAutomatic = false
                                    }
                                },
                            )
                            ThemeSubmissionAppearanceStep(
                                availableSettings = availableSettings,
                                included = included,
                                expandedCategory = expandedCategory,
                                unsupportedAppearance = compatibleAppearance == null || appearanceForSave == null,
                                usingCurrentAppearance = usingCurrentAppearance,
                                onUseCurrent = if (initialAppearance != null || draft != null) {
                                    {
                                        val updated = currentAppearance()
                                        if (updated != fullAppearance) {
                                            storedAppearance = updated
                                            usingCurrentAppearance = true
                                            if (initialAppearance != null) selection = -1
                                            preview.invalidateGenerated()
                                        }
                                    }
                                } else null,
                                onExpand = { expandedCategory = if (expandedCategory == it) null else it },
                                onToggle = {
                                    selection = selection xor (1 shl it.ordinal)
                                    preview.invalidateGenerated()
                                },
                            )
                        }
                        1 -> ThemeSubmissionPreviewStep(preview, existing, catalog, ::saveDraft)
                        2 -> ThemeSubmissionReviewStage(
                            context = context,
                            appearance = appearance,
                            preview = preview,
                            existing = existing,
                            catalog = catalog,
                            title = { title },
                            creator = localCreator ?: login,
                            official = { !localOnly && canUseReservedTags },
                            description = { description },
                            revision = revision.takeUnless { localOnly },
                            minimumVersionLabel = minimumVersionLabel,
                            included = included,
                            availableSettings = availableSettings,
                            expandedReviewCategory = { expandedReviewCategory },
                            onExpand = { category ->
                                expandedReviewCategory = category.takeUnless { it == expandedReviewCategory }
                            },
                            localOnly = localOnly,
                            busy = { busy },
                            rights = { rights },
                            onRightsChanged = { rights = it },
                            saveDraft = ::saveDraft,
                            dismiss = dismiss,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeStoreDraftDialog(onDismiss: () -> Unit, onDiscard: () -> Unit, onContinue: () -> Unit, subject: String? = null) {
    DefaultDialog(
        title = stringResource(R.string.theme_store_draft_found),
        onDismiss = onDismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.theme_store_draft_discard), onDiscard,
                    danger = true, placement = DialogButtonPlacement.Start, wrapLabel = true),
                DialogButton(stringResource(R.string.theme_store_draft_resume), onContinue,
                    primary = true, wrapLabel = true),
            ))
        },
    ) {
        subject?.let { SettingsDescription(it) }
        SettingsDescription(stringResource(R.string.theme_store_draft_choice))
    }
}
