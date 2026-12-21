package app.n_zik.android.feature.settings.components.network

import java.time.Duration

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.reset.RestartPlayerService
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestartState
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper.Restriction
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.imageQualityFormatKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.saveDataWhileRoamingKey
import app.n_zik.android.data.settings.videoQualityKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class NetworkDownloadQualityCardTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    @Before fun resetQualityPreferences() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        setActiveProfile("default", context)
        context.preferences.edit().clear().commit()
    }

    @After fun tearDown() {
        context.preferences.edit().clear().commit()
        setActiveProfile("default", context)
        unmockkAll()
    }

    private fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        val restartState = SettingsPlayerRestartState()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsPlayerRestartState provides restartState) {
                Column(Modifier.verticalScroll(rememberScrollState())) { block() }
            }
        }
        composeRule.waitForIdle()
    }

    private fun currentValue(value: String) = context.getString(R.string.settings_current_value, value)

    private fun awaitTextCount(text: String, count: Int = 1) = awaitCount(hasText(text), count)

    private fun awaitCount(matcher: SemanticsMatcher, count: Int = 1) {
        // Flush snapshot invalidations before driving the frozen clock and Android looper.
        // Wait for the observable result rather than assuming a fixed frame count is enough.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().size == count
        }
    }

    @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
    @Test fun `reset-only system host shows a single restart action`() {
        context.preferences.edit().putString(audioQualityFormatKey, AudioQualityFormat.High.name).apply()
        content {
            NetworkSettingsContent(Search(initialVisible = false), rememberNavController(),
                selectedCards = setOf(R.string.settings_reset))
            RestartPlayerService()
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_restore_default_settings)).performSemanticsAction(SemanticsActions.OnClick) { it() }
        val confirmation = hasText(context.getString(R.string.common_action_reset)) and
            hasClickAction() and hasAnyAncestor(hasTestTag("settings.reset.scope.confirmation") or hasTestTag("dialogFrameCard"))
        awaitCount(confirmation)
        composeRule.onNode(confirmation).performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitTextCount(context.getString(R.string.settings_player_action_restart_service))
        assertEquals(AudioQualityFormat.Auto.name, context.preferences.getString(audioQualityFormatKey, null))
        composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service)).assertCountEquals(1)
    }

    @Test fun `a single data saving row opens manual and preserved conditional switches`() {
        val registry = SettingsTargetRegistry()
        val target = connectionSettingsEntries.getValue(saveDataWhileRoamingKey)
        val title = context.getString(R.string.settings_data_saving_status)
        val manual = context.getString(R.string.settings_network_data_saver_label)
        val saver = context.getString(R.string.settings_follow_data_saver)
        val roaming = context.getString(target.labelRes)
        content {
            CompositionLocalProvider(LocalSettingsTargets provides registry) {
                NetworkConnectionCard(roaming, Restriction.ROAMING, target.id)
            }
        }
        composeRule.onAllNodesWithText(title).assertCountEquals(1)
        composeRule.onAllNodesWithText(roaming).assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.settings_data_saving_roaming)).assertExists()
        composeRule.onNode(hasTestTag("settings.target.${target.id}") and hasText(title))
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitCount(hasText(saver) and isEnabled())
        composeRule.onNodeWithText(saver).assertIsOn().performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitCount(hasText(saver) and isOff())
        composeRule.onNodeWithText(manual).assertIsOff().performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitCount(hasText(roaming) and isNotEnabled())
        composeRule.onNodeWithText(saver).assertIsNotEnabled().assertIsOff()
        composeRule.onNodeWithText(roaming).assertIsNotEnabled().assertIsOn()
        composeRule.onNodeWithText(manual).assertIsOn().performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitCount(hasText(roaming) and isEnabled())
        composeRule.onNodeWithText(saver).assertIsEnabled().assertIsOff()
        composeRule.onNodeWithText(roaming).assertIsEnabled().assertIsOn()
        assertEquals(false, context.preferences.getBoolean(isConnectionMeteredEnabledKey, true))
        assertEquals(false, context.preferences.getBoolean(followAndroidDataSaverKey, true))
        assertEquals(true, context.preferences.getBoolean(saveDataWhileRoamingKey, true))
        assertEquals(false, context.preferences.contains(allowMobileDownloadsKey))
    }

    @Test fun `existing profiles require Wi-Fi until mobile downloads are independently enabled`() {
        context.preferences.edit().putBoolean("autoDownloadSong", false).commit()
        content { NetworkDownloadCard("", "") }
        composeRule.onNodeWithText(context.getString(R.string.settings_downloads_wifi_only)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.settings_allow_mobile_downloads))
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitTextCount(context.getString(R.string.settings_downloads_mobile_allowed))
        assertEquals(true, context.preferences.getBoolean(allowMobileDownloadsKey, false))
        assertEquals(false, context.preferences.getBoolean("autoDownloadSong", true))
    }

    @Test fun `thematic network quality excludes download controls`() {
        content {
            NetworkQualityCard("", remember { mutableStateOf(false) },
                remember { mutableStateOf(false) }, ImageCacheFactory.NetworkQuality.LOW, connectionMetered = false,
                includeDownloadQuality = false) {}
        }
        composeRule.onNodeWithText(context.getString(R.string.audio_quality_format)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.settings_network_image_quality_label)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.downloads_quality_format)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.downloads_action_refresh_quality)).assertDoesNotExist()
    }

    @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
    @Test fun `thematic host never duplicates quality rows in separate status cards`() {
        content {
            NetworkSettingsContent(Search(initialVisible = false), rememberNavController(),
                selectedCards = setOf(R.string.settings_network_quality_title, R.string.settings_download_quality,
                    R.string.network_status, R.string.settings_download_status))
        }
        composeRule.onAllNodesWithText(context.getString(R.string.audio_quality_format)).assertCountEquals(1)
        composeRule.onAllNodesWithText(context.getString(R.string.settings_network_image_quality_label)).assertCountEquals(1)
        composeRule.onAllNodesWithText(context.getString(R.string.downloads_quality_format)).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.network_status)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.settings_download_status)).assertDoesNotExist()
    }

    @Test fun `legacy quality card retains both download controls`() {
        content {
            NetworkQualityCard(context.getString(R.string.downloads_quality_format),
                remember { mutableStateOf(false) }, remember { mutableStateOf(false) },
                ImageCacheFactory.NetworkQuality.LOW, connectionMetered = false) {}
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_quality_format)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.downloads_action_refresh_quality)).assertExists()
    }

    @Test fun `download quality card preserves settings while exposing both controls`() {
        val before = context.preferences.all.toMap()
        content {
            NetworkDownloadQualityCard("", connectionMetered = false)
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_quality_format)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.downloads_action_refresh_quality)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.audio_quality_format)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.settings_network_image_quality_label)).assertDoesNotExist()
        assertEquals(before, context.preferences.all)
    }

    @Test fun `refresh does not prepare a replacement or open confirmation in offline mode`() {
        context.preferences.edit().putBoolean(fullOfflineModeKey, true).commit()
        mockkObject(MyDownloadHelper)
        content { NetworkDownloadQualityCard("", connectionMetered = false) }
        composeRule.onNodeWithText(context.getString(R.string.downloads_action_refresh_quality)).performClick()
        composeRule.waitForIdle()
        coVerify(exactly = 0) { MyDownloadHelper.prepareQualityRefresh(any()) }
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_refresh_quality_confirmation, 1),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test fun `automatic audio video and downloads follow metering independently of artwork`() {
        val quality = mutableStateOf(ImageCacheFactory.NetworkQuality.LOW)
        val metered = mutableStateOf(false)
        val before = context.preferences.all.toMap()
        content {
            NetworkQualityCard("", remember { mutableStateOf(false) },
                remember { mutableStateOf(false) }, quality.value, metered.value, includeDownloadQuality = true) {}
        }
        val lowText = currentValue(context.getString(R.string.audio_quality_auto_fmt, context.getString(R.string.network_quality_low)))
        val highText = currentValue(context.getString(R.string.audio_quality_auto_fmt, context.getString(R.string.network_quality_high)))
        composeRule.onAllNodesWithText(lowText).assertCountEquals(1)
        composeRule.onAllNodesWithText(highText).assertCountEquals(2)
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_automatic))).assertExists()
        composeRule.runOnIdle {
            quality.value = ImageCacheFactory.NetworkQuality.HIGH
            metered.value = true
        }
        awaitTextCount(highText)
        awaitTextCount(lowText, count = 2)
        awaitTextCount(currentValue(context.getString(R.string.video_quality_auto_restricted, 480)))
        assertEquals(before, context.preferences.all)
    }

    @Test fun `explicit network values stay selected despite detected low quality`() {
        context.preferences.edit()
            .putString(audioQualityFormatKey, AudioQualityFormat.High.name)
            .putInt(videoQualityKey, 1080)
            .putString(imageQualityFormatKey, ImageQualityFormat.Medium.name)
            .apply()
        content {
            NetworkQualityCard("", remember { mutableStateOf(false) },
                remember { mutableStateOf(false) }, ImageCacheFactory.NetworkQuality.LOW, connectionMetered = false,
                includeDownloadQuality = false) {}
        }
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_format_high))).assertExists()
        composeRule.onNodeWithText(currentValue("1080p")).assertExists()
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_format_medium))).assertExists()
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_auto_fmt,
            context.getString(R.string.network_quality_low)))).assertDoesNotExist()
    }

    @Test fun `download automatic status shares its selector and applies the selection`() {
        content {
            NetworkDownloadQualityCard("", connectionMetered = true)
        }
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_auto_fmt,
            context.getString(R.string.network_quality_low)))).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.downloads_quality_format))
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitTextCount(context.getString(R.string.audio_quality_automatic))
        composeRule.onNodeWithText(context.getString(R.string.audio_quality_automatic)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.audio_quality_format_high))
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitTextCount(currentValue(context.getString(R.string.audio_quality_format_high)))
        assertEquals(DownloadQualityFormat.High.name, context.preferences.getString(downloadQualityFormatKey, null))
        composeRule.onNodeWithText(currentValue(context.getString(R.string.audio_quality_format_high))).assertExists()
    }
}
