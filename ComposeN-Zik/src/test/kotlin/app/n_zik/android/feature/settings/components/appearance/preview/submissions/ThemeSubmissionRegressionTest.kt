package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.io.File
import java.util.Base64

import android.app.Application
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewLimit
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewSelection
import app.n_zik.android.components.settings.appearance.preview.submissions.automaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.availableAutomaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.optionalAutomaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.pruneSubmissionPreviewFiles
import app.n_zik.android.components.settings.appearance.preview.submissions.readSubmissionGifOrNull
import app.n_zik.android.components.settings.appearance.preview.submissions.requireDecodableSubmissionGif
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.submissionPreviewVariantSlots
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.showButtonPlayerMenuKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.statsfornerdsKey
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.policy.glassTintSourceKey
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.settings.components.appearance.preview.archive.themeArchivePaths
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.localThemeAppearanceForVersion
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.selectThemeAppearanceCategories
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceForPublication
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearancePublicationMinimumVersionCode
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface

class ThemeSubmissionRegressionTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `editing historical V3 validates old flags before omitting them from local and published revisions`() {
        val current = defaultThemeAppearanceDocument(ThemeAppearanceV3)
        val marker = "\"transparentActionBar\":"
        val historical = current.replace(marker, "\"statsfornerds\":true,\"statsExpanded\":false,$marker")
        val player = parseThemeAppearance(historical).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
        assertEquals(true, player[statsfornerdsKey])
        assertEquals(false, player[statsExpandedKey])
        assertEquals(historical, compatibleThemeSubmissionDraftAppearance(historical))
        assertEquals(current, themeAppearanceForPublication(historical, ThemeAppearanceV3))
        for (version in listOf(100, 101)) {
            val saved = localThemeAppearanceForVersion(historical, version)
            assertEquals(current, saved)
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(saved))
        }
        for (invalid in listOf(
            historical.replace("\"statsfornerds\":true", "\"statsfornerds\":1"),
            historical.replace("\"statsExpanded\":false", "\"statsExpanded\":\"false\""),
            historical.replace(marker, "\"futurePlayerOption\":true,$marker"),
        )) {
            assertNull(compatibleThemeSubmissionDraftAppearance(invalid))
            assertThrows(IllegalArgumentException::class.java) { themeAppearanceForPublication(invalid, ThemeAppearanceV3) }
            assertThrows(IllegalArgumentException::class.java) { localThemeAppearanceForVersion(invalid, 101) }
        }
    }

    @Test
    fun `publishing older players drops retired fields and keeps other action positions`() {
        val preferences = mapOf(
            statsfornerdsKey to true, statsExpandedKey to false, showTopActionsBarKey to false,
            miniPlayerButtonOrderKey to """["play_pause","queue"]""", playerActionBarButtonOrderKey to """["lyrics","download"]""",
        )
        for (schema in 1..ThemeAppearanceV2) {
            val encoded = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = schema)
            val source = if (schema == 1) encoded
                .replace("\"buttonOrder\":[", "\"buttonOrder\":[\"video\",")
                .replace("\"actionBarOrder\":[", "\"actionBarOrder\":[\"video\",") else encoded
            val selected = selectThemeAppearanceCategories(source, setOf(ThemeCategory.PLAYER_AND_QUEUE))
            val published = requireNotNull(themeAppearanceForPublication(selected, ThemeAppearanceV3))
            assertFalse("statsfornerds" in published || "statsExpanded" in published || "\"video\"" in published)
            val categories = parseThemeAppearance(published, allowEmptyCategories = false, advertisedMinVersionCode = 101)
            assertEquals(setOf(ThemeCategory.PLAYER_AND_QUEUE), categories.keys)
            val player = categories.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
            assertEquals(preferences[miniPlayerButtonOrderKey], player[miniPlayerButtonOrderKey])
            assertEquals(preferences[playerActionBarButtonOrderKey], player[playerActionBarButtonOrderKey])
            assertEquals("""["none","none","none"]""", player[playerActionBarTopSlotsKey])
            assertEquals(true, player[playerActionBarBottomAudioVideoKey])
        }
    }

    @Test
    fun compatibleSubsetCanSaveLocallyWithoutDeclaringSupportForV3Options() {
        val source = """{"schemaVersion":3,"categories":{
            "colors":{"palette":"dynamic","mode":"system"},
            "navigation":{"position":"bottom-floating","labels":"icon-only","toolbars":{"custom":{
                "artistOverview":{"order":["locate","favorites"],"visibility":{"favorites":false}}
            }}}
        }}"""
        val colors = selectThemeAppearanceCategories(source, setOf(ThemeCategory.COLORS))
        val downgraded = localThemeAppearanceForVersion(colors, 100)
        assertEquals(99, themeAppearancePublicationMinimumVersionCode(downgraded))
        assertEquals(parseThemeAppearance(colors), parseThemeAppearance(downgraded))
        assertEquals(101, themeAppearancePublicationMinimumVersionCode(localThemeAppearanceForVersion(source, 100)))
        assertEquals(source, localThemeAppearanceForVersion(source, 101))
    }

    @Test
    fun publishingAnExistingV2AppearanceConvertsThePlayerLayoutToV3() {
        val surface = ToolbarSurface.PLAYER_TOP
        val bottomOrder = """["menu","download"]"""
        val preferences = mapOf(
            playerActionBarButtonOrderKey to bottomOrder,
            showButtonPlayerMenuKey to true,
            surface.orderKey to """["audioVideo","collapsePlayer","menu"]""",
        )
        for (topEnabled in listOf(true, false)) {
            val source = encodeThemeAppearance(
                preferences + (showTopActionsBarKey to topEnabled), emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2,
            )
            val converted = requireNotNull(themeAppearanceForPublication(source, ThemeAppearanceV3))
            val player = parseThemeAppearance(converted, allowEmptyCategories = false, advertisedMinVersionCode = 101)
                .getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
            assertEquals(bottomOrder, player[playerActionBarButtonOrderKey])
            assertEquals(true, player[showButtonPlayerMenuKey])
            assertEquals(if (topEnabled) """["audioVideo","collapsePlayer","none"]""" else """["none","none","none"]""",
                player[playerActionBarTopSlotsKey])
            assertEquals(true.takeUnless { topEnabled }, player[playerActionBarBottomAudioVideoKey])
            assertFalse("showTopActionsBar" in converted)
            assertFalse("playerTop" in converted)
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(converted))
        }
        val hiddenVideo = encodeThemeAppearance(
            preferences + mapOf(showTopActionsBarKey to false, surface.visibilityKey(ToolbarAction.AUDIO_VIDEO) to false),
            emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2,
        )
        val converted = requireNotNull(themeAppearanceForPublication(hiddenVideo, ThemeAppearanceV3))
        assertEquals(false, parseThemeAppearance(converted).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[playerActionBarBottomAudioVideoKey])
    }

    @Test
    fun publishingOnlyNavigationFromV2DropsTheUnselectedPlayerToolbar() {
        val surface = ToolbarSurface.PLAYER_TOP
        val source = encodeThemeAppearance(
            mapOf(surface.orderKey to """["audioVideo","collapsePlayer","menu"]"""),
            emptyMap<String, Any>(),
            schemaVersion = ThemeAppearanceV2,
        )
        val selected = selectThemeAppearanceCategories(source, setOf(ThemeCategory.NAVIGATION))
        val before = parseThemeAppearance(selected).getValue(ThemeCategory.NAVIGATION)
        val converted = requireNotNull(themeAppearanceForPublication(selected, ThemeAppearanceV3))
        val after = parseThemeAppearance(converted, allowEmptyCategories = false, advertisedMinVersionCode = 101)

        assertTrue("playerTop" in selected)
        assertFalse("playerTop" in converted)
        assertEquals(setOf(ThemeCategory.NAVIGATION), after.keys)
        assertEquals(before.plain - surface.preferenceKeys.toSet(), after.getValue(ThemeCategory.NAVIGATION).plain)
    }

    @Test
    fun localPackageCanBeExportedWithoutPublicationPreviews() {
        val theme = StoreTheme(
            2, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 1, "Local", "Theme", StoreAuthor(1, "Creator"),
            emptyList(), StoreCompatibility(99), StoreFile("appearance.json", "a".repeat(64)), emptyList(),
            localCreatorName = "Local creator",
        )
        assertEquals(setOf("manifest.json", "appearance.json", "reviews.json"), themeArchivePaths(theme))
        assertThrows(IllegalArgumentException::class.java) { themeArchivePaths(theme.copy(localCreatorName = null)) }
    }

    @Test
    fun tagValidationAndSuggestionsUseTheSameCanonicalNames() {
        val catalog = listOf("built-in", "dark", "glass", "glow", "stock")
        val duplicate = ThemeSubmissionTags("Dárk mode, DARK, Gl", catalog, localOnly = false, canUseReservedTags = false)
        assertEquals(listOf("dark", "gl"), duplicate.values)
        assertEquals(listOf("dark"), duplicate.entered)
        assertEquals(listOf("glass", "glow"), duplicate.suggestions)
        assertTrue(duplicate.hasDuplicates)
        assertFalse(duplicate.valid)

        val local = ThemeSubmissionTags("Built in,", catalog, localOnly = true, canUseReservedTags = false)
        assertTrue(local.valid)
        assertEquals(listOf("dark", "glass", "glow"), local.suggestions)
        val blocked = ThemeSubmissionTags("Built in,", catalog, localOnly = false, canUseReservedTags = false)
        assertTrue(blocked.hasReserved)
        assertFalse(blocked.valid)
        val verified = ThemeSubmissionTags("Built in,", catalog, localOnly = false, canUseReservedTags = true)
        assertTrue(verified.valid)
        assertEquals(listOf("dark", "glass", "glow", "stock"), verified.suggestions)
        assertFalse(ThemeSubmissionTags((1..9).joinToString(), catalog, false, true).valid)
        assertFalse(ThemeSubmissionTags("a".repeat(31), catalog, false, true).valid)
    }

    @Test
    fun localLegacyAppearanceKeepsTheVersionFloorOnlyOnCapableBuilds() {
        val legacy = """{"schemaVersion":1,"categories":{"colors":{"palette":"dynamic","mode":"dark"}}}"""
        assertEquals(97, submissionSchemaMinimum(97, 1, legacy, localOnly = true, currentVersionCode = 98))
        assertEquals(99, submissionSchemaMinimum(97, 1, legacy, localOnly = true, currentVersionCode = 99))
        assertEquals(97, submissionSchemaMinimum(97, 1, legacy, localOnly = false, currentVersionCode = 99))
        assertEquals(101, submissionSchemaMinimum(101, 1, legacy, localOnly = false, currentVersionCode = 101))
    }

    @Test
    fun untouchedMinimumTracksSelectedFeaturesWithoutReplacingManualDraftOrFutureMinimums() {
        assertEquals("99", submissionMinimumVersionInput("", automatic = true, requiredMinimum = 99, previous = null))
        assertEquals("101", submissionMinimumVersionInput("99", automatic = true, requiredMinimum = 101, previous = null))
        assertEquals("99", submissionMinimumVersionInput("101", automatic = true, requiredMinimum = 99, previous = null))
        assertEquals("105", submissionMinimumVersionInput("", automatic = true, requiredMinimum = 101, previous = 105))
        for (manualOrDraft in listOf("", "99", "100", "105")) {
            assertEquals(manualOrDraft,
                submissionMinimumVersionInput(manualOrDraft, automatic = false, requiredMinimum = 101, previous = 105))
        }
        val automaticDraft = submissionMinimumVersionInput("99", automatic = true, requiredMinimum = 101, previous = null)
        assertEquals("101", automaticDraft)
        assertNull(submissionMinimumVersionCode(automaticDraft, current = 100, previous = null, requiredMinimum = 101))
        assertEquals(101, submissionMinimumVersionCode(automaticDraft, current = 101, previous = null, requiredMinimum = 101))
    }

    @Test
    fun minimumCompatibilityMustUseASupportedVersionCode() {
        assertEquals(97, submissionMinimumVersionCode("97", current = 99, previous = null))
        assertEquals(99, submissionMinimumVersionCode(" 99 ", current = 99, previous = null))
        for (input in listOf("", "95", "96", "100", "0", "-1", "8.6.0", "2147483648")) {
            assertNull(submissionMinimumVersionCode(input, current = 99, previous = null))
        }
    }

    @Test
    fun editingPreservesFutureMinimumsButCannotBypassTheThemeStoreFloor() {
        assertNull(submissionMinimumVersionCode("95", current = 99, previous = 95))
        assertNull(submissionMinimumVersionCode("96", current = 99, previous = 96))
        assertEquals(105, submissionMinimumVersionCode("105", current = 99, previous = 105))
        assertNull(submissionMinimumVersionCode("104", current = 99, previous = 105))
        assertEquals(99, submissionMinimumVersionCode("99", current = 99, previous = 105))
        assertEquals(97, submissionDefaultMinimumVersionCode(null))
        assertEquals(97, submissionDefaultMinimumVersionCode(96))
        assertEquals(105, submissionDefaultMinimumVersionCode(105))
        assertEquals(97, submissionMinimumVersionCode("97", current = 96, previous = null))
    }

    @Test
    fun removingAnInheritedExtraSurvivesDraftResumeWithoutRestoringItsReplacement() {
        val extra = "extra-first-normal"
        val fixedModePreviews = requiredPreviews + optionalAutomaticPreviews
        val inherited = (fixedModePreviews + (1..(36 - fixedModePreviews.size)).map { "extra-$it-normal" })
            .map { StorePreview("previews/$it.webp", "other", "a".repeat(64)) }
        val selection = SubmissionPreviewSelection()
        val initial = selection.published(inherited, reuseAutomatic = true)
        assertEquals(36, selection.gallerySlots(initial.keys, emptySet()).size)

        val removed = selection.withoutExtra("extra-1-normal").withoutExtra(extra)
        val resumed = Json.decodeFromString<SubmissionPreviewSelection>(Json.encodeToString(removed))
        val kept = resumed.published(inherited, reuseAutomatic = true)
        val gallery = resumed.gallerySlots(kept.keys, setOf(extra, "extra-1-normal"))

        assertEquals(35, gallery.size)
        assertFalse("extra-1-normal" in kept)
        assertFalse("extra-1-normal" in gallery)
        assertFalse(extra in gallery)
        assertTrue(gallery.containsAll(requiredPreviews))
        assertEquals("player-normal", gallery.first())
        assertFalse("extra-1-normal" in resumed.published(inherited, reuseAutomatic = false))
        assertTrue("extra-2-normal" in resumed.published(inherited, reuseAutomatic = false))
    }

    @Test
    fun editingAddsMenuAndDialogAsPairsWithoutDisplacingPublishedPreviews() {
        val fixedGallery = requiredPreviews + optionalAutomaticPreviews
        val olderGallery = fixedGallery.filterNot { it.startsWith("menu-") || it.startsWith("dialog-") }.toSet()
        assertEquals(fixedGallery, availableAutomaticPreviews(olderGallery, previewLimit = 36))

        val nearlyFullGallery = olderGallery + (1..5).map { "extra-$it-normal" }
        val available = availableAutomaticPreviews(nearlyFullGallery, previewLimit = 36)
        assertTrue(available.containsAll(listOf("menu-normal", "menu-glass")))
        assertFalse(available.any { it.startsWith("dialog-") })
    }

    @Test
    fun requiredAndGeneratedSlotsCannotBeRemovedEvenByAnInvalidDraft() {
        for (slot in automaticPreviews) {
            assertThrows(IllegalArgumentException::class.java) { SubmissionPreviewSelection().withoutExtra(slot) }
        }
        val corrupted = SubmissionPreviewSelection(automaticPreviews.toSet())
        val published = automaticPreviews.map { StorePreview("previews/$it.webp", "other", "a".repeat(64)) }
        assertEquals(automaticPreviews.toSet(), corrupted.published(published, reuseAutomatic = true).keys)
        assertEquals(SubmissionPreviewSelection(), Json.decodeFromString<SubmissionPreviewSelection>("{}"))
    }

    @Test
    fun submissionViewerKeepsTheVisibleVariantOrderAndSharedExtrasWithoutEmptySlots() {
        val selected = SubmissionPreviewSelection().withoutExtra("removed-normal")
        val ready = setOf("queue-normal", "player-normal", "player-glass", "extra-glass", "shared-poster", "removed-normal")
        val slots = selected.gallerySlots(emptySet(), ready)
        val normal = submissionPreviewVariantSlots(slots, glass = false).filter { it in ready }
        val glass = submissionPreviewVariantSlots(slots, glass = true).filter { it in ready }

        assertEquals(listOf("player-normal", "queue-normal", "shared-poster"), normal)
        assertEquals(listOf("player-glass", "extra-glass", "shared-poster"), glass)
        assertFalse("lyrics-normal" in normal)
        assertFalse("removed-normal" in normal)
    }

    @Test
    fun currentAppearancePreservesCustomColorAndGlassCategories() {
        val glass = mapOf(glassTintSourceKey to GlassTintSource.Custom.name)
        for (palette in listOf(ColorPaletteName.Customized, ColorPaletteName.CustomColor)) {
            val plain = mapOf(colorPaletteNameKey to palette.name)
            val portable = parseThemeAppearance(encodeThemeAppearance(plain, glass))
            assertEquals(ThemeCategory.entries.toSet(), portable.keys)
            assertEquals(palette.name, portable.getValue(ThemeCategory.COLORS).plain[colorPaletteNameKey])
            assertEquals(GlassTintSource.Custom.name, portable.getValue(ThemeCategory.GLASS).glass[glassTintSourceKey])
        }
    }

    @Test
    fun oldDraftDropsUnsupportedFieldsButKeepsSupportedAppearanceAndSparseCategories() {
        val source = """
            {"schemaVersion":1,"retiredDraftField":true,"categories":{
                "colors":{"palette":"customized","mode":"light","customAccent":-1234,"retiredColor":true},
                "navigation":{"position":"top","labels":"icon-only","homeTabs":{
                    "order":["songs"],"songs":false,"albums":true,"artists":true,"playlists":true,
                    "retiredTab":false}},
                "retiredCategory":{"value":true}
            }}
        """.trimIndent()
        val restored = requireNotNull(compatibleThemeSubmissionDraftAppearance(source))
        val settings = parseThemeAppearance(restored)

        assertEquals(setOf(ThemeCategory.COLORS, ThemeCategory.NAVIGATION), settings.keys)
        assertEquals("Customized", settings.getValue(ThemeCategory.COLORS).plain[colorPaletteNameKey])
        assertEquals(-1234, settings.getValue(ThemeCategory.COLORS).plain[customColorKey])
        assertEquals("Top", settings.getValue(ThemeCategory.NAVIGATION).plain[app.n_zik.android.data.settings.navigationBarPositionKey])
        assertFalse(restored.contains("retired"))
        assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(source) }
    }

    @Test
    fun malformedDraftAppearanceRequestsFallbackAndValidDraftKeepsItsExactSettings() {
        val valid = defaultThemeAppearanceDocument()
        assertEquals("  $valid  ", compatibleThemeSubmissionDraftAppearance("  $valid  "))
        assertEquals(Json.parseToJsonElement(valid),
            Json.parseToJsonElement(requireNotNull(compatibleThemeSubmissionDraftAppearance(valid))))
        val root = Json.parseToJsonElement(valid) as JsonObject
        val wrongVersion = JsonObject(root + ("schemaVersion" to JsonPrimitive(3)))
        val wrongCategories = JsonObject(root + ("categories" to JsonPrimitive("invalid")))
        for (invalid in listOf("broken JSON", "[]", wrongVersion.toString(), wrongCategories.toString(),
            """{"schemaVersion":1,"categories":{"retiredCategory":{}}}""",
            """{"schemaVersion":1,"categories":{"colors":{"palette":"unknown","mode":"light"}}}""")) {
            assertNull(compatibleThemeSubmissionDraftAppearance(invalid))
        }
    }

    @Test
    fun versionThreeDraftRejectsAnUnknownOptionWithoutDroppingIt() {
        val unknown = """{"schemaVersion":3,"categories":{"colors":{"palette":"dynamic","mode":"light","futureSetting":true}}}"""
        assertNull(compatibleThemeSubmissionDraftAppearance(unknown))
    }

    @Test
    fun resumingAnOlderPositiveDraftMinimumUpgradesItWithoutMaskingInvalidInput() {
        for (old in listOf("1", "95", " 96 ")) {
            assertEquals("97", submissionDraftMinimumVersionInput(old))
        }
        for (retained in listOf("97", "105", "0", "-1", "invalid", "2147483648")) {
            assertEquals(retained, submissionDraftMinimumVersionInput(retained))
        }
    }

    @Test
    fun animatedGifKeepsBothFramesAndRejectsOutOfBoundsInputs() {
        val gif = animatedGif()
        assertArrayEquals(gif, gif.inputStream().readSubmissionGifOrNull())
        assertNull("static image".byteInputStream().readSubmissionGifOrNull())
        val wide = gif.copyOf().apply { this[7] = 8 }
        assertThrows(IllegalArgumentException::class.java) { wide.inputStream().readSubmissionGifOrNull() }
        assertThrows(IllegalArgumentException::class.java) {
            gif.copyOfRange(0, gif.lastIndex).inputStream().readSubmissionGifOrNull()
        }
        assertThrows(IllegalArgumentException::class.java) {
            gif.copyOf(SubmissionPreviewLimit + 1).inputStream().readSubmissionGifOrNull()
        }
    }

    @Test
    fun cleanupRetainsReferencesAndOnlyRemovesManagedFiles() {
        val imports = folder.newFolder("theme-submission-imports")
        val capture = folder.newFolder("theme-submission-previews", "capture")
        val current = File(capture, "navigation-normal.webp").apply { writeText("current") }
        val replaced = File(capture, "player-normal.webp").apply { writeText("old") }
        val marker = File(capture, "complete").apply { writeText("document") }
        val discarded = File(imports, "preview.gif").apply { writeText("discarded") }
        val retainedGif = File(imports, "retained.gif").apply { writeText("draft") }
        val unrelated = folder.newFile("unrelated.webp")
        val unrelatedGif = folder.newFile("unrelated.gif")

        pruneSubmissionPreviewFiles(
            folder.root, listOf(current, replaced, discarded, retainedGif, unrelated, unrelatedGif), listOf(current, retainedGif),
        )
        assertTrue(current.isFile)
        assertTrue(unrelated.isFile)
        assertTrue(unrelatedGif.isFile)
        assertTrue(retainedGif.isFile)
        assertTrue(marker.isFile)
        assertFalse(replaced.exists())
        assertFalse(discarded.exists())

        pruneSubmissionPreviewFiles(folder.root, listOf(current), emptyList())
        assertFalse(capture.exists())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeSubmissionGifTest {
    @Test
    fun preflightAcceptsAnActualFrameAndRejectsAContainerWithoutImages() {
        val gif = animatedGif()
        val bytes = checkNotNull(gif.inputStream().readSubmissionGifOrNull())
        requireDecodableSubmissionGif(bytes)
        assertArrayEquals(gif, bytes)

        val noImage = "GIF89a".encodeToByteArray() + byteArrayOf(2, 0, 2, 0, 0, 0, 0, 0x3b)
        val headerOnly = checkNotNull(noImage.inputStream().readSubmissionGifOrNull())
        assertThrows(IllegalArgumentException::class.java) { requireDecodableSubmissionGif(headerOnly) }
    }
}

private fun animatedGif(): ByteArray = Base64.getDecoder().decode(
    "R0lGODlhAgACAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQADAAAACwAAAAAAgACAAAIBgABCAQQEAA" +
        "h+QQBDAABACwAAAAAAgACAIEAAP8AAAAAAAAAAAAIBgABCAQQEAA7",
)
