package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.feature.settings.dialog.shared.SettingsDialogTabRow
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.ThemePreviewGalleryDialog
import app.n_zik.android.feature.settings.components.appearance.preview.store.StorePreviewImage
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeCardSurface
import app.n_zik.android.feature.settings.components.appearance.preview.store.rememberStorePreview
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewLabel

@Composable
internal fun ThemeSubmissionPreviewViewer(
    slots: List<String>,
    initialPage: Int,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    previews: Map<String, String>,
    publishedPreviews: Map<String, StorePreview>,
    captionFor: (String) -> String,
    onDismiss: () -> Unit,
) {
    ThemePreviewGalleryDialog(
        previews = slots,
        initialPage = initialPage,
        onDismiss = onDismiss,
        itemKey = { it },
        caption = { captionFor(it).ifBlank { submissionPreviewLabel(it) } },
    ) { slot ->
        val remote = publishedSlotPreview(slot, existing, catalog, previews, publishedPreviews)
        val model = previews[slot]?.let(Uri::parse) ?: remote?.file
        ImageCacheFactory.LocalAsyncImage(
            model = model,
            contentDescription = captionFor(slot).ifBlank { submissionPreviewLabel(slot) },
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            shape = null,
        )
    }
}

@Composable
internal fun ThemeSubmissionPreviewThumbnails(
    labels: List<String>,
    previewTab: Int,
    slots: List<String>,
    selected: String,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    previews: Map<String, String>,
    publishedPreviews: Map<String, StorePreview>,
    captionFor: (String) -> String,
    onTabSelected: (Int) -> Unit,
    onSelect: (String, Boolean) -> Unit,
) {
    SettingsDialogTabRow(
        labels = labels, selectedTabIndex = previewTab,
        equalWidthWhenFitting = true, followNestedTarget = false,
    ) { onTabSelected(it) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = (maxWidth - 16.dp) / 3
        key(previewTab) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(slots, key = { it }) { slot ->
                    val remote = publishedSlotPreview(slot, existing, catalog, previews, publishedPreviews)
                    val model = previews[slot]?.let(Uri::parse) ?: remote?.file
                    val label = submissionPreviewLabel(slot)
                    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ThemeCardSurface(
                            modifier = Modifier.fillMaxWidth().aspectRatio(remote?.aspectRatio ?: 9f / 20f),
                            onClick = {
                                onSelect(slot, model != null)
                            },
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (model == null) {
                                    StorePreviewImage(null, label, showImageRim = false)
                                } else {
                                    ImageCacheFactory.LocalAsyncImage(model = model,
                                        contentDescription = label, modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit)
                                }
                            }
                        }
                        Text(captionFor(slot).ifBlank { label },
                            modifier = Modifier.fillMaxWidth().clickable(
                                interactionSource = null,
                                indication = shapedPressIndication(uiRoundnessShape()),
                            ) { onSelect(slot, false) },
                            style = typography().xs,
                            textAlign = TextAlign.Center,
                            color = if (slot == selected) colorPalette().accent else colorPalette().text,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun publishedSlotPreview(
    slot: String,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    previews: Map<String, String>,
    publishedPreviews: Map<String, StorePreview>,
): app.n_zik.android.feature.settings.components.appearance.preview.store.StoreCardPreview? {
    val previous = publishedPreviews[slot] ?: return null
    if (existing == null || slot in previews) return null
    return rememberStorePreview(existing, previous, catalog, 0)
}
