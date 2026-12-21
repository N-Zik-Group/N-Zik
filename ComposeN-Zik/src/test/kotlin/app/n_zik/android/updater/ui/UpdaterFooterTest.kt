package app.n_zik.android.updater.ui

import java.text.NumberFormat

import android.app.Application
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.updater.services.UpdateDownloadManager.DownloadState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdaterFooterTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `transfer states send the completed APK path once without installing`() {
        val state = mutableStateOf<DownloadState>(DownloadState.Starting)
        val installationRequests = mutableListOf<String>()
        val path = "/test/nzik-update-v9.10.11-123.apk"
        mountFooter(state, onInstall = { installationRequests.add(it) })

        compose.onNodeWithText(string(R.string.updates_starting_status)).assertIsDisplayed()

        compose.runOnIdle { state.value = DownloadState.Downloading(0.5f) }
        compose.onNodeWithText(string(R.string.updates_downloading_status)).assertIsDisplayed()
        val locale = RuntimeEnvironment.getApplication().resources.configuration.locales[0]
        compose.onNodeWithText(NumberFormat.getPercentInstance(locale).format(0.5)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.common_action_cancel)).assertIsDisplayed()

        compose.runOnIdle {
            assertEquals(emptyList<String>(), installationRequests)
            state.value = DownloadState.Completed(path)
        }
        compose.onNodeWithText(string(R.string.updates_action_install) + " (v9.10.11)").performClick()
        compose.runOnIdle { assertEquals(listOf(path), installationRequests) }
    }

    @Test fun `failure reports the displayed state once and exposes retry`() {
        val failure = DownloadState.Failed("Synthetic transfer failure")
        val state = mutableStateOf<DownloadState>(failure)
        val failures = mutableListOf<DownloadState.Failed>()
        mountFooter(state, onDownloadFailed = { failures.add(it) })

        compose.onNodeWithText(string(R.string.common_action_retry)).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(failure), failures)
            state.value = DownloadState.Idle
        }
        compose.onNodeWithText(string(R.string.downloads_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(failure), failures) }
    }

    @Test fun `disabled OTA only offers the current GitHub release`() {
        val openedUris = mutableListOf<String>()
        mountFooter(
            mutableStateOf(DownloadState.Idle),
            autoUpdateEnabled = false,
            onOpenUri = { openedUris.add(it) },
        )

        compose.onNodeWithText(string(R.string.updates_action_check)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.downloads_title)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.updates_action_install), substring = true).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.common_brand_github)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("${UpdateEndpoints.REPO_URL}/releases/tag/v9.10.11"), openedUris)
        }
    }

    private fun mountFooter(
        state: State<DownloadState>,
        autoUpdateEnabled: Boolean = true,
        onDownloadFailed: (DownloadState.Failed) -> Unit = {},
        onInstall: (String) -> Unit = {},
        onOpenUri: (String) -> Unit = {},
    ) {
        val release = GithubRelease(id = 1u, tagName = "v9.10.12", name = "", body = "", builds = emptyList())
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) = onOpenUri(uri)
        }
        val settings = GlassSettings(enabled = true, film = .65f, blur = 0f, rim = 0f, depth = 0f)
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Blue) }
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
                LocalGlassPreviewSettings provides settings,
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalUriHandler provides uriHandler,
            ) {
                UpdaterGlassScope {
                    Scaffold(bottomBar = {
                        UpdaterFooter(
                            backdrop = backdrop,
                            singleDownloadSurface = settings.usesSingleUpdaterDownloadSurface(),
                            downloadState = state.value,
                            autoUpdateEnabled = autoUpdateEnabled,
                            release = release.takeIf { autoUpdateEnabled },
                            hasUpdate = autoUpdateEnabled,
                            currentVersion = "v9.10.11",
                            currentBuildTypeLabel = "Stable",
                            fileSize = "",
                            effectiveCheckBeta = false,
                            onDownloadFailed = onDownloadFailed,
                            onInstall = onInstall,
                        )
                    }) { }
                }
            }
        }
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)
}
