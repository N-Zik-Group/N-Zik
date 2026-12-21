package app.n_zik.android.playback.services.notifications

import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.R
import app.n_zik.android.playback.utils.sessionTrackTitle
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import com.google.common.collect.ImmutableList
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackNotificationProviderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val baseChannelId = PlayerServiceModern.NotificationChannelId
    private val provider = PlaybackNotificationProvider(context, baseChannelId)

    @Test
    fun `title preserves session badges and strips ordinary prefixes`() {
        val explicitTitle = sessionTrackTitle("Track", explicit = true, recommended = false)
        val recommendedTitle = sessionTrackTitle("Track", explicit = true, recommended = true)

        assertEquals("Track", renderTitle("local:Track"))
        assertEquals(explicitTitle, renderTitle(explicitTitle))
        val explicitMetadata = MediaMetadata.Builder()
            .setTitle("local:Track")
            .setExtras(Bundle().apply { putBoolean(EXPLICIT_BUNDLE_TAG, true) })
            .build()
        assertEquals(explicitTitle, render("getNotificationContentTitle", explicitMetadata))
        assertEquals(recommendedTitle, renderTitle(recommendedTitle))
        assertEquals(context.getString(R.string.metadata_unknown_title), renderTitle(""))
    }

    @Test
    fun `artist falls back to album and then the localized unknown artist`() {
        assertEquals("Artist", renderText("account:Artist", "Album"))
        assertEquals("Album", renderText("null", "local:Album"))
        assertEquals(context.getString(R.string.metadata_unknown_artist), renderText("", "null"))
    }

    @Test
    fun `channel info uses the current profile and the localized player label`() {
        val originalProfile = getActiveProfile(context)
        try {
            setActiveProfile(DEFAULT_PROFILE_ID, context)
            assertEquals(baseChannelId, provider.getNotificationChannelInfo().id)
            setActiveProfile("work", context)
            val channel = provider.getNotificationChannelInfo()
            assertEquals("${baseChannelId}_work", channel.id)
            assertEquals(context.getString(R.string.player_title), channel.name)
        } finally {
            setActiveProfile(originalProfile, context)
        }
    }

    @Test
    fun `Media3 posts playback on the channel captured at construction`() {
        val originalProfile = getActiveProfile(context)
        val player = ExoPlayer.Builder(context).build()
        val session = MediaSession.Builder(context, player).setId("provider-test").build()
        val actions = mockk<MediaNotification.ActionFactory>(relaxed = true) {
            every { createMediaAction(any(), any(), any(), any()) } returns
                NotificationCompat.Action(R.drawable.ic_launcher_monochrome, "Playback", null)
        }
        try {
            setActiveProfile("work", context)
            val workProvider = PlaybackNotificationProvider(context, baseChannelId).apply {
                setSmallIcon(R.drawable.ic_launcher_monochrome)
            }
            setActiveProfile(DEFAULT_PROFILE_ID, context)
            val mediaNotification = workProvider.createNotification(session, ImmutableList.of(), actions) {}
            assertEquals("${baseChannelId}_work", mediaNotification.notification.channelId)
            assertEquals(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, mediaNotification.notificationId)
            assertEquals(R.drawable.ic_launcher_monochrome, mediaNotification.notification.smallIcon.resId)
        } finally {
            setActiveProfile(originalProfile, context)
            session.release()
            player.release()
        }
    }

    private fun renderTitle(title: String): String? =
        render("getNotificationContentTitle", MediaMetadata.Builder().setTitle(title).build())

    private fun renderText(artist: String, album: String): String? =
        render("getNotificationContentText", MediaMetadata.Builder().setArtist(artist).setAlbumTitle(album).build())

    private fun render(method: String, metadata: MediaMetadata): String? =
        PlaybackNotificationProvider::class.java.getDeclaredMethod(method, MediaMetadata::class.java)
            .apply { isAccessible = true }
            .invoke(provider, metadata)?.toString()
}
