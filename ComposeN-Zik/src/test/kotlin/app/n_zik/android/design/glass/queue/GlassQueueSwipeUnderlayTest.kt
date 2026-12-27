package app.n_zik.android.design.glass.queue

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.feature.player.components.queue.PlayerQueueRow
import app.n_zik.android.feature.library.songs.components.EmptySongMetadataRule
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.collectionTrackRows
import app.n_zik.android.feature.library.albums.screen.details.rememberAlbumSwipeActions
import app.n_zik.android.feature.library.albums.screen.tracks.albumTrackRows
import app.n_zik.android.feature.library.albums.screen.tracks.trackIcon
import app.n_zik.android.design.swipe.SwipeableContent
import app.n_zik.android.data.database.Database
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.feature.player.screen.queue.QueueListContent
import app.n_zik.android.feature.player.screen.queue.QueueRowActions
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.albumSwipeLeftActionKey
import app.n_zik.android.data.settings.albumSwipeRightActionKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassQueueSwipeUnderlayTest {
    @get:Rule(order = 0) val songMetadata = EmptySongMetadataRule()
    @get:Rule(order = 1) val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `album swipes use their own settings and disable both directions in previews`() {
        context.preferences.edit().clear()
            .putString(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite.name)
            .putString(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext.name)
            .commit()
        lateinit var actions: Pair<AlbumSwipeAction, AlbumSwipeAction>
        lateinit var preview: Pair<AlbumSwipeAction, AlbumSwipeAction>
        compose.setContent {
            actions = rememberAlbumSwipeActions(preview = false)
            preview = rememberAlbumSwipeActions(preview = true)
        }
        compose.runOnIdle {
            assertEquals(AlbumSwipeAction.PlayNext to AlbumSwipeAction.Bookmark, actions)
            assertEquals(R.drawable.bookmark_slash, actions.second.trackIcon(R.drawable.bookmark_slash))
            assertEquals(AlbumSwipeAction.NoAction to AlbumSwipeAction.NoAction, preview)
            context.preferences.edit()
                .putString(albumSwipeLeftActionKey, AlbumSwipeAction.Enqueue.name)
                .putString(albumSwipeRightActionKey, AlbumSwipeAction.NoAction.name)
                .commit()
        }
        compose.runOnIdle {
            assertEquals(AlbumSwipeAction.Enqueue to AlbumSwipeAction.NoAction, actions)
            assertEquals(null, actions.second.trackIcon(R.drawable.bookmark))
            assertEquals(PlaylistSwipeAction.Favourite.name, context.preferences.getString(playlistSwipeLeftActionKey, null))
        }
    }

    @Test fun `queue favourite follows the row and hides dislikes when requested`() {
        fun icon(state: Boolean?, showDisliked: Boolean = true) = QueueSwipeAction.Favourite.getStateIcon(
            state, 0, DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, showDisliked,
        )
        assertEquals(R.drawable.heart, icon(true))
        assertEquals(R.drawable.heart_outline, icon(null))
        assertEquals(R.drawable.heart_dislike, icon(false))
        assertEquals(R.drawable.heart_outline, icon(false, showDisliked = false))
    }

    @OptIn(ExperimentalFoundationApi::class)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun `album row dispatches the header bookmark and the swiped track only`() {
        stubRowDependencies()
        context.preferences.edit().clear()
            .putBoolean(disableScrollingTextKey, true)
            .putString(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite.name)
            .putString(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext.name)
            .commit()
        val song = Song("local:track", "Album track", "Artist", "1:00", null)
        val media = MediaItem.Builder().setMediaId(song.id).build()
        val bookmark = mockk<MenuIcon>(relaxed = true)
        every { bookmark.iconId } returns R.drawable.bookmark_outline
        val shuffle = mockk<CollectionSmartShuffle>()
        val actions = mutableListOf<String>()
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
                LocalPlayerServiceBinder provides null,
            ) {
                val nav = rememberNavController()
                val selector = ItemSelector<Song>()
                val (left, right) = rememberAlbumSwipeActions(preview = false)
                LazyColumn(Modifier.size(320.dp, 80.dp).testTag("album.rows")) {
                    albumTrackRows(
                        showTitle = false, initialSongsLoading = false, forceSongPlaceholders = false,
                        trackRows = collectionTrackRows(listOf(IndexedValue(0, song)), emptyList()),
                        sectionTextModifier = Modifier, smartShuffle = shuffle, itemSelector = selector,
                        navController = nav, browseId = "album", albumTitle = { "Album" },
                        thumbnailSizeDp = 48.dp, albumMediaItem = { media }, playbackTracks = { listOf(media) },
                        isLiked = { true }, inPlaylist = { false }, bookmark = bookmark,
                        swipeLeftAction = left, swipeRightAction = right,
                        onPlayNext = { actions += "next:${it.mediaId}" },
                        onEnqueue = { actions += "enqueue:${it.mediaId}" }, onPlay = {},
                    )
                }
            }
        }
        val row = compose.onNodeWithTag("album.rows")
        row.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        row.performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertEquals(listOf("next:local:track"), actions)
            verify(exactly = 1) { bookmark.onShortClick() }
            context.preferences.edit()
                .putString(albumSwipeLeftActionKey, AlbumSwipeAction.Enqueue.name)
                .putString(albumSwipeRightActionKey, AlbumSwipeAction.NoAction.name)
                .commit()
        }
        row.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        row.performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertEquals(listOf("next:local:track", "enqueue:local:track"), actions)
            verify(exactly = 1) { bookmark.onShortClick() }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun `queue row updates the revealed heart without observing likes again`() {
        stubRowDependencies()
        context.preferences.edit().clear().putBoolean(disableScrollingTextKey, true).commit()
        val song = Song("local:queue", "Queue track", "Artist", "1:00", null)
        val window = Timeline.Window().apply {
            uid = "queue"
            mediaItem = MediaItem.Builder().setMediaId(song.id).build()
        }
        val liked = mutableStateOf<Boolean?>(true)
        val row = PlayerQueueRow(window, song, song.title, "Artist")
        val actions = mockk<QueueRowActions>(relaxed = true)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette.copy(accent = Color.Cyan),
                    Typography.fallback, shape, shape, shape),
                LocalPlayerServiceBinder provides null,
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
            ) {
                val list = rememberLazyGridState()
                Box(Modifier.size(320.dp, 240.dp).testTag("queue.rows")) {
                    QueueListContent(
                        lazyGridState = list,
                        reorderableLazyGridState = rememberReorderableLazyGridState(list) { _, _ -> },
                        timelineWindows = listOf(window), rowsOnDisplay = listOf(row), search = Search(list),
                        queueSearchPending = false, forceShimmer = false, placeholderCount = 0,
                        currentMediaId = null, itemSelector = ItemSelector<Any>(), hasReorderSlot = false,
                        showReorderHandle = false, guestLockAlpha = 1f, itemBackground = Color.Black,
                        preview = null, hapticFeedback = LocalHapticFeedback.current, rippleIndication = null,
                        likeState = { liked.value }, isInPlaylist = { false }, downloadState = { 0 },
                        downloadedStateMedia = { DownloadedStateMedia.DOWNLOADED },
                        queueSwipeLeftAction = { QueueSwipeAction.NoAction },
                        queueSwipeRightAction = { QueueSwipeAction.Favourite }, isLoadingRadio = { false },
                        navController = rememberNavController(), rowActions = actions,
                    )
                }
            }
        }
        val panel = compose.onNodeWithTag("queue.rows")
        val y = compose.onNodeWithText(song.title).fetchSemanticsNode().boundsInRoot.center.y -
            panel.fetchSemanticsNode().boundsInRoot.top
        panel.performTouchInput {
            down(Offset(width * .3f, y))
            moveTo(Offset(width * .42f, y), delayMillis = 32)
            moveTo(Offset(width * .53f, y), delayMillis = 32)
        }
        fun glyph(): Set<Pair<Int, Int>> {
            compose.waitForIdle()
            val pixels = panel.captureToImage().toPixelMap()
            return buildSet {
                for (py in 0 until pixels.height) for (px in 0 until pixels.width / 6) {
                    val color = pixels[px, py]
                    if (color.red < .1f && color.green > .8f && color.blue > .8f) add(px to py)
                }
            }
        }
        val filled = glyph()
        compose.runOnIdle { liked.value = null }
        val outline = glyph()
        compose.runOnIdle { liked.value = false }
        val dislike = glyph()
        panel.performTouchInput { cancel() }
        assertTrue(filled.size > outline.size && outline.isNotEmpty())
        assertTrue(dislike.isNotEmpty() && dislike != outline)
        val table = Database.songTable
        verify(exactly = 0) { table.likeState(song.id) }
    }

    private fun stubRowDependencies() {
        songMetadata.stub()
        mockkStatic(::appContext)
        every { appContext() } returns context
    }

    @After fun clearPreferences() {
        unmockkStatic(::appContext)
        context.preferences.edit().clear().commit()
    }

    @OptIn(ExperimentalFoundationApi::class)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun `partially swiped real current row samples underlying swipe film and glyph without its own foreground`() {
        songMetadata.stub()
        context.preferences.edit().clear().putBoolean(disableScrollingTextKey, true).commit()
        val player = mockk<Player>(relaxed = true)
        every { player.currentMediaItem } returns MediaItem.Builder().setMediaId("local:current").build()
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.player } returns player
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        var scene: QueueRowScene? = null
        var underlay: Backdrop? = null
        var swipeCoordinates: LayoutCoordinates? = null
        var actions = 0
        val settings = GlassSettings(enabled = true, source = GlassTintSource.None,
            film = .65f, rim = 0f, blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f,
            areaModes = mapOf(GlassArea.NowPlaying to GlassAreaMode.GlassOnly,
                GlassArea.ActionButtons to GlassAreaMode.GlassOnly))
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val playerSource = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette.copy(accent = Color.Cyan),
                    Typography.fallback, shape, shape, shape),
                LocalPlayerServiceBinder provides binder,
                LocalGlassPreviewSettings provides settings,
                LocalGlassBackdrop provides playerSource,
            ) {
                Column {
                    // The backdrop supplies sample pixels; the visible panel needs the same player fill.
                    GlassQueuePanel(Modifier.size(360.dp, 80.dp).background(Color.Red), settings) {
                        val base = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                        val registry = LocalQueueRowScene.current
                        SideEffect { scene = registry; underlay = base }
                        CompositionLocalProvider(LocalQueueRowBackdrop provides base) {
                            QueueGlassRowObjects(0) {
                                SwipeableContent(
                                    swipeToRightIcon = R.drawable.reorder,
                                    onSwipeToLeft = { actions++ }, onSwipeToRight = { actions++ },
                                    backgroundColor = Color.Transparent,
                                    modifier = Modifier.testTag("queue.swipe")
                                        .onGloballyPositioned { swipeCoordinates = it },
                                ) {
                                    SongItem(Song("local:current", "Current", "Artist", "1:00", null),
                                        modifier = Modifier.testTag("queue.swipe.row"),
                                        showThumbnail = false, isLiked = true, inPlaylist = false,
                                        backgroundColor = Color.Transparent,
                                        thumbnailOverlay = { Box(Modifier.size(48.dp).background(Color.Magenta)) })
                                }
                            }
                        }
                    }
                    Box(Modifier.size(360.dp, 80.dp).testTag("queue.swipe.source").drawBehind {
                        val row = scene?.rows?.firstOrNull { it.material != null }
                        val base = underlay
                        if (row != null && base != null) with(row.source(base)) {
                            @Suppress("UNUSED_VARIABLE") val revision = contentVersion
                            drawBackdrop(this@drawBehind, swipeCoordinates, null)
                        }
                    })
                }
            }
        }
        compose.waitForIdle()
        val initial = compose.onNodeWithTag("queue.swipe.row").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("queue.swipe").performTouchInput {
            down(Offset(width * .4f, center.y))
            moveTo(Offset(width * .5f, center.y), delayMillis = 32)
            moveTo(Offset(width * .58f, center.y), delayMillis = 32)
        }
        compose.mainClock.advanceTimeBy(180)
        compose.waitForIdle()
        val moved = compose.onNodeWithTag("queue.swipe.row").fetchSemanticsNode().boundsInRoot
        val offset = moved.left - initial.left
        assertTrue("Fixture must retain a partially translated actual row: $offset", offset > 8f && offset < initial.width * .25f)
        assertEquals("The held partial swipe must not execute an action", 0, actions)
        val visible = compose.onNodeWithTag("queue.swipe").captureToImage().toPixelMap()
        val source = compose.onNodeWithTag("queue.swipe.source").captureToImage().toPixelMap()
        val y = 10.coerceAtMost(visible.height - 1)
        val exposedX = (offset / 2).toInt().coerceIn(8, visible.width - 1)
        val expectedFilm = visible[exposedX, y]
        assertTrue("Fixture exposes a non-red swipe material", expectedFilm.green > .05f)
        val insideMovingRowX = (offset + 100).toInt().coerceAtMost(source.width - 1)
        val sampledFilm = source[insideMovingRowX, y]
        assertEquals("Row source must include actual swipe film red", expectedFilm.red, sampledFilm.red, .03f)
        assertEquals("Row source must include actual swipe film green", expectedFilm.green, sampledFilm.green, .03f)
        assertEquals("Row source must include actual swipe film blue", expectedFilm.blue, sampledFilm.blue, .03f)
        var cyan = 0
        var magenta = 0
        for (py in 0 until source.height) for (px in 0 until source.width) {
            val color = source[px, py]
            if (color.red < .1f && color.green > .8f && color.blue > .8f) {
                assertTrue("The glyph cannot show through the moving row at $px with offset $offset", px <= offset + 1f)
                cyan++
            }
            if (color.red > .8f && color.green < .1f && color.blue > .8f) magenta++
        }
        assertTrue("The underlying action glyph belongs in the row source", cyan > 0)
        assertEquals("The moving row cannot sample its own artwork", 0, magenta)
        compose.onNodeWithTag("queue.swipe").performTouchInput { cancel() }
    }
}
