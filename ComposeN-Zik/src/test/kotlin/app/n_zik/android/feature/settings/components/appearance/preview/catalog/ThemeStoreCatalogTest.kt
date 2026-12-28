package app.n_zik.android.feature.settings.components.appearance.preview.catalog

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.selectThemeAppearanceCategories
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreSupport
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeRevisionHistory
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreSection
import app.n_zik.android.feature.settings.components.appearance.preview.store.matchingCreatorIds
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorMedia
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.feature.settings.components.appearance.preview.store.canonicalStoreTags
import app.n_zik.android.feature.settings.components.appearance.preview.store.filterStoreThemes
import app.n_zik.android.feature.settings.components.appearance.preview.store.matchesStoreSearchTerm
import app.n_zik.android.feature.settings.components.appearance.preview.store.mostRecentlyPublishedFirst
import app.n_zik.android.feature.settings.components.appearance.preview.store.reservedStoreTags
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeAuthorSearchTerm
import app.n_zik.android.feature.settings.components.appearance.preview.store.supportAt
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReviewDocument
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.parseCatalogThemeAppearance
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreReviews
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.takeThemeText

class ThemeStoreCatalogTest {
    private val blur = theme("Blurred Cover", "N-Zik-Group", "artwork")
    private val waves = theme("Audio Waves", "N-Zik-Group", "dark")
    private val night = theme("Night Art", "Indigo", "dark")
    private val catalog = listOf(blur, waves, night)

    @Test
    fun fixedPaletteAndLegacyPlayerPreviewsRemainAvailableInEitherAppMode() {
        val normal = StorePreview("previews/player-normal.webp", "player", "a".repeat(64))
        val glass = normal.copy(path = "previews/player-glass.webp")
        val shared = normal.copy(path = "previews/player.webp")
        val fixedDark = normal.copy(path = "previews/player-dark-normal.webp")
        for (dark in listOf(false, true)) {
            assertEquals(normal, blur.copy(previews = listOf(normal, glass)).playerPreview(false, dark))
            assertEquals(glass, blur.copy(previews = listOf(normal, glass)).playerPreview(true, dark))
            assertEquals(shared, blur.copy(previews = listOf(shared)).playerPreview(false, dark))
            assertEquals(fixedDark, blur.copy(previews = listOf(fixedDark)).playerPreview(false, dark))
        }
    }

    @Test
    fun metadataLimitsCountUnicodeCodePointsLikeTheCatalogSchema() {
        val symbol = "\uD83C\uDFB5"
        val published = blur.copy(
            title = symbol.repeat(100),
            description = symbol.repeat(1000),
            tags = listOf(symbol.repeat(30)),
            previews = listOf(StorePreview("previews/player-normal.webp", "player", "a".repeat(64), symbol.repeat(160))),
        )
        assertEquals(published, parseStoreTheme(Json.encodeToString(published)))
        val invalid = listOf(
            published.copy(title = published.title + symbol),
            published.copy(description = published.description + symbol),
            published.copy(tags = listOf(published.tags.single() + symbol)),
            published.copy(previews = listOf(published.previews.single().copy(caption = symbol.repeat(161)))),
        )
        invalid.forEach { theme ->
            assertThrows(IllegalArgumentException::class.java) { parseStoreTheme(Json.encodeToString(theme)) }
        }
        val local = published.copy(author = StoreAuthor(0, "local"), localCreatorName = symbol.repeat(100))
        assertEquals(local, parseStoreTheme(Json.encodeToString(local), allowLocalAuthor = true))
        assertEquals(symbol.repeat(100), (symbol.repeat(101) + "name").takeThemeText(100))
    }

    @Test
    fun reviewLimitAcceptsSupplementaryCharactersWithoutDoublingTheirLength() {
        val symbol = "\uD83C\uDFB5"
        fun document(comment: String) = Json.encodeToString(StoreReviewDocument(1, listOf(
            StoreReview(StoreAuthor(1, "Reviewer"), "community", 5, comment),
        )))
        val comment = symbol.repeat(2000)
        assertEquals(comment, parseStoreReviews(document(comment)).comments.single().comment)
        assertThrows(IllegalArgumentException::class.java) { parseStoreReviews(document(comment + symbol)) }
    }

    @Test
    fun exploreOrdersLatestRevisionsFirstAndUsesIndexOrderWithinADay() {
        val first = blur.copy(publishedOn = "2026-11-13")
        val updated = night.copy(revision = 2, publishedOn = "2026-11-15")
        val new = waves.copy(publishedOn = "2026-11-15")
        val unpublished = blur.copy(title = "Undated")

        assertEquals(listOf(new, updated, first, unpublished),
            listOf(first, updated, new, unpublished).mostRecentlyPublishedFirst())
    }

    @Test
    fun partialTitleOrAuthorAndTagMustBothMatch() {
        assertEquals(listOf(waves), catalog.filterStoreThemes(" zik ", "dark"))
        assertEquals(listOf(blur), catalog.filterStoreThemes("COVER", "artwork"))
        assertEquals(emptyList<StoreTheme>(), catalog.filterStoreThemes("cover", "dark"))
        assertEquals(listOf(waves, night), catalog.filterStoreThemes("", "dark"))
        assertEquals(listOf(night), catalog.filterStoreThemes("digo", null))
    }

    @Test
    fun combinedTagsKeepTheAuthorFilterAndRequireEverySelection() {
        val both = waves.copy(tags = listOf("Dark mode", "Glass effect"))
        val entries = listOf(both, night, blur)
        assertEquals(listOf(both), entries.filterStoreThemes("", "DARK", listOf("glass")))
        assertEquals(listOf(both), entries.filterStoreThemes("", null, listOf("glass", "dark")))
        assertTrue(entries.filterStoreThemes("@Indigo", "dark", listOf("glass")).isEmpty())
        assertEquals(entries, entries.filterStoreThemes("", null))
    }

    @Test
    fun displayedAuthorHandleFindsItsThemesAndRespectsOtherFilters() {
        assertEquals("Indigo", storeAuthorSearchTerm(" @Indigo "))
        assertEquals(listOf(night), catalog.filterStoreThemes(" @INDIGO ", "dark"))
        assertEquals(emptyList<StoreTheme>(), catalog.filterStoreThemes("@Indigo", "artwork"))
        assertEquals(catalog, catalog.filterStoreThemes(" @ ", null))
        assertEquals(listOf(waves, night), catalog.filterStoreThemes("@", "dark"))
        val title = blur.copy(title = "@Artwork")
        assertEquals(listOf(title), (catalog + title).filterStoreThemes("@Artwork", null))
    }

    @Test
    fun searchMatchesCanonicalUnicodeWithoutChangingTitlesOrNames() {
        val composed = night.copy(title = "Café")
        val decomposed = night.copy(title = "Cafe\u0301")
        val titles = listOf(composed, decomposed, night.copy(title = "Cafe"))
        assertEquals(listOf(composed, decomposed), titles.filterStoreThemes(" CAFE\u0301 ", "dark"))
        assertEquals(listOf(composed, decomposed), titles.filterStoreThemes("Café", null))
        assertTrue("Créateur Café".matchesStoreSearchTerm(storeAuthorSearchTerm("@CAFE\u0301")))
        assertEquals("Cafe\u0301", decomposed.title)
    }

    @Test
    fun defaultAppearanceExportsAsPortableDocument() {
        val appearance = parseThemeAppearance(encodeThemeAppearance(emptyMap<String, String>(), emptyMap<String, String>()))
        assertEquals(ThemeCategory.entries.toSet(), appearance.keys)
        assertTrue(appearance.values.all { it.plain.isNotEmpty() })
    }

    @Test
    fun submissionOnlyExportsSelectedCategories() {
        val source = encodeThemeAppearance(emptyMap<String, String>(), emptyMap<String, String>())
        val selected = setOf(ThemeCategory.COLORS, ThemeCategory.NAVIGATION)
        assertEquals(parseThemeAppearance(source).filterKeys { it in selected },
            parseThemeAppearance(selectThemeAppearanceCategories(source, selected)))
    }

    @Test
    fun galleryKeepsPublishedOrderAndSharesUntaggedScreenshots() {
        val normal = StorePreview("previews/player-normal.webp", "player", "a".repeat(64))
        val glass = normal.copy(path = "previews/player-glass.webp")
        val shared = normal.copy(path = "previews/queue.webp", role = "queue")
        val manifest = blur.copy(previews = listOf(normal, glass, shared))
        assertEquals(listOf(normal, shared), manifest.galleryPreviews(false))
        assertEquals(listOf(glass, shared), manifest.galleryPreviews(true))
    }

    @Test
    fun reviewSummaryRetainsThePublishedCommentsAndAuthors() {
        val reviews = parseStoreReviews(
            """{"schemaVersion":1,"reviews":[
                {"author":{"githubId":1,"login":"Reviewer"},"kind":"maintainer","rating":5,"comment":"Detailed feedback."},
                {"author":{"githubId":2,"login":"Another"},"kind":"community","rating":4,"comment":"A second opinion."}
            ]}""",
        )
        assertEquals(4.5, reviews.average, 0.0)
        assertEquals(2, reviews.count)
        assertEquals("Detailed feedback.", reviews.comments.first().comment)
        assertEquals("Reviewer", reviews.comments.first().author.login)
        assertEquals("community", reviews.comments.last().kind)
    }

    @Test
    fun tagVariantsShareOneFilterAndReservedIdentity() {
        val first = theme("First", "Creator", "B\u00fbilt in")
        val second = theme("Second", "Creator", "built_in")
        val catalog = listOf(first, second)

        assertEquals(catalog, catalog.filterStoreThemes("", "BUILT-IN"))
        assertEquals(listOf("built-in", "stock", "dark"), listOf(
            "B\u00fbilt in", "built_in", "S.t.o.c.k", "DARK MODE", "dark",
        ).canonicalStoreTags())
        assertEquals(setOf("stock", "built-in"), reservedStoreTags)
    }

    @Test
    fun manifestParserEnforcesTheConfiguredPreviewLimitAndV2MinimumAppCode() {
        val previews = List(81) { slot ->
            StorePreview("previews/player-$slot.webp", "other", "a".repeat(64))
        }
        val v2 = blur.copy(schemaVersion = 2, revision = 2, compatibility = StoreCompatibility(99), previews = previews)
        assertEquals(v2, parseStoreTheme(Json.encodeToString(v2)))
        assertThrows(IllegalArgumentException::class.java) {
            parseStoreTheme(Json.encodeToString(v2), previewLimit = 80)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseStoreTheme(Json.encodeToString(v2.copy(compatibility = StoreCompatibility(98))))
        }
    }

    @Test
    fun legacyRevisionsHaveACapButPreviouslyPublishedV2AppearancesKeepWorking() {
        val legacy = blur.copy(compatibility = StoreCompatibility(97))
        assertEquals(StoreSupport.RequiresUpdate, legacy.supportAt(96))
        assertEquals(StoreSupport.Supported, legacy.supportAt(98))
        assertEquals(StoreSupport.Legacy, legacy.supportAt(99))
        val olderV2Publication = legacy.copy(compatibility = StoreCompatibility(99), revision = 2)
        assertEquals(StoreSupport.Supported, olderV2Publication.supportAt(99))
        assertEquals(StoreSupport.Supported, olderV2Publication.copy(schemaVersion = 2).supportAt(99))
    }

    @Test
    fun v3RequiresMatchingManifestAppearanceAndMinimumCode() {
        val v3 = blur.copy(schemaVersion = 3, revision = 3, compatibility = StoreCompatibility(101))
        val v3Appearance = encodeThemeAppearance(emptyMap<String, String>(), emptyMap<String, String>(), schemaVersion = 3)
        val v2Appearance = encodeThemeAppearance(emptyMap<String, String>(), emptyMap<String, String>(), schemaVersion = 2)
        assertEquals(v3, parseStoreTheme(Json.encodeToString(v3)))
        assertEquals(ThemeCategory.entries.toSet(), parseCatalogThemeAppearance(v3, v3Appearance).keys)
        assertThrows(IllegalArgumentException::class.java) {
            parseStoreTheme(Json.encodeToString(v3.copy(compatibility = StoreCompatibility(100))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseCatalogThemeAppearance(v3, v2Appearance)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseCatalogThemeAppearance(v3.copy(schemaVersion = 2), v3Appearance)
        }
    }

    @Test
    fun `creator search keeps directory order and falls back to theme credits only for missing profiles`() {
        val media = CreatorMedia("placeholder")
        val author = CreatorProfile(1, 2L, "handle", "Créateur", "", media, media)
        val themes = mapOf(1L to listOf(theme("A", "other-handle", "tag")), 2L to listOf(theme("B", "old", "tag")))
        fun matches(query: String, section: ThemeStoreSection? = null) =
            matchingCreatorIds(storeAuthorSearchTerm(query), section, listOf(2L, 1L), mapOf(2L to author), themes)
        assertEquals(listOf(2L, 1L), matches("@HANDLE"))
        assertEquals(listOf(2L), matches("cré", ThemeStoreSection.Authors))
        assertTrue(matches("old").isEmpty())
        assertTrue(matches("handle", ThemeStoreSection.New).isEmpty())
        assertTrue(matches("  @").isEmpty())
    }

    @Test
    fun `revision selection isolates theme ids and preserves local history offline`() {
        val viewed = theme("Selected", "artist", "tag")
        val remote = viewed.copy(title = "Remote", revision = 3)
        val unrelated = remote.copy(themeId = "other", revision = 10)
        val local = viewed.copy(revision = 2)
        val history = ThemeRevisionHistory(viewed, listOf(unrelated, remote, viewed.copy(title = "Earlier")))
        val saved = listOf(local, remote.copy(title = "Downloaded"), unrelated).map { SavedTheme("copy", "", it) }
        assertEquals(remote, history.latest)
        assertEquals(listOf(remote, local, viewed), history.available(saved, offline = false))
        assertEquals(listOf(remote.copy(title = "Downloaded"), local, viewed), history.available(saved, offline = true))
        assertEquals(null, ThemeRevisionHistory(viewed, listOf(unrelated)).latest)
    }

    private fun theme(title: String, author: String, tag: String) = StoreTheme(
        schemaVersion = 1,
        themeId = "99edc843-6a9b-5753-8e76-cc11fe9b3295",
        revision = 1,
        title = title,
        description = title,
        author = StoreAuthor(1, author),
        tags = listOf(tag),
        compatibility = StoreCompatibility(null),
        appearance = StoreFile("appearance.json", "a".repeat(64)),
        previews = emptyList(),
    )
}
