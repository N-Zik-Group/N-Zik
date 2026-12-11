package app.n_zik.android.components.settings.appearance.preview

import java.util.UUID

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DefaultDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogButtonPlacement
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassRenderer
import app.n_zik.android.components.glass.PageButton
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.glassRenderer
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.navigation.header.rememberHeaderProfileFace
import app.n_zik.android.components.settings.accounts.GitHubAccount
import app.n_zik.android.components.settings.accounts.rememberGitHubPublicationAuthorization
import app.n_zik.android.components.settings.common.OtherSettingsEntry
import app.n_zik.android.components.settings.common.SettingsDescription
import app.n_zik.android.components.settings.common.SettingsSectionCard
import app.n_zik.android.components.ui.NzikCheckbox
import app.n_zik.android.components.ui.screens.home.GlassHomeChips
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.typography
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile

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
    val rawTags = tags.split(',').map(String::trim).filter(String::isNotEmpty)
    val submissionTags = rawTags.canonicalStoreTags()
    val hasDuplicateTags = submissionTags.size != rawTags.size
    val hasReservedTags = !localOnly && !canUseReservedTags && submissionTags.any { it in reservedStoreTags }
    val validTags = !hasDuplicateTags && !hasReservedTags && submissionTags.size <= 8 &&
        submissionTags.all { it.themeTextLength <= 30 }
    val tagQuery = canonicalStoreTag(tags.substringAfterLast(','))
    val enteredTags = (if (',' in tags) tags.substringBeforeLast(',').split(',') else emptyList()).canonicalStoreTags()
    val suggestedTags = catalogTags.filter { tag ->
        tag !in enteredTags && (canUseReservedTags || tag !in reservedStoreTags) && tag.contains(tagQuery)
    }

    var storedAppearance by rememberSaveable(key) {
        mutableStateOf(
            draft?.optString("fullAppearance")?.takeIf(String::isNotBlank)
                ?: draft?.optString("appearance") ?: initialAppearance ?: currentAppearance(),
        )
    }
    val compatibleAppearance = remember(storedAppearance) {
        compatibleThemeSubmissionDraftAppearance(storedAppearance)
    }
    val fullAppearance = remember(storedAppearance, compatibleAppearance) {
        compatibleAppearance ?: """{"schemaVersion":2,"categories":{}}"""
    }
    var usingCurrentAppearance by rememberSaveable(key) {
        mutableStateOf(compatibleAppearance == null ||
            (draft?.optBoolean("usingCurrentAppearance") ?: (initialAppearance == null)))
    }
    val availableSettings = remember(fullAppearance) { parseThemeAppearance(fullAppearance, allowEmptyCategories = true) }
    val availableCategories = availableSettings.keys
    var expandedCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var expandedReviewCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var selection by rememberSaveable(key) {
        mutableIntStateOf(draft?.optInt("categorySelection", -1) ?: -1)
    }
    val included = availableCategories.filter { selection and (1 shl it.ordinal) != 0 }
    val currentVersionCode = BuildConfig.VERSION_CODE
    val selectedAppearance = remember(fullAppearance, selection) {
        selectThemeAppearanceCategories(fullAppearance, included.toSet())
    }
    val appearanceForSave = remember(selectedAppearance, localOnly, currentVersionCode) {
        if (localOnly) localThemeAppearanceForVersion(selectedAppearance, currentVersionCode)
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
        val localLegacyMinimum = if (localOnly && appearanceSchema == 1 &&
            currentVersionCode >= ThemeAppearanceV2MinimumVersionCode
        ) ThemeAppearanceV2MinimumVersionCode else 0
        maxOf(archiveMinimum, localLegacyMinimum, themeAppearancePublicationMinimumVersionCode(appearance))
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
        currentVersionCode -> stringResource(R.string.theme_store_submission_version_with_code,
            BuildConfig.VERSION_NAME.substringBefore('-'), currentVersionCode)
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
        require(validTags)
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
                if (login == "local") StoreAuthor(0, login) else StoreAuthor(id, login), submissionTags,
                compatibility, appearanceFile, gallery,
                localCreatorName = localCreator)
        }
    }
    fun saveLocalTheme() {
        busy = true
        scope.launch {
            try {
                val (theme, files) = packageTheme()
                withContext(NzikDispatchers.DATA) {
                    cacheThemeArchivePreviews(context, theme) { files.getValue(it) }
                }
                onLocalSaved(SavedTheme(theme.title, files.getValue(theme.appearance.path).decodeToString(), theme, imported = true, storeOrigin = localTheme?.storeOrigin))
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
    val informationValid = title.isNotBlank() && description.isNotBlank() && included.isNotEmpty() && validTags &&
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
                        preview.previewLimit?.let { preview.packagedSlots.size <= it } == true
                    else -> informationValid && !busy && preview.previewLimit?.let { preview.packagedSlots.size <= it } == true &&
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
                            SubmissionInformationCard(
                                title = title,
                                onTitleChanged = { if (it.themeTextLength <= 100) title = it },
                                description = description,
                                onDescriptionChanged = { if (it.themeTextLength <= 1000) description = it },
                                tags = tags,
                                onTagsChanged = { tags = it },
                            ) {
                                if (hasDuplicateTags || hasReservedTags) {
                                    SettingsDescription(stringResource(
                                        if (hasReservedTags) R.string.theme_store_tags_reserved
                                        else R.string.theme_store_tags_duplicate,
                                    ))
                                }
                                if (suggestedTags.isNotEmpty() && enteredTags.size < 8) {
                                    GlassHomeChips<String?>(
                                        chips = suggestedTags.map { it to storeTagLabel(it) },
                                        currentValue = null,
                                        onValueUpdate = { tag ->
                                            if (tag != null) tags = (enteredTags + tag).joinToString(", ", postfix = ", ")
                                        },
                                    )
                                }
                            }
                            if (!localOnly) SettingsSectionCard(stringResource(R.string.theme_submission_author), R.drawable.github_icon, bottomSpacing = 0.dp, content = {
                                SubmissionAuthor(login)
                            })
                            SubmissionMinimumVersionCard(
                                value = minimumVersionInput,
                                onValueChanged = { value ->
                                    if (value.length <= 10 && value.all { it in '0'..'9' }) {
                                        minimumVersionManualInput = value
                                        minimumVersionAutomatic = false
                                    }
                                },
                                invalid = minimumVersionCode == null,
                            ) {
                                if (schemaMinimum > currentVersionCode) {
                                    SettingsDescription(stringResource(
                                        if (localOnly) R.string.theme_store_local_feature_requires_update
                                        else R.string.theme_store_submission_feature_requires_update,
                                        schemaMinimum,
                                    ))
                                } else if (minimumVersionCode == null) {
                                    SettingsDescription(stringResource(
                                        if (schemaMinimum >= currentVersionCode) R.string.theme_store_submission_version_required
                                        else R.string.theme_store_submission_version_range,
                                        schemaMinimum, maxOf(schemaMinimum, currentVersionCode),
                                    ))
                                }
                            }
                            SettingsSectionCard(stringResource(R.string.theme_store_submission_included), R.drawable.ui,
                                bottomSpacing = 0.dp, content = {
                                    if (compatibleAppearance == null || appearanceForSave == null) {
                                        SettingsDescription(stringResource(R.string.theme_store_submission_appearance_unsupported))
                                    }
                                    if (initialAppearance != null || draft != null) {
                                        OtherSettingsEntry(
                                            title = stringResource(R.string.theme_store_local_use_current),
                                            text = stringResource(R.string.theme_store_local_use_current_description),
                                            icon = R.drawable.ui,
                                            onClick = {
                                                val updated = currentAppearance()
                                                if (updated != fullAppearance) {
                                                    storedAppearance = updated
                                                    usingCurrentAppearance = true
                                                    if (initialAppearance != null) selection = -1
                                                    preview.invalidateGenerated()
                                                }
                                            },
                                        )
                                    }
                                    if (usingCurrentAppearance && availableCategories.size < ThemeCategory.entries.size) {
                                        val omitted = ThemeCategory.entries.filterNot { it in availableCategories }
                                            .map { stringResource(it.submissionLabel()) }
                                        SettingsDescription(stringResource(
                                            R.string.theme_store_submission_unsupported_categories,
                                            omitted.joinToString(", "),
                                        ))
                                    }
                                    availableCategories.forEach { category ->
                                        val checked = category in included
                                        ThemeSettingsCategoryRow(
                                            category.submissionLabel(), category.submissionIcon(), availableSettings.getValue(category),
                                            checked, expandedCategory == category,
                                            onExpand = { expandedCategory = if (expandedCategory == category) null else category },
                                            onCheckedChange = {
                                                selection = selection xor (1 shl category.ordinal)
                                                preview.invalidateGenerated()
                                            },
                                        )
                                    }
                                })
                        }
                        1 -> ThemeSubmissionPreviewStep(preview, existing, catalog, ::saveDraft)
                        2 -> {
                            ThemeSubmissionReview(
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
                            )
                            if (!localOnly) SettingsSectionCard(stringResource(R.string.theme_submission_before_submitting), R.drawable.information, bottomSpacing = 0.dp, content = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.theme_submission_review_explanation), style = typography().xs)
                                    Row(
                                        Modifier.fillMaxWidth().toggleable(rights, enabled = !busy,
                                            role = Role.Checkbox, onValueChange = { rights = it }),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        NzikCheckbox(checked = rights, onCheckedChange = null)
                                        Text(stringResource(R.string.theme_submission_preview_rights), style = typography().xs)
                                    }
                                }
                            })
                            val saveDraftLabel = stringResource(R.string.theme_store_creator_save_draft)
                            SettingsSectionCard(saveDraftLabel, R.drawable.information, bottomSpacing = 0.dp, content = {
                                SettingsDescription(stringResource(R.string.theme_store_creator_draft))
                                PageButton(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                    enabled = !busy,
                                    onClick = {
                                        saveDraft()
                                        Toaster.s(R.string.theme_store_creator_draft_saved)
                                        dismiss()
                                    },
                                ) { Text(saveDraftLabel) }
                            })
                        }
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
