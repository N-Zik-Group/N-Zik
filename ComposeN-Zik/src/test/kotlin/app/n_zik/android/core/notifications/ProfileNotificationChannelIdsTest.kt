package app.n_zik.android.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProfileNotificationChannelIdsTest {
    @Test
    fun `channelId keeps the base profile ids unchanged`() {
        assertEquals("default_channel_id", channelId("default_channel_id", DEFAULT_PROFILE_ID))
        assertEquals("sleep_timer_channel_id", channelId("sleep_timer_channel_id", DEFAULT_PROFILE_ID))
        assertEquals("download_channel", channelId("download_channel", DEFAULT_PROFILE_ID))
        assertEquals("rewind", channelId("rewind", DEFAULT_PROFILE_ID))
        assertEquals("listen_together_channel", channelId("listen_together_channel", DEFAULT_PROFILE_ID))
    }

    @Test
    fun `channelId suffixes the user profile ids exactly once`() {
        // The base ids already contain underscores - the profile suffix must not double them.
        assertEquals("default_channel_id_work", channelId("default_channel_id", "work"))
        assertEquals("sleep_timer_channel_id_work", channelId("sleep_timer_channel_id", "work"))
        assertEquals("download_channel_work", channelId("download_channel", "work"))
        assertEquals("rewind_work", channelId("rewind", "work"))
        assertEquals("listen_together_channel_work", channelId("listen_together_channel", "work"))
    }

    @Test
    fun `profileChannelIds holds the five suffixed ids of a user profile`() {
        assertEquals(
            setOf(
                "default_channel_id_work",
                "sleep_timer_channel_id_work",
                "download_channel_work",
                "rewind_work",
                "listen_together_channel_work",
                "theme_store_creator_submissions_work",
                "theme_store_publications_work",
                "theme_store_downloads_work",
                "theme_store_preview_generation_work",
            ),
            profileChannelIds("work"),
        )
    }

    @Test
    fun `profileChannelIds of the base profile holds the five current ids`() {
        assertEquals(
            setOf(
                "default_channel_id",
                "sleep_timer_channel_id",
                "download_channel",
                "rewind",
                "listen_together_channel",
                "theme_store_creator_submissions",
                "theme_store_publications",
                "theme_store_downloads",
                "theme_store_preview_generation",
            ),
            profileChannelIds(DEFAULT_PROFILE_ID),
        )
    }
}
