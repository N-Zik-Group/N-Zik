package app.n_zik.android.feature.player.screen.miniplayer

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.data.settings.showMiniPlayerPlayPauseKey
import app.n_zik.android.data.settings.showMiniPlayerQueueKey
import app.n_zik.android.data.settings.showMiniPlayerSkipBackKey
import app.n_zik.android.data.settings.showMiniPlayerSkipForwardKey
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPendingMiniPlayerAction
import androidx.compose.ui.test.onNodeWithText
import app.n_zik.android.feature.player.screen.stats.LocalQualitySession
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.glass.queue.QueueEmbeddedMini
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgress
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgressProvider
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production compact controls retain the same handlers and queue ownership as the expanded mini. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class CompactMiniPlayerInteractionTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var context: Context
    private lateinit var navigation: NavHostController
    private val player = mockk<Player>(relaxed = true)
    private val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
    private val qualitySession = MutableStateFlow<PlaybackSourceSession?>(null)
    private var progress by mutableStateOf(1f)
    private var generation by mutableIntStateOf(0)
    private var queueOpens = 0
    private var playerOpens = 0
    private val body = hasTestTag("mini.player.body")

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        setActiveProfile("default", context)
        context.preferences.edit().clear()
            .putBoolean(glassEnabledKey, false)
            .putBoolean(disableScrollingTextKey, true)
            .putBoolean(showMiniPlayerPlayPauseKey, true)
            .putBoolean(showMiniPlayerSkipBackKey, true)
            .putBoolean(showMiniPlayerSkipForwardKey, true)
            .putBoolean(showMiniPlayerAudioOutputKey, true)
            .putBoolean(showMiniPlayerQueueKey, false).commit()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val songs = mockk<SongTable>()
        every { songs.likeState(any()) } returns flowOf(null)
        every { songs.findByIds(any()) } returns flowOf(emptyList())
        every { songs.findArtistCredits(any()) } returns flowOf(emptyList())
        mockkObject(Database)
        every { Database.songTable } returns songs
        every { binder.player } returns player
        every { player.isCommandAvailable(any()) } returns true
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        every { player.currentMediaItem } returns MediaItem.Builder()
            .setMediaId("local:compact-controls")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Compact title").setArtist("Compact artist").build())
            .build()
        every { player.duration } returns 120_000L
        every { player.mediaItemCount } returns 2
        every { player.playbackState } returns Player.STATE_READY
        every { player.playWhenReady } returns false
    }

    @After fun tearDown() = unmockkAll()

    @Test fun qualityFollowsTrackAndFoldInGlass() = verifyQuality(true)
    @Test fun qualityFollowsTrackAndFoldInNormal() = verifyQuality(false)

    private fun verifyQuality(glass: Boolean) {
        progress = 0f
        val session = mockk<PlaybackSourceSession>()
        val track = PlaybackAudioSourceInfo(
            "local:compact-controls", PlaybackSourceType.Stream,
            app.n_zik.android.models.Format("local:compact-controls", itag = 251, bitrate = 128000L, sampleRate = 48000),
            bitDepth = 16,
        )
        val selected = MutableStateFlow<PlaybackAudioSourceInfo?>(track)
        every { session.selected } returns selected
        qualitySession.value = session
        renderMini(dockProvider = true, glassSettings = GlassSettings(enabled = glass))
        val label = listOf(
            context.getString(R.string.audio_quality_format_high),
            context.getString(R.string.player_statistics_bit_depth_value, 16),
            context.getString(R.string.player_statistics_kilohertz, 48),
            context.getString(R.string.player_statistics_kilobits_per_second, 128),
        ).joinToString(" · ")
        val node = compose.onNodeWithText(label, useUnmergedTree = true)
        node.assertExists()
        val badge = compose.onNodeWithContentDescription("SQ", useUnmergedTree = true)
        badge.assertExists()
        if (glass) badge.assert(hasTestTag("glass.quality.glyph"))
        compose.runOnIdle { progress = 1f }
        node.assertDoesNotExist()
        compose.runOnIdle { progress = 0f }
        node.assertExists()
        compose.runOnIdle { selected.value = null }
        node.assertExists()
        val replacement = mockk<PlaybackSourceSession>()
        every { replacement.selected } returns selected
        compose.runOnIdle { qualitySession.value = replacement }
        node.assertDoesNotExist()
        compose.runOnIdle { selected.value = track }
        node.assertExists()
        compose.runOnIdle { selected.value = track.copy(songId = "other") }
        node.assertDoesNotExist()
        compose.runOnIdle { selected.value = null }
        node.assertDoesNotExist()
    }

    @Test
    fun tappingExplicitBadgeOpensPlayerInGlass() = assertExplicitBadgeOpensPlayer(glassEnabled = true)

    @Test
    fun tappingExplicitBadgeOpensPlayerWithoutGlass() = assertExplicitBadgeOpensPlayer(glassEnabled = false)

    private fun assertExplicitBadgeOpensPlayer(glassEnabled: Boolean) {
        progress = 0f
        val item = requireNotNull(player.currentMediaItem)
        every { player.currentMediaItem } returns item.buildUpon()
            .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(Bundle().apply {
                putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", true)
            }).build())
            .build()
        renderMini(glassSettings = GlassSettings(enabled = glassEnabled))

        val badge = compose.onNodeWithContentDescription(
            context.getString(R.string.common_content_explicit_label),
            useUnmergedTree = true,
        )
        badge.assert(!hasClickAction())
        if (glassEnabled) badge.assert(hasTestTag("glass.explicit.glyph"))
        badge.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, playerOpens) }
    }

    @Test
    @Config(sdk = [32])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun collapsedMiniTransportAppliesRoleFilmOnceOverLiveBody() {
        progress = 0f
        context.preferences.edit().putString(backgroundProgressKey, BackgroundProgress.Disabled.name).commit()
        var sourceColor by mutableStateOf(Color.Blue)
        val host = GlassMenuHostState()
        val settings = GlassSettings(film = .5f, blur = 0f, vibrancy = 0f,
            tintStrength = 0f, depth = 0f, amount = 0f, rim = 0f)
        renderMini(glassHost = host, glassSettings = settings, sourceColor = { sourceColor })
        fun assertSingleFilm() {
            val controls = listOf(R.string.player_action_play, MiniPlayerButton.SkipBack.labelRes,
                MiniPlayerButton.SkipForward.labelRes)
            for (description in controls) {
                val pixels = compose.onNodeWithContentDescription(context.getString(description))
                    .captureToImage().toPixelMap()
                // Stay inside the rounded pane and outside the central control glyph.
                val actual = pixels[(pixels.width * .2f).toInt(), (pixels.height * .2f).toInt()]
                val film = DefaultDarkColorPalette.background2.copy(alpha = settings.film)
                val body = film.compositeOver(sourceColor)
                val expected = film.compositeOver(body)
                assertEquals("red from a single film for $description", expected.red, actual.red, .03f)
                assertEquals("green from a single film for $description", expected.green, actual.green, .03f)
                assertEquals("blue from a single film for $description", expected.blue, actual.blue, .03f)
            }
        }
        assertSingleFilm()
        compose.runOnIdle { sourceColor = Color.Red }
        assertSingleFilm()
    }

    @Test fun defaultsPlayAndNextUseExistingPlaybackHandlers() {
        renderMini()
        compose.onNodeWithContentDescription(context.getString(R.string.player_action_play)).performClick()
        compose.onNodeWithContentDescription(context.getString(MiniPlayerButton.SkipForward.labelRes)).performClick()
        compose.runOnIdle {
            verify(exactly = 1) { binder.gracefulPlay() }
            verify(exactly = 1) { player.seekToNextMediaItem() }
            verify(exactly = 1) { player.prepare() }
            assertEquals(0, playerOpens)
            assertEquals(0, queueOpens)
            assertEquals("home", navigation.currentDestination?.route)
        }
    }

    @Test fun configuredActionsStayIdenticalAcrossFoldAndRemount() {
        context.preferences.edit()
            .putBoolean(showMiniPlayerSkipBackKey, false)
            .putBoolean(showMiniPlayerSkipForwardKey, true).commit()
        renderMini(dockProvider = true)
        val next = context.getString(MiniPlayerButton.SkipForward.labelRes)
        val previous = context.getString(MiniPlayerButton.SkipBack.labelRes)
        compose.onAllNodesWithContentDescription(next).assertCountEquals(1)
        compose.onNodeWithContentDescription(previous).assertDoesNotExist()
        compose.runOnIdle { progress = 0f }
        compose.onAllNodesWithContentDescription(next).assertCountEquals(1)
        compose.onNodeWithContentDescription(previous).assertDoesNotExist()
        compose.onNodeWithContentDescription(next).performClick()
        compose.runOnIdle {
            verify(exactly = 1) { player.seekToNextMediaItem() }
            generation++
            progress = 1f
        }
        compose.onAllNodesWithContentDescription(next).assertCountEquals(1)
        compose.onNodeWithContentDescription(previous).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(false, context.preferences.getBoolean(showMiniPlayerSkipBackKey, true))
            assertEquals(true, context.preferences.getBoolean(showMiniPlayerSkipForwardKey, false))
        }
    }

    @Test fun compactQueueButtonAndHoldRequestSameOverlayWithoutOpeningPlayer() {
        setQueueSlots()
        renderMini()
        compose.onNodeWithContentDescription(context.getString(MiniPlayerButton.Queue.labelRes)).performClick()
        // With four controls the mini's center belongs to a button. Hold the artwork body.
        compose.onNode(body).performTouchInput { longClick(Offset(width * .05f, center.y)) }
        compose.runOnIdle {
            assertEquals(2, queueOpens)
            assertEquals(0, playerOpens)
            assertEquals("home", navigation.currentDestination?.route)
        }
    }

    @Test fun compactEmbeddedQueueDoesNotOpenDuplicateQueue() {
        setQueueSlots()
        renderMini(embedded = true)
        compose.onNodeWithContentDescription(context.getString(R.string.common_action_close)).performClick()
        // With four controls the mini's center belongs to a button. Hold the artwork body.
        compose.onNode(body).performTouchInput { longClick(Offset(width * .05f, center.y)) }
        compose.runOnIdle {
            assertEquals(0, queueOpens)
            assertEquals(0, playerOpens)
            assertEquals("home", navigation.currentDestination?.route)
        }
    }

    @Test fun dockProviderKeepsAllFourConfiguredActionsThroughoutFold() {
        progress = 0f
        context.preferences.edit()
            .putBoolean(showMiniPlayerPlayPauseKey, true)
            .putBoolean(showMiniPlayerSkipForwardKey, true)
            .putBoolean(showMiniPlayerQueueKey, true)
            .putBoolean(showMiniPlayerAudioOutputKey, false).commit()
        renderMini(dockProvider = true)
        val play = context.getString(R.string.player_action_play)
        val next = context.getString(MiniPlayerButton.SkipForward.labelRes)
        val previous = context.getString(MiniPlayerButton.SkipBack.labelRes)
        val actions = hasClickAction() and !body
        val queue = actions and androidx.compose.ui.test.hasContentDescription(context.getString(MiniPlayerButton.Queue.labelRes))

        fun assertConfiguredActions() {
            compose.onAllNodes(actions).assertCountEquals(4)
            compose.onAllNodesWithContentDescription(play).assertCountEquals(1)
            compose.onAllNodesWithContentDescription(next).assertCountEquals(1)
            compose.onAllNodesWithContentDescription(previous).assertCountEquals(1)
            compose.onAllNodes(queue).assertCountEquals(1)
        }
        assertConfiguredActions()
        compose.onNodeWithContentDescription(previous).performClick()
        compose.runOnIdle { progress = .5f }
        assertConfiguredActions()
        compose.runOnIdle { progress = 1f }
        assertConfiguredActions()
        compose.onNodeWithContentDescription(play).performClick()
        compose.onNodeWithContentDescription(next).performClick()
        compose.runOnIdle { progress = 0f }
        assertConfiguredActions()
        compose.onNode(queue).performClick()
        compose.runOnIdle {
            verify(exactly = 1) { player.seekToPrevious() }
            verify(exactly = 1) { binder.gracefulPlay() }
            verify(exactly = 1) { player.seekToNextMediaItem() }
            assertEquals(1, queueOpens)
            assertEquals(0, playerOpens)
            assertEquals("home", navigation.currentDestination?.route)
        }
    }

    @Test fun materialPreviousCanRestartFirstQueueItem() = assertPreviousAtQueueBoundary(false)

    @Test fun glassPreviousCanRestartFirstQueueItem() = assertPreviousAtQueueBoundary(true)

    private fun assertPreviousAtQueueBoundary(glass: Boolean) {
        context.preferences.edit().putBoolean(glassEnabledKey, glass).commit()
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) } returns false
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) } returns true
        renderMini()
        val previous = compose.onNodeWithContentDescription(context.getString(MiniPlayerButton.SkipBack.labelRes))
        previous.assertIsEnabled().performClick()
        compose.runOnIdle {
            verify(exactly = 1) { player.seekToPrevious() }
            verify(exactly = 0) { player.seekToPreviousMediaItem() }
        }
    }

    @Test fun unavailablePreviousStaysDisabled() {
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) } returns false
        renderMini()
        compose.onNodeWithContentDescription(context.getString(MiniPlayerButton.SkipBack.labelRes))
            .assertIsNotEnabled()
        compose.runOnIdle { verify(exactly = 0) { player.seekToPrevious() } }
    }

    private fun setQueueSlots() {
        context.preferences.edit()
            .putBoolean(showMiniPlayerQueueKey, true)
            .putBoolean(showMiniPlayerAudioOutputKey, false).commit()
    }

    private fun renderMini(embedded: Boolean = false, dockProvider: Boolean = false,
        glassHost: GlassMenuHostState? = null, glassSettings: GlassSettings? = null,
        sourceColor: (() -> Color)? = null) {
        val sheet = mockk<PlayerSheetState> { every { progress } returns 0f }
        val pending = mutableStateOf<PendingMiniPlayerAction?>(null)
        compose.setContent {
            if (glassHost != null && sourceColor != null) {
                val source = rememberCanvasBackdrop { drawRect(sourceColor()) }
                SideEffect { glassHost.miniPlayerBackdrop = source }
            }
            navigation = rememberNavController()
            val shape = RoundedCornerShape(12.dp)
            val palette = DefaultDarkColorPalette
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    colorPalette = palette,
                    typography = typographyOf(palette.text, true, false, FontType.Rubik),
                    thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
                ),
                // Keep the fallback fixed in this regression: only the production provider drives the fold.
                LocalCompactMiniPlayerProgress provides if (dockProvider) 0f else progress,
                LocalCompactMiniPlayerProgressProvider provides if (dockProvider) { { progress } } else null,
                LocalPlayerServiceBinder provides binder,
                LocalQualitySession provides qualitySession,
                LocalPlayerSheetState provides sheet,
                LocalPendingMiniPlayerAction provides pending,
                LocalGlassMenuHost provides glassHost,
                LocalGlassPreviewSettings provides glassSettings,
                LocalMiniPlayerQueueRequest provides { queueOpens++ },
            ) {
                NavHost(navigation, startDestination = "home") {
                    composable("home") {
                        key(generation) {
                            Box(Modifier.fillMaxWidth()) {
                                if (embedded) QueueEmbeddedMini {
                                    MiniPlayer({ playerOpens++ }, {}, navigation)
                                } else MiniPlayer({ playerOpens++ }, {}, navigation)
                            }
                        }
                    }
                    composable("queue") { Text("Legacy queue destination") }
                }
            }
        }
    }
}
