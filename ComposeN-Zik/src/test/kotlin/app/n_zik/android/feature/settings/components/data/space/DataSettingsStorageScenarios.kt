package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coil.cache.PROFILE_IMAGE_CACHE_CUSTOM_MB
import app.n_zik.android.data.profiles.preferences.saveProfileDisplayName
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.coilDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardContentPadding
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.data.cleanup.DataStorageCleanup
import app.n_zik.android.feature.settings.components.data.cleanup.storageCleanupRevision

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class DataSettingsStorageScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val appearance: Appearance,
) {

    fun `cache controls update after external resets and match location choices in search`() {
        val target = requireNotNull(profileStorageIdentity(context, "default"))
        val prefs = profileDataPrefs(context, target.id)
        prefs.edit().putString(coilDiskCacheMaxSizeKey, "Custom").putInt(PROFILE_IMAGE_CACHE_CUSTOM_MB, 512).commit()
        val custom = context.getString(R.string.common_option_custom)
        val imageLimit = context.getString(R.string.settings_cache_image_size_limit_label)
        val close = context.getString(R.string.common_action_close)
        val location = context.getString(R.string.settings_cache_location_label)
        val privateLocation = context.getString(R.string.cache_location_private)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val search = Search(initialVisible = true)
                    search.SearchBar(this)
                    DataCacheCard(search, {}, target)
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText(imageLimit) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(imageLimit).performScrollTo().performClick()
        composeRule.onNodeWithText(custom).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(close).performClick()
        prefs.edit().remove(coilDiskCacheMaxSizeKey).remove(PROFILE_IMAGE_CACHE_CUSTOM_MB).commit()
        composeRule.onNodeWithText(imageLimit).performScrollTo().performClick()
        composeRule.onNodeWithText(custom).performScrollTo().assertIsNotSelected()
        composeRule.onNodeWithText(close).performClick()
        val pendingLocation = context.getString(R.string.settings_cache_location_change_pending)
        val request = prefs.edit()
        ProfileCacheLocationMigration.stageRequest(prefs, request, target, ExoPlayerCacheLocation.Private)
        request.commit()
        composeRule.onNodeWithText(pendingLocation).assertExists()
        val reset = prefs.edit()
        ProfileCacheLocationMigration.stageRequest(prefs, reset, target, ExoPlayerCacheLocation.System)
        reset.commit()
        composeRule.onNodeWithText(pendingLocation).assertDoesNotExist()
        composeRule.onNode(isEditable()).performTextReplacement(privateLocation)
        composeRule.onNodeWithText(location).assertExists()
        composeRule.onNode(isEditable()).performTextReplacement(location.split(' ').reversed().joinToString(" "))
        composeRule.onNodeWithText(location).assertExists()
    }

    fun `custom artwork cache is saved with one restart only after valid confirmation`() {
        verifyCustomCacheSize(
            R.string.settings_cache_image_size_limit_label,
            coilDiskCacheMaxSizeKey,
            PROFILE_IMAGE_CACHE_CUSTOM_MB,
            32,
            requiresAppRestart = true,
        )
    }

    fun `custom song cache is saved with one restart only after valid confirmation`() {
        verifyCustomCacheSize(
            R.string.settings_cache_song_size_limit_label,
            exoPlayerDiskCacheMaxSizeKey,
            exoPlayerCustomCacheKey,
            10_000,
        )
    }

    private fun verifyCustomCacheSize(
        label: Int,
        modeKey: String,
        sizeKey: String,
        confirmedSize: Int,
        requiresAppRestart: Boolean = false,
    ) {
        val target = requireNotNull(profileStorageIdentity(context, "default"))
        val preferences = profileDataPrefs(context, "default")
        val restartRequests = AtomicInteger()
        val title = context.getString(label)
        val custom = context.getString(R.string.common_option_custom)
        val apply = context.getString(R.string.common_action_apply)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataCacheCard(Search(initialVisible = false), { restartRequests.incrementAndGet() }, target)
                }
            }
        }

        fun openCustomSize() {
            composeRule.onNodeWithText(title).performScrollTo().performClick()
            composeRule.onNodeWithText(custom).performScrollTo().performClick()
            composeRule.onNode(isEditable()).assertExists()
        }

        fun assertUnchanged() {
            assertFalse(preferences.contains(modeKey))
            assertFalse(preferences.contains(sizeKey))
            assertEquals(0, restartRequests.get())
            assertFalse(RestartAppDialog.isActive)
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText(title) and isEnabled())
                .fetchSemanticsNodes().isNotEmpty()
        }
        openCustomSize()
        assertUnchanged()
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        assertUnchanged()

        openCustomSize()
        composeRule.onNode(isEditable()).performTextReplacement("31")
        composeRule.onNodeWithText(apply).performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_validation_minimum_value_format, 32)).assertExists()
        composeRule.onNode(isEditable()).performTextReplacement("10001")
        composeRule.onNodeWithText(apply).performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_validation_maximum_value_format, 10_000)).assertExists()
        composeRule.onNode(isEditable()).performTextReplacement("0000000032000")
        composeRule.onNodeWithText(apply).performClick()
        assertUnchanged()

        composeRule.onNode(isEditable()).performTextReplacement(confirmedSize.toString())
        composeRule.onNodeWithText(apply).performClick()
        composeRule.waitUntil(5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (requiresAppRestart) RestartAppDialog.isActive else restartRequests.get() == 1
        }
        assertEquals("Custom", preferences.getString(modeKey, null))
        assertEquals(confirmedSize, preferences.getInt(sizeKey, 0))
        assertEquals(requiresAppRestart, RestartAppDialog.isActive)
        assertEquals(if (requiresAppRestart) 0 else 1, restartRequests.get())
    }

    fun `storage inspection follows bar and legend drags and clears on release or cancellation`() {
        val reading = mutableStateOf(requireNotNull(partitionStorage(
            100L, 80L, mapOf(StorageCategory.IMAGES to 20L),
        )))
        val beforeCleanup = storageCleanupRevision.value
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageChart(reading.value)
                    DataStorageCleanup(emptyList(), null)
                }
            }
        }

        val bar = composeRule.onNodeWithTag("data.storage.chart.bar").fetchSemanticsNode().boundsInRoot
        val imagePoint = Offset(bar.left + bar.width * 0.1f, bar.center.y)
        val freePoint = Offset(bar.left + bar.width * 0.5f, bar.center.y)
        val zeroRow = composeRule.onNode(
            hasText(context.getString(StorageCategory.STREAMING.label)) and
                hasText(Formatter.formatShortFileSize(context, 0L)),
        )
        val zeroPoint = zeroRow.fetchSemanticsNode().boundsInRoot.center
        val root = composeRule.onRoot()

        fun assertInspected(category: StorageCategory) {
            composeRule.onNode(isSelected() and hasText(context.getString(category.label))).assertExists()
            composeRule.onAllNodes(isSelected()).assertCountEquals(1)
        }

        root.performTouchInput {
            down(imagePoint)
            advanceEventTime(1_000)
            moveTo(imagePoint)
        }
        assertInspected(StorageCategory.IMAGES)

        composeRule.runOnIdle {
            reading.value = requireNotNull(partitionStorage(100L, 60L, mapOf(StorageCategory.IMAGES to 40L)))
        }
        assertInspected(StorageCategory.IMAGES)

        root.performTouchInput { moveTo(freePoint) }
        assertInspected(StorageCategory.FREE)
        root.performTouchInput { moveTo(zeroPoint) }
        assertInspected(StorageCategory.STREAMING)
        root.performTouchInput { up() }
        composeRule.onAllNodes(isSelected()).assertCountEquals(0)

        root.performTouchInput {
            down(zeroPoint)
            advanceEventTime(1_000)
            moveTo(zeroPoint)
        }
        assertInspected(StorageCategory.STREAMING)
        root.performTouchInput { cancel() }
        composeRule.onAllNodes(isSelected()).assertCountEquals(0)
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
        assertEquals(beforeCleanup, storageCleanupRevision.value)
    }

    fun `storage search shows the selected profile tab before measurement and keeps it afterward`() {
        val owner = checkNotNull(profileStorageIdentity(context, "default"))
        val name = "Studio storage"
        context.saveProfileDisplayName(owner.id, name)
        val registry = SettingsTargetRegistry().apply { storageProfileTarget = owner }
        val downloads = mapOf(StorageCategory.DOWNLOADS to 5L)
        val sample = checkNotNull(partitionStorage(100L, 80L, downloads))
            .copy(profiles = listOf(ProfileStorageUsage(owner, name, downloads)))
        val measurement = CompletableDeferred<StorageBreakdown?>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsTargets provides registry) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCard(Search(initialVisible = false), {}, measure = { measurement.await() })
                }
            }
        }
        val total = composeRule.onNodeWithTag("settingsDialogTab0")
        val profile = composeRule.onNodeWithText(name)
        val deviceLibrary = composeRule.onNodeWithTag("settings.target.other.on_device.enabled", useUnmergedTree = true)
        val cleanup = composeRule.onNodeWithTag("data.storage.cleanup.all")
        profile.assertIsSelected()
        deviceLibrary.assertExists()
        cleanup.assertDoesNotExist()

        total.performClick().assertIsSelected()
        deviceLibrary.assertDoesNotExist()
        cleanup.assertDoesNotExist()
        profile.performClick().assertIsSelected()
        deviceLibrary.assertExists()
        cleanup.assertDoesNotExist()

        measurement.complete(sample)
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("data.storage.chart.bar")).fetchSemanticsNodes().isNotEmpty()
        }
        profile.assertIsSelected()
        deviceLibrary.assertExists()
        cleanup.assertExists()
        total.performClick().assertIsSelected()
        cleanup.assertExists()
    }

    fun `storage opens on Total and shows cache settings after selecting a profile`() {
        val downloads = mapOf(StorageCategory.DOWNLOADS to 5L)
        val profile = ProfileStorageUsage(ProfileStorageIdentity("default", "legacy"), "Principal", downloads)
        val sample = checkNotNull(partitionStorage(100L, 80L, downloads)).copy(profiles = listOf(profile))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCard(Search(initialVisible = false), {}, measure = { sample })
                }
            }
        }

        composeRule.onNodeWithTag("settingsDialogTab0").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.settings_cache_location_label)).assertDoesNotExist()
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasText("Principal")).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodes(hasTestTag("data.storage.chart.bar")).fetchSemanticsNodes().isNotEmpty()
        }
        val tabs = composeRule.onNodeWithTag("data.storage.tabs").getUnclippedBoundsInRoot()
        val first = composeRule.onNodeWithTag("settingsDialogTab0").getUnclippedBoundsInRoot()
        val second = composeRule.onNodeWithTag("settingsDialogTab1").getUnclippedBoundsInRoot()
        val indicator = composeRule.onNodeWithTag("settingsDialogTabIndicator").getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithTag("data.storage.chart.bar").getUnclippedBoundsInRoot()
        val percentage = composeRule.onNodeWithTag("data.storage.chart.percentage")
        val percent = java.text.NumberFormat.getPercentInstance(context.resources.configuration.locales[0])
        percentage.assert(hasText(percent.format(0.2)))
        val card = composeRule.onNodeWithTag("data.card.storage").getUnclippedBoundsInRoot()
        val band = composeRule.onNodeWithTag("data.storage.nzik-section").getUnclippedBoundsInRoot()
        assertEquals(bar.left.value, tabs.left.value, 1f)
        assertEquals(bar.right.value, tabs.right.value, 1f)
        val storageCardInset = 20f + SettingsCardContentPadding.value
        assertEquals(storageCardInset, (bar.left - card.left).value, 1f)
        assertEquals(storageCardInset, (card.right - bar.right).value, 1f)
        val capacity = composeRule.onNodeWithText(context.getString(R.string.storage_breakdown_device_capacity))
            .getUnclippedBoundsInRoot()
        assertTrue(percentage.getUnclippedBoundsInRoot().top >= capacity.bottom)
        assertTrue(bar.top >= band.bottom)
        assertEquals(tabs.left.value, first.left.value, 1f)
        assertEquals(tabs.right.value, second.right.value, 1f)
        assertEquals(first.right.value, second.left.value, 1f)
        assertEquals((first.right - first.left).value, (second.right - second.left).value, 1f)
        assertEquals(first.left.value, indicator.left.value, 1f)
        assertEquals(first.right.value, indicator.right.value, 1f)
        composeRule.onNodeWithTag("settingsDialogTab1").performClick().assertIsSelected()
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasText(context.getString(R.string.settings_cache_location_label)))
                .fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodes(hasTestTag("data.storage.device")).fetchSemanticsNodes().isEmpty()
        }
        percentage.assertDoesNotExist()
        composeRule.onNodeWithTag("data.storage.device").assertDoesNotExist()
        composeRule.onNodeWithTag("data.storage.category.free").assertDoesNotExist()
        composeRule.onNodeWithTag("data.storage.category.other_used").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.storage_breakdown_device_capacity)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.storage_breakdown_usage)).assertDoesNotExist()
        val zero = Formatter.formatShortFileSize(context, 0)
        composeRule.onNodeWithTag("data.storage.category.network").assert(hasText(zero))
        composeRule.onNodeWithTag("data.storage.category.historical").assert(hasText(zero))
        composeRule.onNodeWithTag("data.storage.category.migration").assert(hasText(zero))
        composeRule.onNodeWithTag("data.storage.used").assert(hasText(Formatter.formatShortFileSize(context, 5)))
        composeRule.onNodeWithTag("data.storage.nzik-section").assert(hasText("Principal", substring = true))
        composeRule.onNodeWithContentDescription(context.getString(R.string.storage_breakdown_info_title))
            .performScrollTo().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasText(context.getString(R.string.storage_info_network))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.storage_info_network)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.storage_info_installation)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.storage_info_free)).assertDoesNotExist()
    }

    fun `grouped storage highlights the legend while dragging and clears on release`() {
        val sample = checkNotNull(partitionStorage(
            100L, 40L, mapOf(StorageCategory.DOWNLOADS to 10L, StorageCategory.IMAGES to 20L),
        ))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance.copy(uiRoundnessShape = RoundedCornerShape(16.dp))) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCard(Search(initialVisible = false), {}, measure = { sample })
                }
            }
        }
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("data.storage.chart.bar")).fetchSemanticsNodes().isNotEmpty()
        }
        val bar = composeRule.onNodeWithTag("data.storage.chart.bar").fetchSemanticsNode().boundsInRoot
        val imagesTag = "data.storage.category.images"
        val images = composeRule.onNodeWithTag(imagesTag).fetchSemanticsNode().boundsInRoot.center
        val download = Offset(bar.left + bar.width * .35f, bar.center.y)
        val root = composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("data.storage.chart.bar")))

        root.performTouchInput { down(download); advanceEventTime(1_000); moveTo(download) }
        composeRule.onNodeWithTag("data.storage.category.downloads").assertIsSelected()
        root.performTouchInput { moveTo(images) }
        composeRule.onNodeWithTag(imagesTag).assertIsSelected()
        root.performTouchInput { up() }
        composeRule.onAllNodes(hasTestTag(imagesTag) and isSelected()).assertCountEquals(0)
    }

    fun `storage shows one device summary and puts separate volumes in Info`() {
        val primary = checkNotNull(partitionStorage(
            10_000_000_000L,
            7_600_000_000L,
            mapOf(
                StorageCategory.IMAGES to 18_000_000L,
                StorageCategory.STREAMING to 25_000_000L,
                StorageCategory.OTHER_NZIK to 12_000_000L,
                StorageCategory.INSTALLATION to 14_000_000L,
            ),
        ))
        val removable = checkNotNull(partitionStorage(
            8_000_000_000L, 2_000_000_000L, mapOf(StorageCategory.DOWNLOADS to 3_000_000L),
        )).copy(volumeLabel = "SD card", filePresence = StorageFilePresence(true, setOf("default")))
        val unrelated = checkNotNull(partitionStorage(
            8_000_000_000L, 3_000_000_000L, mapOf(StorageCategory.INSTALLATION to 6_144L),
        )).copy(volumeLabel = "Empty volume", filePresence = StorageFilePresence(false, emptySet()))
        val sample = primary.copy(
            profiles = listOf(
                ProfileStorageUsage(ProfileStorageIdentity("default", "legacy"), "Principal", emptyMap()),
            ),
            otherVolumes = listOf(removable, unrelated),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance.copy(uiRoundnessShape = RoundedCornerShape(16.dp))) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCard(Search(initialVisible = false), {}, measure = { sample })
                }
            }
        }
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("data.storage.used") and hasText(Formatter.formatShortFileSize(context, 69_000_000L)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "data.storage.device")).assertCountEquals(1)
        val system = composeRule.onNodeWithTag("data.storage.category.other_used").getUnclippedBoundsInRoot()
        val free = composeRule.onNodeWithTag("data.storage.category.free").getUnclippedBoundsInRoot()
        val capacity = composeRule.onNodeWithText(context.getString(R.string.storage_breakdown_device_capacity))
            .getUnclippedBoundsInRoot()
        assertTrue(system.top < free.top && free.top < capacity.top)
        val zero = Formatter.formatShortFileSize(context, 0)
        composeRule.onNodeWithTag("data.storage.category.historical").assert(hasText(zero))
        composeRule.onNodeWithTag("data.storage.category.migration").assert(hasText(zero))
        composeRule.onNodeWithTag("data.storage.secondary.0").assertDoesNotExist()
        composeRule.onNodeWithTag("data.storage.category.downloads").assert(hasText(zero))
        if (System.getenv("NZIK_CAPTURE_STORAGE_SCREENSHOT") == "1") {
            val screenshot = File("build/reports/storage-redesign.png")
            screenshot.parentFile?.mkdirs()
            screenshot.outputStream().use {
                assertTrue(composeRule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        composeRule.onNodeWithTag("data.storage.additional-volumes").performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("data.storage.secondary.0"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("data.storage.secondary.1").assertDoesNotExist()
        composeRule.onNodeWithTag("data.storage.secondary.0.downloads")
            .assert(hasText(Formatter.formatShortFileSize(context, 3_000_000L)))
        composeRule.onNodeWithTag("data.storage.secondary.0.images").assertDoesNotExist()
    }
}
