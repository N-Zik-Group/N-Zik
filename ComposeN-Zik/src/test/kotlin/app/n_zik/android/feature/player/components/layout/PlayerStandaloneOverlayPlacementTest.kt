package app.n_zik.android.feature.player.components.layout

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.showVisualizerButtonsKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MainApplication
import app.n_zik.android.design.glass.overlay.GlassOverlayHost
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.feature.player.components.lyrics.LyricsScreen
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.LyricsTable
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.integration.nextvisualizer.views.NextVisualizerOverlay
import app.n_zik.android.models.Lyrics
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import utils.ShadowVisualizerCaptureSizeRange
import app.n_zik.android.nextvisualizer.audio.VisualizerHelper
import app.n_zik.android.nextvisualizer.audio.VisualizerSnapshot
import app.n_zik.android.nextvisualizer.views.VisualizerView
import java.io.File
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w900dp-h900dp",
    shadows = [ShadowVisualizerCaptureSizeRange::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerStandaloneOverlayPlacementTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val previousSnapshotProvider = VisualizerHelper.snapshotProvider

    @Before fun setUp() {
        setActiveProfile("standalone-overlay-test", context)
        context.preferences.edit().clear()
            .putBoolean(showlyricsthumbnailKey, true)
            .putBoolean(showvisthumbnailKey, true)
            .putBoolean(visualizerEnabledKey, true)
            .putBoolean(showVisualizerButtonsKey, false)
            .putBoolean(autoHideLyricsButtonsKey, false)
            .putBoolean(romanizationEnabledKey, false)
            .putString(lyricsTypeKey, LyricsType.Unsynced.name).commit()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val table = mockk<LyricsTable>()
        every { table.findAllBySongId("standalone-scene") } returns flowOf(listOf(
            Lyrics("standalone-scene", LyricsType.Unsynced.name, "Actual standalone lyrics", isEdited = true),
        ))
        mockkObject(Database)
        every { Database.lyricsTable } returns table
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // Keep the real Android renderer, replacing only the hardware capture source.
        VisualizerHelper.snapshotProvider = {
            VisualizerSnapshot(ByteArray(1024), ByteArray(1024), 44_100_000)
        }
    }

    @After fun tearDown() {
        VisualizerHelper.snapshotProvider = previousSnapshotProvider
        context.preferences.edit().clear().commit()
        setActiveProfile("default", context)
        unmockkAll()
    }

    @Test fun `real lyrics override saved cover placement in native and Glass`() {
        verifyPlacement(visualizer = false)
    }

    @Test fun `permission granted visualizer forwards standalone placement to its real renderer`() {
        verifyPlacement(visualizer = true)
    }

    @Test fun `mounted visualizer reloads local cover at the same URI after artwork invalidation`() {
        // The cover painter follows the 21 waveform presets. The default waveform never loads artwork.
        context.preferences.edit().putInt(currentVisualizerKey, 21).commit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val cover = File(context.filesDir, "visualizer-cover.png")
        cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val coverUri = "file://${cover.toURI().rawPath}"
        val metadata = MediaMetadata.Builder().setArtworkUri(Uri.parse(coverUri)).build()
        val item = MediaItem.Builder().setMediaId("visualizer-cover").setMediaMetadata(metadata).build()
        val player = mockk<Player>(relaxed = true)
        every { player.currentMediaItem } returns item
        every { player.mediaMetadata } returns metadata
        val binder = mockk<PlayerServiceModern.Binder>()
        every { binder.player } returns player

        val requests = CopyOnWriteArrayList<ImageRequest>()
        val loader = mockk<ImageLoader>()
        val result = mockk<SuccessResult>()
        every { result.image } returns bitmap.asImage()
        every { result.dataSource } returns DataSource.MEMORY_CACHE
        coEvery { loader.execute(any()) } answers {
            requests += firstArg<ImageRequest>()
            result
        }
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.LOADER } returns loader
        every { ImageCacheFactory.getDownloadDecision(any()) } returns
            ImageCacheFactory.DownloadDecision(false, ImageCacheFactory.NetworkQuality.HIGH)

        val registryOwner = grantedPermissionRegistryOwner()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val palette = DefaultDarkColorPalette
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalPlayerServiceBinder provides binder,
                LocalAppearance provides Appearance(palette,
                    typographyOf(palette.text, true, false, FontType.Rubik),
                    CircleShape, CircleShape, CircleShape),
            ) {
                NextVisualizerOverlay(true, onCover = false, fadeHosted = true)
            }
        }
        settle()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            requests.any { it.data == coverUri }
        }
        val initialRequest = requests.first { it.data == coverUri }
        val initialKey = requireNotNull(initialRequest.memoryCacheKey)

        ArtworkRevisions.invalidate()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            requests.any { it.data == coverUri && it.memoryCacheKey != initialKey }
        }
        val replacement = requests.first { it.data == coverUri && it.memoryCacheKey != initialKey }
        assertNotEquals(initialRequest.diskCacheKey, replacement.diskCacheKey)
    }

    private fun grantedPermissionRegistryOwner() = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                input: I, options: ActivityOptionsCompat?) {
                error("Granted microphone permission must reach the renderer without a request")
            }
        }
    }

    private fun verifyPlacement(visualizer: Boolean) {
        val glass = mutableStateOf(false)
        val onCover = mutableStateOf(false)
        val landscape = mutableStateOf(false)
        var rootView: View? = null
        val registryOwner = grantedPermissionRegistryOwner()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            rootView = LocalView.current.rootView
            val settings = GlassSettings(enabled = glass.value)
            val palette = DefaultDarkColorPalette
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalPlayerServiceBinder provides null,
                LocalGlassPreviewSettings provides settings,
                LocalAppearance provides Appearance(palette,
                    typographyOf(palette.text, true, false, FontType.Rubik),
                    CircleShape, CircleShape, CircleShape),
            ) {
                Box(Modifier.size(if (landscape.value) 600.dp else 320.dp, 360.dp).testTag("actual.host")) {
                    GlassOverlayHost(active = true, settings = settings) {
                        if (visualizer) NextVisualizerOverlay(true, onCover = onCover.value, fadeHosted = true)
                        else LyricsScreen(
                            mediaId = "standalone-scene", isDisplayed = true, onDismiss = {},
                            size = 360.dp, mediaMetadataProvider = { MediaMetadata.EMPTY },
                            durationProvider = { 120_000L }, ensureSongInserted = {},
                            clickLyricsText = false, isLandscape = landscape.value,
                            onCover = onCover.value, fadeHosted = true,
                        )
                    }
                }
            }
        }
        settle()
        if (!visualizer) {
            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline && runCatching {
                    compose.onNodeWithText("Actual standalone lyrics").assertIsDisplayed()
                }.isFailure) settle()
            compose.onNodeWithText("Actual standalone lyrics").assertIsDisplayed()
        }
        for (wide in listOf(false, true)) for (enabled in listOf(false, true)) {
            compose.runOnIdle { landscape.value = wide; glass.value = enabled; onCover.value = false }
            settle()
            val host = compose.onNodeWithTag("actual.host").fetchSemanticsNode().boundsInRoot
            val standalone = sceneBounds()
            val reserve = with(compose.density) { (if (enabled) 20.dp else 0.dp).toPx() }
            assertEquals("Actual standalone canvas reserves the information gap", host.bottom - reserve, standalone.bottom, 1f)
            assertEquals(host.width, standalone.width, 1f)
            val standaloneSettingsInset = standalone.bottom - settingsBottom(standalone.right)
            if (visualizer) compose.runOnIdle {
                val canvas = requireNotNull(findVisualizer(requireNotNull(rootView)))
                assertEquals(standalone.width, canvas.width.toFloat(), 1f)
                assertEquals(standalone.height, canvas.height.toFloat(), 1f)
            }
            compose.runOnIdle { onCover.value = true }
            settle()
            val embedded = sceneBounds()
            assertEquals("Embedded canvas retains its full artwork viewport", host.bottom, embedded.bottom, 1f)
            val embeddedSettingsInset = embedded.bottom - settingsBottom(embedded.right)
            assertEquals("Only the circular on-cover scene reserves 16dp below settings: " +
                "visualizer=$visualizer landscape=$wide glass=$enabled " +
                "standaloneInset=$standaloneSettingsInset embeddedInset=$embeddedSettingsInset",
                with(compose.density) { 16.dp.toPx() }, embeddedSettingsInset - standaloneSettingsInset, 1f)
            assertTrue(context.preferences.getBoolean(showlyricsthumbnailKey, false))
            assertTrue(context.preferences.getBoolean(showvisthumbnailKey, false))
        }
    }

    private fun sceneBounds() = compose.onNodeWithTag("glass.overlay.scene.background", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot

    private fun settingsBottom(right: Float): Float {
        val buttons = compose.onAllNodes(hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val settings = buttons.filter {
            it.center.x > right - with(compose.density) { 65.dp.toPx() } && it.height > 0f
        }
        assertEquals("The trailing settings button must be unambiguous among $buttons", 1, settings.size)
        return settings.single().bottom
    }

    private fun settle() {
        // The Android renderer posts layout work after the Compose frame. Flush that work,
        // then render its resulting placement in a second frame before reading semantics.
        repeat(2) {
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
            compose.waitForIdle()
        }
    }

    private fun findVisualizer(view: View): VisualizerView? {
        if (view is VisualizerView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findVisualizer(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}
