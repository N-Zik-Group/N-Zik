package app.n_zik.android.integration.widgets

import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.WidgetArtwork
import app.n_zik.android.integration.widgets.appearance.loadWidgetArtworkColors
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.appearance.widgetIconTintArgb
import app.n_zik.android.integration.widgets.appearance.widgetTextArgb

import kotlin.math.roundToInt

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.displayTitle
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.widgets.intents.getLikeIntent
import app.n_zik.android.integration.widgets.intents.getNextIntent
import app.n_zik.android.integration.widgets.intents.getOpenAppIntent
import app.n_zik.android.integration.widgets.intents.getPlayPauseIntent
import app.n_zik.android.integration.widgets.intents.getPreviousIntent
import app.n_zik.android.integration.widgets.intents.getTurntableNextIntent
import app.n_zik.android.integration.widgets.intents.getTurntablePlayPauseIntent
import app.n_zik.android.integration.widgets.intents.getTurntablePreviousIntent
import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playback.WidgetTimingUpdate
import app.n_zik.android.integration.widgets.playback.formatWidgetDuration
import app.n_zik.android.integration.widgets.playback.publishPlaybackWidget
import app.n_zik.android.integration.widgets.playback.setPlaybackDescriptions
import app.n_zik.android.integration.widgets.playback.setWidgetPlaybackTiming
import app.n_zik.android.integration.widgets.playback.widgetHeartIcon
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

/** Keeps the explicit badge while hiding stored metadata markers on every widget layout. */
internal fun widgetDisplayTitle(title: String): String = title.displayTitle().plainLabel

/** Builds music and turntable widgets for each launcher size. */
object NZikWidgetManager {

    /** Publishes the empty state when playback is unavailable. */
    suspend fun updateIdleWidgets(context: Context) {
        updateWidgets(
            context = context,
            title = ContextCompat.getString(context, R.string.widget_not_playing_status),
            artist = ContextCompat.getString(context, R.string.widget_action_tap_to_play),
            artworkBitmap = null,
            isPlaying = false,
            likeState = null,
            duration = 0,
            currentPosition = 0,
            idle = true,
        )
    }

    internal suspend fun updateWidgets(
        context: Context,
        title: String,
        artist: String,
        artworkBitmap: Bitmap?,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long = 0,
        currentPosition: Long = 0,
        artworkUri: String? = null,
        playback: WidgetPlaybackSnapshot = WidgetPlaybackSnapshot(duration, currentPosition, SystemClock.elapsedRealtime(), isPlaying),
        timingUpdates: MutableList<WidgetTimingUpdate>? = null,
        idle: Boolean = false,
    ) {
        if (!withContext(NzikDispatchers.DATA) { WidgetAppearance.hasWidgets(context) }) return
        val (albumArt, snapshot) = withContext(NzikDispatchers.MEDIA) {
            val appWidgetManager = AppWidgetManager.getInstance(context)

            val snapshot = loadWidgetArtworkColors(context, artworkUri, artworkBitmap)
            val palette = widgetArtworkPalette(context, snapshot)

            // Bound bitmap size to stay below the RemoteViews transaction limit.
            val albumArt: Bitmap? = artworkBitmap?.let {
                if (it.width > 300 || it.height > 300) {
                    val size = maxOf(it.width, it.height)
                    val scale = 300f / size
                    Bitmap.createScaledBitmap(it,
                        (it.width * scale).roundToInt().coerceAtLeast(1),
                        (it.height * scale).roundToInt().coerceAtLeast(1), true)
                } else {
                    it
                }
            }

            val componentName = ComponentName(context, MusicWidgetReceiver::class.java)
            val widgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (widgetIds.isNotEmpty()) {
                widgetIds.forEach { widgetId ->
                    val options = appWidgetManager.getAppWidgetOptions(widgetId)
                    appWidgetManager.publishPlaybackWidget(widgetId, options, timingUpdates) { sizedOptions -> createRemoteViewsForSize(
                        context,
                        sizedOptions,
                        title,
                        artist,
                        albumArt,
                        isPlaying,
                        likeState,
                        playback.durationMs,
                        playback.positionMs,
                        palette,
                        artworkUri,
                        playback,
                    ) }
                }
            }

            val turntableComponentName = ComponentName(context, TurntableWidgetReceiver::class.java)
            val turntableWidgetIds = appWidgetManager.getAppWidgetIds(turntableComponentName)
            if (turntableWidgetIds.isNotEmpty()) {
                turntableWidgetIds.forEach { widgetId ->
                    val options = appWidgetManager.getAppWidgetOptions(widgetId)
                    appWidgetManager.publishPlaybackWidget(widgetId, options, timingUpdates) { sizedOptions ->
                        createTurntableRemoteViewsForSize(context, sizedOptions, albumArt, isPlaying,
                            likeState, playback.durationMs, playback.positionMs, palette, artworkUri, playback)
                    }
                }
            }

            albumArt to snapshot
        }

        PlaylistWidgetManager.updateWidgets(
            context = context,
            title = title,
            artist = if (idle) ContextCompat.getString(context, R.string.widget_configuration_choose_item_hint) else artist,
            artworkBitmap = albumArt,
            isPlaying = isPlaying,
            likeState = likeState,
            artworkUri = artworkUri,
            artworkColors = snapshot,
            artworkColorsResolved = true,
            playback = playback,
            timingUpdates = timingUpdates,
        )
    }

    internal suspend fun createRemoteViewsForSize(
        context: Context,
        options: Bundle,
        title: String,
        artist: String,
        albumArt: Bitmap?,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long,
        currentPosition: Long,
        palette: ColorPalette,
        artworkUri: String?,
        playback: WidgetPlaybackSnapshot = WidgetPlaybackSnapshot(duration, currentPosition, SystemClock.elapsedRealtime(), isPlaying),
    ): RemoteViews {
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val fullHeight = maxOf(160f, 112f + 44f * context.resources.configuration.fontScale)

        val views = when {
            minWidth < 180 -> {
                createCompactSquareRemoteViews(context, isPlaying, likeState, palette)
            }
            minHeight < fullHeight -> {
                createCompactWideRemoteViews(context, title, artist, isPlaying, likeState, palette, duration)
            }
            else -> {
                createRemoteViews(context, title, artist, isPlaying, likeState, duration, palette)
            }
        }

        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val isNarrow = minWidth < 340
        val isCompactWide = views.layoutId == R.layout.widget_compact_wide
        val isFullWidget = views.layoutId == R.layout.widget_music_player

        padWidget(context, views, isFullWidget, isCompactWide, minWidth, minHeight)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isFullWidget) {
                resizeFullWidget(views, isNarrow, maxHeight)
            } else if (isCompactWide) {
                resizeWideWidget(context, views, duration, minHeight, isNarrow)
            }
        }

        WidgetAppearance.apply(context, views, options, duration > 0, mapOf(
            R.id.widget_album_art to WidgetArtwork(albumArt, source = artworkUri),
            R.id.widget_compact_album_art to WidgetArtwork(albumArt, source = artworkUri),
            R.id.widget_wide_album_art to WidgetArtwork(albumArt, source = artworkUri),
        ))
        when {
            isFullWidget -> views.setWidgetPlaybackTiming(playback, R.id.widget_chronometer, R.id.widget_progress_fill)
            isCompactWide -> views.setWidgetPlaybackTiming(playback, R.id.widget_wide_chronometer)
        }
        return views
    }

    private fun padWidget(
        context: Context,
        views: RemoteViews,
        isFullWidget: Boolean,
        isCompactWide: Boolean,
        minWidth: Int,
        minHeight: Int,
    ) {
        // Older hosts cannot resize the cover, so recover horizontal room for the transport row.
        if (isFullWidget && minWidth < 242 && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val density = context.resources.displayMetrics.density
            val side = (4 * density).roundToInt()
            val vertical = (16 * density).roundToInt()
            views.setViewPadding(R.id.widget_music_content, side, vertical, side, vertical)
        }
        if (isCompactWide) {
            val density = context.resources.displayMetrics.density
            val verticalPadding = if (minHeight < 56) 0 else 4
            views.setViewPadding(android.R.id.background, (8 * density).toInt(),
                (verticalPadding * density).toInt(), (8 * density).toInt(), (verticalPadding * density).toInt())
            views.setViewVisibility(R.id.widget_wide_artist_name,
                if (minHeight >= 64 * context.resources.configuration.fontScale) View.VISIBLE else View.GONE)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun resizeFullWidget(views: RemoteViews, isNarrow: Boolean, maxHeight: Int) {
        val artSize = when {
            isNarrow -> 56f
            maxHeight >= 280 -> 110f
            maxHeight >= 200 -> 96f
            else -> 80f
        }
        views.setViewLayoutWidth(R.id.widget_album_art_container, artSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_album_art, artSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_album_art, artSize, TypedValue.COMPLEX_UNIT_DIP)

        val smallBtn = if (isNarrow) 30f else 38f
        val playBtn = if (isNarrow) 38f else 48f

        views.setViewLayoutWidth(R.id.widget_prev_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_prev_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_play_pause_container, playBtn, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_play_pause_container, playBtn, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_next_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_next_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun resizeWideWidget(
        context: Context,
        views: RemoteViews,
        duration: Long,
        minHeight: Int,
        isNarrow: Boolean,
    ) {
        // Reserve a separate time row before sizing artwork and controls.
        val timeHeight = if (duration > 0) 14f * context.resources.configuration.fontScale else 0f
        val verticalPadding = if (minHeight < 56) 0f else 8f
        val rowHeight = (minHeight - verticalPadding - timeHeight).coerceAtLeast(16f)
        val artSize = minOf(if (isNarrow) 24f else 48f, rowHeight)
        views.setViewLayoutWidth(R.id.widget_wide_album_art, artSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_wide_album_art, artSize, TypedValue.COMPLEX_UNIT_DIP)

        val btnSize = minOf(if (isNarrow) 24f else 32f, rowHeight)
        val playSize = minOf(if (isNarrow) 24f else 36f, rowHeight)

        views.setViewLayoutWidth(R.id.widget_wide_like_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_wide_like_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_wide_prev_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_wide_prev_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_wide_play_container, playSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_wide_play_container, playSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutWidth(R.id.widget_wide_next_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_wide_next_container, btnSize, TypedValue.COMPLEX_UNIT_DIP)
    }

    private fun createRemoteViews(
        context: Context,
        title: String,
        artist: String,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long = 0,
        palette: ColorPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_music_player)
        views.setPlaybackDescriptions(
            context,
            R.id.widget_album_art,
            R.id.widget_prev_icon,
            R.id.widget_play_pause,
            R.id.widget_next_icon,
            R.id.widget_like_button,
        )

        views.setTextViewText(R.id.widget_song_title, widgetDisplayTitle(title))
        views.setTextViewText(R.id.widget_artist_name, cleanPrefix(artist))

        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        views.setImageViewResource(R.id.widget_play_pause, playPauseIcon)

        val likeIcon = widgetHeartIcon(likeState)
        views.setImageViewResource(R.id.widget_like_button, likeIcon)

        if (duration > 0) {
            views.setViewVisibility(R.id.widget_chronometer, View.VISIBLE)
            views.setViewVisibility(R.id.widget_total_duration, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_track, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_fill, View.VISIBLE)
            views.setTextViewText(R.id.widget_total_duration, " / ${formatWidgetDuration(duration)}")
        } else {
            views.setViewVisibility(R.id.widget_chronometer, View.GONE)
            views.setViewVisibility(R.id.widget_total_duration, View.GONE)
            views.setViewVisibility(R.id.widget_progress_track, View.GONE)
            views.setViewVisibility(R.id.widget_progress_fill, View.GONE)
        }

        views.setOnClickPendingIntent(R.id.widget_album_art, getOpenAppIntent(context))
        views.setOnClickPendingIntent(R.id.widget_play_pause_container, getPlayPauseIntent(context))
        views.setOnClickPendingIntent(R.id.widget_like_button, getLikeIntent(context))
        views.setOnClickPendingIntent(R.id.widget_prev_container, getPreviousIntent(context))
        views.setOnClickPendingIntent(R.id.widget_next_container, getNextIntent(context))

        applyWidgetTheme(views, palette)

        return views
    }

    private fun createCompactSquareRemoteViews(
        context: Context,
        isPlaying: Boolean,
        likeState: Boolean?,
        palette: ColorPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_square)
        views.setPlaybackDescriptions(
            context,
            R.id.widget_compact_album_art,
            R.id.widget_compact_prev_icon,
            R.id.widget_compact_play_pause,
            R.id.widget_compact_next_icon,
            R.id.widget_compact_like_button,
        )

        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause_low else R.drawable.ic_widget_play_low
        views.setImageViewResource(R.id.widget_compact_play_pause, playPauseIcon)
        views.setImageViewResource(R.id.widget_compact_like_button, widgetHeartIcon(likeState))

        views.setOnClickPendingIntent(R.id.widget_compact_album_art, getOpenAppIntent(context))
        views.setOnClickPendingIntent(R.id.widget_compact_play_container, getPlayPauseIntent(context))
        views.setOnClickPendingIntent(R.id.widget_compact_like_button, getLikeIntent(context))
        views.setOnClickPendingIntent(R.id.widget_compact_prev_container, getPreviousIntent(context))
        views.setOnClickPendingIntent(R.id.widget_compact_next_container, getNextIntent(context))

        applyWidgetTheme(views, palette)

        return views
    }

    private fun createCompactWideRemoteViews(
        context: Context,
        title: String,
        artist: String,
        isPlaying: Boolean,
        likeState: Boolean?,
        palette: ColorPalette,
        duration: Long,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_wide)
        views.setPlaybackDescriptions(
            context,
            R.id.widget_wide_album_art,
            R.id.widget_wide_prev_icon,
            R.id.widget_wide_play_pause,
            R.id.widget_wide_next_icon,
            R.id.widget_wide_like_button,
        )

        views.setTextViewText(R.id.widget_wide_song_title, widgetDisplayTitle(title))
        views.setTextViewText(R.id.widget_wide_artist_name, cleanPrefix(artist))
        views.setViewVisibility(R.id.widget_wide_time, if (duration > 0) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.widget_wide_total_duration, " / ${formatWidgetDuration(duration.coerceAtLeast(0))}")

        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause_low else R.drawable.ic_widget_play_low
        views.setImageViewResource(R.id.widget_wide_play_pause, playPauseIcon)

        val likeIcon = widgetHeartIcon(likeState)
        views.setImageViewResource(R.id.widget_wide_like_button, likeIcon)

        views.setOnClickPendingIntent(R.id.widget_wide_album_art, getOpenAppIntent(context))
        views.setOnClickPendingIntent(R.id.widget_wide_play_container, getPlayPauseIntent(context))
        views.setOnClickPendingIntent(R.id.widget_wide_like_button, getLikeIntent(context))
        views.setOnClickPendingIntent(R.id.widget_wide_prev_container, getPreviousIntent(context))
        views.setOnClickPendingIntent(R.id.widget_wide_next_container, getNextIntent(context))

        applyWidgetTheme(views, palette)

        return views
    }

    internal suspend fun createTurntableRemoteViewsForSize(
        context: Context,
        options: Bundle,
        albumArt: Bitmap?,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long,
        currentPosition: Long,
        palette: ColorPalette,
        artworkUri: String?,
        playback: WidgetPlaybackSnapshot = WidgetPlaybackSnapshot(duration, currentPosition, SystemClock.elapsedRealtime(), isPlaying),
    ): RemoteViews {
        val views = createTurntableRemoteViews(context, isPlaying, likeState, duration, palette)
        val density = context.resources.displayMetrics.density
        val width = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110) * density).roundToInt()
        val height = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110) * density).roundToInt()
        val horizontalExcess = (width - height).coerceAtLeast(0)
        val verticalExcess = (height - width).coerceAtLeast(0)
        val padding = (4 * density).roundToInt()
        // Keep the existing controls anchored to the record's square, even in rectangular launcher cells.
        views.setViewPadding(android.R.id.background,
            padding + horizontalExcess / 2, padding + verticalExcess / 2,
            padding + horizontalExcess - horizontalExcess / 2,
            padding + verticalExcess - verticalExcess / 2)
        WidgetAppearance.apply(context, views, options, duration > 0,
            mapOf(R.id.widget_turntable_album_art to WidgetArtwork(albumArt, source = artworkUri)))
        views.setWidgetPlaybackTiming(playback, R.id.widget_turntable_chronometer)
        return views
    }

    private fun createTurntableRemoteViews(
        context: Context,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long = 0,
        palette: ColorPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_turntable)
        views.setPlaybackDescriptions(
            context,
            R.id.widget_turntable_album_art,
            R.id.widget_turntable_prev_button,
            R.id.widget_turntable_play_pause,
            R.id.widget_turntable_next_button,
            R.id.widget_turntable_like_button,
        )

        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause_secondary else R.drawable.ic_widget_play_secondary
        views.setImageViewResource(R.id.widget_turntable_play_pause, playPauseIcon)

        val likeIcon = widgetHeartIcon(likeState)
        views.setImageViewResource(R.id.widget_turntable_like_button, likeIcon)

        if (duration > 0) {
            views.setViewVisibility(R.id.widget_turntable_chronometer, View.VISIBLE)
            views.setViewVisibility(R.id.widget_turntable_total_duration, View.VISIBLE)
            views.setTextViewText(R.id.widget_turntable_total_duration, formatWidgetDuration(duration))
        } else {
            views.setViewVisibility(R.id.widget_turntable_chronometer, View.GONE)
            views.setViewVisibility(R.id.widget_turntable_total_duration, View.GONE)
        }

        views.setOnClickPendingIntent(R.id.widget_turntable_album_art, getOpenAppIntent(context))
        views.setOnClickPendingIntent(R.id.widget_turntable_play_container, getTurntablePlayPauseIntent(context))
        views.setOnClickPendingIntent(R.id.widget_turntable_prev_button, getTurntablePreviousIntent(context))
        views.setOnClickPendingIntent(R.id.widget_turntable_next_button, getTurntableNextIntent(context))
        views.setOnClickPendingIntent(R.id.widget_turntable_like_button, getLikeIntent(context))

        applyWidgetTheme(views, palette)

        return views
    }

    private fun applyWidgetTheme(views: RemoteViews, palette: ColorPalette) {
        val bgArgb = palette.background1.toArgb()
        val accentArgb = palette.accent.toArgb()

        val iconTintArgb = widgetIconTintArgb(palette)
        val textArgb = widgetTextArgb(palette)

        views.setTextColor(R.id.widget_song_title, textArgb)
        views.setTextColor(R.id.widget_artist_name, textArgb)
        views.setTextColor(R.id.widget_chronometer, textArgb)
        views.setTextColor(R.id.widget_total_duration, textArgb)
        views.setTextColor(R.id.widget_wide_song_title, textArgb)
        views.setTextColor(R.id.widget_wide_artist_name, textArgb)
        views.setTextColor(R.id.widget_wide_chronometer, textArgb)
        views.setTextColor(R.id.widget_wide_total_duration, textArgb)
        views.setTextColor(R.id.widget_turntable_chronometer, textArgb)
        views.setTextColor(R.id.widget_turntable_total_duration, textArgb)

        views.setInt(R.id.widget_bg_image, "setColorFilter", bgArgb)
        views.setInt(R.id.widget_play_pause_bg_image, "setColorFilter", accentArgb)
        views.setInt(R.id.widget_like_button_bg_image, "setColorFilter", accentArgb)
        views.setInt(R.id.widget_progress_track, "setColorFilter", palette.background2.toArgb())
        views.setInt(R.id.widget_progress_fill, "setColorFilter", accentArgb)

        views.setInt(R.id.widget_compact_bg_image, "setColorFilter", bgArgb)
        views.setInt(R.id.widget_compact_play_pill_bg, "setColorFilter", accentArgb)
        views.setInt(R.id.widget_compact_like_button_bg, "setColorFilter", accentArgb)

        views.setInt(R.id.widget_wide_bg_image, "setColorFilter", bgArgb)
        views.setInt(R.id.widget_wide_play_pause_bg, "setColorFilter", accentArgb)
        views.setInt(R.id.widget_wide_like_button_bg, "setColorFilter", accentArgb)

        views.setInt(R.id.widget_turntable_nav_bg_image, "setColorFilter", bgArgb)
        views.setInt(R.id.widget_turntable_play_bg_image, "setColorFilter", accentArgb)
        views.setInt(R.id.widget_turntable_like_bg_image, "setColorFilter", accentArgb)

        views.setInt(R.id.widget_play_pause, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_like_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_prev_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_next_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_compact_play_pause, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_compact_like_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_compact_prev_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_compact_next_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_wide_play_pause, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_wide_like_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_wide_prev_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_wide_next_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_turntable_play_pause, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_turntable_like_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_turntable_prev_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_turntable_next_button, "setColorFilter", iconTintArgb)
    }
}
