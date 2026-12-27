package app.n_zik.android.components.settings.appearance.preview.archive

import android.content.Context
import android.app.ActivityManager
import android.os.Build
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.BuildConfig
import app.n_zik.android.design.glass.policy.defaultGlassQuality
import app.n_zik.android.R
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.coroutines.NzikDispatchers
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.fetchStoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.catalog.withThemeCatalogMetadata
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchemaFor
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSubmissionCapability
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSchemaMinimumVersionCode
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.submissions.automaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.optionalAutomaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.previewSlotsForMode
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews

internal const val BundledThemeId = "9ffe92cc-aadd-4bc4-ac32-bbce237ee750"
internal const val StockPreviewDirectory = "demo/stock/"
internal const val StockPreviewIndexFileName = "stock-previews.json"
private const val StockPreviewIndexLimit = 64 * 1024
private val stockPreviewIndexLock = Mutex()

internal fun defaultThemeAppearanceDocument(schemaVersion: Int = ThemeAppearanceV2): String =
    encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>(), schemaVersion = schemaVersion)

internal fun automatedStockPreviewDocument(
    versionCode: Int = BuildConfig.VERSION_CODE,
    debug: Boolean = BuildConfig.DEBUG,
): String = defaultThemeAppearanceDocument(
    themeAppearanceSchemaFor(themeSubmissionCapability(versionCode, localOnly = true, debug = debug)),
)

internal fun bundledDefaultTheme(
    context: Context,
    previewMetadata: List<StorePreview>? = null,
    versionCode: Int = BuildConfig.VERSION_CODE,
): SavedTheme {
    val schema = themeAppearanceSchemaFor(versionCode)
    val document = encodeThemeAppearance(
        emptyMap<String, Any>(),
        emptyMap<String, Any>(),
        defaultGlassQuality = defaultGlassQuality(
            Build.VERSION.SDK_INT,
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true,
        ),
        schemaVersion = schema,
    )
    val previews = (previewMetadata ?: context.assets.open("theme-store-default/previews.json").bufferedReader().use {
        Json.decodeFromString<List<StorePreview>>(it.readText())
    }).sortedBy { preview ->
        automaticPreviews.indexOf(preview.path.substringAfterLast('/').substringBeforeLast('.'))
    }
    val name = context.getString(R.string.theme_store_default_title)
    val theme = StoreTheme(
        schemaVersion = schema,
        themeId = BundledThemeId,
        revision = if (schema == ThemeAppearanceV3) 2 else 1,
        title = name,
        description = context.getString(R.string.theme_store_default_description),
        author = StoreAuthor(292738521, "N-Zik-Group"),
        tags = listOf("stock", "built-in"),
        compatibility = StoreCompatibility(themeSchemaMinimumVersionCode(schema)),
        appearance = StoreFile("appearance.json", document.encodeToByteArray().sha256()),
        previews = previews,
        localCreatorName = "N-Zik Group",
    )
    return SavedTheme(name, document, theme)
}

/** Keeps Stock appearance local while refreshing its independently published preview metadata. */
@Composable
internal fun rememberBundledDefaultTheme(refreshVersion: Int, enabled: Boolean = true): SavedTheme? {
    val context = LocalContext.current
    val offline by OfflineMode.rememberEnabled()
    val fallback = remember(context, enabled) { if (enabled) bundledDefaultTheme(context, emptyList()) else null }
    val index = remember(context) {
        BundledThemePreviewIndex(File(context.filesDir, ThemeStoreCatalogDirectory)) { path, limit ->
            if (OfflineMode.enabled(context)) throw IOException("Theme Store is offline")
            fetchStoreFile(path, limit)
        }
    }
    val theme by produceState(fallback, fallback, index, offline, refreshVersion) {
        val local = fallback
        if (local == null) {
            value = null
            return@produceState
        }
        fun update(previews: List<StorePreview>) {
            value = local.copy(theme = checkNotNull(local.theme).copy(previews = previews))
        }
        val cached = index.cached()
        val initial = cached ?: runInterruptible(NzikDispatchers.DATA) { bundledDefaultTheme(context).theme?.previews.orEmpty() }
        update(initial)
        if (!offline) {
            try {
                update(index.refresh())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not refresh Stock previews")
            }
        }
    }
    return theme.takeIf { enabled }
}

internal class BundledThemePreviewIndex(
    directory: File,
    private val fetch: (String, Int) -> ByteArray,
) {
    private val disk = AtomicFile(File(directory, StockPreviewIndexFileName))

    suspend fun cached(): List<StorePreview>? = stockPreviewIndexLock.withLock {
        runInterruptible(NzikDispatchers.DATA) {
            try {
                withThemeCatalogMetadata {
                    if (!disk.baseFile.isFile) null else disk.openRead().use { it.readThemeBytes(StockPreviewIndexLimit) }
                }?.let(::parse)
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not read cached Stock previews")
                null
            }
        }
    }

    suspend fun refresh(): List<StorePreview> = stockPreviewIndexLock.withLock {
        runInterruptible(NzikDispatchers.DATA) {
            val bytes = fetch(StockPreviewDirectory + "index.json", StockPreviewIndexLimit)
            require(bytes.size <= StockPreviewIndexLimit)
            val previews = parse(bytes)
            withThemeCatalogMetadata { writeThemeFile(disk, bytes) }
            previews
        }
    }

    private fun parse(bytes: ByteArray): List<StorePreview> {
        val index = Json.decodeFromString<StockPreviewIndex>(bytes.decodeToString(throwOnInvalidSequence = true))
        val expected = previewSlotsForMode(requiredPreviews + optionalAutomaticPreviews, followsSystem = true)
            .map { "previews/$it.webp" }.toSet()
        require(index.schemaVersion == 1 && index.previews.size == expected.size)
        require(index.previews.map { it.path }.toSet() == expected)
        require(index.previews.all { preview ->
            val scene = preview.path.substringAfter('/').substringBeforeLast('-').substringBeforeLast('-')
            val role = if (scene in setOf("player", "queue", "navigation")) scene else "other"
            preview.sha256.matches(Regex("[0-9a-f]{64}")) &&
                preview.role == role && preview.caption?.themeTextLength?.let { it in 1..160 } != false
        })
        return index.previews.sortedBy { automaticPreviews.indexOf(it.path.substringAfterLast('/').substringBeforeLast('.')) }
    }
}

@Serializable
internal data class StockPreviewIndex(val schemaVersion: Int, val previews: List<StorePreview>)
