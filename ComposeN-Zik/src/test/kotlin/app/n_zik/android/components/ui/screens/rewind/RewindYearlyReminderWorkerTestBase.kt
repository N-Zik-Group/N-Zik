package app.n_zik.android.components.ui.screens.rewind

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkerParameters
import io.mockk.every
import io.mockk.mockk
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation

import app.n_zik.android.core.profiles.ProfileWorkOwner

internal abstract class RewindYearlyReminderWorkerTestBase {
    private val shadowInstrumentation: ShadowInstrumentation
        get() = shadowOf(ShadowInstrumentation.getInstrumentation())

    protected fun setPermissionState(granted: Boolean, permission: String) {
        val method = ShadowInstrumentation::class.java.declaredMethods
            .first { it.name == (if (granted) "grantPermissions" else "denyPermissions") && it.parameterCount == 1 }
        method.isAccessible = true
        method.invoke(shadowInstrumentation, arrayOf(permission))
    }

    protected fun workerWithRescheduleHook(reschedules: MutableList<Context>): RewindYearlyReminderWorker {
        val worker = RewindYearlyReminderWorker(RuntimeEnvironment.getApplication(), mockk<WorkerParameters>(relaxed = true).also { parameters ->
                every { parameters.inputData } returns ProfileWorkOwner.input(checkNotNull(ProfileWorkOwner.capture(RuntimeEnvironment.getApplication())))
            })
        worker.rescheduleHook = { reschedules.add(it) }
        return worker
    }

    protected fun postedNotifications(): List<Notification> =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java))
            .allNotifications
}
