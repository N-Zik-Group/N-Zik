package app.n_zik.android.components.settings.appearance.preview

import java.io.File

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.settings.common.SettingsCardSectionDivider
import app.n_zik.android.components.settings.common.SettingsDescription
import app.n_zik.android.components.settings.common.SettingsSectionCard
import app.n_zik.android.typography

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
