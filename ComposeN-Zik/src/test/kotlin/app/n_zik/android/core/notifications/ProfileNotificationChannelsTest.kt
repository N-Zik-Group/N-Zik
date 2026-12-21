package app.n_zik.android.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.saveProfileDisplayName

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProfileNotificationChannelsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `notificationsOnChannels selects only the notifications on the profile channels`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("download_channel_work", "Downloads", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("rewind", "Rewind", NotificationManager.IMPORTANCE_LOW), // base channel
                NotificationChannel("update", "Update", NotificationManager.IMPORTANCE_LOW), // global channel
            ),
        )
        nm.notify(1, Notification.Builder(context, "rewind_work").build())
        nm.notify(2, Notification.Builder(context, "download_channel_work").build())
        nm.notify(3, Notification.Builder(context, "rewind").build())
        nm.notify(4, Notification.Builder(context, "update").build())

        val selected = notificationsOnChannels(nm.activeNotifications, profileChannelIds("work"))

        // The "work" notifications are selected; the base ("rewind") and global ("update") survive.
        assertEquals(setOf(1, 2), selected.map { it.id }.toSet())
    }

    @Test
    fun `notificationsOnChannels preserves the base channels for the base profile`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("default_channel_id", "Player", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("default_channel_id_work", "Player", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        nm.notify(1, Notification.Builder(context, "default_channel_id").build())
        nm.notify(2, Notification.Builder(context, "default_channel_id_work").build())

        val selected = notificationsOnChannels(nm.activeNotifications, profileChannelIds(DEFAULT_PROFILE_ID))

        // Only the base-channel notification is selected; the suffixed one survives.
        assertEquals(listOf(1), selected.map { it.id })
    }

    @Test
    fun `ensureProfileChannels creates the five profile channels with faithful specs`() {
        ensureProfileChannels(context, "work")

        val nm = context.getSystemService(NotificationManager::class.java)

        val player = nm.getNotificationChannel("default_channel_id_work")
        assertNotNull(player)
        assertEquals(NotificationManager.IMPORTANCE_LOW, player?.importance)
        assertFalse(player?.canShowBadge() == true)
        // No rename is stored in the test context, so the profile's display name falls back
        // to its ID ("work") - the label is "Player - work".
        assertEquals(
            context.getString(R.string.profile_channel_name, context.getString(R.string.notification_channel_playback), "work"),
            player?.name,
        )
        assertEquals(context.getString(R.string.notification_channel_playback_description), player?.description)

        val sleepTimer = nm.getNotificationChannel("sleep_timer_channel_id_work")
        assertNotNull(sleepTimer)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, sleepTimer?.importance)
        assertFalse(sleepTimer?.canShowBadge() == true)
        assertEquals(
            context.getString(R.string.profile_channel_name, context.getString(R.string.player_sleep_timer_title), "work"),
            sleepTimer?.name,
        )
        assertEquals(context.getString(R.string.notification_channel_sleep_timer_description), sleepTimer?.description)
        val download = nm.getNotificationChannel("download_channel_work")
        assertNotNull(download)
        assertEquals(NotificationManager.IMPORTANCE_LOW, download?.importance)
        assertFalse(download?.canShowBadge() == true)
        assertEquals(
            context.getString(R.string.profile_channel_name, context.getString(R.string.notification_channel_audio_downloads), "work"),
            download?.name,
        )
        assertEquals(context.getString(R.string.notification_channel_audio_downloads_description), download?.description)

        val rewind = nm.getNotificationChannel("rewind_work")
        assertNotNull(rewind)
        assertEquals(NotificationManager.IMPORTANCE_LOW, rewind?.importance)
        assertFalse(rewind?.canShowBadge() == true)
        assertEquals(
            context.getString(R.string.profile_channel_name, context.getString(R.string.rewind_channel), "work"),
            rewind?.name,
        )
        assertEquals(context.getString(R.string.notification_channel_rewind_description), rewind?.description)
        val listenTogether = nm.getNotificationChannel("listen_together_channel_work")
        assertNotNull(listenTogether)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, listenTogether?.importance)
        assertTrue(listenTogether?.canShowBadge() == true) // the badge is NOT disabled (default)
        assertEquals(
            context.getString(R.string.profile_channel_name, context.getString(R.string.listen_together_notification_channel_name), "work"),
            listenTogether?.name,
        )
        assertEquals(
            context.getString(R.string.listen_together_notification_channel_description),
            listenTogether?.description,
        )
    }

    @Test
    fun `ensureProfileChannels names the channels with the profile display name when renamed`() {
        context.saveProfileDisplayName("work", "Work")
        ensureProfileChannels(context, "work")

        val nm = context.getSystemService(NotificationManager::class.java)
        val player = nm.getNotificationChannel("default_channel_id_work")
        assertNotNull(player)
        // The stored display name ("Work") - not the ID - is used in the label.
        assertEquals(
            context.getString(
                R.string.profile_channel_name,
                context.getString(R.string.notification_channel_playback),
                "Work",
            ),
            player?.name,
        )
    }

    @Test
    fun `profile rename updates labels and keeps channel settings and active notifications`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("download_channel_work", "Old downloads", NotificationManager.IMPORTANCE_NONE)
                .apply { setShowBadge(false) },
        )
        context.saveProfileDisplayName("work", "Work")
        ensureProfileChannels(context, "work")
        nm.notify(2, Notification.Builder(context, "default_channel_id_work").build())

        context.saveProfileDisplayName("work", "Travail")
        renameProfileChannels(context, "work")

        assertEquals(
            context.getString(
                R.string.profile_channel_name,
                context.getString(R.string.notification_channel_playback),
                "Travail",
            ),
            nm.getNotificationChannel("default_channel_id_work")?.name,
        )
        val groups = nm.notificationChannelGroups.associate { it.id to it.name.toString() }
        assertEquals(context.getString(R.string.profile_channel_name, context.getString(R.string.notification_group_audio), "Travail"), groups["nzik_profile_work"])
        assertEquals(context.getString(R.string.profile_channel_name, context.getString(R.string.theme_store_title), "Travail"), groups["nzik_theme_store_work"])
        assertEquals(NotificationManager.IMPORTANCE_NONE, nm.getNotificationChannel("download_channel_work")?.importance)
        assertEquals(setOf(2), nm.activeNotifications.map { it.id }.toSet())
    }

    @Test
    fun `base profile rename updates only the group label`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        installAppNotificationChannels(context, context.resources)
        val originalName = nm.getNotificationChannel("default_channel_id").name
        context.saveProfileDisplayName(DEFAULT_PROFILE_ID, "Personal")

        renameProfileChannels(context, DEFAULT_PROFILE_ID)

        val groups = nm.notificationChannelGroups.associate { it.id to it.name.toString() }
        assertEquals(context.getString(R.string.profile_channel_name, context.getString(R.string.notification_group_audio), "Personal"), groups["nzik_profile_default"])
        assertEquals(context.getString(R.string.profile_channel_name, context.getString(R.string.theme_store_title), "Personal"), groups["nzik_theme_store"])
        assertEquals(originalName, nm.getNotificationChannel("default_channel_id")?.name)
    }

    @Test
    fun `ensureProfileChannels is a no-op for the base profile`() {
        ensureProfileChannels(context, DEFAULT_PROFILE_ID)

        val nm = context.getSystemService(NotificationManager::class.java)
        // The base channels are MainApplication's (unchanged) - not created here…
        profileChannelIds(DEFAULT_PROFILE_ID).forEach { assertNull(nm.getNotificationChannel(it)) }
        // …and no suffixed channel either.
        profileChannelIds("work").forEach { assertNull(nm.getNotificationChannel(it)) }
    }

    @Test
    fun `ensureProfileChannels is idempotent`() {
        ensureProfileChannels(context, "work")
        val nm = context.getSystemService(NotificationManager::class.java)
        val first = nm.getNotificationChannel("rewind_work")
        assertNotNull(first)

        // The second call must not throw and must not modify the channel.
        ensureProfileChannels(context, "work")

        val second = nm.getNotificationChannel("rewind_work")
        assertNotNull(second)
        assertEquals(first?.importance, second?.importance)
        assertEquals(first?.name, second?.name)
        assertEquals(first?.canShowBadge(), second?.canShowBadge())
    }

    @Test
    fun `cancelProfileNotifications cancels the pending notifications of the profile only`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("rewind", "Rewind", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("download_channel", "Downloads", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("download_channel_work", "Downloads", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        nm.notify(1, Notification.Builder(context, "rewind").build())
        nm.notify(2, Notification.Builder(context, "rewind_work").build())
        nm.notify(3, Notification.Builder(context, "download_channel").build())
        nm.notify(4, Notification.Builder(context, "download_channel_work").build())
        nm.notify("base_tag", 4, Notification.Builder(context, "download_channel").build())
        nm.notify("profile_tag", 4, Notification.Builder(context, "download_channel_work").build())

        cancelProfileNotifications(context, "work")

        // The notifications on the "work" channels (tagged or not) are gone, the base ones
        // survive - including the tagged one that shares id 4 with a cancelled notification.
        val remaining = nm.activeNotifications.orEmpty().map { it.tag to it.id }
        assertEquals(setOf(null to 1, null to 3, "base_tag" to 4), remaining.toSet())
    }

    @Test
    fun `deleteProfileChannels purges the profile notifications, channels and group only`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        installAppNotificationChannels(context, context.resources)
        ensureProfileChannels(context, "work")
        ensureProfileChannels(context, "home")
        nm.notify(1, Notification.Builder(context, "rewind").build())
        nm.notify(2, Notification.Builder(context, "rewind_work").build())
        nm.notify(3, Notification.Builder(context, "download_channel").build())
        nm.notify(4, Notification.Builder(context, "download_channel_work").build())

        deleteProfileChannels(context, "work")

        assertEquals(setOf(1, 3), nm.activeNotifications.map { it.id }.toSet())
        profileChannelIds("work").forEach { assertNull(nm.getNotificationChannel(it)) }
        assertEquals(
            setOf("nzik_profile_default", "nzik_profile_home", "nzik_theme_store", "nzik_theme_store_home", "nzik_tools_updates"),
            nm.notificationChannelGroups.map { it.id }.toSet(),
        )
        (profileChannelIds(DEFAULT_PROFILE_ID) + profileChannelIds("home")).forEach {
            assertNotNull(nm.getNotificationChannel(it))
        }
    }

    @Test
    fun `deleteProfileChannels never touches the base profile`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("rewind", "Rewind", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        nm.notify(1, Notification.Builder(context, "rewind").build())

        deleteProfileChannels(context, DEFAULT_PROFILE_ID)

        // The base is never deleted and its channels are boot-managed: nothing is touched
        // (not even the user profile's channels, which are not this call's target).
        assertEquals(setOf(1), nm.activeNotifications.orEmpty().map { it.id }.toSet())
        assertNotNull(nm.getNotificationChannel("rewind"))
        assertNotNull(nm.getNotificationChannel("rewind_work"))
    }
}
