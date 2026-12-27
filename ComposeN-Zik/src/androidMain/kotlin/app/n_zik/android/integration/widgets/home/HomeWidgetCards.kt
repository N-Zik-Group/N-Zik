package app.n_zik.android.integration.widgets.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.integration.widgets.appearance.widgetLikedIcon
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.shortcutIcon
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.app.intents.widgets.homeWidgetIntent
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.artwork.AutoPlaylistArtwork
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager.QuickPick

private const val CARD_SIZE = 160

internal suspend fun widgetPlaylistCover(context: Context, profile: String, shortcut: HomeShortcut): Bitmap? {
    if (MediaVisibility.hidden) return null
    if (shortcut.type != "playlist" && shortcut.type != "rewindPlaylist") return null
    val id = shortcut.id.toLongOrNull() ?: return null
    val owner = profileStorageIdentity(context, profile) ?: return null
    if (profile != getActiveProfile(context)) return null
    val uri = AutoPlaylistArtwork.uri(context, Database, id) ?: return null
    if (profile != getActiveProfile(context)) return null
    if (AutoPlaylistArtwork.handles(uri)) {
        val bytes = AutoPlaylistArtwork.load(context, owner, uri) ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 2 })
    }
    val source = ArtworkContentProvider.registeredSourceFile(context, profile, uri)?.absolutePath
        ?: ArtworkContentProvider.retainedRemoteSource(uri, profile) ?: return null
    return ImageCacheFactory.loadBitmap(source, requestSize = CARD_SIZE, profile = profile)
}

internal suspend fun widgetCards(
    context: Context,
    profile: String,
    shortcuts: List<HomeShortcut>,
    accent: Int,
): List<QuickPick> = coroutineScope {
    val visibility = MediaVisibility.current
    shortcuts.map { shortcut ->
        async {
            val artwork = if (visibility.hidden) null else try {
                withTimeoutOrNull(2500) {
                    withTimeoutOrNull(1800) { widgetPlaylistCover(context, profile, shortcut) }
                        ?: shortcut.artwork?.takeIf { it.isNotBlank() }?.let { source ->
                            ImageCacheFactory.loadBitmap(source, requestSize = CARD_SIZE, profile = profile)
                        }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("HomeWidget").w("Artwork unavailable (%s)", error.javaClass.simpleName)
                null
            }
            if (profile != getActiveProfile(context)) return@async null
            QuickPick(
                shortcut.title,
                artwork?.takeIf { visibility.permitsMedia() } ?: widgetIcon(context, shortcut.type, accent),
                homeWidgetIntent(context, shortcut),
                shortcut.type == "artist",
                shortcut.artwork?.takeIf { visibility.permitsMedia() },
            )
        }
    }.awaitAll().filterNotNull()
}

internal fun widgetIcon(context: Context, type: String, accent: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(CARD_SIZE, CARD_SIZE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(accent)
    val icon = when (type) {
        "favorites" -> context.widgetLikedIcon()
        "downloaded" -> R.drawable.downloaded
        "quickPick" -> shortcutIcon("track")
        else -> shortcutIcon(type)
    }
    context.getDrawable(icon)?.mutate()?.apply {
        setTint(Color.WHITE)
        val inset = CARD_SIZE / 4
        setBounds(inset, inset, CARD_SIZE - inset, CARD_SIZE - inset)
        draw(canvas)
    }
    return bitmap
}
