package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.components.settings.appearance.preview.archive.bundledDefaultTheme
import app.n_zik.android.data.settings.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.options.DefaultPlaybackFadeDuration
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleLanguageKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.videoSubtitlesEnabledKey
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.HomeItemSize
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.player.components.actions.defaultPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.emptyPlayerActionBarTopSlot
import app.n_zik.android.feature.player.components.actions.readPlayerActionBarTopSlots
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.stockLibraryToolbarKeys
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.readHomeToolbar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ThemeStoreStockPreferenceTest {
    init {
        // Only the debug manifest declares the host launched by createComposeRule.
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
    }

    @get:Rule val compose = createComposeRule()

    @Test
    fun `Stock resets inherited header and overlay visuals only with the player group`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-overlays", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-overlays")
        val player = setOf(StoreGroup.PlayerAndQueue)
        for (version in listOf(100, 101)) {
            val saved = bundledDefaultTheme(context, versionCode = version)
            val theme = requireNotNull(saved.theme)
            val doc = saved.document
            val stock = StoreAppearance(doc, doc.length, parseThemeAppearance(doc).toStoreGroups())
            prefs.edit().clear()
                .putBoolean(showTopActionsBarKey, false)
                .putBoolean(autoHideVideoButtonsKey, false)
                .putBoolean(autoHideLyricsButtonsKey, false)
                .putInt(videoSubtitleSizeKey, 20)
                .putBoolean(videoSubtitleBackgroundKey, false)
                .putBoolean(videoSubtitlesEnabledKey, true)
                .putString(videoSubtitleLanguageKey, "fr").commit()
            val before = prefs.all
            val ordinary = requireNotNull(stock.selectedSettings(theme, version, player))
            val undoOrdinary = ordinary.applyTo(prefs, glass)
            assertEquals(20, prefs.getInt(videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE))
            assertFalse(prefs.getBoolean(autoHideLyricsButtonsKey, true))
            undoOrdinary()
            assertEquals(before, prefs.all)

            for (selection in listOf(stock.groups.keys - player, player, stock.groups.keys)) {
                val reset = requireNotNull(stock.selectedSettings(theme, version, selection, bundled = true))
                val undo = reset.applyTo(prefs, glass)
                val resetPlayer = StoreGroup.PlayerAndQueue in selection
                val slots = if (resetPlayer) defaultPlayerActionBarTopSlots else defaultPlayerActionBarTopSlots.map { emptyPlayerActionBarTopSlot }
                assertEquals(slots, readPlayerActionBarTopSlots(prefs))
                assertEquals(resetPlayer, prefs.getBoolean(autoHideVideoButtonsKey, true))
                assertEquals(resetPlayer, prefs.getBoolean(autoHideLyricsButtonsKey, true))
                assertEquals(resetPlayer, prefs.getBoolean(videoSubtitleBackgroundKey, true))
                assertEquals(
                    if (resetPlayer) DEFAULT_VIDEO_SUBTITLE_SIZE else 20,
                    prefs.getInt(videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE),
                )
                assertTrue(prefs.getBoolean(videoSubtitlesEnabledKey, false))
                assertEquals("fr", prefs.getString(videoSubtitleLanguageKey, null))
                undo()
                assertEquals(before, prefs.all)
            }
            val undo = requireNotNull(stock.selectedSettings(theme, version, player, bundled = true)).applyTo(prefs, glass)
            prefs.edit().putInt(videoSubtitleSizeKey, 24).commit()
            undo()
            assertEquals(before + (videoSubtitleSizeKey to 24), prefs.all)
        }
    }

    @Test
    fun `Stock navigation clears the inherited Size fallback and undo respects a later edit`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-display", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-display")
        val lists = listOf(
            HomeSongsToolbarSettingsDialog.portableLists(), HomeArtistsToolbarSettingsDialog.portableLists(),
            HomeAlbumsToolbarSettingsDialog.portableLists(), HomeLibraryToolbarSettingsDialog.portableLists(),
        ).flatMap { it.values }.filter { "display" in it.ids }
        val keys = lists.map { it.visibilityPrefix + "item_size" + it.visibilitySuffix }
        assertTrue("all_alb_item_size" in keys)
        for (version in listOf(100, 101)) {
            val saved = bundledDefaultTheme(context, versionCode = version)
            val theme = requireNotNull(saved.theme)
            val doc = saved.document
            val stock = StoreAppearance(doc, doc.length, parseThemeAppearance(doc).toStoreGroups())
            prefs.edit().clear().apply { keys.forEach { putBoolean(it, false) } }.commit()
            val before = prefs.all
            val layout = requireNotNull(stock.selectedSettings(theme, version, setOf(StoreGroup.PageLayout), bundled = true))
            val undoLayout = layout.applyTo(prefs, glass)
            lists.forEach { assertFalse("display" in it.readHomeToolbar(prefs).visibleIds) }
            undoLayout()
            val nav = requireNotNull(stock.selectedSettings(theme, version, setOf(StoreGroup.Navigation), bundled = true))
            val undo = nav.applyTo(prefs, glass)
            lists.forEach { assertTrue("display" in it.readHomeToolbar(prefs).visibleIds) }
            prefs.edit().putBoolean("all_alb_item_size", true).commit()
            undo()
            assertEquals(before + ("all_alb_item_size" to true), prefs.all)
        }
    }

    @Test
    fun onlyStockPlayerResetReplacesTheFadeAndUndoRestoresDisabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-fade", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-fade")
        for (version in listOf(100, 101)) {
            val saved = bundledDefaultTheme(context, versionCode = version)
            val theme = requireNotNull(saved.theme)
            val doc = saved.document
            val stock = StoreAppearance(doc, doc.length, parseThemeAppearance(doc).toStoreGroups())
            prefs.edit().putString(playbackFadeAudioDurationKey, "Disabled").commit()
            val colors = requireNotNull(stock.selectedSettings(theme, version, setOf(StoreGroup.Colors), bundled = true))
            colors.applyTo(prefs, glass)
            assertEquals("Disabled", prefs.getString(playbackFadeAudioDurationKey, null))
            val player = setOf(StoreGroup.PlayerAndQueue)
            if (version == 100) {
                requireNotNull(stock.selectedSettings(theme, version, player)).applyTo(prefs, glass)
                assertEquals("Disabled", prefs.getString(playbackFadeAudioDurationKey, null))
            }
            val reset = requireNotNull(stock.selectedSettings(theme, version, player, bundled = true))
            val undo = reset.applyTo(prefs, glass)
            assertEquals("300ms", prefs.getEnum(playbackFadeAudioDurationKey, DefaultPlaybackFadeDuration).name)
            undo()
            assertEquals("Disabled", prefs.getString(playbackFadeAudioDurationKey, null))
        }
    }

    @Test
    fun mountedShapePreferenceFollowsStockResetAndUndo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-mounted-shapes", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-mounted-shapes")
        val previewContext = ThemePreviewContext(context, prefs)
        val saved = bundledDefaultTheme(context)
        val document = saved.document
        val stock = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())
        val settings = requireNotNull(stock.selectedSettings(
            requireNotNull(saved.theme), 100, setOf(StoreGroup.Animations), bundled = true,
        ))
        lateinit var setEnabled: (Boolean) -> Unit
        lateinit var undo: () -> Unit
        var displayed = false
        compose.setContent {
            CompositionLocalProvider(LocalContext provides previewContext) {
                val (enabled, setter) = rememberPreference(m3eAlwaysShowShapesKey, false)
                displayed = enabled
                setEnabled = setter
            }
        }

        compose.runOnIdle {
            assertFalse(displayed)
            assertFalse(prefs.contains(m3eAlwaysShowShapesKey))
            setEnabled(true)
        }
        compose.runOnIdle {
            assertTrue(displayed)
            assertTrue(prefs.getBoolean(m3eAlwaysShowShapesKey, false))
            undo = settings.applyTo(prefs, glass)
        }
        compose.runOnIdle {
            assertFalse(displayed)
            assertFalse(prefs.contains(m3eAlwaysShowShapesKey))
            undo()
        }
        compose.runOnIdle {
            assertTrue(displayed)
            assertTrue(prefs.getBoolean(m3eAlwaysShowShapesKey, false))
        }
    }

    @Test
    fun stockToolbarResetUsesNewDefaultsAndRespectsSelectedSections() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-toolbar-reset", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-toolbar-reset")
        val saved = bundledDefaultTheme(context)
        val document = saved.document
        val stock = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())
        val album = ToolbarSurface.ALBUM_ONLINE
        val playerTop = ToolbarSurface.PLAYER_TOP
        val queue = ToolbarSurface.QUEUE
        val toolbarOrder = """["download","shuffle"]"""
        val legacyToolbar = stockLibraryToolbarKeys().first()
        prefs.edit().putString(album.orderKey, toolbarOrder)
            .putBoolean(album.visibilityKey(ToolbarAction.SHUFFLE), false)
            .putString(legacyToolbar, """["search"]""")
            .putString(miniPlayerButtonOrderKey, """["queue"]""")
            .putString(playerActionBarButtonOrderKey, """["lyrics"]""")
            .putString(playerActionBarWidthKey, PlayerActionBarWidth.Big.name)
            .putBoolean(playerActionBarFollowsTimelineKey, true)
            .putBoolean(actionspacedevenlyKey, false)
            .putString(playerTop.orderKey, """["audioVideo"]""")
            .putString(queue.orderKey, """["search"]""").commit()

        val reset = requireNotNull(stock.selectedSettings(requireNotNull(saved.theme), 100, setOf(StoreGroup.Navigation), bundled = true))
        val undo = reset.applyTo(prefs, glass)
        assertEquals(album.actions, album.readVisibleActions(prefs))
        assertFalse(prefs.contains(legacyToolbar))
        assertEquals("""["queue"]""", prefs.getString(miniPlayerButtonOrderKey, null))
        assertEquals(PlayerActionBarWidth.Big, prefs.getEnum(playerActionBarWidthKey, PlayerActionBarWidth.Medium))
        assertFalse(prefs.getBoolean(actionspacedevenlyKey, true))
        undo()
        assertEquals(toolbarOrder, prefs.getString(album.orderKey, null))
        assertFalse(ToolbarAction.SHUFFLE in album.readVisibleActions(prefs))
        assertTrue(prefs.contains(legacyToolbar))

        val selected = setOf(StoreGroup.PlayerAndQueue)
        val ordinaryTheme = requireNotNull(stock.selectedSettings(requireNotNull(saved.theme), 100, selected))
        val undoOrdinary = ordinaryTheme.applyTo(prefs, glass)
        assertEquals(PlayerActionBarWidth.Big, prefs.getEnum(playerActionBarWidthKey, PlayerActionBarWidth.Medium))
        assertTrue(prefs.getBoolean(playerActionBarFollowsTimelineKey, false))
        assertFalse(prefs.getBoolean(actionspacedevenlyKey, true))
        undoOrdinary()

        val playerReset = requireNotNull(stock.selectedSettings(requireNotNull(saved.theme), 100, selected, bundled = true))
        val undoPlayerReset = playerReset.applyTo(prefs, glass)
        assertFalse(prefs.contains(playerTop.orderKey))
        assertFalse(prefs.contains(queue.orderKey))
        assertFalse(prefs.contains(miniPlayerButtonOrderKey))
        assertFalse(prefs.contains(playerActionBarButtonOrderKey))
        assertFalse(prefs.contains(playerActionBarWidthKey))
        assertFalse(prefs.contains(playerActionBarFollowsTimelineKey))
        assertFalse(prefs.contains(actionspacedevenlyKey))
        assertTrue(prefs.getBoolean(actionspacedevenlyKey, SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT))
        assertEquals(PlayerActionBarWidth.Medium, prefs.getEnum(playerActionBarWidthKey, PlayerActionBarWidth.Medium))
        assertEquals(toolbarOrder, prefs.getString(album.orderKey, null))
        undoPlayerReset()
        assertEquals(PlayerActionBarWidth.Big, prefs.getEnum(playerActionBarWidthKey, PlayerActionBarWidth.Medium))
        assertTrue(prefs.getBoolean(playerActionBarFollowsTimelineKey, false))
        assertFalse(prefs.getBoolean(actionspacedevenlyKey, true))
        assertEquals("""["lyrics"]""", prefs.getString(playerActionBarButtonOrderKey, null))
        assertEquals("""["queue"]""", prefs.getString(miniPlayerButtonOrderKey, null))
    }

    @Test
    fun stockRestoresEveryLayoutWithoutChangingTheUsersMediaVisibility() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("stock-library", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-library")
        val displays = listOf(
            Preference.HOME_SONGS_DISPLAY, Preference.HOME_ARTIST_DISPLAY,
            Preference.HOME_ALBUM_DISPLAY, Preference.HOME_LIBRARY_DISPLAY,
        )
        val presets = Preference.SEARCH_DISPLAYS + Preference.QUEUE_DISPLAY
        val songsSize = Preference.HOME_SONGS_ITEM_SIZE
        for (version in listOf(100, 101)) {
            val saved = bundledDefaultTheme(context, versionCode = version)
            val doc = saved.document
            val stock = StoreAppearance(doc, doc.length, parseThemeAppearance(doc).toStoreGroups())
            prefs.edit().apply {
                displays.forEach { putString(it.key, LibraryDisplay.DETAILED.name) }
                presets.forEach { putString(it.key, DisplayPreset.GRID_LARGE.name) }
                putString(songsSize.key, HomeItemSize.BIG.name)
                putBoolean(hideMediaKey, true)
            }.commit()
            val reset = requireNotNull(stock.selectedSettings(
                requireNotNull(saved.theme), version, setOf(StoreGroup.PageLayout), bundled = true,
            ))
            val undo = reset.applyTo(prefs, glass)
            displays.forEach { assertEquals(it.default, prefs.getEnum(it.key, it.default)) }
            presets.forEach { assertEquals(it.default, prefs.getEnum(it.key, it.default)) }
            assertEquals(HomeItemSize.SMALL, prefs.getEnum(songsSize.key, songsSize.default))
            assertTrue(prefs.getBoolean(hideMediaKey, false))
            undo()
            displays.forEach { assertEquals(LibraryDisplay.DETAILED, prefs.getEnum(it.key, it.default)) }
            presets.forEach { assertEquals(DisplayPreset.GRID_LARGE, prefs.getEnum(it.key, it.default)) }
            assertEquals(HomeItemSize.BIG, prefs.getEnum(songsSize.key, songsSize.default))
            assertTrue(prefs.getBoolean(hideMediaKey, false))
        }
    }

}
