package app.n_zik.android.core.maintenance

import java.util.concurrent.atomic.AtomicBoolean

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowProcess

import app.n_zik.android.MainApplication
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.migration.ConvergenceSummary
import app.n_zik.android.data.profiles.storage.bindSelectedProcessStorageProfile
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.profiles.preferences.getActiveProfile

internal abstract class MaintenanceBootChainTestBase {
    protected val context: Context = ApplicationProvider.getApplicationContext()

    protected lateinit var db: DatabaseInitializer

    /** A 2023 timestamp: any rewrite by the chain (2026+) is distinguishable from the seed. */
    protected val seedTimestamp = 1_700_000_000_000L

    @After
    fun tearDown() {
        unmockkAll()
        if (::db.isInitialized) db.close()
    }

    protected fun seedPersistedState() {
        MaintenanceStateStore.saveDbCleanup(
            context,
            MaintenanceDbCleanupState(seedTimestamp, removed = 42, removedLinks = emptyList()),
        )
        MaintenanceStateStore.saveDedup(
            context,
            MaintenanceDedupState(
                timestamp = seedTimestamp,
                groups = 7,
                resolved = 1,
                songResolved = 2,
                merged = 3,
                flagged = 4,
                skipped = 5,
                deferred = 6,
                localKept = 0,
                records = emptyList(),
            ),
        )
        MaintenanceStateStore.saveConvergence(
            context,
            MaintenanceConvergenceState(seedTimestamp, ConvergenceSummary(9, 1, 1, 1, 1, 1, 1, 1)),
        )
    }

    protected fun launchApp() {
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns mockk<SharedPreferences>(relaxed = true)
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk<WorkManager>(relaxed = true)
        mockkObject(ListenTogetherPlayerBridge)
        every { ListenTogetherPlayerBridge.ensureBound(any()) } returns Unit
        // Boot maintenance must not bind the Robolectric process for later cold launches.
        mockkStatic(::bindSelectedProcessStorageProfile)
        every { bindSelectedProcessStorageProfile(any()) } answers { getActiveProfile(firstArg()) }
        ShadowProcess.setProcessName(context.packageName)
        val app = MainApplication()
        ContextWrapper::class.java
            .getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }
            .invoke(app, context)
        app.onCreate()
    }

    /** The boot chain is fire-and-forget on the DATA pool: poll [condition] until [timeoutMs]. */
    protected fun await(timeoutMs: Long, what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
    }

    /** Makes [DatabaseInitializer] answer with a database whose DAOs all throw. */
    protected fun redirectDatabaseToFailing(ran: AtomicBoolean) {
        val failingDb = mockk<DatabaseInitializer> {
            // Every DAO access of the three passes throws, so each pass fails on its
            // first query - the whole chain fails, deterministically.
            every { songTable } answers { ran.set(true); throw IllegalStateException("no database in this test") }
            every { artistTable } answers { ran.set(true); throw IllegalStateException("no database in this test") }
            every { albumTable } answers { ran.set(true); throw IllegalStateException("no database in this test") }
            every { songArtistMapTable } answers { ran.set(true); throw IllegalStateException("no database in this test") }
            every { songAlbumMapTable } answers { ran.set(true); throw IllegalStateException("no database in this test") }
        }
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns failingDb
    }
}
