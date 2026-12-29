package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.util.UUID
import android.content.SharedPreferences
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.rememberHeaderProfileFace
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.takeThemeText
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.submissions.draftPreviewUris
import app.n_zik.android.components.settings.appearance.preview.submissions.removeUnusedSubmissionPreviews
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogButtonPlacement
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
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
    val author = submissionIdentity(localOnly) ?: return
    val id = author.id
    val login = author.login
    val scope = rememberCoroutineScope()
    val session = rememberDraftSession(id, existing, published, localOnly, localTheme, dismiss) ?: return
    val draft = session.draft
    val key = session.key
    val drafts = session.drafts
    val fields = rememberSubmissionFields(key, existing, draft)
    val themeId = fields.id
    val title by fields.title
    val description by fields.description
    var tags by fields.tags
    val (submissionTags, canUseReservedTags) = rememberSubmissionTags(tags, catalog, id, published, localOnly)
    var storedAppearance by rememberSaveable(key) {
        mutableStateOf(submissionAppearance(draft, initialAppearance, currentAppearance))
    }
    var expandedCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var expandedReviewCategory by rememberSaveable(key) { mutableStateOf<ThemeCategory?>(null) }
    var selection by rememberSaveable(key) {
        mutableIntStateOf(draft?.optInt("categorySelection", -1) ?: -1)
    }
    val editor = rememberSubmissionAppearance(storedAppearance, selection, localOnly)
    val appearance = editor.appearance
    val fullAppearance = editor.full
    val compatibleAppearance = editor.compatible
    val availableSettings = editor.settings
    val included = editor.included
    val currentVersionCode = editor.currentVersionCode
    val schemaMinimum = editor.schemaMinimum
    val manifestSchema = editor.manifestSchema
    var usingCurrentAppearance by rememberSaveable(key) {
        mutableStateOf(compatibleAppearance == null ||
            draft?.optBoolean("usingCurrentAppearance") ?: (initialAppearance == null))
    }
    val version = rememberSubmissionVersion(key, draft, existing?.compatibility?.minVersionCode, schemaMinimum, currentVersionCode)
    var step by rememberSaveable { mutableIntStateOf(0) }
    val preview = rememberThemeSubmissionPreviewState(
        context, scope, drafts, key, draft, appearance, existing, manifestSchema, localOnly, catalog, step,
    )
    var rights by rememberSaveable { mutableStateOf(false) }
    fun saveDraft() {
        val previous = draftPreviewUris(drafts.getString(key, null))
        val data = JSONObject().put("id", themeId).put("title", title).put("description", description)
            .put("minVersionCode", version.input)
            .put("minimumVersionAutomatic", version.automatic)
            .put("tags", tags).put("appearance", appearance).put("previews", JSONObject(preview.previews.toMap()))
            .put("captions", preview.captions)
            .put("previewSelection", preview.previewSelection.value)
            .put("fullAppearance", compatibleAppearance ?: storedAppearance).put("categorySelection", selection)
            .put("usingCurrentAppearance", usingCurrentAppearance)
            .put("reusePublishedPreviews", preview.reusePublishedPreviews.value)
        drafts.edit().putString(key, data.toString()).apply()
        session.markInUse()
        removeUnusedSubmissionPreviews(context, drafts, previous)
    }
    val actions = ThemeSubmissionActions(
        context, id, preview, session.discard,
        packageTheme = {
            ThemeSubmissionManifest(
                themeId, revision, title.trim(), description.trim(), submissionTags, id, login, author.localCreator,
                version.code, currentVersionCode, schemaMinimum, manifestSchema, appearance, editor.supported,
            ).packageTheme(context, catalog, preview, existing)
        },
        dismiss = dismiss,
    )
    val commands = rememberSubmissionCommands(actions, id, canPublish, localTheme, onLocalSaved, ::saveDraft)
    val busy = commands.busy
    fun navigateBack() {
        if (step > 0) {
            step--
        } else {
            removeUnusedSubmissionPreviews(context, drafts, preview.currentPreviewUris())
            dismiss()
        }
    }
    ThemeSubmissionScaffold(
        padding, localOnly, canPublish, preview, step, busy, rights,
        informationValid = themeInformationValid(title, description, editor, submissionTags, version),
        navigateBack = ::navigateBack,
        nextStep = { step++ },
        saveLocal = commands.save,
        publish = commands.publish,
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
                    minimumVersionInput = version.input,
                    invalidMinimumVersion = version.code == null,
                    schemaMinimum = schemaMinimum,
                    currentVersionCode = currentVersionCode,
                    onTitleChanged = fields::updateTitle,
                    onDescriptionChanged = fields::updateDescription,
                    onTagsChanged = { tags = it },
                    onMinimumVersionChanged = version.change,
                )
                ThemeSubmissionAppearanceStep(
                    availableSettings = availableSettings,
                    included = included,
                    expandedCategory = expandedCategory,
                    unsupportedAppearance = !editor.supported,
                    usingCurrentAppearance = usingCurrentAppearance,
                    onUseCurrent = currentAppearanceAction(initialAppearance, draft, currentAppearance, fullAppearance) { updated ->
                        storedAppearance = updated
                        usingCurrentAppearance = true
                        if (initialAppearance != null) selection = -1
                        preview.invalidateGenerated()
                    },
                    onExpand = { category -> expandedCategory = category.takeUnless { it == expandedCategory } },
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
                creator = author.localCreator ?: login,
                official = { !localOnly && canUseReservedTags },
                description = { description },
                revision = revision.takeUnless { localOnly },
                minimumVersionLabel = version.label,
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

private class SubmissionFields(
    val id: String,
    val title: MutableState<String>,
    val description: MutableState<String>,
    val tags: MutableState<String>,
) {
    fun updateTitle(value: String) {
        if (value.themeTextLength <= 100) title.value = value
    }

    fun updateDescription(value: String) {
        if (value.themeTextLength <= 1000) description.value = value
    }
}

@Composable
private fun rememberSubmissionFields(key: String, existing: StoreTheme?, draft: JSONObject?): SubmissionFields {
    val themeId = rememberSaveable(key) { existing?.themeId ?: draft?.optString("id") ?: UUID.randomUUID().toString() }
    val title = rememberSaveable(key) { mutableStateOf(draft?.optString("title") ?: existing?.title.orEmpty()) }
    val description = rememberSaveable(key) { mutableStateOf(draft?.optString("description") ?: existing?.description.orEmpty()) }
    val tags = rememberSaveable(key) { mutableStateOf(draft?.optString("tags") ?: existing?.tags?.joinToString(", ").orEmpty()) }
    return SubmissionFields(themeId, title, description, tags)
}

private fun currentAppearanceAction(
    initial: String?,
    draft: JSONObject?,
    current: () -> String,
    full: String,
    onChange: (String) -> Unit,
): (() -> Unit)? {
    if (initial == null && draft == null) return null
    return {
        val updated = current()
        if (updated != full) onChange(updated)
    }
}

private class SubmissionIdentity(val id: Long, val login: String, val localCreator: String?)

@Composable
private fun submissionIdentity(localOnly: Boolean): SubmissionIdentity? {
    val accountId = signedInCreatorId()
    val id = if (localOnly) accountId ?: 0L else accountId ?: return null
    val account by GitHubAccount.login.collectAsStateWithLifecycle()
    val login = account?.takeIf { id > 0 } ?: if (localOnly) "local" else return null
    val localCreator = if (localOnly) {
        account?.takeIf { id > 0 }
            ?: rememberHeaderProfileFace().name.takeThemeText(100)
    } else null
    return SubmissionIdentity(id, login, localCreator)
}

private class SubmissionDraftSession(
    val draft: JSONObject?,
    val key: String,
    val drafts: SharedPreferences,
    val discard: (Set<String>) -> Unit,
    val markInUse: () -> Unit,
)

@Composable
private fun rememberDraftSession(
    id: Long,
    existing: StoreTheme?,
    published: List<StoreTheme>,
    localOnly: Boolean,
    localTheme: SavedTheme?,
    dismiss: () -> Unit,
): SubmissionDraftSession? {
    val context = LocalContext.current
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
        return null
    }
    val draft = storedDraft.takeIf { !obsoleteDraft && useDraft == true }
    return SubmissionDraftSession(draft, key, drafts, ::discardDraft) { useDraft = true }
}

@Composable
private fun rememberSubmissionTags(
    tags: String,
    catalog: ThemeStoreCatalog,
    id: Long,
    published: List<StoreTheme>,
    localOnly: Boolean,
): Pair<ThemeSubmissionTags, Boolean> {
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
    return submissionTags to canUseReservedTags
}

private class SubmissionVersion(
    val input: String,
    val automatic: Boolean,
    val code: Int?,
    val label: String,
    val change: (String) -> Unit,
)

@Composable
private fun rememberSubmissionVersion(
    key: String,
    draft: JSONObject?,
    previousMinimum: Int?,
    schemaMinimum: Int,
    currentVersionCode: Int,
): SubmissionVersion {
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
    return SubmissionVersion(minimumVersionInput, minimumVersionAutomatic, minimumVersionCode, minimumVersionLabel) { value ->
        if (value.length <= 10 && value.all { it in '0'..'9' }) {
            minimumVersionManualInput = value
            minimumVersionAutomatic = false
        }
    }
}

private class SubmissionAppearance(
    val full: String,
    val compatible: String?,
    val settings: Map<ThemeCategory, ThemeSettings>,
    val included: List<ThemeCategory>,
    val currentVersionCode: Int,
    val appearance: String,
    val manifestSchema: Int,
    val schemaMinimum: Int,
    val supported: Boolean,
)

@Composable
private fun rememberSubmissionAppearance(
    storedAppearance: String,
    selection: Int,
    localOnly: Boolean,
): SubmissionAppearance {
    val compatibleAppearance = remember(storedAppearance) {
        compatibleThemeSubmissionDraftAppearance(storedAppearance)
    }
    val fullAppearance = remember(storedAppearance, compatibleAppearance) {
        compatibleAppearance ?: """{"schemaVersion":2,"categories":{}}"""
    }
    val availableSettings = remember(fullAppearance) { parseThemeAppearance(fullAppearance, allowEmptyCategories = true) }
    val availableCategories = availableSettings.keys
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
    val appearanceSchema = remember(appearance) {
        requireNotNull(themeAppearanceSchema(Json.parseToJsonElement(appearance).jsonObject))
    }
    val manifestSchema = if (localOnly) appearanceSchema else themeAppearanceSchemaFor(currentVersionCode)
    val archiveMinimum = themeSchemaMinimumVersionCode(manifestSchema)
    val schemaMinimum = remember(archiveMinimum, appearance, localOnly, currentVersionCode) {
        submissionSchemaMinimum(archiveMinimum, appearanceSchema, appearance, localOnly, currentVersionCode)
    }
    return SubmissionAppearance(
        fullAppearance, compatibleAppearance, availableSettings, included, currentVersionCode,
        appearance, manifestSchema, schemaMinimum, compatibleAppearance != null && appearanceForSave != null,
    )
}

private fun themeInformationValid(
    title: String,
    description: String,
    appearance: SubmissionAppearance,
    tags: ThemeSubmissionTags,
    version: SubmissionVersion,
): Boolean = title.isNotBlank() && description.isNotBlank() && appearance.included.isNotEmpty() &&
    tags.valid && appearance.supported && version.code != null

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
