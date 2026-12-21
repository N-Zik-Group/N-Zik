package app.n_zik.android.feature.home.screen.online

import java.time.Duration
import kotlin.math.abs

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.home.screen.feed.sections.RewindSection

/** Checks the library collage, localized name and count on the actual Rewind card. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class RewindSectionCollageCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private suspend fun <T> onDatabase(block: suspend () -> T): T = withContext(NzikDispatchers.DATA) { block() }

    // Room emits on DATA while Compose and the Robolectric looper each own a separate clock.
    private fun composeWaitUntil(label: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            composeRule.waitForIdle()
            if (condition()) return
            Thread.sleep(25)
        }
        assertTrue("[$label] not met within ${timeoutMs}ms", condition())
    }

    // JUnit setup must wait for the fixture to be committed on DATA.
    @Before
    fun setUp() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        onDatabase {
            Database.playlistTable.insertIgnore(Playlist(id = 7, name = "rewind-monthly:202609"))
            repeat(5) { i ->
                val song = Song(
                    id = "rw-$i",
                    title = "Song $i",
                    durationText = null,
                    thumbnailUrl = "https://example.com/rewind-$i.png",
                    likedAt = null,
                    totalPlayTimeMs = (i + 1) * 1000L,
                )
                Database.songTable.upsert(song)
                Database.songPlaylistMapTable.mapAtPosition(song.id, 7, i)
            }
        }
    }

    // JUnit teardown must finish clearing the shared Room database before the next test.
    @After
    fun tearDown() {
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun rewindCardUsesTheLibraryCollageCardWithTheCountBadge() {
        val preview = PlaylistPreview(Playlist(id = 7, name = "rewind-monthly:202609"), songCount = 5)
        val colors = listOf(Color.Magenta, Color.Red, Color.Green, Color.Blue, Color.Yellow)
        val artwork = AsyncImagePreviewHandler { request ->
            val index = request.data.toString().substringAfterLast("rewind-").substringBefore(".png").toInt()
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(colors[index].toArgb()) }.asImage()
        }
        val canarySize = mutableStateOf(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val flowSize by remember {
                Database.songPlaylistMapTable.coverThumbnailUrls(7).map { it.size }
            }.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA)
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides artwork,
            ) {
                LaunchedEffect(flowSize) {
                    canarySize.value = flowSize
                }
                RewindSection(
                    showRewind = true,
                    rewindPlaylists = listOf(preview),
                    navController = mockk<NavController>(relaxed = true),
                    endPaddingValues = PaddingValues(),
                    sectionTextModifier = Modifier,
                    playlistThumbnailSizePx = 0,
                    playlistThumbnailSizeDp = 100.dp,
                    disableScrollingText = true,
                )
            }
        }
        composeWaitUntil("canary observed four covers", 10_000) { canarySize.value == 4 }
        val card = composeRule.onNode(hasClickAction() and hasText("5"))
        // Room returns the four most played songs in ascending order. Sample clear of both badges.
        composeWaitUntil("all four collage corner cells rendered", 5_000) {
            val pixels = card.captureToImage().toPixelMap()
            val centerX = pixels.width / 2
            val centerY = with(composeRule.density) { (Dimensions.itemsVerticalPadding + 50.dp).roundToPx() }
            val offset = with(composeRule.density) { 12.dp.roundToPx() }
            colors.drop(1).withIndex().all { (index, color) ->
                val x = centerX + if (index % 2 == 0) -offset else offset
                val y = centerY + if (index < 2) -offset else offset
                val actual = pixels[x, y]
                val expected = appearance.colorPalette.overlay.compositeOver(color)
                abs(actual.red - expected.red) < .02f && abs(actual.green - expected.green) < .02f &&
                    abs(actual.blue - expected.blue) < .02f
            }
        }
        composeRule.onNodeWithText("Rewind September 2026").assertIsDisplayed()
        composeRule.onNodeWithText("5").assertIsDisplayed()
    }
}
