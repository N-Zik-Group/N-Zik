package app.n_zik.android.feature.settings.components.common.search

import java.io.File
import java.time.Duration
import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import io.mockk.coEvery
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowStatFs
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.data.space.measureStorage
import app.n_zik.android.feature.settings.components.data.space.partitionStorage
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.ondevice.hasDeviceAudioPermission
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.preferences

internal class SettingsStorageSearchScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val messages: MutableList<String>,
    private val settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {

    fun `search opens the exact storage cleanup option without selecting it`() {
        val target = "data.storage.cleanup.themes"
        val before = context.preferences.all.toMap()
        mockkStatic(::measureStorage)
        try {
            // Keep the UI clock and the first sample independent of real I/O scheduling.
            val sample = requireNotNull(partitionStorage(totalBytes = 1_000L, freeBytes = 800L, appBytes = emptyMap()))
            coEvery { measureStorage(any()) } returns sample
            settingsSearchTargetHarness.show("data", target, parent = "")
            settingsSearchTargetHarness.pumpUntil("The theme cache option must be visible and highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
            composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertIsDisplayed().assertIsOff()
            assertTrue(messages.isEmpty())
            assertEquals(before, context.preferences.all)
        } finally {
            unmockkStatic(::measureStorage)
        }
    }

    fun `storage cleanup search expires when measurement is unavailable and stays closed on recovery`() {
        val target = "data.storage.cleanup.themes"
        val before = context.preferences.all.toMap()
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
                currentState = Lifecycle.State.STARTED
            }
        }
        val volumes = (listOf(File(context.applicationInfo.dataDir)) +
            context.externalCacheDirs.orEmpty().filterNotNull() +
            context.getExternalFilesDirs(null).orEmpty().filterNotNull())
            .map { it.canonicalFile }.distinct()
        volumes.forEach { ShadowStatFs.registerStats(it, 0, 0, 0) }
        try {
            settingsSearchTargetHarness.show("data", target, parent = "", lifecycleOwner = owner)

            composeRule.mainClock.advanceTimeBy(6_000)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
            assertTrue("paused destinations must not report a cleanup timeout", messages.isEmpty())
            composeRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }

            val unavailable = context.getString(R.string.settings_target_unavailable)
            settingsSearchTargetHarness.pumpUntil("unavailable cleanup search reports failure") { messages.contains(unavailable) }
            composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertDoesNotExist()

            volumes.forEach { ShadowStatFs.registerStats(it, 10_000, 8_000, 8_000) }
            settingsSearchTargetHarness.pumpUntil("manual cleanup becomes available after storage measurement recovers") {
                composeRule.onAllNodesWithTag("data.storage.cleanup.all", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.mainClock.advanceTimeBy(500)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertDoesNotExist()
            assertEquals(listOf(unavailable), messages)
            assertEquals(before, context.preferences.all)
        } finally {
            volumes.forEach { ShadowStatFs.unregisterStats(it) }
        }
    }

    fun `a stale storage search identity cannot fall back to the active profile cleanup`() {
        val owner = requireNotNull(profileStorageIdentity(context, "default"))
        val entry = AllSettingsEntryTargets.single { it.id == "data.cache.clear-songs" }
        val stale = owner.copy(generation = "stale-${owner.generation}")
        val route = Uri.parse(entry.destinationRoute(context, "data", stale))
        val before = context.preferences.all.toMap()

        settingsSearchTargetHarness.show("data", requireNotNull(route.getQueryParameter("target")), parent = "")

        val unavailable = context.getString(R.string.settings_target_unavailable)
        settingsSearchTargetHarness.pumpUntil("stale storage identity rejected") { messages.contains(unavailable) }
        composeRule.onNodeWithTag("settings.target.${entry.id}", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(before, context.preferences.all)
    }

    fun `search for local folders highlights the disabled on-device library switch`() {
        Shadows.shadowOf(context as Application).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertEquals(false, context.hasDeviceAudioPermission())
        val prerequisite = "other.on_device.enabled"
        val bottomChrome = 96.dp
        settingsSearchTargetHarness.assertSearchHighlightsPrerequisite(
            category = "data",
            target = "other.on_device.folders",
            prerequisite = prerequisite,
            requiredLabel = R.string.settings_local_music_enabled_title,
            requiredChoices = listOf(R.string.common_state_on),
            bottomChrome = bottomChrome,
        )
        val rowBounds = composeRule.onNodeWithTag("settings.target.$prerequisite", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val viewport = composeRule.onNodeWithTag("settings.category.list.data").fetchSemanticsNode().boundsInRoot
        assertTrue(rowBounds.bottom <= viewport.bottom - with(composeRule.density) { bottomChrome.toPx() } + 1f)
        val switch = hasAnyAncestor(hasTestTag("settings.target.$prerequisite")) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        composeRule.onNode(switch, useUnmergedTree = true).assertIsOff()
        assertEquals(false, context.hasDeviceAudioPermission())
    }

    fun `search for startup scan explains audio permission when the on-device library is already enabled`() {
        Shadows.shadowOf(context as Application).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val profilePrefs = profileDataPrefs(context, "default")
        profilePrefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
        val before = profilePrefs.all.toMap()
        settingsSearchTargetHarness.assertSearchHighlightsPrerequisite(
            category = "data",
            target = "other.on_device.scan_on_startup",
            prerequisite = LocalMusicPermissionTarget,
            requiredLabel = R.string.permissions_label_media_audio,
        )
        assertEquals(before, profilePrefs.all)
        assertEquals(false, context.hasDeviceAudioPermission())
    }
}
