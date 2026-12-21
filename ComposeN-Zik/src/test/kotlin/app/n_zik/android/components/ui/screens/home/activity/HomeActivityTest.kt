package app.n_zik.android.components.ui.screens.home.activity

import java.time.LocalDate
import java.util.Locale
import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.ui.screens.home.feed.sections.homeSectionOrder
import app.n_zik.android.components.ui.screens.home.loading.ProgressiveShelfHost
import app.n_zik.android.components.ui.screens.home.loading.ProgressiveShelfItem
import app.n_zik.android.components.ui.screens.home.playback.playbackCards
import app.n_zik.android.components.ui.screens.home.playback.resolveShelf
import app.n_zik.android.components.ui.screens.home.playback.tagTracks
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutBadges
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutCover
import app.n_zik.android.core.metadata.EXPLICIT_PREFIX
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.history.activity.HistoryActivity
import app.n_zik.android.ui.screens.history.activity.homeSectionLabel
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.utils.media.historyEvent
import app.n_zik.android.utils.media.localHomeSection
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-w360dp-h640dp")
class HomeActivityTest {
    // runBlocking lets synchronous JUnit methods await suspend calls before checking results.
    @Test
    fun `artists alone supply the whole chart to both playback actions`() = runBlocking {
        val artists = (1..5).map { index ->
            Innertube.ArtistItem(
                info = Innertube.Info("Artist $index", NavigationEndpoint.Endpoint.Browse(browseId = "UC$index")),
                subscribersCountText = null,
                thumbnail = null,
            )
        }
        val cards = Innertube.ChartsPage(artists = artists).playbackCards()
        assertEquals(artists, cards)
        val tracks = resolveShelf(cards) { card ->
            if (card.key == "UC2") error("unavailable")
            listOf(card.key, "shared").map { MediaItem.Builder().setMediaId(it).build() }
        }
        assertEquals(listOf("UC1", "shared", "UC3", "UC4", "UC5"), tracks.map { it.mediaId })
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shelf playback tags each track without leaking the previous collection`() {
        val songs = listOf("one", "two").map { MediaItem.Builder().setMediaId(it).build() }
        val collection = HomeShortcut("playlist", "42", "Mix", "art")
        val tagged = collection.tagTracks(songs)
        tagged.forEach {
            val event = it.historyEvent(it.mediaId, 1, 2, false)
            assertEquals("playlist", event.sourceType)
            assertEquals("42", event.sourceId)
            assertEquals("Mix", event.sourceTitle)
            assertEquals("art", event.sourceThumbnail)
        }
        val favorite = HomeShortcut("favorites", "", "Favorites").tagTracks(tagged).first()
        val event = favorite.historyEvent("one", 1, 2, false)
        assertEquals("favorites", event.sourceType)
        assertEquals(null, event.sourceId)
        assertEquals(null, event.sourceTitle)
        assertEquals(null, event.sourceThumbnail)
        assertEquals(null, songs.first().historyEvent("one", 1, 2, false).sourceType)
    }

    @Test
    fun `rewind writes a playlist event but keeps its original shortcut`() {
        val shortcut = HomeShortcut("rewindPlaylist", "1", "Rewind")
        val song = MediaItem.Builder().setMediaId("one").build()
        val event = shortcut.tagTracks(listOf(song)).single().historyEvent("one", 1, 2, false)
        assertEquals("playlist", event.sourceType)
        assertEquals("1", event.sourceId)
        val data = HomeActivityData(
            recent = listOf(activity),
            library = listOf(HomeShortcut("favorites", "", "Favorites"), shortcut),
        )
        assertEquals(shortcut, homeShortcuts(data, emptyList(), online = false, parental = false).first())
    }

    @Test
    fun `home section labels follow the current locale while remote names stay unchanged`() {
        val section = localHomeSection("history")
        val locale = mutableStateOf(Locale.ENGLISH)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale.value) }
            val localized = LocalContext.current.createConfigurationContext(configuration)
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalContext provides localized) {
                BasicText(homeSectionLabel(section) + " / " + homeSectionLabel("History"))
            }
        }
        compose.onNodeWithText("History / History").assertIsDisplayed()
        compose.runOnIdle { locale.value = Locale.forLanguageTag("es") }
        compose.onNodeWithText("Historial / History").assertIsDisplayed()
    }

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private val activity = HistoryActivity(
        "played", LocalDate.of(2026, 12, 1), "playlist", "1", "Original", null, false, 1L,
        listOf(Song("song", "Song", durationText = null, thumbnailUrl = null)),
    )

    @Test
    fun `shimmer fills a full shortcut including the label area`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                ProgressiveShelfHost {
                    ProgressiveShelfItem("favorite", placeholder = {
                        QuickAccessPlaceholder(Modifier.testTag("loading"))
                    }) {
                        Box(Modifier.size(164.dp, 54.dp))
                    }
                }
            }
        }
        compose.onNodeWithTag("loading", useUnmergedTree = true).assertWidthIsEqualTo(164.dp).assertHeightIsEqualTo(54.dp)
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("loading", useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `old layouts gain adjacent sections and customized layouts keep their order`() {
        val old = homeSectionOrder("""["my_top","tips","my_top","charts","removed"]""")
        assertEquals(listOf("my_top", "quick_access", "tips", "history", "charts"), old.take(5))
        assertEquals(buildSectionDefs().keys, old.toSet())
        assertEquals(old.size, old.toSet().size)
        val moved = homeSectionOrder("""["history","charts","quick_access","tips"]""")
        assertEquals(listOf("history", "charts", "quick_access", "tips"), moved.take(4))
        assertEquals(listOf("quick_access", "tips", "history"), homeSectionOrder("").take(3))
    }

    @Test
    fun `context outranks library and online fallback without reviving deleted playlists`() {
        val playlist = HomeShortcut("playlist", "1", "Renamed")
        val favorites = HomeShortcut("favorites", "", "Favorites")
        val artist = HomeShortcut("artist", "1", "Artist")
        val data = HomeActivityData(
            recent = listOf(activity.copy(sourceId = "deleted"), activity, activity),
            library = listOf(favorites, playlist, artist.copy(title = EXPLICIT_PREFIX + "hidden")),
        )
        assertEquals(listOf(playlist, favorites), homeShortcuts(data, listOf(artist), online = false, parental = true))
        assertEquals(listOf(playlist, favorites, artist), homeShortcuts(data, listOf(artist), online = true, parental = true))
        assertEquals(listOf(artist), homeShortcuts(HomeActivityData(), listOf(artist), online = true, parental = false))
    }

    @Test
    fun `liked shortcut badge straddles the artwork edge like the library badge`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.testTag("artwork")) {
                        ShortcutCover(
                            HomeShortcut("track", "song", "Track"),
                            CircleShape,
                            badges = ShortcutBadges(likes = mapOf("song" to true)),
                        )
                    }
                }
            }
        }
        val cover = compose.onNodeWithTag("artwork").getUnclippedBoundsInRoot()
        val heart = compose.onNodeWithContentDescription("Favorites").getUnclippedBoundsInRoot()
        assertEquals(6f, (cover.left - heart.left).value, 0.6f)
        assertEquals(6f, (heart.right - cover.left).value, 0.6f)
    }

    @Test
    fun `shortcuts keep the common card insets below the header and inside the rail`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                QuickAccessSection(
                    pool = listOf(HomeShortcut("artist", "1", "First"), HomeShortcut("artist", "2", "Second")),
                    padding = PaddingValues(start = 24.dp, end = 12.dp),
                    onOpen = {},
                    config = ShortcutConfig(),
                    onChange = {},
                    onReplace = {},
                )
            }
        }
        val header = compose.onNodeWithText("Quick access").getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText("First").getUnclippedBoundsInRoot()
        val last = compose.onNodeWithText("Second").getUnclippedBoundsInRoot()
        assertEquals(8f, (first.top - header.bottom).value, 0.6f)
        assertEquals(40f, first.left.value, 0.6f)
        assertEquals(28f, (header.right - last.right).value, 0.6f)
        assertEquals(8f, (last.left - first.right).value, 0.6f)
    }

    @Test
    fun `long press replaces just one of eight visible shortcuts and tap opens the replacement`() {
        val pool = mutableStateOf((1..9).map { HomeShortcut("artist", "$it", "Artist $it") })
        var opened = ""
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                QuickAccessSection(
                    pool.value, PaddingValues(), { opened = it.id }, ShortcutConfig(),
                    onChange = { error("Replacement persisted") },
                    onReplace = {
                        pool.value = ShortcutConfig().resolve(pool.value, emptyList(), false, replaced = setOf(it))
                    },
                )
            }
        }
        compose.onNodeWithText("Artist 9").assertDoesNotExist()
        compose.onNodeWithText("Artist 2").performTouchInput { longClick() }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Artist 2").performTouchInput { longClick() }
        compose.onNodeWithText("Replace shortcut").performClick()
        compose.onNodeWithText("Artist 2").assertDoesNotExist()
        compose.onNodeWithText("Artist 9").performClick()
        assertEquals("9", opened)
        assertEquals(listOf("1", "9", "3", "4", "5", "6", "7", "8"), pool.value.map { it.id })
    }

    @Test
    fun `long press can pin and hide a recommendation without opening it`() {
        val artist = HomeShortcut("artist", "id", "Artist")
        val config = mutableStateOf(ShortcutConfig())
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                QuickAccessSection(
                    pool = listOf(artist),
                    padding = PaddingValues(),
                    onOpen = { error("Opened on long press") },
                    config = config.value,
                    onChange = { config.value = it },
                    onReplace = { error("Hide was temporary") },
                )
            }
        }
        compose.onNodeWithText("Artist").performTouchInput { longClick() }
        compose.onNodeWithText("Pin shortcut").performClick()
        compose.runOnIdle { assertEquals(listOf(artist), config.value.pins) }
        compose.onNodeWithText("Artist").performTouchInput { longClick() }
        compose.onNodeWithText("Hide shortcut").performClick()
        compose.runOnIdle { assertEquals(listOf(artist.key), config.value.hidden) }
    }

    @Test
    fun `recent plays and additions expose separate song and history actions`() {
        var played = ""
        var opened = false
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                HomeHistorySection(
                    listOf(activity, activity.copy(key = "added", added = true, sourceType = "favorites")),
                    PaddingValues(), { opened = true }, { played = it.id },
                )
            }
        }
        compose.onNodeWithText("Favorites").assertIsDisplayed()
        compose.onNodeWithText("1 song added · Playlist").assertIsDisplayed()
        compose.onNodeWithText("1 song played · Playlist").assertIsDisplayed()
        compose.onNodeWithText("Original").performClick()
        assertEquals("song", played)
        assertFalse(opened)
        compose.onNodeWithText("History").performClick()
        assertEquals(true, opened)
    }
}
