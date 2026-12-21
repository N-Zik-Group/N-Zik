package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.io.File

import android.content.Context
import android.net.Uri
import kotlinx.serialization.json.Json
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewLimit

/** Packages the selected appearance and ordered previews for local save or submission. */
internal suspend fun createThemeSubmissionPackage(
    context: Context,
    appearance: String,
    compatibility: StoreCompatibility,
    packagedSlots: List<String>,
    previews: Map<String, String>,
    publishedPreviews: Map<String, StorePreview>,
    existing: StoreTheme?,
    catalog: ThemeStoreCatalog,
    previewLimit: Int?,
    captionFor: (String) -> String,
    createManifest: (StoreFile, List<StorePreview>) -> StoreTheme,
): Pair<StoreTheme, Map<String, ByteArray>> {
    val files = mutableMapOf<String, ByteArray>()
    val appearanceBytes = appearance.encodeToByteArray()
    parseThemeAppearance(appearance, allowEmptyCategories = false, advertisedMinVersionCode = compatibility.minVersionCode)
    files["appearance.json"] = appearanceBytes
    files["reviews.json"] = """{"schemaVersion":1,"reviews":[]}""".encodeToByteArray()
    val gallery = packagedSlots.map { slot ->
        val previous = publishedPreviews[slot]
        val caption = captionFor(slot).trim().takeIf(String::isNotEmpty)
        if (slot !in previews && previous != null && existing != null) {
            val file = checkNotNull(catalog.preview(existing, previous))
            files[previous.path] = file.inputStream().use { it.readThemeBytes(SubmissionPreviewLimit) }
            return@map previous.copy(caption = caption)
        }
        val uri = Uri.parse(previews.getValue(slot))
        val resolver = context.contentResolver
        val mimeType = if (uri.scheme == "file") {
            when (File(checkNotNull(uri.path)).extension) {
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                else -> error("Unsupported preview image")
            }
        } else resolver.getType(uri)
        val extension = when (mimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> error("Unsupported preview image")
        }
        val bytes = checkNotNull(resolver.openInputStream(uri)).use { it.readThemeBytes(SubmissionPreviewLimit) }
        require(bytes.isNotEmpty())
        val path = "previews/$slot.$extension"
        files[path] = bytes
        val scene = slot.substringBeforeLast('-').removeSuffix("-light").removeSuffix("-dark")
        StorePreview(path, if (scene in listOf("player", "queue", "navigation")) scene else "other", bytes.sha256(), caption)
    }
    require(gallery.size <= checkNotNull(previewLimit))
    val theme = createManifest(StoreFile("appearance.json", appearanceBytes.sha256()), gallery)
    files["manifest.json"] = Json.encodeToString(StoreTheme.serializer(), theme).encodeToByteArray()
    return theme to files
}
