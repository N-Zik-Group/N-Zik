package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.app.Application
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class CreatorSubmissionActivityTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))

    @Test
    fun `sent and decision notifications open only their own repository pull request`() {
        context.getSharedPreferences("github_account_profile_default", Context.MODE_PRIVATE).edit()
            .putString("identity", """{"id":42,"login":"creator"}""").apply()
        context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE).edit()
            .putString("42:23", "open").apply()
        notifyCreatorSubmissionSent(context, 42, 17)
        notifyCreatorDecisions(context, 42, listOf(CreatorSubmission(23, "A theme", "accepted")))
        assertEquals(setOf(17, 23), notifications.activeNotifications.map { it.id }.toSet())
        for (entry in notifications.activeNotifications) {
            val pending = shadowOf(entry.notification.contentIntent)
            assertTrue(pending.isImmutable)
            val component = checkNotNull(pending.savedIntent.component)
            assertEquals(CreatorSubmissionActivity::class.java.name, component.className)
            assertFalse(context.packageManager.getActivityInfo(component, 0).exported)
            val input = Intent(pending.savedIntent).setData(Uri.parse("https://example.invalid"))
            val activity = Robolectric.buildActivity(CreatorSubmissionActivity::class.java, input).create().get()
            assertTrue(activity.isFinishing)
            val opened = shadowOf(activity).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, opened.action)
            assertEquals(creatorPullUrl(entry.id), opened.dataString)
        }
    }

    @Test
    fun `missing numbers and absent viewers do not cause a launch or crash`() {
        notifyCreatorSubmissionSent(context, 42, 0)
        assertTrue(notifications.activeNotifications.isEmpty())
        val activity = Robolectric.buildActivity(CreatorSubmissionActivity::class.java).create().get()
        assertTrue(activity.isFinishing)
        assertNull(shadowOf(activity).nextStartedActivity)
        var attempts = 0
        val unavailable = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
                attempts++
                throw ActivityNotFoundException()
            }
        }
        unavailable.openCreatorSubmission(-1)
        unavailable.openCreatorSubmission(1)
        assertEquals(1, attempts)
    }
}
