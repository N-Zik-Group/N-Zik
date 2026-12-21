package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.buttons.UiRetryButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.components.settings.appearance.preview.submissions.automaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewLabel

@Composable
internal fun ThemeSubmissionPreviewStep(
    preview: ThemeSubmissionPreviewState,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    saveDraft: () -> Unit,
) {
    val importingPreview by preview.importingPreview
    SettingsSectionCard(stringResource(R.string.theme_submission_show_theme), R.drawable.ui, bottomSpacing = 0.dp, content = {
        Text(stringResource(R.string.theme_submission_previews_description),
            color = colorPalette().textSecondary)
        if (preview.previewPolicyFailed) {
            SettingsDescription(stringResource(R.string.theme_store_catalog_unavailable))
            UiRetryButton(onClick = preview.retryPolicy)
        }
        OtherSettingsEntry(stringResource(R.string.theme_submission_generate_previews), stringResource(R.string.theme_submission_ready, preview.applicablePreviews.count { it in preview.readyPreviews }, preview.applicablePreviews.size), R.drawable.ui,
            isEnabled = preview.previewLimit != null, onClick = { preview.capture(saveDraft) })
        val variants = listOf(
            stringResource(R.string.theme_store_preview_normal),
            stringResource(R.string.theme_store_preview_glass),
        )
        val previewTab = preview.previewTab.value
        val slots = preview.variantSlots
        val selected = preview.selectedSlot(slots)
        val selectedLabel = submissionPreviewLabel(selected)
        val availableGallery = slots.filter { it in preview.readyPreviews }
        ThemeSubmissionPreviewViewer(
            slots = availableGallery,
            initialPage = preview.expandedPreview.value?.let(availableGallery::indexOf) ?: -1,
            existing = existing,
            catalog = catalog,
            previews = preview.previews,
            publishedPreviews = preview.publishedPreviews,
            captionFor = preview.captionFor,
            onDismiss = preview.dismissViewer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ThemeSubmissionPreviewThumbnails(
                labels = variants,
                previewTab = previewTab,
                slots = slots,
                selected = selected,
                existing = existing,
                catalog = catalog,
                previews = preview.previews,
                publishedPreviews = preview.publishedPreviews,
                captionFor = preview.captionFor,
                onTabSelected = preview.changeTab,
                onSelect = preview.select,
            )
            PageButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !importingPreview,
                onClick = { preview.pick(selected) },
            ) {
                Text(stringResource(if (selected in preview.readyPreviews) R.string.theme_store_preview_replace_selected
                    else R.string.theme_store_preview_choose_selected, selectedLabel))
            }
            PageButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !importingPreview && preview.previewLimit?.let { preview.packagedSlots.size < it } == true,
                onClick = { preview.addExtra(previewTab != 0) },
            ) { Text(stringResource(R.string.theme_store_preview_add_extra)) }
            if (selected in preview.readyPreviews && selected !in automaticPreviews) {
                PageButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !importingPreview,
                    onClick = { preview.removeExtra(selected) },
                ) { Text(stringResource(R.string.theme_store_preview_remove_extra)) }
            }
            SettingsDescription(stringResource(R.string.theme_store_preview_import_requirements_with_gif))
            if (selected in preview.readyPreviews) {
                SubmissionField(preview.captionFor(selected), { caption ->
                    preview.changeCaption(selected, caption)
                }, if (selected in preview.requiredSlots) stringResource(R.string.theme_store_caption_for, selectedLabel)
                else stringResource(R.string.theme_store_preview_extra_title))
            }
        }
    })
}
