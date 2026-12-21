package app.n_zik.android.feature.player.components.layout

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.player.components.artwork.PlayerCarouselCover
import app.n_zik.android.feature.player.components.artwork.playerCarouselGeometry
import app.n_zik.android.feature.player.components.slide.playerThumbnailCover
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.integration.audiobar.utils.WaveformExtractor
import app.n_zik.android.integration.audiobar.utils.WaveformResult
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.thumbnailTypeKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w500dp-h1100dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class)
class PlayerPortraitArtworkLayoutTest {

    private val playerPortraitArtworkBudgetScenarios by lazy {
        PlayerPortraitArtworkBudgetScenarios(compose, preferences, player, binder, playerPortraitArtworkMeasurements, ::setPlayingItem, ::cachedArtwork)
    }
    private val playerPortraitArtworkMeasurements by lazy { PlayerPortraitArtworkMeasurements(compose) }

    @get:Rule val compose = createComposeRule()
    @get:Rule val files = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val preferences get() = context.preferences
    private val player = mockk<Player>(relaxed = true)
    private val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
    private lateinit var loader: ImageLoader
    private lateinit var artworkCache: MemoryCache

    @Before fun setup() {
        preferences.edit().clear().putBoolean("buttonzoomout", false).commit()
        every { binder.player } returns player
        val cache = mockk<Cache>(relaxed = true)
        every { binder.downloadCache } returns cache
        every { binder.cache } returns cache
        every { binder.service.currentSongStateDownload } returns MutableStateFlow(Download.STATE_STOPPED)
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        val songs = mockk<SongTable>()
        val formats = mockk<FormatTable>()
        every { songs.isLiked(any()) } returns flowOf(false)
        every { songs.likeState(any()) } returns flowOf(null)
        every { songs.findById(any()) } returns flowOf(null)
        every { formats.findBySongId(any()) } returns flowOf(null)
        mockkObject(Database, WaveformExtractor)
        every { Database.songTable } returns songs
        every { Database.formatTable } returns formats
        coEvery { WaveformExtractor.getOrExtractWaveform(any(), any(), any()) } returns
            WaveformResult.Success(List(150) { 50 })
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        artworkCache = MemoryCache.Builder().maxSizeBytes(1_048_576L).build()
        loader = ImageLoader.Builder(context).diskCache(null).memoryCache(artworkCache).build()
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.LOADER } returns loader
        every { ImageCacheFactory.generateCacheKeySync(any(), any()) } returns "local-artwork-fixture"
        every { ImageCacheFactory.getDownloadDecision(any()) } returns
            ImageCacheFactory.DownloadDecision(false, ImageCacheFactory.NetworkQuality.HIGH)
    }

    @Test fun `real Essential and Modern covers respect full width preference and tiny portrait slots`() {
        val artworkUri = cachedArtwork("small-slot-cover.png")
        val item = MediaItem.Builder().setMediaId("small-slot-cover")
            .setMediaMetadata(MediaMetadata.Builder().setArtworkUri(artworkUri).build()).build()
        setPlayingItem(item)
        preferences.edit().putString(thumbnailTypeKey, ThumbnailType.Modern.name).commit()
        val type = mutableStateOf(PlayerType.Essential)
        val slotHeight = mutableStateOf(464.dp)
        val preference = mutableStateOf(100f)
        compose.setContent { PortraitArtworkAppearance {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder) {
                Box(Modifier.requiredSize(448.dp, 500.dp).testTag("small.viewport"), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.fillMaxWidth().height(slotHeight.value), contentAlignment = Alignment.Center) {
                        val padding = playerThumbnailPadding(preference.value)
                        if (type.value == PlayerType.Essential) {
                            PlayerPortraitThumbnailFrame(true, 16.dp, padding) { RealPortraitThumbnail(preference.value) }
                        } else {
                            val state = rememberPagerState { 1 }
                            val geometry = playerCarouselGeometry(maxWidth, maxHeight, padding, 10.dp, false)
                            if (geometry.pageSize > geometry.coverPadding * 2) {
                                VerticalPager(state = state, pageSize = PageSize.Fixed(geometry.pageSize),
                                    contentPadding = PaddingValues(vertical = (maxHeight - geometry.pageSize) / 2),
                                    modifier = Modifier.fillMaxSize()) { page ->
                                    val painter = ImageCacheFactory.Painter(item.mediaMetadata.artworkUri.toString())
                                    PlayerCarouselCover(page, 0, item, item.mediaId, false, true, false, true,
                                        false, {}, { 246_000L }, true, false,
                                        modifier = Modifier.playerThumbnailCover(state, page, geometry.coverPadding,
                                            false, false, .9f, thumbnailType = ThumbnailType.Modern,
                                            showCoverThumbnailAnimation = false, onTap = {}, onLongClick = {})) {
                                        Image(painter, "", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } }
        compose.waitUntil(10_000) { playerPortraitArtworkMeasurements.paintedCoverSize("small.viewport").first > 0 }
        for (playerType in listOf(PlayerType.Essential, PlayerType.Modern)) {
            compose.runOnIdle { type.value = playerType; slotHeight.value = 464.dp; preference.value = 100f }
            compose.waitUntil(10_000) { playerPortraitArtworkMeasurements.paintedCoverSize("small.viewport").first > 0 }
            for (height in listOf(464.dp, 448.dp, 148.dp, 60.dp, 32.dp, 31.dp, 30.dp, 17.dp, 16.dp, 0.dp)) {
                for (size in listOf(100f, 90f, 100f)) {
                    compose.runOnIdle { type.value = playerType; slotHeight.value = height; preference.value = size }
                    val decoration = if (playerType == PlayerType.Essential) 16.dp else 0.dp
                    val expected = (minOf(448.dp, (height - decoration).coerceAtLeast(0.dp)) -
                        playerThumbnailPadding(size) * 2 - if (playerType == PlayerType.Modern) 20.dp else 0.dp).coerceAtLeast(0.dp)
                    val expectedPx = with(compose.density) { expected.toPx() }
                    // A zero-size slot removes the painter. Wait for its first frame on re-entry,
                    // without waiting for a particular width or changing the pixel tolerance.
                    if (expectedPx > 2f) {
                        compose.waitUntil(10_000) {
                            playerPortraitArtworkMeasurements.paintedCoverSize("small.viewport").first > 0
                        }
                    }
                    val painted = playerPortraitArtworkMeasurements.paintedCoverSize("small.viewport")
                    val label = "type=$playerType height=$height size=$size"
                    assertEquals("Actual cover width $label", expectedPx,
                        painted.first.toFloat(), 2f)
                    assertEquals("Actual cover remains square $label", painted.first.toFloat(), painted.second.toFloat(), 1f)
                }
            }
        }
    }

    @After fun cleanup() {
        loader.shutdown()
        preferences.edit().clear().commit()
        unmockkAll()
    }

    @Test fun `allocator spends flexible whitespace before reducing the requested artwork`() {
        for (requested in listOf(1, 148, 418, 448, 464)) {
            val minimum = 350
            for (delta in listOf(-1, 0, 1, 100)) {
                val available = requested + minimum + delta
                val budget = playerPortraitArtworkBudget(available, requested, minimum)
                assertEquals(requested + minOf(delta, 0), budget.artwork)
                assertEquals(available - budget.artwork, budget.lower)
                assertTrue(budget.lower >= minimum)
            }
        }
        assertEquals(PlayerPortraitArtworkBudget(0, 200), playerPortraitArtworkBudget(200, 448, 350))
        assertEquals(0.dp, playerThumbnailPadding(100f))
        assertEquals(15.dp, playerThumbnailPadding(90f))
    }

    @Test fun `lookahead obtains natural content without unsupported intrinsics and retains lower weighted space`() {
        val optional = mutableStateOf(false)
        compose.setContent {
            PlayerGlassBudgetLayout(enabled = false, prioritizeArtwork = true,
                modifier = Modifier.requiredSize(448.dp, 900.dp),
                header = { Box(Modifier.size(448.dp, 73.dp)) },
                artwork = { Box(Modifier.weight(1f).fillMaxWidth().testTag("budget.cover")) },
                information = {
                    PlayerPortraitInformationLayout(artworkPrioritized = true, weightedControls = true,
                        above = {}, controls = {
                            Column {
                                BoxWithConstraints(Modifier.fillMaxWidth().height(100.dp).testTag("budget.info")) { }
                                Spacer(Modifier.weight(1f))
                            }
                        }, below = {
                            if (optional.value) Box(Modifier.size(448.dp, 80.dp))
                            Box(Modifier.size(448.dp, 50.dp).testTag("budget.toolbar"))
                        })
                })
        }
        for (enabled in listOf(false, true, false)) {
            compose.runOnIdle { optional.value = enabled }
            val cover = playerPortraitArtworkMeasurements.bounds("budget.cover")
            val info = playerPortraitArtworkMeasurements.bounds("budget.info")
            val toolbar = playerPortraitArtworkMeasurements.bounds("budget.toolbar")
            assertEquals(448f * compose.density.density, cover.height, 1f)
            assertEquals(cover.bottom, info.top, 1f)
            assertEquals(900f * compose.density.density, toolbar.bottom, 1f)
            assertTrue(toolbar.top > info.bottom)
        }
    }

    @Test fun `real Thumbnail honors preference100 before flexible gaps in usable900 and925 portrait with actual AudioWaves controls`() =
        playerPortraitArtworkBudgetScenarios.`real Thumbnail honors preference100 before flexible gaps in usable900 and925 portrait with actual AudioWaves controls`()

    @Test fun `actual Essential AudioWaves metadata timeline and transport remain visible inside portrait allocator`() =
        playerPortraitArtworkBudgetScenarios.`actual Essential AudioWaves metadata timeline and transport remain visible inside portrait allocator`()

    private fun setPlayingItem(item: MediaItem) {
        // Use real Window/Period data: Timeline's final two-argument getWindow must
        // delegate to this implementation, rather than a relaxed mock returning an empty Window.
        val timeline = object : Timeline() {
            override fun getWindowCount() = 1
            override fun getPeriodCount() = 1
            override fun getWindow(index: Int, window: Timeline.Window, projectionUs: Long): Timeline.Window =
                window.set(Timeline.Window.SINGLE_WINDOW_UID, item, null, C.TIME_UNSET, C.TIME_UNSET,
                    C.TIME_UNSET, true, false, null, 0L, 246_000_000L, 0, 0, 0L)
            override fun getPeriod(index: Int, period: Timeline.Period, setIds: Boolean): Timeline.Period =
                period.set(if (setIds) item.mediaId else null, if (setIds) item.mediaId else null,
                    0, 246_000_000L, 0L)
            override fun getIndexOfPeriod(uid: Any) = if (uid == item.mediaId) 0 else C.INDEX_UNSET
            override fun getUidOfPeriod(index: Int): Any = item.mediaId
        }
        every { player.currentTimeline } returns timeline
        every { player.currentMediaItem } returns item
        every { player.currentMediaItemIndex } returns 0
        every { player.mediaItemCount } returns 1
        every { player.playerError } returns null
        every { player.duration } returns 246_000L
    }

    private fun cachedArtwork(filename: String): Uri {
        val png = files.newFile(filename)
        val source = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.RED)
        }
        png.outputStream().use { assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        source.recycle()
        val decoded = requireNotNull(BitmapFactory.decodeFile(png.absolutePath))
        assertEquals(android.graphics.Color.RED, decoded.getPixel(8, 8))
        // These tests measure the real painter's rendered bounds. Cache the decoded PNG so
        // asynchronous file decoding does not become a second condition for measuring layout.
        val uri = Uri.fromFile(png)
        val revision = ImageCacheFactory.artworkFileRevision(uri.toString())
        artworkCache[MemoryCache.Key("local-artwork-fixture-$revision")] = MemoryCache.Value(decoded.asImage())
        return uri
    }
}
