package app.n_zik.android.playback.services.automotive.artwork

import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

import app.n_zik.android.R
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.playback.services.artwork.redactedSessionMetadata
import app.n_zik.android.design.theme.configuredApplicationPalette
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.design.styling.DefaultDarkColorPalette

/** Decoration belongs to browser rows only. Playback snapshots keep the original artwork. */
internal object AutoCardArtwork {
    private const val PATH = "auto-card"
    private const val SIDE = 256
    private data class Colors(val background: Int, val icon: Int)
    private data class Tile(val profile: String, @DrawableRes val id: Int, val colors: Colors)
    private val icons = ConcurrentHashMap<Uri, Int>()
    private val tiles = LinkedHashMap<Uri, Tile>(256, 0.75f, true)
    private val images = LruCache<Tile, ByteArray>(64)

    /** Only app-created drawable references may become render requests on the exported provider. */
    fun register(uri: Uri, @DrawableRes id: Int) {
        icons[uri] = id
    }

    fun handles(uri: Uri): Boolean = uri.scheme == "content" && uri.authority == ArtworkContentProvider.AUTHORITY &&
        uri.pathSegments.size == 3 && uri.pathSegments.first() == PATH

    // Browse icons follow the profile theme even while the player changes covers.
    private fun colors(context: Context): Colors {
        val prefs = context.preferences
        val palette = configuredApplicationPalette(
            context, prefs,
            prefs.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic),
            prefs.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark),
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                androidx.compose.ui.graphics.Color(context.getColor(android.R.color.system_accent1_400))
            } else DefaultDarkColorPalette.accent
        }
        val accent = ColorUtils.setAlphaComponent(palette.accent.toArgb(), 255)
        val foreground = listOf(Color.WHITE, palette.onAccent.toArgb(), Color.BLACK)
            .first { ColorUtils.calculateContrast(it, accent) >= 3.0 }
        return Colors(accent, foreground)
    }

    fun decorate(context: Context, profile: String, parent: String, rows: List<MediaItem>): List<MediaItem> {
        if (parent == PlayerServiceModern.ROOT) return rows
        return decorate(context, profile, rows)
    }

    /** Project only at the browser boundary. Never cache a redacted item in the playback queue. */
    fun browserRows(
        context: Context,
        profile: String,
        rows: List<MediaItem>,
        nativeIcons: Boolean = false,
    ): List<MediaItem> {
        if (!MediaVisibility.hidden) return rows
        val safe = rows.map { item ->
            val metadata = item.mediaMetadata
            val icon = metadata.artworkUri?.takeIf { uri ->
                icons.containsKey(uri) || (!nativeIcons && handles(uri) && synchronized(tiles) { tiles[uri]?.profile == profile })
            }
            item.buildUpon().setMediaMetadata(metadata.redactedSessionMetadata(icon)).build()
        }
        // Native tabs and overflow entries are monochrome. Other rows share the fixed profile palette.
        return if (nativeIcons) safe else decorate(context, profile, safe)
    }

    fun browserItem(context: Context, profile: String, item: MediaItem): MediaItem {
        if (!MediaVisibility.hidden) return item
        val native = item.mediaMetadata.artworkUri?.let(icons::containsKey) == true
        return browserRows(context, profile, listOf(item), native).single()
    }

    /** Retained folders can outlive their parent page, including native root icons. */
    fun refreshFolders(context: Context, profile: String, folders: MutableMap<String, MediaItem>) {
        val themed = folders.values.filter { it.mediaMetadata.artworkUri?.let(::handles) == true }
        decorate(context, profile, themed).forEach { folders[it.mediaId] = it }
    }

    private fun decorate(context: Context, profile: String, rows: List<MediaItem>): List<MediaItem> {
        val colors by lazy(LazyThreadSafetyMode.NONE) { colors(context) }
        return rows.map { item ->
            val metadata = item.mediaMetadata
            val uri = metadata.artworkUri
            val fallback = SessionMediaItemMapper.isFallbackArtwork(metadata.artworkData)
            if (metadata.artworkData != null && !fallback) return@map item
            val resource = when {
                fallback || uri == null || uri == Uri.EMPTY -> null
                handles(uri) -> synchronized(tiles) { tiles[uri] }?.takeIf { it.profile == profile }?.id ?: return@map item
                else -> icons[uri] ?: return@map item
            }
            val icon = resource?.takeUnless { it == R.drawable.ic_launcher_box } ?: when (metadata.mediaType) {
                MediaMetadata.MEDIA_TYPE_ARTIST -> R.drawable.artist
                MediaMetadata.MEDIA_TYPE_ALBUM -> R.drawable.album
                MediaMetadata.MEDIA_TYPE_PLAYLIST -> R.drawable.playlist
                else -> R.drawable.musical_notes
            }
            val next = tileUri(context, Tile(profile, icon, colors))
            if (next == uri) return@map item
            item.buildUpon().setMediaMetadata(metadata.buildUpon()
                .setArtworkData(null, null).setArtworkUri(next).build()).build()
        }
    }

    private fun tileUri(context: Context, tile: Tile): Uri = synchronized(tiles) {
        val existing = tiles.entries.firstOrNull { it.value == tile }?.key
        if (existing != null) {
            tiles[existing]
            existing
        } else {
            val uri = Uri.Builder().scheme("content").authority(ArtworkContentProvider.AUTHORITY)
                .appendPath(PATH).appendPath(context.resources.getResourceEntryName(tile.id))
                .appendPath(UUID.randomUUID().toString()).build()
            tiles[uri] = tile
            if (tiles.size > 256) tiles.remove(tiles.keys.first())
            uri
        }
    }

    fun png(context: Context, profile: String, uri: Uri): ByteArray? {
        val tile = synchronized(tiles) { tiles[uri] }?.takeIf { it.profile == profile } ?: return null
        images.get(tile)?.let { return it }
        val icon = context.getDrawable(tile.id)?.mutate() ?: return null
        val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tile.colors.background }
            val size = SIDE.toFloat()
            canvas.drawRoundRect(0f, 0f, size, size, size / 8, size / 8, paint)
            val inset = SIDE / 5
            icon.setTint(tile.colors.icon)
            icon.setBounds(inset, inset, SIDE - inset, SIDE - inset)
            icon.draw(canvas)
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return null
            return output.toByteArray().also { images.put(tile, it) }
        } finally {
            bitmap.recycle()
        }
    }
}
