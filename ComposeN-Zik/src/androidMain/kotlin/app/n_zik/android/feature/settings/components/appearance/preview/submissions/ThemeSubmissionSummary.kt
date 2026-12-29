package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.io.File
import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeSettingsCategoryRow
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.store.StorePreviewAspectRatio
import app.n_zik.android.feature.settings.components.appearance.preview.store.StorePreviewImage
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreText
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeCardIdentity
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeCardSurface
import app.n_zik.android.feature.settings.components.appearance.preview.store.rememberStorePreview
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.toggles.NzikCheckbox
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.components.settings.appearance.preview.submissions.automaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewLabel

@Composable
internal fun ThemeSubmissionSummaryPreview(
    cover: File?,
    caption: @Composable () -> String,
    title: () -> String,
    creator: String,
    official: () -> Boolean,
    description: () -> String,
    configurationSize: String,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ThemeCardSurface(Modifier.widthIn(max = 208.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(StorePreviewAspectRatio)) {
                StorePreviewImage(
                    cover,
                    caption(),
                    showImageRim = false,
                    fitPortraitFrame = true,
                )
            }
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                ThemeCardIdentity(title(), creator, official = official())
                SettingsDescription(description(), Modifier.padding(top = 8.dp))
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.CenterEnd) {
                    StoreText(configurationSize, secondary = true, style = typography().xxs)
                }
            }
        }
    }
}

@Composable
internal fun ThemeSubmissionSummaryDetails(
    context: Context,
    configurationSize: String,
    count: Int,
    previewSizes: () -> Map<String, Long>?,
    gallerySlots: List<String>,
    captionFor: (String) -> String,
    revision: Int?,
    minimumVersionLabel: String,
) {
    SettingsSectionCard(stringResource(R.string.theme_submission_summary), R.drawable.ui, bottomSpacing = 0.dp, content = {
        SubmissionSummaryRow(stringResource(R.string.theme_submission_configuration), configurationSize)
        SettingsCardSectionDivider()
        val sizes = previewSizes()
        val previewSummary = when {
            sizes == null -> stringResource(R.string.theme_store_preview_size_loading, count)
            sizes.isEmpty() -> stringResource(R.string.theme_store_preview_size_unavailable, count)
            else -> stringResource(R.string.theme_store_preview_size_total, count,
                Formatter.formatShortFileSize(context, sizes.values.sum()))
        }
        SubmissionSummaryRow(stringResource(R.string.theme_submission_section_previews), previewSummary)
        for (slot in gallerySlots.filterNot { it in automaticPreviews }) {
            val sizeLabel = sizes?.get(slot)?.let {
                Formatter.formatShortFileSize(context, it)
            } ?: "-"
            SubmissionSummaryRow(captionFor(slot).ifBlank { submissionPreviewLabel(slot) }, sizeLabel)
        }
        SettingsCardSectionDivider()
        if (revision != null) SubmissionSummaryRow(stringResource(R.string.theme_submission_revision), revision.toString())
        SubmissionSummaryRow(stringResource(R.string.theme_store_submission_minimum_version), minimumVersionLabel)
    })
}

@Composable
internal fun ThemeSubmissionReview(
    context: Context,
    appearance: String,
    preview: ThemeSubmissionPreviewState,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    title: () -> String,
    creator: String,
    official: () -> Boolean,
    description: () -> String,
    revision: Int?,
    minimumVersionLabel: String,
    included: List<ThemeCategory>,
    availableSettings: Map<ThemeCategory, ThemeSettings>,
    expandedReviewCategory: () -> ThemeCategory?,
    onExpand: (ThemeCategory) -> Unit,
) {
    val configurationSize = Formatter.formatShortFileSize(
        context, appearance.encodeToByteArray().size.toLong(),
    )
    val playerSlot = if (preview.followsSystem) {
        if (colorPalette().isDark) "player-dark" else "player-light"
    } else "player"
    val summarySlot = if (rememberGlassSettings().enabled && "$playerSlot-glass" in preview.readyPreviews) {
        "$playerSlot-glass"
    } else "$playerSlot-normal"
    val localCover = preview.previews[summarySlot]?.let(Uri::parse)?.path?.let(::File)
    val previous = preview.publishedPreviews[summarySlot]
    val remoteCover = if (localCover == null && existing != null && previous != null) {
        rememberStorePreview(existing, previous, catalog, 0)?.file
    } else null
    ThemeSubmissionSummaryPreview(
        cover = localCover ?: remoteCover,
        caption = { preview.captionFor(summarySlot).ifBlank { submissionPreviewLabel(summarySlot) } },
        title = title,
        creator = creator,
        official = official,
        description = description,
        configurationSize = configurationSize,
    )
    ThemeSubmissionSummaryDetails(
        context = context,
        configurationSize = configurationSize,
        count = preview.readyPreviews.size,
        previewSizes = { preview.previewSizes.value },
        gallerySlots = preview.gallerySlots,
        captionFor = preview.captionFor,
        revision = revision,
        minimumVersionLabel = minimumVersionLabel,
    )
    SettingsSectionCard(stringResource(R.string.theme_store_submission_included), R.drawable.ui, bottomSpacing = 0.dp, content = {
        included.forEach { category ->
            ThemeSettingsCategoryRow(
                label = category.submissionLabel(),
                icon = category.submissionIcon(),
                settings = availableSettings.getValue(category),
                checked = true,
                isExpanded = expandedReviewCategory() == category,
                onExpand = { onExpand(category) },
            )
        }
        Spacer(Modifier.height(8.dp))
        SettingsDescription(stringResource(R.string.theme_store_submission_saved_content))
    })
}


@Composable
internal fun ThemeSubmissionReviewActions(
    localOnly: Boolean,
    busy: Boolean,
    rights: Boolean,
    onRightsChanged: (Boolean) -> Unit,
    onSaveDraft: () -> Unit,
) {
    if (!localOnly) SettingsSectionCard(stringResource(R.string.theme_submission_before_submitting), R.drawable.information, bottomSpacing = 0.dp, content = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.theme_submission_review_explanation), style = typography().xs)
            Row(
                Modifier.fillMaxWidth().toggleable(
                    value = rights,
                    interactionSource = null,
                    indication = shapedPressIndication(uiRoundnessShape()),
                    enabled = !busy,
                    role = Role.Checkbox,
                    onValueChange = onRightsChanged,
                ),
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
            onClick = onSaveDraft,
        ) { Text(saveDraftLabel) }
    })
}

@Composable
internal fun ThemeSubmissionReviewStage(
    context: Context,
    appearance: String,
    preview: ThemeSubmissionPreviewState,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    title: () -> String,
    creator: String,
    official: () -> Boolean,
    description: () -> String,
    revision: Int?,
    minimumVersionLabel: String,
    included: List<ThemeCategory>,
    availableSettings: Map<ThemeCategory, ThemeSettings>,
    expandedReviewCategory: () -> ThemeCategory?,
    onExpand: (ThemeCategory) -> Unit,
    localOnly: Boolean,
    busy: () -> Boolean,
    rights: () -> Boolean,
    onRightsChanged: (Boolean) -> Unit,
    saveDraft: () -> Unit,
    dismiss: () -> Unit,
) {
    ThemeSubmissionReview(
        context = context,
        appearance = appearance,
        preview = preview,
        existing = existing,
        catalog = catalog,
        title = title,
        creator = creator,
        official = official,
        description = description,
        revision = revision,
        minimumVersionLabel = minimumVersionLabel,
        included = included,
        availableSettings = availableSettings,
        expandedReviewCategory = expandedReviewCategory,
        onExpand = onExpand,
    )
    ThemeSubmissionReviewActions(
        localOnly = localOnly,
        busy = busy(),
        rights = rights(),
        onRightsChanged = onRightsChanged,
        onSaveDraft = {
            saveDraft()
            Toaster.s(R.string.theme_store_creator_draft_saved)
            dismiss()
        },
    )
}
