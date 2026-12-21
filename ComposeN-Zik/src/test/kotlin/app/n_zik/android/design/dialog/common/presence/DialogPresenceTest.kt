package app.n_zik.android.design.dialog.common.presence

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.feature.library.media.dialog.YouTubeLinkImportDialog
import app.n_zik.android.feature.player.dialog.SleepTimerDialog
import app.n_zik.android.feature.library.playlists.dialog.NewPlaylistDialog
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog
import app.n_zik.android.components.dialog.updater.CheckForUpdateDialog
import app.n_zik.android.feature.library.playlists.components.PlaylistLinkImportResult
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetCard
import app.n_zik.android.feature.player.screen.components.video.ManualVideoSearch
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
internal class DialogPresenceTest : DialogPresenceTestBase() {
    @Test fun `update prompt reopens after cancel on the next activation`() {
        CheckForUpdateDialog.isActive = false
        try {
            dialogPresenceAnimationScenarios.content { CheckForUpdateDialog.Render() }
            val prompt = compose.onNodeWithText(context.getString(R.string.updates_check_permission_message))
            compose.runOnIdle { CheckForUpdateDialog.isActive = true }
            dialogPresenceAnimationScenarios.advance()
            prompt.assertExists()

            compose.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
            dialogPresenceAnimationScenarios.advance()
            prompt.assertDoesNotExist()

            compose.runOnIdle { CheckForUpdateDialog.isActive = true }
            dialogPresenceAnimationScenarios.advance()
            prompt.assertExists()
        } finally {
            CheckForUpdateDialog.onDismiss()
        }
    }

    @Test fun `whole surface animates and closing retains it until the fade ends`() =
        dialogPresenceAnimationScenarios.`whole surface animates and closing retains it until the fade ends`()

    @Test fun `confirmation callbacks run immediately once in their existing order`() {
        val visible = mutableStateOf(true)
        val calls = mutableListOf<String>()
        var disposed = false
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = visible.value) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
                ConfirmationDialog(
                    title = "Question", text = "Body", confirmText = "Confirm",
                    onConfirm = { calls += "confirm" },
                    onDismiss = { calls += "dismiss"; visible.value = false }
                )
            }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText("Confirm").performClick()
        compose.runOnIdle {
            assertEquals(listOf("confirm", "dismiss"), calls)
            assertFalse(disposed)
        }
        dialogPresenceAnimationScenarios.advance()
        assertEquals(2, calls.size)
        assertTrue(disposed)
    }

    @Test fun `starting and stopping the sleep timer retain the dialog during exit`() {
        val visible = mutableStateOf(true)
        val millisLeft = mutableStateOf<Long?>(null)
        var dismissals = 0
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = visible.value) {
                SleepTimerDialog(
                    sleepTimerMillisLeft = millisLeft.value,
                    timeRemaining = 0L,
                    onDismiss = {
                        dismissals++
                        visible.value = false
                    },
                    onCancelSleepTimer = { millisLeft.value = null },
                    onStartSleepTimer = { millisLeft.value = it },
                    onStartAtTrackEnd = {},
                )
            }
        }
        dialogPresenceAnimationScenarios.advance()
        val viewport = compose.onNodeWithTag("dialogFrameViewport")
        val setupId = viewport.fetchSemanticsNode().id
        compose.onNode(hasText(context.getString(R.string.player_sleep_timer_action_set)) and hasClickAction())
            .performClick()
        dialogPresenceAnimationScenarios.advance(100)
        assertEquals(setupId, viewport.fetchSemanticsNode().id)
        assertEquals(1, dismissals)
        dialogPresenceAnimationScenarios.advance()

        compose.runOnIdle { visible.value = true }
        dialogPresenceAnimationScenarios.advance()
        val stopId = viewport.fetchSemanticsNode().id
        compose.onNodeWithText(context.getString(R.string.common_action_stop)).performClick()
        dialogPresenceAnimationScenarios.advance(100)
        assertEquals(stopId, viewport.fetchSemanticsNode().id)
        assertEquals(2, dismissals)
        dialogPresenceAnimationScenarios.advance()
        viewport.assertDoesNotExist()
    }

    @Test fun `end of song selects a media boundary independently of the fixed timer`() {
        var armed = 0
        var dismissed = 0
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = true) {
                SleepTimerDialog(null, 90_000L, { dismissed++ }, {}, { error("Fixed duration selected") }, { armed++ })
            }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNode(hasText(context.getString(R.string.player_sleep_timer_end_of_song), substring = true) and hasClickAction())
            .performClick()
        assertEquals(1, armed)
        assertEquals(1, dismissed)
    }

    @Test fun `tapping the dial duration restores the stepper and keeps its time`() {
        var duration = 0L
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = true) { SleepTimerDialog(null, 0L, {}, {}, { duration = it }, {}) }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText("+").performClick()
        dialogPresenceAnimationScenarios.advance()
        val tenMinutes = formatAsDuration(600_000L)
        compose.onNodeWithText(context.getString(R.string.player_sleep_timer_remaining, tenMinutes)).performClick()
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText(tenMinutes).performClick()
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText("+").assertExists()
        compose.onNode(hasText(context.getString(R.string.player_sleep_timer_action_set)) and hasClickAction()).performClick()
        assertEquals(600_000L, duration)
    }

    @Test fun `sleep timer expiry updates the open dialog`() {
        val millisLeft = mutableStateOf<Long?>(10_000L)
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = true) {
                SleepTimerDialog(
                    sleepTimerMillisLeft = millisLeft.value,
                    timeRemaining = 0L,
                    onDismiss = {},
                    onCancelSleepTimer = {},
                    onStartSleepTimer = {},
                    onStartAtTrackEnd = {},
                )
            }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText(context.getString(R.string.player_sleep_timer_stop_confirmation)).assertExists()

        compose.runOnIdle { millisLeft.value = null }
        dialogPresenceAnimationScenarios.advance()
        compose.onNode(hasText(context.getString(R.string.player_sleep_timer_action_set)) and hasClickAction())
            .assertExists()
    }

    @Test fun `retired confirmation rejects a captured action`() =
        dialogPresenceAnimationScenarios.`retired confirmation rejects a captured action`()

    @Test fun `nullable payload survives closing and clears after exit`() =
        dialogPresenceAnimationScenarios.`nullable payload survives closing and clears after exit`()

    @Test fun `reopening reverses current window without disposing its content`() =
        dialogPresenceAnimationScenarios.`reopening reverses current window without disposing its content`()

    @Test fun `frame consumes inherited presentation and nested windows are independent`() =
        dialogPresenceAnimationScenarios.`frame consumes inherited presentation and nested windows are independent`()

    @Test fun `owner disposal cancels an exit immediately`() =
        dialogPresenceAnimationScenarios.`owner disposal cancels an exit immediately`()

    @Test fun `missing bands use the same whole surface animation lifetime`() =
        dialogPresenceAnimationScenarios.`missing bands use the same whole surface animation lifetime`()

    @Test fun `fade and subtle uniform scale share a bounded reversible path`() =
        dialogPresenceAnimationScenarios.`fade and subtle uniform scale share a bounded reversible path`()

    @Test fun `reset scroll viewport touches neighboring sections and retains its scrollable top inset`() {
        dialogPresenceAnimationScenarios.content {
            SettingsResetCard(scopes = (0..7).toList(), target = "", resetContent = {})
        }
        compose.onNodeWithTag("settings.reset.open").performClick()
        dialogPresenceAnimationScenarios.advance()
        val viewport = compose.onNodeWithTag("settings.reset.dialog").getBoundsInRoot()
        val top = compose.onNodeWithTag("dialogFrameHeader").getBoundsInRoot()
        val bottom = compose.onNodeWithTag("dialogFrameFooter").getBoundsInRoot()
        val first = compose.onNodeWithTag("settings.reset.scope.0").getBoundsInRoot()
        assertEquals(top.bottom.value, viewport.top.value, .5f)
        assertEquals(bottom.top.value, viewport.bottom.value, .5f)
        assertTrue(first.top - viewport.top >= 24.dp)
    }
    @Test fun `reset chooser and scoped reset fade through one retained window`() {
        var shownScope: Int? = null
        var presentation: DialogPresentation? = null
        dialogPresenceAnimationScenarios.content {
            SettingsResetCard(scopes = listOf(0, 1), target = "", resetContent = { scope ->
                shownScope = scope
                presentation = LocalDialogInput.current
                BasicText("Reset scope $scope")
            })
        }
        compose.onNodeWithTag("settings.reset.open").performClick()
        dialogPresenceAnimationScenarios.advance()
        val retiredScopeClick = requireNotNull(compose.onNodeWithTag("settings.reset.scope.1")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.onNodeWithTag("settings.reset.scope.0").performClick()
        dialogPresenceAnimationScenarios.advance(100)
        // A content swap must not remove the modal or expose the Settings page mid-handoff.
        compose.onAllNodes(isDialog()).assertCountEquals(1)
        compose.onNodeWithTag("dialogFrameViewport").assertExists()
        assertEquals(null, shownScope)
        compose.runOnIdle { retiredScopeClick() }
        dialogPresenceAnimationScenarios.advance(180)
        assertEquals(0, shownScope)
        val retainedPresentation = requireNotNull(presentation)
        assertTrue(retainedPresentation.motion.value > 0f && retainedPresentation.motion.value < 1f)
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText("Reset scope 0").assertExists()
        compose.onNodeWithText(context.getString(R.string.settings_reset_scope_back)).performClick()
        dialogPresenceAnimationScenarios.advance(100)
        compose.onAllNodes(isDialog()).assertCountEquals(1)
        assertFalse(retainedPresentation.interactive)
        assertTrue(retainedPresentation.motion.value > 0f && retainedPresentation.motion.value < 1f)
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithTag("settings.reset.scope.1").performClick()
        dialogPresenceAnimationScenarios.advance()
        assertEquals(1, shownScope)
        assertTrue(retainedPresentation === presentation)
        compose.onNodeWithText("Reset scope 1").assertExists()
        compose.onAllNodes(isDialog()).assertCountEquals(1)
    }

    @Test fun `retiring content hides accessibility actions immediately`() =
        dialogPresenceAnimationScenarios.`retiring content hides accessibility actions immediately`()

    @Test fun `settings input dismissal is immediate event driven and once only`() {
        val visible = mutableStateOf(true)
        val events = mutableListOf<String>()
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = visible.value) {
                SettingsInputDialog(
                    title = "Input", initialValue = "value",
                    onSetValue = { events += it },
                    onDismiss = { events += "dismiss"; visible.value = false }
                ).Render()
            }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        compose.runOnIdle { assertEquals(listOf("value", "dismiss"), events) }
        dialogPresenceAnimationScenarios.advance()
        assertEquals(listOf("value", "dismiss"), events)
    }

    @Test fun `retiring value selector consumes touches at its former row coordinates`() =
        dialogPresenceAnimationScenarios.`retiring value selector consumes touches at its former row coordinates`()

    @Test fun `typing replaces the selected playlist name suggestion`() {
        lateinit var dialog: NewPlaylistDialog
        dialogPresenceAnimationScenarios.content {
            dialog = NewPlaylistDialog()
            dialog.Render()
        }
        compose.runOnIdle { dialog.showDialog() }
        dialogPresenceAnimationScenarios.advance()

        val field = compose.onNode(hasSetTextAction()).assertIsFocused()
        val expectedPrefix = context.getString(R.string.playlist_action_create)
        compose.runOnIdle {
            val proposed = dialog.value
            assertTrue(Regex(Regex.escape(expectedPrefix) + " [0-9]{4}").matches(proposed.text))
            assertEquals(0, proposed.selection.start)
            assertEquals(proposed.text.length, proposed.selection.end)
        }

        field.performTextInput("Weekend")
        dialogPresenceAnimationScenarios.advance(16)
        field.assertTextEquals("Weekend")
    }

    @Test fun `retiring YouTube import ignores an IME action captured while open`() {
        val visible = mutableStateOf(true)
        var imports = 0
        var dismissals = 0
        var disposed = false
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = visible.value) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
                YouTubeLinkImportDialog(
                    onImport = { imports++; PlaylistLinkImportResult.Imported }, onDismiss = { dismissals++ }
                )
            }
        }
        dialogPresenceAnimationScenarios.advance()
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("https://youtube.com/playlist?list=PLretirement")
        dialogPresenceAnimationScenarios.advance(16)
        val imeAction = requireNotNull(input.fetchSemanticsNode().config[SemanticsActions.OnImeAction].action)
        compose.runOnIdle { visible.value = false }
        dialogPresenceAnimationScenarios.advance(16)
        assertFalse(disposed)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.runOnIdle {
            imeAction()
            assertEquals(0, imports)
            assertEquals(0, dismissals)
            assertFalse(disposed)
        }
        dialogPresenceAnimationScenarios.advance()
        assertTrue(disposed)
    }

    @Test fun `blank YouTube link stays inactive with the button and keyboard`() {
        var submissions = 0
        dialogPresenceAnimationScenarios.content {
            YouTubeLinkImportDialog(
                onImport = { submissions++; PlaylistLinkImportResult.Incomplete },
                onDismiss = {},
            )
        }
        dialogPresenceAnimationScenarios.advance()
        val input = compose.onNode(hasSetTextAction())
        val importButton = compose.onNodeWithText(context.getString(R.string.common_action_import))
        input.performTextInput("   ")
        dialogPresenceAnimationScenarios.advance(16)
        importButton.assertIsNotEnabled()
        input.performImeAction()
        dialogPresenceAnimationScenarios.advance(16)
        compose.onNodeWithText(context.getString(R.string.common_validation_invalid_input)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, submissions) }
    }

    @Test fun `failed YouTube import retains the submitted link for retry`() {
        val link = "https://youtube.com/playlist?list=PLretry"
        var submissions = 0
        var dismissals = 0
        dialogPresenceAnimationScenarios.content {
            DialogPresence(visible = true) {
                YouTubeLinkImportDialog(
                    onImport = {
                        assertEquals("PLretry", it)
                        submissions++
                        PlaylistLinkImportResult.Incomplete
                    },
                    onDismiss = { dismissals++ },
                )
            }
        }
        dialogPresenceAnimationScenarios.advance()
        val input = compose.onNode(hasSetTextAction())
        val importButton = compose.onNodeWithText(context.getString(R.string.common_action_import))
        input.performTextInput(link)
        importButton.performClick()
        dialogPresenceAnimationScenarios.advance()
        input.assertTextEquals(link)
        compose.onNodeWithText(context.getString(R.string.playlist_import_youtube_incomplete)).assertExists()
        importButton.performClick()
        dialogPresenceAnimationScenarios.advance()
        compose.runOnIdle {
            assertEquals(2, submissions)
            assertEquals(0, dismissals)
        }
    }

    @OptIn(UnstableApi::class)
    @Test fun `manual video search cancels the old request and restarts as a guest`() {
        val original = Innertube.useLoginForSearch
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val restarted = AtomicReference<Pair<String, String?>?>()
        try {
            Innertube.useLoginForSearch = true
            dialogPresenceAnimationScenarios.content {
                ManualVideoSearch(initialQuery = "sample", onDismiss = {}, loadPage = { query, token ->
                    if (Innertube.useLoginForSearch) {
                        started.complete(Unit)
                        try {
                            awaitCancellation()
                        } finally {
                            cancelled.complete(Unit)
                        }
                    }
                    restarted.set(query to token)
                    Result.success(Innertube.ItemsPage<Innertube.VideoItem>(emptyList(), null))
                })
            }
            compose.waitUntil(5_000) { started.isCompleted }
            compose.runOnIdle {
                Innertube.useLoginForSearch = false
                context.preferences.edit().putBoolean(useLoginForSearchKey, false).apply()
            }
            compose.waitUntil(5_000) {
                dialogPresenceAnimationScenarios.advance(32)
                cancelled.isCompleted && restarted.get() != null
            }
            assertEquals("sample" to null, restarted.get())
        } finally {
            Innertube.useLoginForSearch = original
        }
    }

    @OptIn(UnstableApi::class)
    @Test fun `manual video search stops a repeated cursor until the same page is retried`() {
        val requests = AtomicInteger()
        dialogPresenceAnimationScenarios.content {
            ManualVideoSearch(initialQuery = "sample", onDismiss = {}, loadPage = { _, token ->
                val request = requests.incrementAndGet()
                assertEquals(if (request == 1) null else "A", token)
                Result.success(Innertube.ItemsPage<Innertube.VideoItem>(emptyList(), if (request < 3) "A" else null))
            })
        }
        compose.waitUntil(5_000) {
            dialogPresenceAnimationScenarios.advance(32)
            requests.get() == 2
        }
        dialogPresenceAnimationScenarios.advance()
        assertEquals(2, requests.get())
        compose.onNodeWithText(context.getString(R.string.common_action_retry)).performClick()
        dialogPresenceAnimationScenarios.advance()
        compose.waitUntil(5_000) { requests.get() == 3 }
    }

    @OptIn(UnstableApi::class)
    @Test fun `manual video search can retry the same failed request`() {
        val requests = AtomicInteger()
        dialogPresenceAnimationScenarios.content {
            ManualVideoSearch(initialQuery = "sample", onDismiss = {}, loadPage = { query, token ->
                assertEquals("sample", query)
                assertEquals(null, token)
                requests.incrementAndGet()
                Result.failure(IllegalStateException("Unavailable"))
            })
        }
        compose.waitUntil(5_000) { requests.get() == 1 }
        val retry = compose.onNodeWithText(context.getString(R.string.common_action_retry))
        dialogPresenceAnimationScenarios.advance()
        retry.performClick()
        dialogPresenceAnimationScenarios.advance()
        compose.waitUntil(5_000) { requests.get() == 2 }
    }

    @Test fun `motion updates layers without recomposing the dialog root`() =
        dialogPresenceAnimationScenarios.`motion updates layers without recomposing the dialog root`()

    @Test fun `replacement during retirement can only act on its own payload`() =
        dialogPresenceAnimationScenarios.`replacement during retirement can only act on its own payload`()

    @Test fun `consecutive payloads fade through the same window with only the current action enabled`() =
        dialogPresenceAnimationScenarios.`consecutive payloads fade through the same window with only the current action enabled`()

    @Test fun `replacing again or returning during handoff cancels stale payloads`() =
        dialogPresenceAnimationScenarios.`replacing again or returning during handoff cancels stale payloads`()

    @Test fun `initially inactive owners do not schedule a no op animation`() =
        dialogPresenceAnimationScenarios.`initially inactive owners do not schedule a no op animation`()

}
