package app.n_zik.android.feature.settings.components.appearance.preview.archive

import java.io.File
import java.util.UUID

import android.content.Context
import android.graphics.BitmapFactory
import android.util.AtomicFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeDocumentLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.components.settings.appearance.preview.catalog.parseCatalogThemeAppearance
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreReviews
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewLimit
import app.n_zik.android.components.settings.appearance.preview.submissions.previewSlotsForMode
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews

internal fun localThemeArchiveId(manifest: ByteArray): String =
    UUID.nameUUIDFromBytes(("nzik-local:" + manifest.sha256()).encodeToByteArray()).toString()

internal fun themeArchivePaths(theme: StoreTheme): Set<String> {
    val slots = theme.previews.map { it.path.substringAfterLast('/').substringBeforeLast('.') }
    require(slots.distinct().size == slots.size)
    if (theme.localCreatorName == null && theme.author.githubId != 0L) {
        require(slots.containsAll(requiredPreviews) || theme.schemaVersion >= ThemeAppearanceV2 &&
            slots.containsAll(previewSlotsForMode(requiredPreviews, followsSystem = true)))
    }
    return theme.previews.map { it.path }.toSet() + setOf("manifest.json", "appearance.json", "reviews.json")
}

internal fun validateThemeArchiveDocuments(
    theme: StoreTheme,
    read: (String, Int) -> ByteArray,
    validateFeatureCompatibility: Boolean = true,
): String {
    val appearance = read(theme.appearance.path, ThemeDocumentLimit)
    require(appearance.sha256() == theme.appearance.sha256)
    val document = appearance.decodeToString(throwOnInvalidSequence = true)
    parseCatalogThemeAppearance(theme, document, validateFeatureCompatibility)
    parseStoreReviews(read("reviews.json", ThemeMetadataLimit).decodeToString(throwOnInvalidSequence = true))
    return document
}

internal fun themeArchivePreviewFile(context: Context, preview: StorePreview): File =
    File(File(context.filesDir, ThemeStoreCatalogDirectory), "${preview.sha256}.${preview.path.substringAfterLast('.')}")

internal fun validateThemeArchivePreview(preview: StorePreview, bytes: ByteArray) {
    require(bytes.size <= SubmissionPreviewLimit && bytes.sha256() == preview.sha256)
    val extension = preview.path.substringAfterLast('.')
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    require(bounds.outMimeType == when (extension) {
        "jpg" -> "image/jpeg"
        else -> "image/$extension"
    })
}

internal fun cacheThemeArchivePreviews(context: Context, theme: StoreTheme, read: (String) -> ByteArray) {
    for (preview in theme.previews) {
        val bytes = read(preview.path)
        validateThemeArchivePreview(preview, bytes)
        val file = themeArchivePreviewFile(context, preview)
        val directory = checkNotNull(file.parentFile)
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
        writeThemeFile(AtomicFile(file), bytes)
    }
}
