package app.n_zik.android.components.settings.appearance.preview.submissions

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.util.UUID

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.json.JSONObject
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile

internal const val SubmissionPreviewMaxEdge = 1920

internal val requiredPreviews = listOf("player", "queue", "lyrics", "home", "navigation", "album",
    "artist", "playlist", "local-playlist", "search", "search-albums", "search-artists")
    .flatMap { listOf("$it-normal", "$it-glass") }
internal val optionalAutomaticPreviews = listOf("player-playing", "miniplayer-playing", "menu", "dialog")
    .flatMap { listOf("$it-normal", "$it-glass") }

internal fun previewSlotsForMode(slots: List<String>, followsSystem: Boolean): List<String> =
    if (!followsSystem) slots else slots.flatMap { slot ->
        val scene = slot.substringBeforeLast('-').removeSuffix("-light").removeSuffix("-dark")
        val surface = slot.substringAfterLast('-')
        listOf("$scene-light-$surface", "$scene-dark-$surface")
    }

internal val automaticPreviews = (requiredPreviews + optionalAutomaticPreviews).let {
    it + previewSlotsForMode(it, followsSystem = true)
}
internal const val SubmissionPreviewLimit = 4 * 1024 * 1024

internal fun removeGeneratedSubmissionPreviews(previews: JSONObject): JSONObject = previews.apply {
    automaticPreviews.forEach { slot ->
        val path = Uri.parse(optString(slot)).path
        if (path?.contains("/theme-submission-previews/") == true) remove(slot)
    }
}

internal fun mergeCapturedSubmissionPreviews(
    updated: JSONObject,
    received: List<File>,
    limit: Int,
    publishedSlots: Set<String>,
    applicablePreviews: List<String>,
    requiredSlots: List<String>,
    optionalSlots: List<String>,
) {
    fun isApplicablePreview(slot: String) = slot !in automaticPreviews || slot in applicablePreviews
    val bySlot = received.associateBy(File::nameWithoutExtension)
    val existingSlots = publishedSlots.filter(::isApplicablePreview).toSet()
    val available = availableAutomaticPreviews(
        existingSlots + updated.keys().asSequence().filter(::isApplicablePreview),
        limit, requiredSlots, optionalSlots,
    )
    for (slot in available) {
        val file = bySlot[slot] ?: continue
        val previous = Uri.parse(updated.optString(slot)).path
        if (previous.isNullOrBlank() || previous.contains("/theme-submission-previews/")) {
            updated.put(slot, Uri.fromFile(file).toString())
        }
    }
}

internal suspend fun submissionPreviewSizes(
    context: Context,
    catalog: ThemeStoreCatalog,
    existing: StoreTheme?,
    publishedPreviews: Map<String, StorePreview>,
    previews: Map<String, String>,
    packagedSlots: List<String>,
): Map<String, Long> =
    packagedSlots.associateWith { slot ->
        val uri = previews[slot]
        if (uri != null) {
            val source = Uri.parse(uri)
            if (source.scheme == "file") {
                File(checkNotNull(source.path)).also { check(it.isFile) }.length()
            } else {
                val resolver = context.contentResolver
                val length = resolver.openAssetFileDescriptor(source, "r")?.use { it.length } ?: -1L
                if (length >= 0) length else checkNotNull(resolver.openInputStream(source)).use {
                    it.readThemeBytes(4 * 1024 * 1024).size.toLong()
                }
            }
        } else {
            val theme = checkNotNull(existing)
            checkNotNull(catalog.preview(theme, publishedPreviews.getValue(slot))).length()
        }
    }

internal fun availableAutomaticPreviews(
    existing: Set<String>,
    previewLimit: Int,
    required: List<String> = requiredPreviews,
    optional: List<String> = optionalAutomaticPreviews,
): List<String> {
    val occupied = (existing + required).toMutableSet()
    return buildList {
        addAll(required)
        for (variants in optional.groupBy { it.substringBeforeLast('-').removeSuffix("-light").removeSuffix("-dark") }.values) {
            if (occupied.size + variants.count { it !in occupied } <= previewLimit) {
                addAll(variants)
                occupied.addAll(variants)
            }
        }
    }
}

internal fun submissionPreviewVariantSlots(slots: List<String>, glass: Boolean): List<String> {
    val suffix = if (glass) "-glass" else "-normal"
    return slots.filter { it.endsWith(suffix) || (!it.endsWith("-normal") && !it.endsWith("-glass")) }
}

/** Keeps explicitly removed extras out of inherited revisions and resumed drafts. */
@Serializable
internal data class SubmissionPreviewSelection(val removedExtras: Set<String> = emptySet()) {
    fun includes(slot: String): Boolean = slot in automaticPreviews || slot !in removedExtras

    fun withoutExtra(slot: String): SubmissionPreviewSelection {
        require(slot !in automaticPreviews) { "Automatic preview slots cannot be removed" }
        return copy(removedExtras = removedExtras + slot)
    }

    fun published(previews: List<StorePreview>, reuseAutomatic: Boolean): Map<String, StorePreview> =
        previews.associateBy { it.path.substringAfterLast('/').substringBeforeLast('.') }
            .filterKeys { includes(it) && (reuseAutomatic || it !in automaticPreviews) }

    fun gallerySlots(
        published: Set<String>,
        replacements: Set<String>,
        required: List<String> = requiredPreviews,
        optional: List<String> = optionalAutomaticPreviews,
    ): List<String> {
        val ready = (published + replacements).filter(::includes).toSet()
        return required + optional.filter { it in ready } + (ready - automaticPreviews.toSet())
    }
}

/** Identifies GIF by its header because document providers can report a generic MIME type. */
internal fun InputStream.readSubmissionGifOrNull(): ByteArray? {
    val source = buffered()
    val signature = ByteArray(6)
    source.mark(signature.size)
    try {
        DataInputStream(source).readFully(signature)
    } catch (_: EOFException) {
        return null
    }
    if (signature.decodeToString() !in listOf("GIF87a", "GIF89a")) return null
    source.reset()
    val bytes = source.readThemeBytes(SubmissionPreviewLimit)
    require(bytes.size >= 14 && bytes.last() == 0x3b.toByte())
    fun dimension(offset: Int) =
        (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
    require(dimension(6) in 1..SubmissionPreviewMaxEdge && dimension(8) in 1..SubmissionPreviewMaxEdge)
    return bytes
}

/** Decode a small sample to reject containers that have no image before keeping their original bytes. */
internal fun requireDecodableSubmissionGif(bytes: ByteArray) {
    val options = BitmapFactory.Options().apply { inSampleSize = 16 }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)) {
        "Preview GIF has no decodable image"
    }
    bitmap.recycle()
}

internal fun prepareSubmissionPreview(context: Context, source: File): File {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, options)
    require(options.outWidth > 0 && options.outHeight > 0)
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > SubmissionPreviewMaxEdge) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val bitmap = checkNotNull(BitmapFactory.decodeFile(source.path, options))
    try {
        val buffer = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        check(bitmap.compress(Bitmap.CompressFormat.WEBP, 85, buffer))
        require(buffer.size() in 1..SubmissionPreviewLimit)
        return writeSubmissionPreview(context, "webp", buffer.toByteArray())
    } finally {
        bitmap.recycle()
    }
}

internal fun writeSubmissionPreview(context: Context, extension: String, bytes: ByteArray): File {
    val folder = File(context.filesDir, "theme-submission-imports")
    check(folder.isDirectory || folder.mkdirs() || folder.isDirectory)
    val file = AtomicFile(File(folder, "${UUID.randomUUID()}.$extension"))
    writeThemeFile(file, bytes)
    return file.baseFile
}

internal fun submissionPreviewUris(previews: JSONObject?): Set<String> =
    previews?.keys()?.asSequence()?.mapNotNull { previews.opt(it) as? String }?.toSet().orEmpty()

internal fun draftPreviewUris(draft: String?): Set<String> =
    draft?.let { runCatching { submissionPreviewUris(JSONObject(it).optJSONObject("previews")) }.getOrNull() }.orEmpty()

internal class ThemeSubmissionCleanup : ViewModel() {
    var onExit: (() -> Unit)? = null

    override fun onCleared() {
        onExit?.invoke()
    }
}

private val submissionPreviewCleanup = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

internal fun removeUnusedSubmissionPreviews(
    context: Context,
    drafts: SharedPreferences,
    candidates: Set<String>,
    retained: Set<String> = emptySet(),
) {
    if (candidates.isEmpty()) return
    submissionPreviewCleanup.launch {
        try {
            val protected = (retained + drafts.all.values.flatMap { draftPreviewUris(it as? String) })
                .mapNotNull(::submissionPreviewFile)
            pruneSubmissionPreviewFiles(context.filesDir, candidates.mapNotNull(::submissionPreviewFile), protected)
        } catch (error: java.io.IOException) {
            Timber.tag("ThemeStore").w(error, "Could not clean up unused submission previews")
        }
    }
}

private fun submissionPreviewFile(value: String): File? =
    Uri.parse(value).takeIf { it.scheme == "file" && it.authority.isNullOrEmpty() && it.isAbsolute }
        ?.path?.takeIf { it.startsWith('/') }?.let(::File)

internal fun pruneSubmissionPreviewFiles(filesDir: File, candidates: Iterable<File>, protected: Iterable<File>) {
    val root = filesDir.canonicalFile
    val imports = File(root, "theme-submission-imports")
    val captures = File(root, "theme-submission-previews")
    val protectedPaths = protected.map(File::getCanonicalFile).toSet()
    for (candidate in candidates) {
        val file = candidate.canonicalFile
        val parent = file.parentFile ?: continue
        val managedImport = parent == imports && file.extension in setOf("webp", "gif")
        val managedCapture = parent.parentFile == captures && file.extension == "webp"
        if (file in protectedPaths || !file.isFile || (!managedImport && !managedCapture)) continue
        if (file.delete() && parent.parentFile == captures) {
            val remaining = parent.listFiles()
            if (remaining?.size == 1 && remaining.single().name == "complete") remaining.single().delete()
            parent.delete()
        }
    }
}

@Composable
internal fun submissionPreviewLabel(slot: String): String {
    val scene = slot.removeSuffix("-normal").removeSuffix("-glass")
    val label = stringResource(when (scene.removeSuffix("-light").removeSuffix("-dark")) {
        "player" -> R.string.theme_store_scene_player
        "queue" -> R.string.theme_store_scene_queue
        "lyrics" -> R.string.theme_store_scene_lyrics
        "home" -> R.string.theme_store_scene_home
        "navigation" -> R.string.theme_store_scene_navigation
        "album" -> R.string.theme_store_scene_album
        "artist" -> R.string.theme_store_scene_artist
        "playlist" -> R.string.theme_store_scene_playlist
        "local-playlist" -> R.string.theme_store_scene_local_playlist
        "search" -> R.string.theme_store_scene_search
        "search-albums" -> R.string.theme_store_scene_search_albums
        "search-artists" -> R.string.theme_store_scene_search_artists
        "player-playing" -> R.string.theme_store_scene_player_playing
        "miniplayer-playing" -> R.string.theme_store_scene_miniplayer_playing
        "menu" -> R.string.theme_store_scene_menu
        "dialog" -> R.string.theme_store_scene_dialog
        else -> R.string.theme_store_scene_extra
    })
    val palette = when {
        scene.endsWith("-light") -> stringResource(R.string.settings_theme_light_mode_label)
        scene.endsWith("-dark") -> stringResource(R.string.settings_theme_dark_mode_label)
        else -> return label
    }
    return stringResource(R.string.theme_store_scene_palette_format, label, palette)
}
