package app.n_zik.android.feature.home.screen.songs

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongMetadataLine
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.home.screen.ondevice.FolderItem
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w320dp-h640dp")
@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
class LibraryPresentationComposeTest {
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val song = Song.makePlaceholder(LOCAL_KEY_PREFIX + "7").copy(
        title = "Song", artistsText = "Artist", thumbnailUrl = "content://example.invalid/hidden",
    )

    @After
    fun restore() {
        app.preferences.edit().remove(hideMediaKey).commit()
    }

    @Test
    fun narrowGridKeepsSongSelectionFolderNavigationAndGesturesAcrossGlassAndListChanges() {
        MediaVisibility.bind(app)
        app.preferences.edit().putBoolean(hideMediaKey, true).commit()
        val mode = mutableStateOf(LibraryDisplay.GRID)
        val glass = mutableStateOf(false)
        lateinit var selector: ItemSelector<Song>
        var opened = 0
        var longPresses = 0
        var plays = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    ColorPalette.fallback, Typography.fallback, CircleShape, CircleShape, CircleShape,
                ),
                LocalGlassPreviewSettings provides GlassSettings(enabled = glass.value, rippleEnabled = false),
            ) {
                selector = ItemSelector<Song>()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (mode.value.isGrid) 2 else 1),
                    modifier = Modifier.width(280.dp),
                ) {
                    item(key = "folder:local") {
                        FolderItem("Folder", display = mode.value) { opened++ }
                    }
                    item(key = song.id) {
                        SongItem(
                            song = song,
                            itemSelector = selector,
                            display = mode.value,
                            observeLikeState = false,
                            observeStoredMetadata = false,
                            artistCredits = emptyList(),
                            inPlaylist = false,
                            onLongClick = { longPresses++ },
                            onClick = { plays++ },
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Song").performClick().performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(1, plays)
            assertEquals(1, longPresses)
            selector.isActive = true
        }
        val select = compose.onNodeWithContentDescription(app.getString(R.string.common_action_select))
        select.performClick()
        for (glassEnabled in listOf(false, true)) {
            for (display in LibraryDisplay.entries) {
                compose.runOnIdle {
                    mode.value = display
                    glass.value = glassEnabled
                }
                compose.onNodeWithText("Song").assertIsDisplayed()
                select.assertIsDisplayed().assertIsOn()
                compose.onNodeWithText("Folder").assertIsDisplayed().performClick()
                compose.runOnIdle {
                    assertTrue(selector.isSelected(song.copy(title = "Updated"), Song::id))
                    assertTrue(MediaVisibility.hidden)
                }
            }
        }
        assertEquals(2 * LibraryDisplay.entries.size, opened)
    }

    @Test
    fun gridInsetsBothPlaybackIndicatorsWithoutNarrowingTheArtist() {
        val width = mutableStateOf(88.dp)
        compose.setContent {
            Column(Modifier.width(width.value).testTag("card")) {
                SongMetadataLine(
                    stacked = true,
                    text = { Box(it.fillMaxWidth().height(20.dp).testTag("artist")) },
                ) {
                    Box(Modifier.size(24.dp).testTag("duration"))
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(20.dp).testTag("download"))
                }
            }
        }
        fun bounds(name: String) = compose.onNodeWithTag(name).fetchSemanticsNode().boundsInRoot
        for (size in listOf(88.dp, 120.dp, 184.dp)) {
            compose.runOnIdle { width.value = size }
            val card = bounds("card")
            val inset = with(compose.density) { 8.dp.roundToPx() }.toFloat()
            assertEquals(card.width, bounds("artist").width, 0.5f)
            assertEquals(inset, bounds("duration").left - card.left, 0.5f)
            assertEquals(inset, card.right - bounds("download").right, 0.5f)
        }
    }

    @Test
    fun gridMovesBySongIdentityAndIgnoresFoldersMissingRowsAndSameKeyMoves() {
        val other = Song.makePlaceholder("second")
        val third = Song.makePlaceholder("third")
        val songs = mutableListOf(song, other, third)
        songs.moveHomeSong(song.id, third.id)
        assertEquals(listOf(other, third, song), songs)
        songs.moveHomeSong("folder:local", song.id)
        songs.moveHomeSong(third.id, "removed")
        songs.moveHomeSong(other.id, other.id)
        assertEquals(listOf(other, third, song), songs)
        songs.moveHomeSong(song.id, other.id)
        assertEquals(listOf(song, other, third), songs)
    }
}
