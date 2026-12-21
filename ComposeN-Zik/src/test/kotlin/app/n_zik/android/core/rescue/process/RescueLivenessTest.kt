package app.n_zik.android.core.rescue.process

import java.io.File
import java.time.Duration
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RescueLivenessTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    // Liveness decision table (isMainProcessLikelyAlive)

    @Test
    fun `from 31 on liveness follows the alive marker, not the probe`() {
        // From 31 on getRunningAppProcesses() is restricted to the calling process: Robolectric's
        // probe never lists the main process, so only the marker may answer "alive".
        assertFalse(
            "no marker: the main process is not reported alive",
            RescueProcess.isMainProcessLikelyAlive(context)
        )

        RescueProcess.touchMainAliveMarker(context)
        assertTrue(
            "a fresh marker: the main process is reported alive despite the dead probe",
            RescueProcess.isMainProcessLikelyAlive(context)
        )

        File(context.filesDir, RescueProcess.ALIVE_MARKER_NAME).delete()
    }

    @Test
    @Config(sdk = [30])
    fun `below 31 liveness follows the trustworthy probe, not the marker`() {
        // Below 31 the probe is authoritative: the alive marker is not even consulted, and
        // Robolectric's probe never lists the main process as running.
        RescueProcess.touchMainAliveMarker(context)

        assertFalse(
            "below 31 the probe decides, and it reports the main process dead",
            RescueProcess.isMainProcessLikelyAlive(context)
        )

        File(context.filesDir, RescueProcess.ALIVE_MARKER_NAME).delete()
    }

    // Alive marker updater (main-process background loop)

    @Test
    fun `the alive marker updater touches the marker and keeps re-touching it`() {
        val marker = File(context.filesDir, RescueProcess.ALIVE_MARKER_NAME)
        marker.delete()

        // The first tick is posted immediately on the background looper: drain it to run.
        RescueProcess.startAliveMarkerUpdater(context)
        Shadows.shadowOf(RescueProcess.ALIVE_MARKER_HANDLER.looper).idle()

        assertTrue(
            "the immediate first tick must create the alive marker",
            marker.exists()
        )
        assertTrue(
            "a just-touched marker must read fresh",
            RescueProcess.isMainAliveMarkerFresh(context)
        )

        // The loop must re-touch the marker instead of stopping after the first tick:
        // advance the same shadow looper past the refresh interval.
        val firstTouch = marker.lastModified()
        Shadows.shadowOf(RescueProcess.ALIVE_MARKER_HANDLER.looper)
            .idleFor(Duration.ofMillis(RescueProcess.ALIVE_MARKER_REFRESH_MS + 1_000))
        assertTrue(
            "the updater must re-touch the marker after the refresh interval (it never stops)",
            marker.lastModified() > firstTouch
        )
    }
}
