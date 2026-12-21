package app.n_zik.android.feature.player.screen.stats

import android.app.Application
import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.feature.player.components.artwork.PlayerCoverOverlayHost
import app.n_zik.android.feature.player.components.artwork.PlayerCoverOverlayVisibility
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.playback.services.streaming.ActivePlaybackSourceSessions
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackTransportKind
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.metadata.StoredPlaybackMetadata
import app.n_zik.android.playback.services.cache.StreamingCacheChanges
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.statsfornerdsKey

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class StatsForNerdsExitTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    @Test
    fun `cache and volume stay mounted during exit and read current values on return`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val streamCache = SimpleCache(folder.newFolder(), NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        val mediaId = "abcdefghijk"
        val identity = "251|audio/webm|1000|444"
        val format = checkNotNull(formatFromRepresentation(mediaId, identity))
        val revisions = MutableStateFlow<StreamingCacheChanges.Snapshot?>(StreamingCacheChanges.Snapshot(250L, 1L))
        val sourceInfo = PlaybackAudioSourceInfo(
            mediaId, PlaybackSourceType.Stream, format, streamTransport = PlaybackTransportKind.Progressive,
            storedRepresentation = identity,
        )
        val playbackSession = mockk<PlaybackSourceSession> {
            every { selected } returns MutableStateFlow(sourceInfo)
        }
        val sources = mockk<ActivePlaybackSourceSessions> {
            every { session } returns MutableStateFlow(playbackSession)
        }
        val metadata = mockk<StoredPlaybackMetadata> {
            every { ownsStorage() } returns true
        }
        val playbackService = mockk<PlayerServiceModern> {
            every { activePlaybackSources } returns sources
            every { storedPlaybackMetadata } returns metadata
        }
        var observedVolume = 0.37f
        val playbackPlayer = mockk<Player>(relaxed = true) { every { volume } answers { observedVolume } }
        val binder = mockk<PlayerServiceModern.Binder> {
            every { player } returns playbackPlayer
            every { service } returns playbackService
            every { cache } returns streamCache
            every { streamingCacheTotals } returns revisions
            every { playerUpdateTrigger } returns MutableStateFlow(0)
        }
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
        )
        val displayed = mutableStateOf(true)
        fun coverageText(size: Long, percent: String) = context.getString(
            R.string.player_statistics_cache_size_progress, Formatter.formatShortFileSize(context, size), percent,
        )
        fun addCoverage(position: Long) {
            val hole = streamCache.startReadWrite(mediaId, position, 250L)
            try {
                val file = streamCache.startFile(mediaId, position, 250L)
                file.writeBytes(ByteArray(250))
                streamCache.commitFile(file, 250L)
            } finally {
                streamCache.releaseHoleSpan(hole)
            }
        }

        val previousPreferences = context.preferences.all.toMap()
        try {
            context.preferences.edit()
                .putString(playerTypeKey, PlayerType.Modern.name)
                .putBoolean(statsfornerdsKey, true)
                .putBoolean(statsExpandedKey, true)
                .commit()
            streamCache.storeStreamingRendition(mediaId, PlaybackRendition(identity, "HIGH", format))
            addCoverage(0L)
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides binder) {
                    val transition = rememberOverlayTransition(displayed.value)
                    PlayerCoverOverlayHost(
                        visibility = PlayerCoverOverlayVisibility(lyrics = false, visualizer = false),
                        coverModifier = { hosted -> Modifier.testTag(if (hosted) "bounded-cover" else "bare-cover") },
                        artwork = { Box(Modifier.fillMaxSize()) },
                        lyrics = {},
                        visualizer = {},
                        stats = if (transition.hasOverlayContent) {
                            {
                                StatsForNerds(
                                    mediaId, displayed.value, { displayed.value = false },
                                    transitionState = transition,
                                )
                            }
                        } else null,
                    )
                }
            }
            val initialCoverage = coverageText(250L, "25%")
            compose.waitUntil(5_000L) { compose.onAllNodesWithText(initialCoverage).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("37%").assertIsDisplayed()
            compose.onAllNodesWithText(mediaId).assertCountEquals(1)

            compose.mainClock.autoAdvance = false
            compose.runOnIdle { displayed.value = false }
            compose.mainClock.advanceTimeBy(80L)
            compose.onNodeWithTag("bounded-cover").assertExists()
            compose.onNodeWithText(initialCoverage).assertIsDisplayed()
            compose.onNodeWithText("37%").assertIsDisplayed()
            compose.onAllNodesWithText(mediaId).assertCountEquals(1)
            compose.mainClock.advanceTimeBy(500L)
            compose.onNodeWithTag("bare-cover").assertExists()
            compose.onNodeWithText(initialCoverage).assertDoesNotExist()
            compose.onNodeWithText("37%").assertDoesNotExist()
            compose.onNodeWithText(mediaId).assertDoesNotExist()
            verify(exactly = 1) { playbackPlayer.removeListener(any()) }

            addCoverage(250L)
            revisions.value = StreamingCacheChanges.Snapshot(500L, 2L)
            compose.runOnIdle {
                observedVolume = 0.71f
                displayed.value = true
            }
            compose.mainClock.autoAdvance = true
            val reopenedCoverage = coverageText(500L, "50%")
            compose.waitUntil(5_000L) { compose.onAllNodesWithText(reopenedCoverage).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("71%").assertIsDisplayed()
        } finally {
            streamCache.release()
            context.preferences.edit().apply {
                when (val previous = previousPreferences[playerTypeKey]) {
                    is String -> putString(playerTypeKey, previous)
                    else -> remove(playerTypeKey)
                }
                for (key in listOf(statsfornerdsKey, statsExpandedKey)) {
                    when (val previous = previousPreferences[key]) {
                        is Boolean -> putBoolean(key, previous)
                        else -> remove(key)
                    }
                }
            }.commit()
        }
    }
}
