package app.n_zik.android.integration.widgets.home

import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.WidgetArtwork
import app.n_zik.android.integration.widgets.appearance.WidgetRoundness
import app.n_zik.android.integration.widgets.appearance.widgetIconTintArgb
import app.n_zik.android.integration.widgets.appearance.widgetSecondaryTextArgb
import app.n_zik.android.integration.widgets.appearance.widgetTextArgb

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.core.coil.artwork.displayArtworkSource
import app.n_zik.android.core.coil.painter.isVideoArtwork
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager.QuickPick
import app.n_zik.android.integration.widgets.intents.getOpenAppIntent
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager
import app.n_zik.android.integration.widgets.widgetDisplayTitle

internal const val MAX_WIDGET_SONGS = 12

internal data class HomeWidgetItem(
    val title: String,
    val artist: String?,
    val artwork: Bitmap,
    val intent: PendingIntent,
)

internal data class HomeWidgetGrid(val columns: Int, val rows: Int, val compact: Boolean)

internal fun homeWidgetGrid(width: Int, height: Int, songs: Boolean, fontScale: Float): HomeWidgetGrid {
    val rowHeight = if (songs) maxOf(60, 6 + (40 * fontScale).toInt()) else maxOf(64, (46 + 18 * fontScale).toInt())
    val columns = if (songs) 1 else ((width - 20) / 52).coerceIn(2, 4)
    val playerHeight = 62 + (40 * fontScale).toInt()
    val content = height - playerHeight - 16
    val header = maxOf(22, (22 * fontScale).toInt())
    val maxRows = if (songs) MAX_WIDGET_SONGS else (QUICK_ACCESS_SIZE + columns - 1) / columns
    val rows = ((content - header) / rowHeight).coerceIn(1, maxRows)
    return HomeWidgetGrid(columns, rows, content - header - rows * rowHeight < 16 || height < 280)
}

internal suspend fun prepareHomeWidgetItems(
    context: Context,
    cards: List<QuickPick>,
    artists: List<String>?,
): List<HomeWidgetItem> = withContext(NzikDispatchers.MEDIA) {
    val roundness = WidgetRoundness.read(context)
    val density = context.resources.displayMetrics.density
    val cropVideo = context.preferences.getBoolean(cropVideoThumbnailsKey, true)
    val size = ((if (artists == null) 64 else 54) * density).toInt().coerceIn(1, 160)
    cards.mapIndexed { index, card ->
        val radius = roundness.radius(size.toFloat(), size.toFloat(), density, true, card.isArtist)
        val crop = card.isArtist || !isVideoArtwork(displayArtworkSource(card.artworkSource)) || cropVideo
        HomeWidgetItem(
            widgetDisplayTitle(card.title),
            artists?.getOrNull(index),
            WidgetAppearance.artworkBitmap(context, card.artworkBitmap, size, size, radius, crop),
            card.targetIntent,
        )
    }
}

internal suspend fun homeWidgetViews(
    context: Context,
    options: Bundle,
    palette: ColorPalette,
    items: List<HomeWidgetItem>,
    songs: Boolean,
    player: PlaylistWidgetManager.WidgetState,
): RemoteViews {
    val grid = homeWidgetGrid(
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200),
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200),
        songs,
        context.resources.configuration.fontScale,
    )
    val title = if (songs) R.string.recommendations_quick_picks_title else R.string.recommendations_quick_access
    val views = RemoteViews(context.packageName, R.layout.widget_home)
    PlaylistWidgetManager.bindPlayer(
        context, views, options, player.title, player.artist, player.playback.isPlaying,
        player.likeState, player.playback.durationMs, palette, player.playback,
    )
    views.setViewVisibility(R.id.widget_home_title, View.VISIBLE)
    views.setTextViewText(R.id.widget_home_title, ContextCompat.getString(context, title))
    views.setTextColor(R.id.widget_home_title, widgetTextArgb(palette))
    val density = context.resources.displayMetrics.density
    val horizontal = (6 * density).toInt()
    val vertical = if (grid.compact) 0 else (5 * density).toInt()
    views.setViewPadding(R.id.widget_home_title, horizontal, vertical, horizontal, vertical)
    views.setViewVisibility(R.id.widget_home_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
    views.setTextViewText(R.id.widget_home_empty, ContextCompat.getString(context, R.string.widget_home_empty))
    views.setTextColor(R.id.widget_home_empty, widgetTextArgb(palette))
    views.setOnClickPendingIntent(android.R.id.background, getOpenAppIntent(context))
    views.removeAllViews(R.id.widget_home_rows)
    val visible = items.take(grid.rows * grid.columns)
    if (songs) {
        visible.forEach { views.addView(R.id.widget_home_rows, it.views(context, palette, true)) }
    } else {
        visible.chunked(grid.columns).forEach { group ->
            val row = RemoteViews(context.packageName, R.layout.widget_home_row)
            group.forEach { row.addView(R.id.widget_home_row, it.views(context, palette, false)) }
            views.addView(R.id.widget_home_rows, row)
        }
    }
    WidgetAppearance.apply(
        context, views, options, durationVisible = player.playback.durationMs > 0,
        artwork = mapOf(R.id.widget_playlist_album_art to WidgetArtwork(player.artworkBitmap, source = player.artworkUri)),
    )
    return views
}

private fun HomeWidgetItem.views(context: Context, palette: ColorPalette, song: Boolean): RemoteViews {
    val layout = if (song) R.layout.widget_home_song else R.layout.widget_home_tile
    return RemoteViews(context.packageName, layout).apply {
        setOnClickPendingIntent(R.id.widget_home_item, intent)
        setImageViewBitmap(R.id.widget_home_art, artwork)
        setTextViewText(R.id.widget_home_name, title)
        setTextColor(R.id.widget_home_name, widgetTextArgb(palette))
        setContentDescription(R.id.widget_home_item, listOfNotNull(title, artist?.takeIf { it.isNotBlank() }).joinToString(", "))
        if (song) {
            setInt(R.id.widget_home_play, "setColorFilter", widgetIconTintArgb(palette))
            setTextViewText(R.id.widget_home_artist, artist)
            setTextColor(R.id.widget_home_artist, widgetSecondaryTextArgb(palette))
            setViewVisibility(R.id.widget_home_artist, if (artist.isNullOrBlank()) View.GONE else View.VISIBLE)
        }
    }
}
