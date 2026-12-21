package app.n_zik.android.playback.radio

import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import app.n_zik.android.R
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

@OptIn(ExperimentalCoroutinesApi::class)
class NZikRadioPreferencesTest {
    private val fixture = NZikRadioTestFixture()
    private val editor get() = fixture.editor
    private val mockPlayer get() = fixture.mockPlayer
    private val nZikRadio get() = fixture.nZikRadio

    @BeforeEach
    fun setup() = fixture.setup()

    @AfterEach
    fun teardown() = fixture.teardown()

    private fun setupState(autoFillEnabled: Boolean, discoverEnabled: Boolean) =
        fixture.setupState(autoFillEnabled, discoverEnabled)

    private fun createMediaItem() = fixture.createMediaItem()

    @Test
    fun `toggleDiscover when Radio OFF and AutoFill OFF shows error`() {
        setupState(autoFillEnabled = false, discoverEnabled = false)

        nZikRadio.toggleDiscover()

        verify { Toaster.e(R.string.radio_discovery_requires_radio_or_autofill_message) }
        verify(exactly = 0) { editor.putBoolean(discoverKey, any()) } // State shouldn't change
    }

    @Test
    fun `toggleDiscover enables discovery with feedback`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)

        nZikRadio.toggleDiscover()

        verify { editor.putBoolean(discoverKey, true) }
        verify(exactly = 1) { Toaster.i(R.string.radio_discovery_enabled_message) }
    }

    @Test
    fun `toggleDiscover disables discovery with feedback`() {
        setupState(autoFillEnabled = true, discoverEnabled = true)

        nZikRadio.toggleDiscover()

        verify { editor.putBoolean(discoverKey, false) }
        verify(exactly = 1) { Toaster.i(R.string.radio_discovery_disabled_message) }
    }

    // Reminder matrix: AutoPlay ON + Discover ON -> Reminder: Auto-play is ON
    @Test
    fun `showReminderIfNeeded with AutoPlay ON and Discover ON`() {
        setupState(autoFillEnabled = true, discoverEnabled = true)

        nZikRadio.showReminderIfNeeded()

        verify { Toaster.i(R.string.radio_discovery_active_reminder) }
    }

    // Reminder matrix: AutoPlay OFF + Discover ON -> Auto-correction (Option C)
    @Test
    fun `showReminderIfNeeded with AutoPlay OFF and Discover ON triggers AutoCorrection`() {
        setupState(autoFillEnabled = false, discoverEnabled = true)

        nZikRadio.showReminderIfNeeded()

        // Verifies no toast is shown
        verify(exactly = 0) { Toaster.i(any<Int>()) }
        // Verifies Auto-Correction happened (Discover turned OFF)
        verify { editor.putBoolean(discoverKey, false) }
    }

    // --- GUEST LOCK (spec-listen-together-guest-lock-hardening) ---

    @Test
    fun `startRadio while guest locked is a no-op (RADIO_GUEST)`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        listenTogetherGuestLock.value = true

        try {
            nZikRadio.startRadio(createMediaItem(), isExplicit = true)

            assertFalse(nZikRadio.isRadioActive, "no radio state change for a locked guest")
            // No "Radio ON" toast, only the shared blocked toast (String overload).
            verify(exactly = 0) { Toaster.i(any<Int>()) }
            verify { Toaster.i(any<String>()) }
            // The blocked op stays atomic: no forcePlay, no queue injection.
            verify(exactly = 0) { mockPlayer.setMediaItem(any()) }
            verify(exactly = 0) { mockPlayer.addMediaItems(any()) }
        } finally {
            listenTogetherGuestLock.value = false
        }
    }

    @Test
    fun `toggleDiscover while guest locked is a no-op (DISCOVER_GUEST)`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        listenTogetherGuestLock.value = true

        try {
            nZikRadio.toggleDiscover()

            // Only the shared blocked toast is expected.
            verify(exactly = 0) { editor.putBoolean(discoverKey, any()) }
            verify(exactly = 0) { Toaster.i(any<Int>()) }
            verify { Toaster.i(any<String>()) }
        } finally {
            listenTogetherGuestLock.value = false
        }
    }

    @Test
    fun `autoFillQueue while guest locked skips the fetch and injection (QUIET_GUEST)`() {
        // The silent guard returns before any Innertube fetch / queue injection — in a room the
        // host owns the queue, and the auto-fill would only be no-op'd by the central guard

        // (a toast + a wasted fetch on every host-side track transition).
        setupState(autoFillEnabled = true, discoverEnabled = false)
        every { mockPlayer.currentMediaItem } returns createMediaItem()
        listenTogetherGuestLock.value = true

        try {
            nZikRadio.autoFillQueue()

            verify(exactly = 0) { mockPlayer.addMediaItems(any()) }
            verify(exactly = 0) { mockPlayer.setMediaItem(any()) }
            verify(exactly = 0) { Toaster.i(any<Int>()) }
            verify(exactly = 0) { Toaster.i(any<String>()) }
        } finally {
            listenTogetherGuestLock.value = false
        }
    }

    @Test
    fun `showReminderIfNeeded while guest locked performs no auto-correction (QUIET_GUEST)`() {
        // Discover ON + AutoFill OFF is the auto-correction case (it would flip the host-owned
        // Discover setting off) — a locked guest must get no state change and no toast at all.
        setupState(autoFillEnabled = false, discoverEnabled = true)
        listenTogetherGuestLock.value = true

        try {
            nZikRadio.showReminderIfNeeded()

            verify(exactly = 0) { editor.putBoolean(discoverKey, any()) }
            verify(exactly = 0) { Toaster.i(any<Int>()) }
            verify(exactly = 0) { Toaster.i(any<String>()) }
        } finally {
            listenTogetherGuestLock.value = false
        }
    }
}
