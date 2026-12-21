package app.n_zik.android.components.settings.appearance.preview.catalog

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchema
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSchemaMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreSupport
import app.n_zik.android.feature.settings.components.appearance.preview.store.supportAt
import app.n_zik.android.feature.settings.components.appearance.preview.store.withMinimumCompatibility

@Serializable
private data class CatalogIndex(
    val schemaVersion: Int,
    val themes: List<CatalogEntry>,
)

@Serializable
internal data class ModernCatalogIndex(
    val schemaVersion: Int,
    val themes: List<CatalogEntry>,
    val previewLimit: Int,
    val legacyMaxVersionCode: Int,
)

@Serializable
internal data class CatalogEntry(val themeId: String, val revision: Int, val manifestSha256: String)

@Serializable
internal data class StoreAuthor(val githubId: Long, val login: String)

@Serializable
internal data class StoreCompatibility(val minVersionCode: Int?)

@Serializable
internal data class StoreFile(val path: String, val sha256: String)

@Serializable
internal data class StorePreview(val path: String, val role: String, val sha256: String, val caption: String? = null)

@Serializable
internal data class StoreTheme(
    val schemaVersion: Int,
    val themeId: String,
    val revision: Int,
    val title: String,
    val description: String,
    val author: StoreAuthor,
    val tags: List<String>,
    val compatibility: StoreCompatibility,
    val appearance: StoreFile,
    val previews: List<StorePreview>,
    val publishedOn: String? = null,
    val localCreatorName: String? = null,
) {
    val directory: String get() = "catalog/themes/$themeId/$revision/"

    fun playerPreview(glass: Boolean, dark: Boolean): StorePreview? {
        val suffix = if (glass) "player-glass" else "player-normal"
        val paletteSuffix = "player-${if (dark) "dark" else "light"}-${if (glass) "glass" else "normal"}"
        return previews.firstOrNull { it.role == "player" && it.path.substringBeforeLast('.') == "previews/$paletteSuffix" }
            ?: previews.firstOrNull { it.role == "player" && it.path.substringBeforeLast('.') == "previews/$suffix" }
            ?: previews.firstOrNull { it.role == "player" && it.glassVariant == glass && it.darkPreview == dark }
            ?: previews.firstOrNull { it.role == "player" && it.glassVariant == glass && it.darkPreview == null }
            ?: previews.firstOrNull { it.role == "player" && it.glassVariant == glass }
            ?: previews.firstOrNull { it.role == "player" }
            ?: previews.firstOrNull()
    }

    fun galleryPreviews(glass: Boolean?): List<StorePreview> =
        previews.filter { it.glassVariant == null || it.glassVariant == glass }
}

internal val StorePreview.glassVariant: Boolean?
    get() = when {
        path.substringBeforeLast('.').endsWith("-glass") -> true
        path.substringBeforeLast('.').endsWith("-normal") -> false
        else -> null
    }

internal val StorePreview.darkPreview: Boolean?
    get() {
        val scene = path.substringAfterLast('/').substringBeforeLast('.')
            .removeSuffix("-normal").removeSuffix("-glass")
        return when {
            scene.endsWith("-light") -> false
            scene.endsWith("-dark") -> true
            else -> null
        }
    }

@Serializable
internal data class StoreReviewDocument(val schemaVersion: Int, val reviews: List<StoreReview>)

@Serializable
internal data class StoreReview(val author: StoreAuthor, val kind: String, val rating: Int, val comment: String)

internal data class StoreReviewSummary(val comments: List<StoreReview>) {
    val average: Double = comments.map { it.rating }.average().takeIf { it.isFinite() } ?: 0.0
    val count: Int get() = comments.size
}

internal fun parseStoreReviews(source: String): StoreReviewSummary {
    val document = Json.decodeFromString<StoreReviewDocument>(source)
    require(document.schemaVersion == 1)
    require(document.reviews.distinctBy { it.author.githubId }.size == document.reviews.size)
    require(document.reviews.all {
        it.author.githubId > 0 && themeStoreLoginPattern.matches(it.author.login) && it.kind in setOf("maintainer", "community") &&
            it.rating in 1..5 && it.comment.isNotBlank() && it.comment.themeTextLength <= 2000
    })
    return StoreReviewSummary(document.reviews)
}

private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
internal val themeStoreSha256Pattern = Regex("[0-9a-f]{64}")
internal val themeStoreLoginPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}")
private val previewPath = Regex("previews/[a-z0-9][a-z0-9_-]{0,79}[.](jpg|png|webp|gif)")

internal val String.themeTextLength: Int get() = codePointCount(0, length)

internal fun String.takeThemeText(limit: Int): String =
    substring(0, offsetByCodePoints(0, minOf(limit, themeTextLength)))

private fun validateCatalogEntries(entries: List<CatalogEntry>) {
    require(entries.distinctBy { it.themeId }.size == entries.size)
    require(entries.all { uuid.matches(it.themeId) && it.revision > 0 && themeStoreSha256Pattern.matches(it.manifestSha256) })
}

private fun parseCatalogIndex(source: String): CatalogIndex =
    Json.decodeFromString<CatalogIndex>(source).also { index ->
        require(index.schemaVersion == 1)
        validateCatalogEntries(index.themes)
    }

internal fun parseModernCatalogIndex(source: String): ModernCatalogIndex =
    Json.decodeFromString<ModernCatalogIndex>(source).also { index ->
        require(index.schemaVersion == 1)
        require(index.previewLimit > 0)
        require(index.legacyMaxVersionCode == ThemeLegacyMaxVersionCode)
        validateCatalogEntries(index.themes)
    }

internal fun validateCatalog(index: String, manifests: List<String>, schemaVersion: Int): List<StoreTheme> {
    val currentIndex = if (schemaVersion >= ThemeAppearanceV2) parseModernCatalogIndex(index) else null
    val entries = currentIndex?.themes ?: parseCatalogIndex(index).themes
    require(entries.size == manifests.size)
    return entries.zip(manifests) { entry, manifest ->
        require(manifest.encodeToByteArray().sha256() == entry.manifestSha256)
        parseStoreTheme(manifest, previewLimit = currentIndex?.previewLimit).also { theme ->
            require(theme.themeId == entry.themeId && theme.revision == entry.revision)
            require(theme.schemaVersion == schemaVersion)
        }
    }
}

internal fun parseStoreTheme(
    manifest: String,
    allowLocalAuthor: Boolean = false,
    previewLimit: Int? = null,
): StoreTheme {
    val root = Json.parseToJsonElement(manifest).jsonObject
    val data = if ((root["schemaVersion"] as? JsonPrimitive)?.content in setOf("1", "2")) {
        JsonObject(root - "license")
    } else root
    return Json.decodeFromJsonElement(StoreTheme.serializer(), data).also { theme ->
        require(theme.schemaVersion in 1..ThemeAppearanceV3 && uuid.matches(theme.themeId) && theme.revision > 0)
        require(theme.title.themeTextLength in 1..100 && theme.description.themeTextLength in 1..1000)
        require(theme.localCreatorName == null || allowLocalAuthor && theme.localCreatorName.themeTextLength in 1..100)
        require((theme.author.githubId > 0 || allowLocalAuthor && theme.author == StoreAuthor(0, "local")) &&
            themeStoreLoginPattern.matches(theme.author.login))
        require(theme.tags.size <= 8 && theme.tags.distinct() == theme.tags && theme.tags.all { it.themeTextLength in 1..30 })
        require(theme.compatibility.minVersionCode?.let { it > 0 } != false)
        if (theme.schemaVersion >= ThemeAppearanceV2) {
            require((theme.compatibility.minVersionCode ?: 0) >= themeSchemaMinimumVersionCode(theme.schemaVersion))
        }
        if (theme.schemaVersion == ThemeAppearanceV3) {
            require(root["schemaVersion"] == JsonPrimitive(ThemeAppearanceV3))
            require(root.getValue("compatibility").jsonObject["minVersionCode"] == JsonPrimitive(theme.compatibility.minVersionCode))
            require(theme.previews.size <= 128)
        }
        require(theme.appearance.path == "appearance.json" && themeStoreSha256Pattern.matches(theme.appearance.sha256))
        require(previewLimit == null || theme.previews.size <= previewLimit)
        require(theme.previews.distinctBy { it.path }.size == theme.previews.size)
        require(theme.previews.all { preview ->
            previewPath.matches(preview.path) && themeStoreSha256Pattern.matches(preview.sha256) &&
                preview.role in setOf("player", "queue", "navigation", "other") &&
                preview.caption?.themeTextLength?.let { it in 1..160 } != false
        })
    }.withMinimumCompatibility()
}

internal fun List<StoreTheme>.latestCompatibleRevisions(appVersionCode: Int): List<StoreTheme> =
    groupBy(StoreTheme::themeId).values.mapNotNull { revisions ->
        revisions.filter { it.supportAt(appVersionCode) == StoreSupport.Supported }.maxByOrNull(StoreTheme::revision)
            ?: revisions.maxByOrNull(StoreTheme::revision)
    }

internal fun parseCatalogThemeAppearance(
    theme: StoreTheme,
    document: String,
    validateFeatureCompatibility: Boolean = true,
): Map<ThemeCategory, ThemeSettings> {
    val appearanceSchema = themeAppearanceSchema(Json.parseToJsonElement(document).jsonObject)
    if (theme.schemaVersion == ThemeAppearanceV3 || appearanceSchema == ThemeAppearanceV3) {
        require(theme.schemaVersion == appearanceSchema)
    }
    return parseThemeAppearance(
        document,
        allowEmptyCategories = false,
        advertisedMinVersionCode = theme.compatibility.minVersionCode ?: 0,
        validateFeatureCompatibility = validateFeatureCompatibility || theme.schemaVersion == ThemeAppearanceV3,
    )
}

internal fun parseCatalogEntries(index: String, schemaVersion: Int): List<CatalogEntry> =
    if (schemaVersion >= ThemeAppearanceV2) parseModernCatalogIndex(index).themes else parseCatalogIndex(index).themes
