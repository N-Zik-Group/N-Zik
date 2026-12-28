package app.n_zik.android.feature.listentogether.screen

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.settings.components.accounts.listentogether.ListenTogetherSettingsCard
import app.n_zik.android.feature.settings.components.accounts.listentogether.ServerChooserSheet
import app.n_zik.android.feature.settings.components.accounts.listentogether.UsernameSheet
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.transport.ConnectionState
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.UserInfo
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ListenTogetherMenuTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = MutableSharedFlow<ListenTogetherEvent>(extraBufferCapacity = 1)
    private val roomState = MutableStateFlow<RoomState?>(null)
    private val role = MutableStateFlow(RoomRole.NONE)

    @Before
    fun setUp() {
        val manager = mockk<ListenTogetherManager>()
        every { manager.connectionState } returns MutableStateFlow(ConnectionState.CONNECTED)
        every { manager.roomState } returns roomState
        every { manager.userId } returns MutableStateFlow("listener")
        every { manager.role } returns role
        every { manager.pendingJoinRequests } returns MutableStateFlow(emptyList())
        every { manager.pendingSuggestions } returns MutableStateFlow(emptyList())
        every { manager.logs } returns MutableStateFlow(emptyList())
        every { manager.blockedUsernames } returns MutableStateFlow(emptySet())
        every { manager.syncHostVolumeEnabled } returns MutableStateFlow(true)
        every { manager.isInRoom } returns false
        every { manager.events } returns events
        mockkObject(ListenTogetherManager.Companion, Toaster)
        every { ListenTogetherManager.getInstance() } returns manager
        justRun { Toaster.e(any<String>(), any<Int>()) }
    }

    @After
    fun tearDown() {
        unmockkObject(ListenTogetherManager.Companion, Toaster)
    }

    @Test
    fun `manual requests mark the correct form pending before connecting and send exactly one command`() {
        val manager = mockk<ListenTogetherManager>()
        val events = mutableListOf<String>()
        every { manager.connect() } answers { events += "connect" }
        every { manager.createRoom("listener") } answers { events += "create" }
        every { manager.joinRoom("ABC", "visitor") } answers { events += "join" }
        justRun { Toaster.i(R.string.listen_together_creating_room, duration = any()) }
        justRun { Toaster.i(R.string.listen_together_joining_room, "ABC", duration = any()) }
        val markPending: (Boolean) -> Unit = { events += if (it) "joining" else "creating" }

        manager.submitRoomRequest("listener", null, markPending)
        manager.submitRoomRequest("visitor", "ABC", markPending)

        assertEquals(listOf("creating", "connect", "create", "joining", "connect", "join"), events)
    }

    @Test
    fun `settings explain why guests cannot change either automatic approval`() {
        roomState.value = RoomState.getDefaultInstance()
        role.value = RoomRole.GUEST
        val menuState = MenuState()
        showWithAppearance {
            CompositionLocalProvider(LocalMenuState provides menuState) { ListenTogetherSettingsCard() }
        }
        val activity = composeRule.activity
        val reason = activity.getString(R.string.listen_together_auto_approval_guest_hint)
        val approvalLabels = listOf(
            R.string.listen_together_auto_approval_joins,
            R.string.listen_together_auto_approval_suggestions,
        )
        assertEquals(approvalLabels.toSet(), searchSettingsEntries(activity, reason).map { it.labelRes }.toSet())
        val approvals = approvalLabels.map { title -> composeRule.onNodeWithText(activity.getString(title)) }
        approvals.forEach { it.assertIsNotEnabled().assertTextContains(reason, substring = true) }

        composeRule.runOnIdle { role.value = RoomRole.HOST }

        approvals.forEach { it.assertIsEnabled() }
        composeRule.onNodeWithText(reason, substring = true).assertDoesNotExist()
    }

    @Test
    fun `join rejection is still received while logs are open`() {
        showRoomMenu()
        val activity = composeRule.activity
        composeRule.onNodeWithText(activity.getString(R.string.listen_together_view_logs))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(activity.getString(R.string.listen_together_logs)).assertExists()

        composeRule.runOnIdle {
            check(events.tryEmit(ListenTogetherEvent.JoinRejected("Rejected by host")))
        }
        composeRule.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }

        composeRule.onNodeWithText(activity.getString(R.string.listen_together_join_request_denied)).assertExists()
    }

    @Test
    fun `management pages have a button that returns to the room menu`() {
        showRoomMenu()
        val activity = composeRule.activity
        val back = activity.getString(R.string.common_action_back)

        composeRule.onNodeWithText(activity.getString(R.string.listen_together_view_logs))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithContentDescription(back).performClick()

        composeRule.onNodeWithText(activity.getString(R.string.listen_together_blocked_users))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithContentDescription(back).performClick()
        composeRule.onNodeWithText(activity.getString(R.string.listen_together_view_logs)).assertExists()
    }

    @Test
    fun `server chooser shows Back only when opened over the room menu`() {
        var hasParentMenu by mutableStateOf(false)
        var dismissals = 0
        showWithAppearance {
            ServerChooserSheet(
                showSheet = true,
                onSaved = {},
                onDismiss = { dismissals++ },
                currentUrl = "",
                hasParentMenu = hasParentMenu,
            )
        }

        val back = composeRule.activity.getString(R.string.common_action_back)
        composeRule.onNodeWithContentDescription(back).assertDoesNotExist()
        composeRule.runOnIdle { hasParentMenu = true }
        composeRule.onNodeWithContentDescription(back).performClick()
        composeRule.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun `username sheet retains draft when the user joins a room before saving`() {
        var hasParentMenu by mutableStateOf(false)
        var inRoom = false
        var saves = 0
        var dismissals = 0
        justRun { Toaster.i(R.string.listen_together_cannot_edit_username_in_room, any<Int>()) }
        showWithAppearance {
            UsernameSheet(
                showSheet = true,
                onSaved = { saves++ },
                onDismiss = { dismissals++ },
                savedUsername = "Listener",
                canEditUsername = { !inRoom },
                hasParentMenu = hasParentMenu,
            )
        }

        val activity = composeRule.activity
        val back = activity.getString(R.string.common_action_back)
        composeRule.onNodeWithContentDescription(back).assertDoesNotExist()
        val username = composeRule.onNode(hasSetTextAction())
        username.performTextReplacement("Draft Listener")
        composeRule.runOnIdle {
            inRoom = true
            hasParentMenu = true
        }
        composeRule.onNodeWithText(activity.getString(android.R.string.ok)).performScrollTo().performClick()
        username.assertTextEquals("Draft Listener")
        composeRule.runOnIdle {
            assertEquals(0, saves)
            assertEquals(0, dismissals)
        }
        verify(exactly = 1) { Toaster.i(R.string.listen_together_cannot_edit_username_in_room, any<Int>()) }
        composeRule.onNodeWithContentDescription(back).performClick()
        composeRule.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun `list and grid allow hosts to act on other room members only`() {
        var grid by mutableStateOf(false)
        var host by mutableStateOf(false)
        var self by mutableStateOf(false)
        val calls = mutableListOf<Pair<String, String>>()
        showWithAppearance {
            RoomMemberEntry(
                user = UserInfo("target", "Listener", self),
                currentUserId = if (self) "target" else "other",
                isHost = host,
                grid = grid,
                palette = ColorPalette.fallback,
                onUserClick = { id, username -> calls.add(id to username) },
            )
        }

        for (inGrid in listOf(false, true)) {
            composeRule.runOnIdle {
                grid = inGrid
                host = false
                self = false
            }
            composeRule.onNodeWithText("Listener").assertHasNoClickAction()
            composeRule.runOnIdle { host = true }
            composeRule.onNodeWithText("Listener").performClick()
            composeRule.runOnIdle { self = true }
            composeRule.onNodeWithText("Listener").assertHasNoClickAction()
            composeRule.onNodeWithText(composeRule.activity.getString(R.string.listen_together_host_label)).assertExists()
        }
        composeRule.runOnIdle { assertEquals(List(2) { "target" to "Listener" }, calls) }
    }

    private fun showRoomMenu() {
        val menuState = MenuState().apply { display {} }
        showWithAppearance {
            CompositionLocalProvider(LocalMenuState provides menuState) { ListenTogetherMenu() }
        }
    }

    private fun showWithAppearance(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, content = content)
        }
    }
}
