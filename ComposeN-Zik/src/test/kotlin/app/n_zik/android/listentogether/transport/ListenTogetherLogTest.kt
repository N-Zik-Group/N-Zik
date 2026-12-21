package app.n_zik.android.listentogether.transport

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.app.Application
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.runtime.appTextResources
import app.n_zik.android.listentogether.LISTEN_TOGETHER_JOIN_BLOCKED_REASON
import app.n_zik.android.listentogether.LogLevel
import app.n_zik.android.utils.coroutines.NzikDispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ListenTogetherLogTest {
    @Test
    fun `concurrent producers retain every entry below capacity`() = runTest {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val ready = CountDownLatch(2)
        val log = ListenTogetherLog()
        val expected = (0 until 360).map { "event-$it" }.toSet()
        mockkStatic(::appTextResources)
        try {
            every { appTextResources() } returns resources
            (0..1).map { producer ->
                async(NzikDispatchers.DATA) {
                    ready.countDown()
                    assertTrue(ready.await(5, TimeUnit.SECONDS))
                    for (id in producer until 360 step 2) {
                        log.log(LogLevel.INFO, R.string.listen_together_log_event_join_rejected, "event-$id")
                    }
                }
            }.awaitAll()

            val entries = log.logs.value.map { it.details?.resolve(resources) }
            assertEquals(expected.size, entries.size)
            assertEquals(expected, entries.toSet())
        } finally {
            unmockkStatic(::appTextResources)
        }
    }

    @Test
    fun `new entries evict the oldest and relay original levels and details`() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        mockkStatic(::appTextResources)
        every { appTextResources() } returns resources
        val recorded = mutableListOf<Triple<Int, String?, String>>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                recorded += Triple(priority, tag, message)
            }
        }
        Timber.plant(tree)
        try {
            val log = ListenTogetherLog()
            val messageRes = R.string.listen_together_log_event_join_rejected
            val levels = listOf(LogLevel.DEBUG, LogLevel.INFO, LogLevel.WARNING, LogLevel.ERROR)
            for (index in 0..500) {
                log.log(levels[index % levels.size], messageRes, "detail-$index")
            }
            val entries = log.logs.value
            assertEquals(500, entries.size)
            assertEquals((1..500).map { "detail-$it" }, entries.map { it.details?.resolve(resources) })
            assertEquals(LogLevel.INFO, entries.first().level)
            assertTrue(entries.all { it.timestamp.matches(Regex("[0-9]{2}:[0-9]{2}:[0-9]{2}[.][0-9]{3}")) })
            assertEquals(501, recorded.size)
            assertEquals(listOf(Log.DEBUG, Log.INFO, Log.WARN, Log.ERROR), recorded.take(4).map { it.first })
            assertEquals(Triple(Log.DEBUG, "ListenTogether", resources.getString(messageRes) + " detail-500"), recorded.last())
            assertEquals(
                resources.getString(R.string.listen_together_user_blocked_by_host),
                log.logReason(LISTEN_TOGETHER_JOIN_BLOCKED_REASON)?.resolve(resources),
            )
            assertNull(log.logReason("Rejected by host"))
            log.clearLogs()
            assertTrue(log.logs.value.isEmpty())
        } finally {
            Timber.uproot(tree)
            unmockkStatic(::appTextResources)
        }
    }
}
