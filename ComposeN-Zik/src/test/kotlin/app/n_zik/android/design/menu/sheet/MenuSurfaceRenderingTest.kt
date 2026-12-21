package app.n_zik.android.design.menu.sheet

import android.app.Application
import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.feature.player.menu.VolumeRow
import app.n_zik.android.feature.player.menu.audioOptionSelection
import app.n_zik.android.feature.library.playlists.menu.picker.menuItemCount
import app.n_zik.android.feature.library.songs.menu.SongMenuSurface
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionToolbar
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuSurfaceRenderingTest {
    private val menuSurfaceToneScenarios by lazy {
        MenuSurfaceToneScenarios(
            composeRule,
            context,
            elevatedPitchBlack,
            recessedPitchBlack,
        )
    }

    @get:Rule val composeRule = createComposeRule()

    @Test fun compactCollectionActionsKeepTheirAccessibleLabels() {
        var clicked = false
        val appearance = Appearance(
            DefaultDarkColorPalette,
            Typography.fallback,
            RoundedCornerShape(8.dp),
            RoundedCornerShape(8.dp),
            RoundedCornerShape(8.dp),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                CollectionToolbar(bookmark = {}, showBookmark = false, actions = listOf({
                    HeaderIconButton(
                        onClick = { clicked = true },
                        icon = R.drawable.add_in_playlist,
                        color = Color.White,
                        contentDescription = "Add to playlist",
                    )
                }))
            }
        }
        composeRule.onNodeWithContentDescription("Add to playlist").performClick()
        composeRule.runOnIdle { assertTrue(clicked) }
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var previousProfile: String? = null
    private val elevatedPitchBlack = Color(0xFF1A1A1A)
    private val recessedPitchBlack = Color(0xFF101010)

    @Before
    fun isolateProfile() {
        previousProfile = context.profilePreferences.getString(activeProfileKey, null)
        setActiveProfile("menu_surface_rendering_test", context)
        context.preferences.edit().clear().putBoolean(glassEnabledKey, false).commit()
        GlassStore(context).reset()
    }

    @After
    fun restoreProfile() {
        context.preferences.edit().clear().commit()
        GlassStore(context).reset()
        context.profilePreferences.edit().putString(activeProfileKey, previousProfile).commit()
    }

    @Test
    fun `grid menu renders separate tones and retains pitch black elevated surfaces`() {
        menuSurfaceToneScenarios.verifySurfaces(grid = true)
    }

    @Test
    fun `list menu renders separate tones and retains pitch black elevated surfaces`() {
        menuSurfaceToneScenarios.verifySurfaces(grid = false)
    }

    @Test
    fun `guarded collection actions route list and grid taps through the guard`() {
        val useGrid = mutableStateOf(false)
        var guardedClicks = 0
        var delegateClicks = 0
        val delegate = object : MenuIcon {
            override val iconId = R.drawable.trash
            @get:Composable
            override val menuIconTitle: String get() = "Collection action"
            override fun onShortClick() { delegateClicks++ }
        }
        val guarded = delegate.withMenuClick { guardedClicks++ }
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(
            colorPalette = ColorPalette.fallback, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) { item { guarded.GridMenuItem() } }
                } else {
                    ListMenu.Menu(showDragHandle = false) { guarded.ListMenuItem() }
                }
            }
        }

        composeRule.onNodeWithText("Collection action").performClick()
        composeRule.runOnIdle { useGrid.value = true }
        composeRule.onNodeWithText("Collection action").performClick()

        composeRule.runOnIdle {
            assertEquals(2, guardedClicks)
            assertEquals(0, delegateClicks)
        }
    }

    @Test
    fun `audio option forwards its role and selection through list and grid rows`() {
        val useGrid = mutableStateOf(false)
        val selected = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(
            colorPalette = ColorPalette.fallback, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val optionModifier = Modifier.audioOptionSelection(selected.value)
                val select = { selected.value = true }
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) {
                        item {
                            GridMenu.Entry("Speaker", icon = {}, modifier = optionModifier, onClick = select)
                        }
                    }
                } else {
                    ListMenu.Menu(showDragHandle = false) {
                        ListMenu.Entry("Speaker", icon = {}, modifier = optionModifier, onClick = select)
                    }
                }
            }
        }

        val speaker = composeRule.onNodeWithText("Speaker")
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        speaker.assert(radio).assertIsNotSelected().performClick().assertIsSelected()
        composeRule.runOnIdle { useGrid.value = true }
        speaker.assert(radio).assertIsSelected()
        composeRule.runOnIdle { selected.value = false }
        speaker.assertIsNotSelected().performClick().assertIsSelected()
    }

    @Test
    fun `audio volume exposes a named disabled slider when its route locks changes`() {
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(
            colorPalette = ColorPalette.fallback, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                VolumeRow(currentVolume = 5f, maxVolume = 10f, enabled = false, onVolumeChange = {})
            }
        }
        val slider = composeRule.onNodeWithContentDescription(context.getString(R.string.player_statistics_volume_label))
        slider.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertIsNotEnabled()
    }

    @Test
    fun `playlist menus show the correct count unit for saved podcasts`() {
        val podcast = PlaylistPreview(Playlist(name = "Saved podcast", browseId = "MPSPPLexample"), 3)
        val playlist = PlaylistPreview(Playlist(name = "Local playlist"), 3)
        composeRule.setContent {
            Column {
                BasicText(podcast.menuItemCount())
                BasicText(playlist.menuItemCount())
            }
        }

        val resources = context.resources
        composeRule.onNodeWithText(resources.getQuantityString(R.plurals.sync_detail_episodes, 3, 3)).assertExists()
        composeRule.onNodeWithText(resources.getQuantityString(R.plurals.library_song_count, 3, 3)).assertExists()
    }

    @Test
    fun `only the visible trailing header action responds to touch in list and grid`() {
        val selectedGrid = mutableStateOf(false)
        var activations = 0
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(
            colorPalette = ColorPalette.fallback, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Box(Modifier.size(300.dp).testTag("menu-header-container")) {
                    if (selectedGrid.value) {
                        GridMenu.Menu(showDragHandle = false, title = "Menu", headerTrailing = {
                            Box(Modifier.size(48.dp).clickable { activations++ })
                        }) {}
                    } else {
                        ListMenu.Menu(showDragHandle = false, title = "Menu", headerTrailing = {
                            Box(Modifier.size(48.dp).clickable { activations++ })
                        }) {}
                    }
                }
            }
        }
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle {
                selectedGrid.value = grid
                activations = 0
            }
            composeRule.onNodeWithTag("menu-header-container").performTouchInput {
                click(Offset(width * 0.08f, height * 0.08f))
            }
            composeRule.runOnIdle { assertEquals("grid=$grid has no mirrored action", 0, activations) }
            composeRule.onNodeWithTag("menu-header-container").performTouchInput {
                click(Offset(width * 0.92f, height * 0.08f))
            }
            composeRule.runOnIdle { assertEquals("grid=$grid exposes the trailing action", 1, activations) }
        }
    }

    @Test
    fun `standalone list and grid retain separate translucent theme surfaces`() =
        menuSurfaceToneScenarios.`standalone list and grid retain separate translucent theme surfaces`()

    @Test
    fun `song header and both action layouts retain translucent theme tones and original divider`() =
        menuSurfaceToneScenarios.`song header and both action layouts retain translucent theme tones and original divider`()

    @Test
    fun `song list and grid scroll content beneath navigation inset with either material`() {
        val selected = mutableStateOf(true to true)
        val backdrop = Color(0xFF00C853)
        val body = Color(0xFFFF0000)
        lateinit var composeView: View
        var navigationInsetPx = 0
        val shape = RoundedCornerShape(24.dp)
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        composeRule.setContent {
            composeView = LocalView.current
            navigationInsetPx = WindowInsets.navigationBars.getBottom(LocalDensity.current)
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val (grid, glass) = selected.value
                key(grid, glass) {
                    Box(Modifier.size(300.dp).background(backdrop).testTag("inset-menu")) {
                        SongMenuSurface(header = { Box(Modifier.fillMaxWidth().height(60.dp)) }) {
                            if (grid) {
                                GridMenu.Menu(showDragHandle = false, drawSurface = false) {
                                    items(40, key = { it }, contentType = { "action" }) {
                                        Box(Modifier.fillMaxWidth().height(40.dp).background(body))
                                    }
                                }
                            } else {
                                ListMenu.Menu(showDragHandle = false, drawSurface = false) {
                                    repeat(40) {
                                        Box(Modifier.fillMaxWidth().height(40.dp).background(body))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(composeView, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                .build())
        }
        composeRule.runOnIdle { assertEquals(48, navigationInsetPx) }
        for (glass in listOf(true, false)) {
            for (grid in listOf(true, false)) {
                composeRule.runOnIdle {
                    context.preferences.edit().putBoolean(glassEnabledKey, glass).commit()
                    selected.value = grid to glass
                }
                repeat(2) { pass ->
                    val pixels = composeRule.onNodeWithTag("inset-menu").captureToImage().toPixelMap()
                    assertEquals(
                        "grid=$grid glass=$glass pass=$pass: scroll content reaches navigation area",
                        body.toArgb(), pixels[pixels.width / 4, pixels.height - 8].toArgb(),
                    )
                    if (pass == 0) composeRule.onAllNodes(hasScrollAction())[0]
                        .performTouchInput { swipeUp() }
                }
            }
        }
    }

    @Test
    fun `normal headers and headerless menus retain rounded top clipping over a backdrop`() =
        menuSurfaceToneScenarios.`normal headers and headerless menus retain rounded top clipping over a backdrop`()

}
