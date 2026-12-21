package app.n_zik.android.feature.settings.components.data

import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.backup.dialog.ImportBackupDialog
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportBackupDialog
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.EventTable
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.feature.settings.components.data.cleanup.DataSettingsCleanupScenarios
import app.n_zik.android.feature.settings.components.data.space.DataSettingsStorageScenarios

/** Behavioral wiring for the migrated Data page, using semantic selectors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DataSettingsWiringTest {
    private val dataSettingsCleanupScenarios by lazy {
        DataSettingsCleanupScenarios(
            composeRule,
            context,
            appearance,
        )
    }

    private val dataSettingsStorageScenarios by lazy {
        DataSettingsStorageScenarios(
            composeRule,
            context,
            appearance,
        )
    }

    @get:Rule val composeRule = createComposeRule()
    private val searchMessages = mutableListOf<String>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )
    private val cardIds = listOf("backup", "storage", "history", "reset")

    @Before fun setUp() {
        searchMessages.clear()
        setActiveProfile("default", context)
        listOf("preferences", "app_settings").forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        mockkObject(Database, ImageCacheFactory)
        val events = mockk<EventTable>()
        every { events.countHistoryEntries() } returns flowOf(0L)
        every { Database.eventTable } returns events
        every { ImageCacheFactory.getDiskCache() } returns mockk { every { size } returns 0L }
        every { ImageCacheFactory.getCacheSize() } returns 0L
        ExportBackupDialog.hideDialog()
        ImportBackupDialog.hideDialog()
    }

    @After fun tearDown() {
        ExportBackupDialog.hideDialog()
        ImportBackupDialog.hideDialog()
        // The real dismiss action terminates the process; reset only the singleton test state.
        RestartAppDialog.isActive = false
        unmockkObject(Database, ImageCacheFactory)
    }

    private fun show(focus: String = "") {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { searchMessages += it }) {
                DataSettings(navController = mockk(relaxed = true), focus = focus)
            }
        }
        if (composeRule.mainClock.autoAdvance) composeRule.waitForIdle()
    }

    @Test fun `unfiltered cards retain order and opening writes no preferences`() {
        show()
        val cards = composeRule.onAllNodes(SemanticsMatcher("Data card") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("data.card.") == true
        }, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(cardIds.map { "data.card.$it" }, cards.map { it.config[SemanticsProperties.TestTag] })
        assertTrue("Cards must retain their vertical display order", cards.zipWithNext().all { (first, second) ->
            first.positionInRoot.y < second.positionInRoot.y
        })
        assertTrue(context.getSharedPreferences("preferences", Context.MODE_PRIVATE).all.isEmpty())
        assertTrue(context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test fun `history records only explicit submission on the Data page`() {
        show()
        val query = context.getString(R.string.search_history_action_clear)
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        composeRule.onNode(isEditable()).performTextInput(query)
        composeRule.waitForIdle()
        assertTrue(SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_DATA).isEmpty())
        composeRule.onNode(isEditable()).performImeAction()
        composeRule.waitForIdle()
        assertEquals(listOf(query), SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_DATA))
        assertTrue(SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_GENERAL).isEmpty())
    }

    @Test fun `cache controls update after external resets and match location choices in search`() =
        dataSettingsStorageScenarios.`cache controls update after external resets and match location choices in search`()

    @Test fun `custom artwork cache is saved with one restart only after valid confirmation`() =
        dataSettingsStorageScenarios.`custom artwork cache is saved with one restart only after valid confirmation`()

    @Test fun `custom song cache is saved with one restart only after valid confirmation`() =
        dataSettingsStorageScenarios.`custom song cache is saved with one restart only after valid confirmation`()

    @Test fun `storage inspection follows bar and legend drags and clears on release or cancellation`() =
        dataSettingsStorageScenarios.`storage inspection follows bar and legend drags and clears on release or cancellation`()

    @Test fun `confirming populated active diagnostics removes only the selected logs`() =
        dataSettingsCleanupScenarios.`confirming populated active diagnostics removes only the selected logs`()

    @Test fun `cleanup keeps empty actions usable and confirms a zero byte temporary by scope`() =
        dataSettingsCleanupScenarios.`cleanup keeps empty actions usable and confirms a zero byte temporary by scope`()

    @Test fun `an incomplete cleanup is reported once after the storage screen is recreated`() =
        dataSettingsCleanupScenarios.`an incomplete cleanup is reported once after the storage screen is recreated`()

    @Test fun `storage search shows the selected profile tab before measurement and keeps it afterward`() =
        dataSettingsStorageScenarios.`storage search shows the selected profile tab before measurement and keeps it afterward`()

    @Test fun `storage opens on Total and shows cache settings after selecting a profile`() =
        dataSettingsStorageScenarios.`storage opens on Total and shows cache settings after selecting a profile`()

    @Test fun `grouped storage highlights the legend while dragging and clears on release`() =
        dataSettingsStorageScenarios.`grouped storage highlights the legend while dragging and clears on release`()

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun `storage shows one device summary and puts separate volumes in Info`() =
        dataSettingsStorageScenarios.`storage shows one device summary and puts separate volumes in Info`()

    @Test fun `unknown query shows empty state and clearing restores all cards`() {
        show()
        composeRule.onNode(isEditable()).performTextInput("zzzz-no-such-setting")
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        }
        composeRule.onNodeWithTag("search_no_results_text").assertDoesNotExist()
        assertTrue(searchMessages.contains(context.getString(R.string.search_no_results_message)))
        composeRule.onNodeWithTag("data.card.storage", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNode(isEditable()).performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data.card.storage", useUnmergedTree = true).assertExists()
    }

    @Test fun `history deep link makes history open control visible`() {
        composeRule.mainClock.autoAdvance = false
        show("history")
        val deadline = System.currentTimeMillis() + 30_000
        var visible = false
        while (System.currentTimeMillis() < deadline && !visible) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            visible = runCatching {
                composeRule.onNodeWithText(context.getString(R.string.settings_history_open_description)).assertIsDisplayed()
            }.isSuccess
        }
        assertTrue("History open control must be visible after measured scrolling", visible)
    }

    @Test fun `reset action is not repeated by recomposition`() {
        context.preferences.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
        show()
        composeRule.onNodeWithTag("settings.reset.data.action").performScrollTo().performClick()
        assertTrue(context.preferences.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false))
        val confirmation = hasText(context.getString(R.string.common_action_reset)) and hasClickAction() and
            hasAnyAncestor(hasTestTag("dialogFrameFooter"))
        composeRule.waitUntil(5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(confirmation).fetchSemanticsNodes().size == 1
        }
        composeRule.onNode(confirmation).assertIsDisplayed().performClick()
        composeRule.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            !context.preferences.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, true)
        }
        composeRule.runOnIdle { context.preferences.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).apply() }
        composeRule.waitForIdle()
        assertTrue(context.preferences.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false))
    }
    @Test fun `matching inner history term keeps its action available`() {
        show()
        val query = context.getString(R.string.search_history_action_clear)
        composeRule.onNode(isEditable()).performTextInput(query)
        composeRule.waitForIdle()
        composeRule.onNode(hasText(query) and !isEditable()).performScrollTo().assertIsDisplayed()
    }

    @Test fun `clearing listening history waits for the write and reports failure without success`() {
        val writeResult = CompletableDeferred<Unit>()
        val failures = AtomicInteger()
        every { Database.eventTable.countHistoryEntries() } returns flowOf(1L)
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } coAnswers { writeResult.await() }
        mockkObject(Toaster)
        try {
            every { Toaster.done() } returns Unit
            every { Toaster.e(R.string.history_clear_listen_history_failed) } answers { failures.incrementAndGet() }
            show()
            val clearAction = composeRule.onNodeWithText(context.getString(R.string.settings_history_action_clear_listening))
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                runCatching { clearAction.assertIsEnabled() }.isSuccess
            }
            clearAction.performScrollTo().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
            val confirmation = hasText(context.getString(R.string.common_action_clear)) and hasClickAction() and
                hasAnyAncestor(hasTestTag("dialogFrameFooter"))
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(confirmation).fetchSemanticsNodes().size == 1
            }
            composeRule.onNode(confirmation).assertIsDisplayed().performClick()

            coVerify(exactly = 1) { Database.awaitWriteBatch<Unit>(any(), any()) }
            verify(exactly = 0) { Toaster.done() }
            assertEquals(0, failures.get())
            writeResult.completeExceptionally(IllegalStateException("Write failed"))
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                failures.get() > 0
            }
            assertEquals(1, failures.get())
            verify(exactly = 0) { Toaster.done() }
        } finally {
            writeResult.cancel()
            unmockkObject(Toaster)
        }
    }

    @Test fun `backup singleton host stays mounted when search has no results`() {
        composeRule.mainClock.autoAdvance = false
        show()
        fun settle() {
            repeat(30) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }
        }
        settle()
        composeRule.onNode(isEditable()).performTextInput("zzzz-no-such-setting")
        settle()
        composeRule.runOnIdle { ExportBackupDialog.showDialog() }
        settle()
        composeRule.onAllNodes(isDialog()).assertCountEquals(1)
        composeRule.runOnIdle { ExportBackupDialog.showDialog() }
        settle()
        composeRule.onAllNodes(isDialog()).assertCountEquals(1)
        composeRule.runOnIdle { ExportBackupDialog.hideDialog() }
        settle()
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

}
