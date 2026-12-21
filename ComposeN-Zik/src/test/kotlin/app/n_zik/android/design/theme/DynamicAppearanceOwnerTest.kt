package app.n_zik.android.design.theme

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.feature.player.components.artwork.ArtworkColorKey
import app.n_zik.android.feature.player.components.artwork.ArtworkColorRepository
import app.n_zik.android.feature.player.components.artwork.ArtworkColorSnapshot
import app.n_zik.android.feature.player.components.artwork.ArtworkDisplayColors
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@OptIn(ExperimentalCoroutinesApi::class)
class DynamicAppearanceOwnerTest {
    private val preferences: SharedPreferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("dynamic-owner", Context.MODE_PRIVATE).apply { edit().clear().commit() }
    private val bright = dynamicColorPaletteOf(Color(0xffaaaaaa), false)
    private val dark = dynamicColorPaletteOf(Color(0xff555555), true)
    private var appearance = Appearance(bright, Typography.fallback, CircleShape, CircleShape, CircleShape)
    private val bars = mutableListOf<Boolean>()
    private val widgets = mutableListOf<ColorPalette>()

    private fun preference(key: String, value: String) {
        preferences.edit().putString(key, value).commit()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun toggle(enabled: Boolean) {
        preferences.edit().putBoolean(dynamicThemeRespectBrightnessKey, enabled).commit()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `late metadata replaces the previous palette in a single animated update`() = runTest {
        val previous = dynamicColorPaletteOf(Color.Red, true)
        val incoming = dynamicColorPaletteOf(Color.Blue, true)
        val updates = mutableListOf<Pair<ColorPalette, Boolean>>()
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { url, _ ->
            if (url == "previous") previous else incoming
        }, { appearance }, { next, animate ->
            appearance = next
            updates += next.colorPalette to animate
        }, {}, {}, StandardTestDispatcher(testScheduler))

        owner.refresh("previous")
        testScheduler.runCurrent()
        owner.refresh(null, animate = true, awaitArtworkMetadata = true)
        testScheduler.advanceTimeBy(100)
        assertEquals(listOf(previous to false), updates)

        owner.refresh("incoming", animate = true, awaitArtworkMetadata = true)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(previous to false, incoming to true), updates)

        owner.refresh(null, animate = true, awaitArtworkMetadata = true)
        testScheduler.advanceUntilIdle()
        assertEquals(3, updates.size)
        assertTrue(updates.last().second)
        assertTrue(updates.last().first != incoming)
    }

    @Test fun `failed artwork extraction replaces the previous palette and artwork tint with the default fallback`() = runTest {
        val previous = dynamicColorPaletteOf(Color(0xffad8300), true)
        val snapshot = ArtworkColorSnapshot(
            lightPalette = null, darkPalette = previous, lightColors = null, darkColors = null,
            fallbackDominant = previous.accent, isMonochrome = false,
        )
        val updates = mutableListOf<Pair<ColorPalette, Boolean>>()
        val artworkUpdates = mutableListOf<Pair<ArtworkDisplayColors?, Boolean>>()
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { _, _ -> error("Compatibility loader unused") },
            { appearance }, { next, animate ->
                appearance = next
                updates += next.colorPalette to animate
            }, { bars += it }, { widgets += it }, StandardTestDispatcher(testScheduler),
            loadArtwork = { url ->
                if (url != "previous") throw IllegalArgumentException("Artwork bitmap has no color space")
                snapshot
            }, publishArtwork = { colors, animate -> artworkUpdates += colors to animate })

        owner.refresh("previous")
        testScheduler.runCurrent()
        owner.refresh("unreadable", animate = true)
        testScheduler.runCurrent()

        val fallback = dynamicArtworkFallback(isDark = true)
        assertEquals(listOf(previous to false, fallback to true), updates)
        assertEquals(listOf(snapshot.display(isDark = true, keepDark = false) to false, null to true), artworkUpdates)
        assertEquals(fallback.text, appearance.typography.s.color)
        assertEquals(listOf(previous, fallback), widgets)
    }

    @Test fun `real preference listener toggles cached raw artwork and publishes all consumers without reloading`() = runTest {
        var loads = 0
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { _, _ -> loads++; bright },
            { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        try {
            owner.refresh("same-cover")
            testScheduler.runCurrent()
            assertFalse(appearance.colorPalette.isDark)
            toggle(true)
            assertTrue(appearance.colorPalette.isDark)
            assertEquals(appearance.colorPalette.text, appearance.typography.s.color)
            assertEquals(true, bars.last())
            assertEquals(appearance.colorPalette, widgets.last())
            toggle(false)
            assertEquals(bright, appearance.colorPalette)
            assertEquals(bright.text, appearance.typography.s.color)
            assertEquals(false, bars.last())
            assertEquals(bright, widgets.last())
            assertEquals(1, loads)
        } finally { owner.close() }
    }

    @Test fun `Light mode preference toggles monochrome dark and restores raw palette without reload`() = runTest {
        preference(colorPaletteModeKey, "Light")
        var loads = 0
        val owner = DynamicAppearanceOwner(preferences, this, { false }, { _, isDark ->
            assertFalse(isDark)
            loads++
            bright
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        try {
            owner.refresh("same-light-cover")
            testScheduler.runCurrent()
            assertEquals(bright, appearance.colorPalette)
            toggle(true)
            assertEquals(dynamicColorPaletteOf(bright.accent, true), appearance.colorPalette)
            assertEquals(appearance.colorPalette.text, appearance.typography.s.color)
            assertTrue(bars.last())
            assertEquals(appearance.colorPalette, widgets.last())
            toggle(false)
            assertEquals(bright, appearance.colorPalette)
            assertEquals(bright.text, appearance.typography.s.color)
            assertFalse(bars.last())
            assertEquals(bright, widgets.last())
            assertEquals(1, loads)
        } finally { owner.close() }
    }

    @Test fun `toggle during new artwork extraction keeps that request and applies latest preference without reload`() = runTest {
        val pending = CompletableDeferred<ColorPalette>()
        var loads = 0
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { url, _ ->
            loads++
            if (url == "new") pending.await() else bright
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        try {
            owner.refresh("old")
            testScheduler.runCurrent()
            owner.refresh("new")
            testScheduler.runCurrent()
            toggle(true)
            assertEquals(bright, appearance.colorPalette)
            val newRaw = dynamicColorPaletteOf(Color(0xffcccccc), false)
            pending.complete(newRaw)
            testScheduler.runCurrent()
            assertTrue(appearance.colorPalette.isDark)
            assertEquals(newRaw.accent, appearance.colorPalette.accent)
            toggle(false)
            assertEquals(newRaw, appearance.colorPalette)
            assertEquals(2, loads)
        } finally { owner.close() }
    }

    @Test fun `superseded non cooperative extraction cannot overwrite or save cached toggle result`() = runTest {
        val pending = CompletableDeferred<ColorPalette>()
        var loads = 0
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { _, _ ->
            loads++
            if (loads == 1) bright else withContext(NonCancellable) { pending.await() }
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        try {
            owner.refresh("same")
            testScheduler.runCurrent()
            owner.refresh("same")
            testScheduler.runCurrent()
            toggle(true)
            val latest = appearance
            val saved = widgets.toList()
            pending.complete(dynamicColorPaletteOf(Color.Red, true))
            testScheduler.runCurrent()
            assertEquals(latest, appearance)
            assertEquals(saved, widgets)
            toggle(false)
            assertEquals(bright, appearance.colorPalette)
            assertEquals(2, loads)
        } finally { owner.close() }
    }

    @Test fun `mode and System changes extract compatible raw palette and keep pitch black readable`() = runTest {
        var systemDark = true
        val extractionModes = mutableListOf<Boolean>()
        val owner = DynamicAppearanceOwner(preferences, this, { systemDark }, { _, isDark ->
            extractionModes += isDark
            if (isDark) bright else dark
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        try {
            toggle(true)
            preference(colorPaletteModeKey, "System")
            owner.refresh("same")
            testScheduler.runCurrent()
            assertTrue(appearance.colorPalette.isDark)
            systemDark = false
            owner.refresh("same")
            testScheduler.runCurrent()
            assertTrue(appearance.colorPalette.isDark)
            toggle(false)
            assertEquals(dark, appearance.colorPalette)
            preference(colorPaletteModeKey, "PitchBlack")
            owner.refresh("same")
            testScheduler.runCurrent()
            assertEquals(Color.Black, appearance.colorPalette.background0)
            assertEquals(Color.White, appearance.typography.s.color)
            assertTrue(bars.last())
            assertEquals(listOf(true, false, true), extractionModes)
        } finally { owner.close() }
    }

    @Test fun `pure black on light system retains artwork accents through each track update`() = runTest {
        val extractionModes = mutableListOf<Boolean>()
        val owner = DynamicAppearanceOwner(preferences, this, { false }, { url, isDark ->
            extractionModes += isDark
            dynamicColorPaletteOf(if (url == "red") Color.Red else Color.Blue, isDark)
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        preference(colorPaletteModeKey, "PureBlack")
        owner.start()
        try {
            for (url in listOf("red", "blue")) {
                owner.refresh(url)
                testScheduler.runCurrent()
                val expected = dynamicColorPaletteOf(if (url == "red") Color.Red else Color.Blue, true)
                assertEquals(expected.accent, appearance.colorPalette.accent)
                assertEquals(expected.onAccent, appearance.colorPalette.onAccent)
                assertEquals(Color.Black, appearance.colorPalette.background0)
                assertEquals(Color.Black, appearance.colorPalette.background4)
                assertEquals(Color.White, appearance.typography.s.color)
                assertTrue(bars.last())
            }
            assertEquals(listOf(true, true), extractionModes)
        } finally { owner.close() }
    }

    @Test fun `leaving Dynamic and disposing prevents late publication and preference callbacks`() = runTest {
        val pending = CompletableDeferred<ColorPalette>()
        val owner = DynamicAppearanceOwner(preferences, this, { true }, { _, _ ->
            withContext(NonCancellable) { pending.await() }
        }, { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler))
        owner.start()
        owner.refresh("pending")
        testScheduler.runCurrent()
        preference(colorPaletteNameKey, "Default")
        owner.cancel()
        pending.complete(bright)
        testScheduler.runCurrent()
        assertTrue(widgets.isEmpty())
        owner.close()
        preference(colorPaletteNameKey, "Dynamic")
        toggle(true)
        assertTrue(bars.isEmpty())
    }
    @Test fun `production raw snapshot derives all tones without repeating shared analysis and restores filtered fallback`() = runTest {
        val raw = ArtworkColorSnapshot(
            lightPalette = null, darkPalette = null, lightColors = null, darkColors = null,
            fallbackDominant = Color.White, isMonochrome = true)
        val repository = ArtworkColorRepository(backgroundScope)
        val source = ArtworkColorKey("default", "white", "1", 0)
        var analyses = 0
        val owner = DynamicAppearanceOwner(preferences, this, { false }, { _, _ -> error("compatibility loader unused") },
            { appearance }, { next, _ -> appearance = next }, { bars += it }, { widgets += it },
            StandardTestDispatcher(testScheduler), loadArtwork = {
                repository.load(source) { analyses++; raw }
            })
        owner.start()
        try {
            preference(colorPaletteModeKey, "Light")
            owner.refresh("white")
            testScheduler.runCurrent()
            val original = appearance.colorPalette
            toggle(true)
            assertTrue(appearance.colorPalette.isDark)
            assertEquals(appearance.colorPalette.text, appearance.typography.s.color)
            preference(colorPaletteModeKey, "Dark")
            owner.refresh("white")
            testScheduler.runCurrent()
            assertTrue(appearance.colorPalette.isDark)
            toggle(false)
            preference(colorPaletteModeKey, "Light")
            owner.refresh("white")
            testScheduler.runCurrent()
            assertEquals(original, appearance.colorPalette)
            assertEquals(1, analyses)
        } finally { owner.close() }
    }
}
