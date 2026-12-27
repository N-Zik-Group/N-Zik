package app.n_zik.android.integration.widgets.playlist

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.WidgetArtwork
import app.n_zik.android.integration.widgets.appearance.WidgetBadges
import app.n_zik.android.integration.widgets.appearance.loadWidgetArtworkColors
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.appearance.widgetBadges
import app.n_zik.android.integration.widgets.appearance.widgetIconTintArgb
import app.n_zik.android.integration.widgets.appearance.widgetLikedIcon
import app.n_zik.android.integration.widgets.appearance.widgetSecondaryTextArgb
import app.n_zik.android.integration.widgets.appearance.widgetTextArgb
import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.player.components.artwork.ArtworkColorSnapshot
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.widgetContentRevision
import app.n_zik.android.feature.home.screen.shortcuts.widgetShortcuts
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.integration.widgets.MusicWidgetReceiver
import app.n_zik.android.integration.widgets.PlaylistWidgetReceiver
import app.n_zik.android.integration.widgets.PlaylistWidgetRefreshWorker
import app.n_zik.android.integration.widgets.home.widgetCards
import app.n_zik.android.integration.widgets.intents.getOpenAppIntent
import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playback.WidgetTimingUpdate
import app.n_zik.android.integration.widgets.playback.formatWidgetDuration
import app.n_zik.android.integration.widgets.playback.publishPlaybackWidget
import app.n_zik.android.integration.widgets.playback.setPlaybackDescriptions
import app.n_zik.android.integration.widgets.playback.setWidgetPlaybackTiming
import app.n_zik.android.integration.widgets.playback.widgetHeartIcon
import app.n_zik.android.integration.widgets.publishHomeWidgets
import app.n_zik.android.integration.widgets.widgetDisplayTitle

object PlaylistWidgetManager {

    internal data class QuickPick(
        val title: String,
        val artworkBitmap: Bitmap?,
        val targetIntent: PendingIntent,
        val isArtist: Boolean = false,
        val artworkSource: String? = null,
        val badges: WidgetBadges? = null,
    )

    private data class QuickPickCache(
        val profile: String,
        val accent: Int,
        val heart: Int,
        val selection: List<HomeShortcut>,
        val picks: List<QuickPick>,
        val visibility: MediaVisibilitySnapshot,
    )

    @Volatile private var quickPickCache: QuickPickCache? = null

    internal suspend fun getQuickPicks(context: Context, accentArgb: Int): List<QuickPick> = withContext(NzikDispatchers.DATA) {
        val profile = getActiveProfile(context)
        val visibility = MediaVisibility.current
        val selection = try {
            widgetShortcuts(context, recommendationsOnly = true)
        } catch (_: LibraryStartupException) {
            Timber.tag("PlaylistWidget").w("Library unavailable, deferring recommendations")
            PlaylistWidgetRefreshWorker.schedule(context)
            return@withContext emptyList()
        }
        if (profile != getActiveProfile(context)) return@withContext emptyList()
        val heart = context.widgetLikedIcon()
        val picks = quickPickCache?.takeIf {
            it.visibility === visibility && it.profile == profile && it.accent == accentArgb &&
                it.heart == heart && it.selection === selection
        }?.picks ?: widgetCards(context, profile, selection, accentArgb).also {
            if (profile != getActiveProfile(context) || it.size != selection.size) return@withContext emptyList()
            quickPickCache = QuickPickCache(profile, accentArgb, heart, selection, it, visibility)
        }
        val badges = widgetBadges(context, selection)
        if (profile != getActiveProfile(context)) return@withContext emptyList()
        picks.mapIndexed { index, pick -> pick.copy(badges = badges[index]) }
    }

    @Volatile
    private var lastWidgetState: WidgetState? = null

    /** Refreshes the requested widgets using their current sizes and playback snapshot. */
    internal suspend fun refreshIdleWidgets(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        if (ids.isEmpty()) return
        if (lastWidgetState?.profileId != getActiveProfile(context)) {
            updateIdleWidgets(context)
            return
        }
        ids.forEach { id -> updateIdleWidget(context, id, manager.getAppWidgetOptions(id)) }
    }

    suspend fun updateIdleWidgets(context: Context) {
        updateWidgets(
            context = context,
            title = ContextCompat.getString(context, R.string.widget_not_playing_status),
            artist = ContextCompat.getString(context, R.string.widget_configuration_choose_item_hint),
            artworkBitmap = null,
            isPlaying = false,
            likeState = null,
            duration = 0,
            currentPosition = 0,
        )
    }

    suspend fun updateIdleWidget(
        context: Context,
        appWidgetId: Int,
        options: Bundle,
    ) {
        val visibility = MediaVisibility.current
        val state = lastWidgetState
        if (state == null) {
            updateIdleWidgets(context)
            return
        }
        withContext(NzikDispatchers.MEDIA) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            if (state.profileId != getActiveProfile(context)) {
                updateIdleWidgets(context)
                return@withContext
            }
            val albumArt = state.artworkBitmap
            val palette = widgetArtworkPalette(context, state.artworkColors)
            val revision = widgetContentRevision
            val picks = getQuickPicks(context, palette.accent.toArgb())
            val views = WidgetAppearance.responsive(options) { sizedOptions -> createRemoteViews(
                context = context,
                options = sizedOptions,
                title = state.title,
                artist = state.artist,
                albumArt = albumArt,
                isPlaying = state.playback.isPlaying,
                likeState = state.likeState,
                duration = state.playback.durationMs,
                currentPosition = state.playback.positionMs,
                palette = palette,
                artworkUri = state.artworkUri,
                playback = state.playback,
                preparedPicks = picks,
            ) }
            currentCoroutineContext().ensureActive()
            if (visibility === MediaVisibility.current && revision == widgetContentRevision && state.profileId == getActiveProfile(context)) {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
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
        palette: ColorPalette? = null,
        artworkUri: String? = null,
        artworkColors: ArtworkColorSnapshot? = null,
        artworkColorsResolved: Boolean = false,
        playback: WidgetPlaybackSnapshot =
            WidgetPlaybackSnapshot(duration, currentPosition, SystemClock.elapsedRealtime(), isPlaying),
        timingUpdates: MutableList<WidgetTimingUpdate>? = null,
    ) {
        val visibility = MediaVisibility.current
        val (snapshot, profileId) = withContext(NzikDispatchers.MEDIA) {
            val profile = getActiveProfile(context)
            val source = if (visibility.hidden) null else if (artworkColorsResolved) artworkColors
                else artworkColors ?: loadWidgetArtworkColors(context, artworkUri, artworkBitmap)
            source to profile
        }
        val app = context.applicationContext
        if (profileId != withContext(NzikDispatchers.DATA) { getActiveProfile(app) }) return
        if (visibility !== MediaVisibility.current) return
        lastWidgetState = WidgetState(
            title = title,
            artist = artist,
            artworkBitmap = artworkBitmap?.takeIf { visibility.permitsMedia() },
            likeState = likeState,
            playback = playback,
            artworkColors = snapshot,
            artworkUri = artworkUri?.takeIf { visibility.permitsMedia() },
            profileId = profileId,
        )

        val appWidgetManager = AppWidgetManager.getInstance(context)
        val componentName = ComponentName(context, PlaylistWidgetReceiver::class.java)
        val widgetIds = appWidgetManager.getAppWidgetIds(componentName)
        publishHomeWidgets(context, appWidgetManager, playbackUpdate = true, timingUpdates = timingUpdates)
        if (widgetIds.isEmpty()) return

        withContext(NzikDispatchers.MEDIA) {
            val resolvedPalette = palette ?: widgetArtworkPalette(context, snapshot)
            val revision = widgetContentRevision
            val picks = getQuickPicks(context, resolvedPalette.accent.toArgb())

            widgetIds.forEach { widgetId ->
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                appWidgetManager.publishPlaybackWidget(
                    widgetId, options, timingUpdates,
                    stillCurrent = {
                        visibility === MediaVisibility.current && revision == widgetContentRevision &&
                            profileId == getActiveProfile(app)
                    },
                ) { sizedOptions -> createRemoteViews(
                    context = context,
                    options = sizedOptions,
                    title = title,
                    artist = artist,
                    albumArt = artworkBitmap,
                    isPlaying = isPlaying,
                    likeState = likeState,
                    duration = playback.durationMs,
                    currentPosition = playback.positionMs,
                    palette = resolvedPalette,
                    artworkUri = artworkUri,
                    playback = playback,
                    preparedPicks = picks,
                ) }
            }
        }
    }

    internal suspend fun createRemoteViews(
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
        playback: WidgetPlaybackSnapshot =
            WidgetPlaybackSnapshot(duration, currentPosition, SystemClock.elapsedRealtime(), isPlaying),
        preparedPicks: List<QuickPick>? = null,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_playlist)
        bindPlayer(context, views, options, title, artist, isPlaying, likeState, duration, palette, playback)

        views.setViewVisibility(R.id.widget_playlist_quick_picks_section, View.VISIBLE)
        val widgetMaxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        views.setViewVisibility(R.id.widget_playlist_row_2, if (widgetMaxHeight >= 320) View.VISIBLE else View.GONE)

        val quickPicks = preparedPicks ?: getQuickPicks(context, palette.accent.toArgb())
        val cardIds = listOf(
            R.id.widget_playlist_card_1, R.id.widget_playlist_card_2, R.id.widget_playlist_card_3, R.id.widget_playlist_card_4,
            R.id.widget_playlist_card_5, R.id.widget_playlist_card_6, R.id.widget_playlist_card_7, R.id.widget_playlist_card_8
        )
        val titleIds = listOf(
            R.id.widget_playlist_card_1_title, R.id.widget_playlist_card_2_title, R.id.widget_playlist_card_3_title, R.id.widget_playlist_card_4_title,
            R.id.widget_playlist_card_5_title, R.id.widget_playlist_card_6_title, R.id.widget_playlist_card_7_title, R.id.widget_playlist_card_8_title
        )
        val artIds = listOf(
            R.id.widget_playlist_card_1_art, R.id.widget_playlist_card_2_art, R.id.widget_playlist_card_3_art, R.id.widget_playlist_card_4_art,
            R.id.widget_playlist_card_5_art, R.id.widget_playlist_card_6_art, R.id.widget_playlist_card_7_art, R.id.widget_playlist_card_8_art
        )
        val playIds = listOf(
            R.id.widget_playlist_card_1_play_container, R.id.widget_playlist_card_2_play_container, R.id.widget_playlist_card_3_play_container, R.id.widget_playlist_card_4_play_container,
            R.id.widget_playlist_card_5_play_container, R.id.widget_playlist_card_6_play_container, R.id.widget_playlist_card_7_play_container, R.id.widget_playlist_card_8_play_container
        )

        for (i in 0 until 8) {
            if (i < quickPicks.size) {
                val pick = quickPicks[i]
                views.setViewVisibility(cardIds[i], View.VISIBLE)
                views.setTextViewText(titleIds[i], widgetDisplayTitle(pick.title))
                views.setOnClickPendingIntent(cardIds[i], pick.targetIntent)
                views.setViewVisibility(playIds[i], View.GONE)
            } else {
                views.setViewVisibility(cardIds[i], View.INVISIBLE)
            }
        }

        titleIds.forEach { views.setTextColor(it, widgetTextArgb(palette)) }
        val artwork = mutableMapOf(R.id.widget_playlist_album_art to WidgetArtwork(albumArt, source = artworkUri))
        quickPicks.take(artIds.size).forEachIndexed { index, pick ->
            artwork[artIds[index]] = WidgetArtwork(pick.artworkBitmap, pick.isArtist, pick.artworkSource, pick.badges)
        }
        WidgetAppearance.apply(context, views, options, duration > 0, artwork, badgePalette = palette)
        return views
    }

    internal fun currentPlayer(context: Context, profile: String): WidgetState =
        lastWidgetState?.takeIf { it.profileId == profile } ?: WidgetState(
            ContextCompat.getString(context, R.string.widget_not_playing_status),
            ContextCompat.getString(context, R.string.widget_configuration_choose_item_hint),
            null, null, WidgetPlaybackSnapshot(0, 0, SystemClock.elapsedRealtime(), false),
            profileId = profile,
        )

    internal fun bindPlayer(
        context: Context,
        views: RemoteViews,
        options: Bundle,
        title: String,
        artist: String,
        isPlaying: Boolean,
        likeState: Boolean?,
        duration: Long,
        palette: ColorPalette,
        playback: WidgetPlaybackSnapshot,
    ) {
        views.setPlaybackDescriptions(
            context,
            R.id.widget_playlist_album_art,
            R.id.widget_playlist_prev_icon,
            R.id.widget_playlist_play_pause,
            R.id.widget_playlist_next_icon,
            R.id.widget_playlist_like_button,
        )

        views.setTextViewText(R.id.widget_playlist_song_title, widgetDisplayTitle(title))
        views.setTextViewText(R.id.widget_playlist_artist_name, cleanPrefix(artist))

        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        views.setImageViewResource(R.id.widget_playlist_play_pause, playPauseIcon)
        views.setImageViewResource(
            R.id.widget_playlist_like_button,
            widgetHeartIcon(likeState),
        )

        if (duration > 0) {
            views.setViewVisibility(R.id.widget_playlist_chronometer, View.VISIBLE)
            views.setViewVisibility(R.id.widget_playlist_total_duration, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_track, View.VISIBLE)
            views.setViewVisibility(R.id.widget_playlist_progress_fill, View.VISIBLE)
            views.setTextViewText(R.id.widget_playlist_total_duration, " / ${formatWidgetDuration(duration)}")
        } else {
            views.setViewVisibility(R.id.widget_playlist_chronometer, View.GONE)
            views.setViewVisibility(R.id.widget_playlist_total_duration, View.GONE)
            views.setViewVisibility(R.id.widget_progress_track, View.GONE)
            views.setViewVisibility(R.id.widget_playlist_progress_fill, View.GONE)
        }

        views.setOnClickPendingIntent(R.id.widget_playlist_album_art, getOpenAppIntent(context))
        views.setOnClickPendingIntent(
            R.id.widget_playlist_prev_container,
            getMusicWidgetIntent(context, MusicWidgetReceiver.ACTION_PREVIOUS, 501),
        )
        views.setOnClickPendingIntent(
            R.id.widget_playlist_play_pause_container,
            getMusicWidgetIntent(context, MusicWidgetReceiver.ACTION_PLAY_PAUSE, 502),
        )
        views.setOnClickPendingIntent(
            R.id.widget_playlist_next_container,
            getMusicWidgetIntent(context, MusicWidgetReceiver.ACTION_NEXT, 503),
        )
        views.setOnClickPendingIntent(
            R.id.widget_playlist_like_button,
            getMusicWidgetIntent(context, MusicWidgetReceiver.ACTION_LIKE, 504),
        )

        val widgetMaxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        if (widgetMaxWidth in 1..299 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val smallBtn = 28f
            val playBtn = 36f
            views.setViewLayoutWidth(R.id.widget_playlist_prev_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_playlist_prev_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutWidth(R.id.widget_playlist_play_pause_container, playBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_playlist_play_pause_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutWidth(R.id.widget_playlist_next_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_playlist_next_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutWidth(R.id.widget_playlist_like_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_playlist_like_container, smallBtn, TypedValue.COMPLEX_UNIT_DIP)
        }

        applyWidgetTheme(views, palette)
        views.setWidgetPlaybackTiming(playback, R.id.widget_playlist_chronometer, R.id.widget_playlist_progress_fill)
    }

    private fun getOpenAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            500,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun getMusicWidgetIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal data class WidgetState(
        val title: String,
        val artist: String,
        val artworkBitmap: Bitmap?,
        val likeState: Boolean?,
        val playback: WidgetPlaybackSnapshot,
        val artworkColors: ArtworkColorSnapshot? = null,
        val artworkUri: String? = null,
        val profileId: String? = null,
    )

    private fun applyWidgetTheme(views: RemoteViews, palette: ColorPalette) {
        val bgArgb = palette.background1.toArgb()
        val textPrimaryArgb = widgetTextArgb(palette)
        val textSecondaryArgb = widgetSecondaryTextArgb(palette)
        val iconTintArgb = widgetIconTintArgb(palette)

        views.setInt(R.id.widget_bg_image, "setColorFilter", bgArgb)

        views.setTextColor(R.id.widget_playlist_song_title, textPrimaryArgb)
        views.setTextColor(R.id.widget_playlist_artist_name, textSecondaryArgb)
        views.setTextColor(R.id.widget_playlist_total_duration, textSecondaryArgb)
        views.setTextColor(R.id.widget_playlist_chronometer, textSecondaryArgb)

        views.setInt(R.id.widget_playlist_play_pause_bg_image, "setColorFilter", palette.accent.toArgb())
        views.setInt(R.id.widget_playlist_like_button_bg_image, "setColorFilter", palette.accent.toArgb())

        views.setInt(R.id.widget_progress_track, "setColorFilter", palette.background2.toArgb())
        views.setInt(R.id.widget_playlist_progress_fill, "setColorFilter", palette.accent.toArgb())

        views.setInt(R.id.widget_playlist_play_pause, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_playlist_like_button, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_playlist_prev_icon, "setColorFilter", iconTintArgb)
        views.setInt(R.id.widget_playlist_next_icon, "setColorFilter", iconTintArgb)
    }
}
