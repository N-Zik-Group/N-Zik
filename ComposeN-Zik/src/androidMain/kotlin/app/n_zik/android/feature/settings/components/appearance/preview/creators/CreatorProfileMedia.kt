package app.n_zik.android.feature.settings.components.appearance.preview.creators

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.AtomicFile
import android.util.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorMedia
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

internal suspend fun prepareCreatorSubmission(
    context: Context,
    catalog: ThemeStoreCatalog,
    profile: CreatorProfile?,
    id: Long,
    login: String,
    name: String,
    bio: String,
    avatar: String?,
    banner: String?,
) = withContext(NzikDispatchers.DATA) {
    val files = mutableMapOf<String, ByteArray>()
    suspend fun media(selection: String?, existing: CreatorMedia?, stem: String, fallback: String): CreatorMedia {
        if (selection.isNullOrEmpty() && (selection != null || existing?.source != "custom")) return CreatorMedia(fallback)
        val assetName = "$stem.webp"
        val original: ByteArray
        val limit = 4 * 1024 * 1024
        if (selection == null) {
            val current = requireNotNull(profile)
            val media = requireNotNull(existing)
            val file = catalog.creatorImage(current, media) as? File ?: error("Missing original image")
            original = file.inputStream().use { it.readThemeBytes(limit) }
        } else {
            val source = Uri.parse(selection)
            original = checkNotNull(context.contentResolver.openInputStream(source)).use { it.readThemeBytes(limit) }
        }
        val bytes = if (stem == "profile") creatorWebp(original, 256, 256) else creatorWebp(original, 1100, 500)
        files[assetName] = bytes
        return CreatorMedia("custom", StoreFile(assetName, bytes.sha256()))
    }
    val document = CreatorProfile(1, id, login, name, bio,
        media(avatar, profile?.avatar, "profile", "github"),
        media(banner, profile?.banner, "banner", "generated"),
    )
    val json = Json { prettyPrint = true }
    files["profile.json"] = json.encodeToString(CreatorProfile.serializer(), document).encodeToByteArray()
    files.mapKeys { (name, _) -> "catalog/creators/$id/$name" }
}

@Suppress("DEPRECATION")
private fun creatorWebp(bytes: ByteArray, width: Int, height: Int): ByteArray {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    require(options.outWidth > 0 && options.outHeight > 0)
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > 2200) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    val image = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
    try {
        val cropWidth = minOf(image.width, (image.height.toLong() * width / height).toInt()).coerceAtLeast(1)
        val cropHeight = minOf(image.height, (image.width.toLong() * height / width).toInt()).coerceAtLeast(1)
        val x = (image.width - cropWidth) / 2
        val y = (image.height - cropHeight) / 2
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(output).drawBitmap(image, Rect(x, y, x + cropWidth, y + cropHeight),
                Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            return ByteArrayOutputStream().use { buffer ->
                check(output.compress(Bitmap.CompressFormat.WEBP, 78, buffer))
                buffer.toByteArray()
            }
        } finally {
            output.recycle()
        }
    } finally {
        image.recycle()
    }
}

internal suspend fun creatorEditorImage(catalog: ThemeStoreCatalog, profile: CreatorProfile, media: CreatorMedia): Any? =
    try {
        catalog.creatorImage(profile, media)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

internal fun persistCreatorImage(context: Context, id: Long, image: File, size: Size): String {
    val source = image.inputStream().use { it.readThemeBytes(32 * 1024 * 1024) }
    val bytes = creatorWebp(source, size.width, size.height)
    val folder = context.filesDir.resolve("theme-creator-drafts/$id")
    check(folder.isDirectory || folder.mkdirs() || folder.isDirectory)
    val file = AtomicFile(folder.resolve("${UUID.randomUUID()}.webp"))
    writeThemeFile(file, bytes)
    return Uri.fromFile(file.baseFile).toString()
}

internal fun creatorDraftImages(raw: String?): Set<String> {
    val draft = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptySet()
    return listOf("avatar", "banner").map { draft.optString(it) }.filter(String::isNotEmpty).toSet()
}

internal fun pruneCreatorDraftImages(filesDir: File, id: Long, candidates: Set<String>) {
    val folder = filesDir.canonicalFile.resolve("theme-creator-drafts/$id")
    for (candidate in candidates) {
        val uri = Uri.parse(candidate)
        if (uri.scheme != "file" || !uri.authority.isNullOrEmpty()) continue
        val file = uri.path?.let(::File)?.canonicalFile ?: continue
        if (file.parentFile == folder && file.extension == "webp") file.delete()
    }
}
