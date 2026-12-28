package app.n_zik.android.feature.metadata.components.insights

import android.app.Application
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.library.songs.components.EmptySongMetadataRule
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.PureBlackColorPalette
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
// API 32 exercises the real material without Robolectric's API 33 AGSL limitation.
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InsightsCardTemplateTest {
    @get:Rule(order = 0) val songMetadata = EmptySongMetadataRule()
    @get:Rule(order = 1) val compose = createComposeRule()

    @OptIn(ExperimentalFoundationApi::class)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun `ranked songs have no selected tile and highlight only the current media ID`() {
        songMetadata.stub()
        val context: Context = ApplicationProvider.getApplicationContext()
        setActiveProfile("default", context)
        context.preferences.edit().clear()
            .putBoolean(glassEnabledKey, false)
            .putBoolean(disableScrollingTextKey, true).commit()
        var current = MediaItem.Builder().setMediaId("local:elsewhere").build()
        val listeners = mutableListOf<Player.Listener>()
        val player = mockk<Player>(relaxed = true)
        every { player.currentMediaItem } answers { current }
        every { player.addListener(any()) } answers { listeners.add(firstArg()); Unit }
        every { player.removeListener(any()) } answers { listeners.remove(firstArg()); Unit }
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.player } returns player
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        val palette = DefaultDarkColorPalette
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            CompositionLocalProvider(
                LocalPlayerServiceBinder provides binder,
                LocalAppearance provides Appearance(
                    colorPalette = palette,
                    typography = typographyOf(palette.text, true, false, FontType.Rubik),
                    thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
                ),
            ) {
                InfoCard("Top songs", R.drawable.musical_notes) {
                    listOf("local:first", "local:second").forEachIndexed { index, id ->
                        SongItem(
                            song = Song(id, "Rank ${index + 1}", durationText = "1:00", thumbnailUrl = null),
                            isLiked = false, inPlaylist = false, showThumbnail = false,
                            backgroundColor = Color.Transparent,
                            modifier = Modifier.testTag(id),
                        )
                    }
                }
            }
        }
        fun rowFill(id: String): Color {
            val pixels = compose.onNodeWithTag(id).captureToImage().toPixelMap()
            // Sample inside the 6dp horizontal highlight inset and before the row content.
            return pixels[with(compose.density) { 8.dp.roundToPx() }, pixels.height / 2]
        }
        fun transition(id: String) {
            compose.runOnIdle {
                current = MediaItem.Builder().setMediaId(id).build()
                listeners.toList().forEach { it.onMediaItemTransition(current, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) }
            }
        }
        val neutral = rowFill("local:first")
        assertEquals(palette.background1, neutral)
        assertEquals(neutral, rowFill("local:second"))
        transition("local:second")
        assertEquals(neutral, rowFill("local:first"))
        assertNotEquals(neutral, rowFill("local:second"))
        transition("local:first")
        assertNotEquals(neutral, rowFill("local:first"))
        assertEquals(neutral, rowFill("local:second"))
        transition("local:elsewhere")
        assertEquals(neutral, rowFill("local:first"))
        assertEquals(neutral, rowFill("local:second"))
    }

    @Test fun `Insights uses the Settings header surface spacing and live theme modes`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        setActiveProfile("default", context)
        context.preferences.edit().clear().putBoolean(glassEnabledKey, false).commit()
        context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE).edit().clear().commit()
        val store = GlassStore(context)
        var palette by mutableStateOf(DefaultDarkColorPalette)
        var roundness by mutableStateOf(12.dp)
        var clicks = 0
        var showSettings by mutableStateOf(false)
        compose.setContent {
            val shape = RoundedCornerShape(roundness)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = palette,
                typography = typographyOf(palette.text, true, false, FontType.Rubik),
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
            )) {
                Box(Modifier.size(280.dp, 144.dp).background(palette.background0).testTag("template")) {
                    if (!showSettings) {
                        InfoCard(title = "Insights", icon = R.drawable.information) {
                            Text("Existing content", Modifier.clickable { clicks++ })
                        }
                    } else {
                        SettingsSectionCard(title = "Insights", icon = R.drawable.information, content = {
                            Column { Text("Existing content", Modifier.clickable { clicks++ }) }
                        })
                    }
                }
            }
        }
        fun assertTemplatePixels() {
            // Native rasterization rounds edge coverage by screen position, so reuse one slot.
            compose.runOnIdle { showSettings = false }
            val insights = compose.onNodeWithTag("template").captureToImage().toPixelMap()
            compose.runOnIdle { showSettings = true }
            val settings = compose.onNodeWithTag("template").captureToImage().toPixelMap()
            assertEquals(settings.width, insights.width)
            assertEquals(settings.height, insights.height)
            for (y in 0 until settings.height) for (x in 0 until settings.width) {
                assertEquals("Card pixel ($x, $y)", settings[x, y], insights[x, y])
            }
            compose.runOnIdle { showSettings = false }
        }
        assertTemplatePixels()
        compose.onAllNodesWithText("Existing content")[0].performClick()
        assertEquals(1, clicks)
        compose.runOnIdle { context.preferences.edit().putBoolean(glassEnabledKey, true).commit() }
        GlassAreaMode.entries.forEach { mode ->
            compose.runOnIdle { store.setAreaMode(GlassArea.SettingsCards, mode) }
            assertTemplatePixels()
        }
        compose.runOnIdle {
            palette = PureBlackColorPalette
            roundness = 24.dp
        }
        assertTemplatePixels()
        compose.runOnIdle {
            palette = DefaultLightColorPalette
            context.preferences.edit().putBoolean(glassEnabledKey, false).commit()
        }
        assertTemplatePixels()
        compose.onAllNodesWithText("Existing content")[0].performClick()
        assertEquals(2, clicks)
    }

    @Test
    fun `album details appear with a clickable card only after loading`() {
        songMetadata.stub()
        val table = mockk<AlbumTable>()
        every { Database.albumTable } returns table
        every { table.likeState("album-id") } returns flowOf(null)
        val context: Context = ApplicationProvider.getApplicationContext()
        setActiveProfile("default", context)
        context.preferences.edit().putBoolean(glassEnabledKey, false).commit()
        val album = Album("album-id", title = "Sample album", authorsText = "Artist", year = "2024")
        val navController = mockk<NavController>(relaxed = true)
        val palette = DefaultDarkColorPalette
        var loading by mutableStateOf(true)
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    colorPalette = palette,
                    typography = typographyOf(palette.text, true, false, FontType.Rubik),
                    thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
                ),
            ) {
                InsightsAlbumCard(album, 144.dp, loading, navController)
            }
        }
        compose.onNodeWithText("Sample album").assertDoesNotExist()
        compose.runOnIdle { loading = false }
        compose.onNodeWithText("Sample album").assertHasClickAction()
    }
}
