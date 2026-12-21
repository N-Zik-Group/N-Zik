package app.n_zik.android.feature.settings.components.common.search

import java.util.Locale

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.bridge.screen.BridgeAutoStopTarget
import app.n_zik.android.feature.bridge.screen.BridgePairedDevicesSettingsTarget
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.index.AboutSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.EmbeddedSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.LocalizedSettingsIndexScenarios
import app.n_zik.android.feature.settings.components.common.index.OnDeviceRefreshSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.OnDeviceSummarySettingsTarget
import app.n_zik.android.feature.settings.components.common.index.PrivacySettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets
import app.n_zik.android.feature.settings.components.common.index.availableForStorageProfile
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedDestination
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SETTINGS_GLASS_ROUTE
import app.n_zik.android.feature.settings.components.common.registry.cardsForCategory
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.searchSettingsCards
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetRewindTarget

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsDetailedSearchTest {
    private val localizedSettingsIndexScenarios by lazy { LocalizedSettingsIndexScenarios(context) }

    @Test fun `the device summary and refresh are searchable only for the active storage profile`() {
        val startup = AllSettingsEntryTargets.single { it.id == "other.on_device.scan_on_startup" }

        for (id in listOf(OnDeviceSummarySettingsTarget, OnDeviceRefreshSettingsTarget)) {
            val entry = AllSettingsEntryTargets.single { it.id == id }
            assertTrue(entry.availableForStorageProfile(null, "active"))
            assertTrue(entry.availableForStorageProfile("active", "active"))
            assertFalse(entry.availableForStorageProfile("other", "active"))
        }
        assertTrue(startup.availableForStorageProfile("other", "active"))
    }

    @Test fun `Rewind reset stays in Rewind when found by its local search`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = AllSettingsEntryTargets.single { it.id == SettingsResetRewindTarget }
        val local = Uri.parse(entry.destinationRoute(context, "rewind"))
        val global = Uri.parse(entry.destinationRoute(context))

        assertEquals("settingsCategory/rewind", local.path)
        assertEquals("settingsCategory/system", global.path)
        assertEquals(SettingsResetRewindTarget, local.getQueryParameter("target"))
        assertTrue(entry.locationDescription(context, "rewind").contains(context.getString(R.string.rewind_settings_title)))
    }
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun enablePictureInPictureSupport() {
        Shadows.shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
    }

    @Test fun globalResetChoicesUseTheSystemResetBreadcrumb() =
        localizedSettingsIndexScenarios.globalResetChoicesUseTheSystemResetBreadcrumb()

    @Test fun accountResetMatchesItsVisibleDeactivationNotice() =
        localizedSettingsIndexScenarios.accountResetMatchesItsVisibleDeactivationNotice()

    @Test fun monthlyBackupSearchIncludesTheDaysOfferedByTheSelector() =
        localizedSettingsIndexScenarios.monthlyBackupSearchIncludesTheDaysOfferedByTheSelector()

    @Test fun backupTimeSearchMatchesEachHourOfferedByTheSelector() =
        localizedSettingsIndexScenarios.backupTimeSearchMatchesEachHourOfferedByTheSelector()

    @Test fun customBackupIntervalSearchMatchesOnlyValuesOfferedByTheSelector() =
        localizedSettingsIndexScenarios.customBackupIntervalSearchMatchesOnlyValuesOfferedByTheSelector()

    @Test fun backupIntervalSearchMatchesChoicesBeforeTheirSettingLabels() =
        localizedSettingsIndexScenarios.backupIntervalSearchMatchesChoicesBeforeTheirSettingLabels()

    @Test fun defaultPageSearchFollowsAvailableHomeTabsWithoutRebuildingTheIndex() {
        val english = localizedSettingsIndexScenarios.localized(Locale.ENGLISH)
        val prefs = english.preferences
        val label = english.getString(R.string.settings_home_default_page_label)
        val artists = english.getString(R.string.library_artists_title)
        val quickPicks = english.getString(R.string.home_title)
        val search = english.getString(R.string.search_title)
        val target = "ui.user_interface.default_page"
        fun findsDefaultPage(query: String): Boolean = searchSettingsEntries(english, query)
            .any { it.id == target && it.parentCard("interface").categoryId() == "interface" }

        assertTrue(findsDefaultPage("$label $artists"))
        assertTrue(findsDefaultPage("$label $quickPicks"))
        prefs.edit().putBoolean("hometab_artists_enabled", false).putBoolean(fullOfflineModeKey, true).apply()
        assertFalse(findsDefaultPage("$label $artists"))
        assertFalse(findsDefaultPage("$label $quickPicks"))
        assertTrue(findsDefaultPage("$label $search"))
        assertTrue(findsDefaultPage(label))

        prefs.edit().remove("hometab_artists_enabled").remove(fullOfflineModeKey).apply()
        assertTrue(findsDefaultPage("$artists $label"))
        assertTrue(findsDefaultPage("$quickPicks $label"))
    }

    @Test fun sectionHeadingsRouteToTheirOwnTargetAndQualifyChildBreadcrumbs() =
        localizedSettingsIndexScenarios.sectionHeadingsRouteToTheirOwnTargetAndQualifyChildBreadcrumbs()

    @Test fun quickPicksResetKeepsItsStableLinkUnderRecommendationRefresh() {
        val target = AllSettingsEntryTargets.single { it.id == "ai.tab_data.reset_quick_picks" }
        assertEquals("ai", target.parentCard().categoryId())
        assertEquals(R.string.settings_section_quick_picks_refresh_title, target.cardTitleRes)
        val title = context.getString(target.cardTitleRes)
        val description = context.getString(R.string.recommendations_reset_content_description)
        assertTrue(target in searchSettingsEntries(context, description))
        assertTrue(target.cardTitleRes in visibleCardTitleRes(context, target.tab, description))
        assertTrue(target.cardTitleRes in visibleCardTitleRes(context, target.tab, title))
        assertEquals("card.3.tab_data", Uri.parse(target.destinationRoute(context)).getQueryParameter("parent"))
    }

    @Test fun entriesFollowTheirVisibleCardsAndTiedMatchesFollowRowOrder() =
        localizedSettingsIndexScenarios.entriesFollowTheirVisibleCardsAndTiedMatchesFollowRowOrder()

    @Test fun paletteResultsShowTheirLocalizedScopeAndMatchInEitherOrder() =
        localizedSettingsIndexScenarios.paletteResultsShowTheirLocalizedScopeAndMatchInEitherOrder()

    @Test fun movedQueuePreviewRowsKeepTheirStableIdsAndFocusWithinTheActionBar() {
        val ids = listOf(
            "appearance.player_behavior_and_visuals.show_next_songs_in_player",
            "appearance.player_behavior_and_visuals.songs_number_to_show",
            "appearance.player_behavior_and_visuals.showalbumcover",
        )
        val actionBar = cardsForCategory("player").single { it.titleRes == R.string.settings_section_player_action_bar_title }
        val order = AllSettingsEntryTargets.filter { it.tab == 2 && it.cardTitleRes == actionBar.titleRes }.map { it.id }
        val first = order.indexOf(ids.first())
        assertEquals(ids + "appearance.player_action_bar.tapqueue", order.drop(first).take(4))
        ids.forEach { id ->
            val entry = AllSettingsEntryTargets.single { it.id == id }
            val results = searchSettingsEntries(context, context.getString(entry.labelRes))
            assertTrue(entry in results)
            assertTrue(entry in results.filter { it.parentCard().categoryId() == "player" })
            val route = Uri.parse(entry.destinationRoute(context))
            assertEquals("settingsCategory/player", route.path)
            assertEquals(id, route.getQueryParameter("target"))
            assertEquals(settingsCardTargetId(context, actionBar.tab, actionBar.titleRes), route.getQueryParameter("parent"))
        }
    }

    @Test fun openPipIsSearchableGloballyAndOnItsPage() {
        val target = AllSettingsEntryTargets.single { it.id == "general.picture_in_picture.open" }
        listOf(Locale.ENGLISH to "open pip", Locale.FRENCH to "ouvrir pip").forEach { (locale, query) ->
            val localized = localizedSettingsIndexScenarios.localized(locale)
            assertTrue(searchSettingsEntries(localized, query).contains(target))
            assertTrue(visibleCardTitleRes(localized, target.tab, query).contains(target.cardTitleRes))
            assertTrue(searchSettingsCards(localized, query).contains(target.parentCard()))
        }
    }

    @Test fun unsupportedPipActionDoesNotAppearInSearch() {
        Shadows.shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, false)
        val english = localizedSettingsIndexScenarios.localized(Locale.ENGLISH)
        val query = english.getString(R.string.settings_picture_in_picture_open)

        assertFalse(searchSettingsEntries(english, query).any { it.id == "general.picture_in_picture.open" })
        assertFalse(R.string.settings_picture_in_picture_title in visibleCardTitleRes(english, 0, query))
    }

    @Test
    @Config(sdk = [32])
    fun backExitActionDoesNotAppearInSearchBeforeAndroid13() {
        val english = localizedSettingsIndexScenarios.localized(Locale.ENGLISH)
        val query = english.getString(R.string.settings_behavior_back_button_exits_label)

        assertFalse(searchSettingsEntries(english, query).any { it.id == "general.app_behavior.close_app_with_back_button" })
        assertFalse(R.string.settings_app_behavior_title in visibleCardTitleRes(english, 0, query))
    }

    @Test fun trackTransitionScopeFindsTheSameResultsInEitherOrder() {
        val english = localizedSettingsIndexScenarios.localized(Locale.ENGLISH)
        val scope = english.getString(R.string.settings_group_track_transitions)
        val reversed = scope.split(' ').reversed().joinToString(" ")

        assertEquals(searchSettingsEntries(english, scope), searchSettingsEntries(english, reversed))
        val cards = visibleCardTitleRes(english, 0, scope)
        assertTrue(R.string.common_playback_section_title in cards)
        assertEquals(cards, visibleCardTitleRes(english, 0, reversed))
    }

    @Test fun artworkSearchMatchesPartialWordsAndFindsTheDisplayedMotionSection() {
        val english = localizedSettingsIndexScenarios.localized(Locale.ENGLISH)
        val id = "appearance.cover_and_thumbnail.carousel"
        val section = english.getString(R.string.settings_group_artwork_motion)
        val label = english.getString(R.string.settings_player_artwork_carousel_label)

        listOf("car vi", "vi car", "$section $label").forEach { query ->
            val result = searchSettingsEntries(english, query).single { it.id == id }
            assertTrue(result.locationDescription(english).contains(section))
        }
        assertFalse(searchSettingsEntries(english, "car caro").any { it.id == id })
    }

    @Test fun portraitOnlyPlayerSettingsAndTheirCardMatchesAreHiddenInLandscape() {
        fun oriented(orientationValue: Int): Context = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                setLocale(Locale.ENGLISH)
                orientation = orientationValue
            },
        )
        val portrait = oriented(Configuration.ORIENTATION_PORTRAIT)
        val landscape = oriented(Configuration.ORIENTATION_LANDSCAPE)
        val queriesByTarget = mapOf(
            "appearance.player_behavior_and_visuals.blankspace" to listOf(
                R.string.settings_lyrics_top_spacing_label,
                R.string.player_top_spacing_description,
            ),
            "appearance.cover_and_thumbnail.swipe_Animation_No_Thumbnail" to listOf(
                R.string.player_artwork_hidden_swipe_animation,
                R.string.player_artwork_transition_circular,
            ),
            "appearance.cover_and_thumbnail.carousel" to listOf(R.string.settings_player_artwork_carousel_label),
            "appearance.cover_and_thumbnail.carouselsize" to listOf(R.string.settings_player_expanded_artwork_size_label),
        )
        queriesByTarget.forEach { (targetId, queryResources) ->
            val entry = AllSettingsEntryTargets.single { it.id == targetId }
            queryResources.forEach { resource ->
                val query = portrait.getString(resource)
                assertTrue(targetId, entry in searchSettingsEntries(portrait, query))
                assertFalse(targetId, entry in searchSettingsEntries(landscape, query))
                assertTrue(targetId, entry.parentCard() in searchSettingsCardResults(portrait, query))
                assertFalse(targetId, entry.parentCard() in searchSettingsCardResults(landscape, query))
            }
        }
    }

    @Test fun audioSearchFindsOptionsByTheirDialogDescriptions() =
        localizedSettingsIndexScenarios.audioSearchFindsOptionsByTheirDialogDescriptions()

    @Test fun networkStatusDescriptionsFindTheControlsShowingEffectiveQuality() =
        localizedSettingsIndexScenarios.networkStatusDescriptionsFindTheControlsShowingEffectiveQuality()

    @Test fun storageSectionsAndCleanupActionsAreSearchableGloballyAndInData() =
        localizedSettingsIndexScenarios.storageSectionsAndCleanupActionsAreSearchableGloballyAndInData()

    @Test fun resultTitlesMatchTheVisibleStreamingCacheActionAndAboutAuthorLink() =
        localizedSettingsIndexScenarios.resultTitlesMatchTheVisibleStreamingCacheActionAndAboutAuthorLink()

    @Test fun allEntriesHaveUniqueIdsAndReachableParentCards() {
        assertTrue(SettingsEntryTargets.isNotEmpty())
        assertTrue(EmbeddedSettingsEntryTargets.isNotEmpty())
        val entries = AllSettingsEntryTargets
        val registered = SettingsEntryTargets + EmbeddedSettingsEntryTargets + AboutSettingsEntryTargets +
            PrivacySettingsEntryTargets + app.n_zik.android.feature.settings.components.ui.glass.GlassSearchOptions.map { it.target } +
            SettingsNestedEntryTargets
        assertEquals(registered.toSet(), entries.toSet())
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        entries.forEach { entry ->
            assertTrue(entry.id.isNotBlank())
            val parent = entry.parentCard()
            assertEquals(entry.tab, parent.tab)
            assertEquals(entry.cardTitleRes, parent.titleRes)
            assertTrue(OrganizedSettingsCategories.any { it.id == parent.categoryId() })
            assertTrue(context.getString(entry.labelRes).isNotBlank())
            entry.keywordRes.forEach { assertTrue(context.getString(it).isNotBlank()) }
        }
    }

    @Test fun customArtworkQualityIsSearchableGloballyAndInData() {
        val target = AllSettingsEntryTargets.single { it.id == "data.cache.artwork_quality" }
        val labels = listOf(target.labelRes, R.string.storage_image_quality_optimized)
        for (locale in listOf(Locale.ENGLISH, Locale.FRENCH)) {
            val localized = localizedSettingsIndexScenarios.localized(locale)
            for (label in labels) {
                val query = localized.getString(label)
                assertTrue(target in searchSettingsEntries(localized, query))
                assertTrue(target.cardTitleRes in visibleCardTitleRes(localized, target.tab, query))
            }
        }
    }

    @Test fun localDataSearchCarriesTheSelectedStorageIdentity() {
        val profile = ProfileStorageIdentity("Other profile | 2", "generation-1")
        listOf(
            "data.cache.artwork_quality",
            "data.cache.clear-songs",
            "data.storage.cleanup.lyrics",
            "embedded.auto_backup.enabled",
            "other.on_device.enabled",
        ).forEach { id ->
            val entry = AllSettingsEntryTargets.single { it.id == id }
            val localRoute = Uri.parse(entry.destinationRoute(context, "data", profile))
            assertEquals("settingsCategory/data", localRoute.path)
            assertEquals("$id|generation-1|Other profile | 2", localRoute.getQueryParameter("target"))
            assertEquals(id, Uri.parse(entry.destinationRoute(context)).getQueryParameter("target"))
        }

        listOf("data.storage.cleanup.themes", "data.title_backup_and_restore.import_backup").forEach { id ->
            val entry = AllSettingsEntryTargets.single { it.id == id }
            val localRoute = Uri.parse(entry.destinationRoute(context, "data", profile))
            assertEquals(id, localRoute.getQueryParameter("target"))
        }
    }

    @Test fun profileBackupAndOnDeviceEntriesAreSearchableGloballyAndInData() {
        val entries = AllSettingsEntryTargets.filter {
            it.id.startsWith("embedded.auto_backup.") || it.id.startsWith("other.on_device.")
        }
        assertTrue(entries.any { it.id == "embedded.auto_backup.include_github_credentials" })
        assertTrue(entries.any { it.id == "other.on_device.summary" })
        for (locale in listOf(Locale.ENGLISH, Locale.FRENCH)) {
            val localized = localizedSettingsIndexScenarios.localized(locale)
            for (entry in entries) {
                val query = localized.getString(entry.labelRes)
                assertEquals(R.string.storage_breakdown_title, entry.cardTitleRes)
                assertTrue(entry.id, entry in searchSettingsEntries(localized, query))
                assertTrue(entry.id, entry.cardTitleRes in visibleCardTitleRes(localized, 4, query))
            }
        }
    }

    @Test fun localizedLabelAndDescriptionFindTheExactEntry() =
        localizedSettingsIndexScenarios.localizedLabelAndDescriptionFindTheExactEntry()

    @Test fun dynamicBrightnessTitleAndDescriptionFindTheThemeControl() {
        val target = AllSettingsEntryTargets.single { it.id == "ui.theme.respect_brightness" }
        assertEquals(R.string.common_color_source_theme, target.cardTitleRes)
        listOf(R.string.settings_theme_keep_dark_mode_label, R.string.settings_theme_keep_dark_mode_description)
            .forEach { resource ->
                assertTrue(searchSettingsEntries(context, context.getString(resource)).contains(target))
            }
    }

    @Test fun rightToLeftLayoutSearchTargetsTheInterfaceSwitch() {
        val target = AllSettingsEntryTargets.single { it.id == "ui.user_interface.right_to_left" }
        assertEquals(R.string.settings_interface_title, target.cardTitleRes)
        for (resource in listOf(R.string.settings_interface_right_to_left_label, R.string.settings_interface_right_to_left_description)) {
            val query = context.getString(resource)
            assertTrue(target in searchSettingsEntries(context, query))
            assertTrue(target.cardTitleRes in visibleCardTitleRes(context, target.tab, query))
        }
        val route = Uri.parse(target.destinationRoute(context))
        assertEquals("settingsCategory/interface", route.path)
        assertEquals(target.id, route.getQueryParameter("target"))
    }

    @Test fun everyRegisteredOptionIsSearchableInEnglishAndFrenchInItsOrganizedSection() =
        localizedSettingsIndexScenarios.everyRegisteredOptionIsSearchableInEnglishAndFrenchInItsOrganizedSection()

    @Test fun theObsoleteUpdaterPreviewIsNoLongerIndexed() {
        assertTrue(EmbeddedSettingsEntryTargets.none { it.id == "embedded.maintenance.debug_updater_layout_access" })
    }

    @Test fun searchFoldsCaseAndAccentsWithoutChangingStableIdentity() =
        localizedSettingsIndexScenarios.searchFoldsCaseAndAccentsWithoutChangingStableIdentity()

    @Test fun blankAndUnknownQueriesAreEmptyAndBroadMatchesNeverDuplicateIds() =
        localizedSettingsIndexScenarios.blankAndUnknownQueriesAreEmptyAndBroadMatchesNeverDuplicateIds()
    @Test fun everyAvailableReverbFindsOneExactTargetInEitherWordOrder() =
        localizedSettingsIndexScenarios.everyAvailableReverbFindsOneExactTargetInEitherWordOrder()

    @Test fun sectionTitlesPreserveTranslationsWithoutChangingCardTargets() =
        localizedSettingsIndexScenarios.sectionTitlesPreserveTranslationsWithoutChangingCardTargets()

    @Test fun artworkAndThemeSourcesFindEverySelectorAndKeepBackgroundStylesDistinct() =
        localizedSettingsIndexScenarios.artworkAndThemeSourcesFindEverySelectorAndKeepBackgroundStylesDistinct()

    @Test fun choiceCatalogUsesExistingStableTargetsAndFiniteLocalizedNativeAndNumericLabels() =
        localizedSettingsIndexScenarios.choiceCatalogUsesExistingStableTargetsAndFiniteLocalizedNativeAndNumericLabels()

    @Test fun formattedChoiceLabelsUseTheResourcesLocale() =
        localizedSettingsIndexScenarios.formattedChoiceLabelsUseTheResourcesLocale()

    @Test fun everyEntryRoutesToItsActualDestinationAndPreservesTheExactTarget() {
        AllSettingsEntryTargets.forEach { entry ->
            val route = entry.destinationRoute(context)
            val uri = Uri.parse(route)
            assertEquals(entry.id, uri.getQueryParameter("target"))
            if (entry.id.startsWith("glass.")) {
                assertEquals(SETTINGS_GLASS_ROUTE, uri.path)
            } else if (entry.id == BridgePairedDevicesSettingsTarget || BridgeAutoStopTarget.entries.any { it.id == entry.id }) {
                assertEquals(NavRoutes.bridgeServer.name, uri.path)
            } else {
                val card = entry.parentCard()
                assertEquals("settingsCategory/${card.categoryId()}", uri.path)
                assertEquals(settingsCardTargetId(context, card.tab, card.titleRes), uri.getQueryParameter("parent"))
            }
        }
    }

    @Test fun pairedDevicesSearchTargetsTheBridgeCardFromNetwork() =
        localizedSettingsIndexScenarios.pairedDevicesSearchTargetsTheBridgeCardFromNetwork()

    @Test fun nestedBreadcrumbNamesItsRealOpenerAndDialogSubsection() {
        val base = SettingsEntryTargets.first()
        val child = base.copy(id = "nested.breadcrumb.test", nestedDestination = SettingsNestedDestination(
            openerId = base.id, dialogId = "breadcrumb", tabIndex = 0, itemId = "test",
            sectionTitleRes = R.string.library_favorites_title,
        ))
        val location = child.locationDescription(context)
        assertTrue(location.contains(context.getString(base.labelRes)))
        assertTrue(location.endsWith(context.getString(R.string.library_favorites_title)))
    }

    @Test fun glassPolicyResultsNameTheirAppearanceScopeAndDedicatedVisiblePath() {
        val entry = AllSettingsEntryTargets.single { it.id == "glass.destination.PlayerActions.ActionButtons" }
        assertEquals("${context.getString(R.string.glass_effect_title)} › ${context.getString(entry.labelRes)}",
            entry.searchResultTitle(context))
        assertEquals(listOf(R.string.settings_title, R.string.glass_effect_title, R.string.glass_effect_destination_playback)
            .joinToString(" › ") { context.getString(it) }, entry.locationDescription(context))
        assertFalse(entry.locationDescription(context).contains(context.getString(R.string.settings_category_interface)))
    }

    @Test fun functionalResultsKeepTheirVisibleLabelAndActualOrganizedCardPath() {
        val entry = AllSettingsEntryTargets.single { it.id == "general.audio_effects.skip_silence" }
        assertEquals(context.getString(R.string.settings_audio_skip_silence_label), entry.searchResultTitle(context))
        assertEquals(listOf(R.string.settings_title, R.string.settings_category_audio, R.string.audio_effects, R.string.settings_group_focus_and_silence)
            .joinToString(" › ") { context.getString(it) }, entry.locationDescription(context))
        val audioQuality = AllSettingsEntryTargets.single { it.id == "network.quality.audio_quality_format" }
        assertEquals(listOf(R.string.settings_title, R.string.settings_network_title, R.string.settings_network_quality_title, R.string.settings_group_streaming_quality)
            .joinToString(" › ") { context.getString(it) }, audioQuality.locationDescription(context))
    }

    @Test fun imageSettingsWithTheSameRankKeepTheirVisibleOrder() =
        localizedSettingsIndexScenarios.imageSettingsWithTheSameRankKeepTheirVisibleOrder()

    @Test fun imageQualityChoicesAreSearchableInEitherOrder() =
        localizedSettingsIndexScenarios.imageQualityChoicesAreSearchableInEitherOrder()

}
