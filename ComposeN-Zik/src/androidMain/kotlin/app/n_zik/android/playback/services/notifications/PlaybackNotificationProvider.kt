package app.n_zik.android.playback.services.notifications

import android.content.Context
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification.Provider.NotificationChannelInfo
import app.n_zik.android.playback.services.artwork.sessionExplicit
import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.playback.utils.withoutSmartShuffleSessionPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@UnstableApi
internal class PlaybackNotificationProvider(
    private val context: Context,
    private val baseChannelId: String,
) : DefaultMediaNotificationProvider(
    context,
    DefaultMediaNotificationProvider.NotificationIdProvider { DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID },
    // Media3 captures this channel at construction. Switching profiles restarts the service.
    channelId(baseChannelId, getActiveProfile(context)),
    R.string.player_title,
) {
    override fun getNotificationChannelInfo(): NotificationChannelInfo =
        NotificationChannelInfo(
            channelId(baseChannelId, getActiveProfile(context)),
            context.getString(R.string.player_title),
        )

    override fun getNotificationContentTitle(metadata: MediaMetadata): CharSequence? {
        val sessionTitle = metadata.title?.toString().orEmpty()
        if (sessionTitle != sessionTitle.withoutSmartShuffleSessionPrefix()) {
            return super.getNotificationContentTitle(metadata)
        }
        val title = cleanPrefix(sessionTitle)
            .ifBlank { context.getString(R.string.metadata_unknown_title) }
            .let { if (metadata.sessionExplicit) "\uD83C\uDD74 $it" else it }
        val customMetadata = MediaMetadata.Builder().setTitle(title).build()
        return super.getNotificationContentTitle(customMetadata)
    }

    override fun getNotificationContentText(metadata: MediaMetadata): CharSequence? {
        val cleaned = cleanPrefix(metadata.artist?.toString().orEmpty())
        if (cleaned.isNotBlank() && cleaned != "null") return cleaned
        val albumCleaned = cleanPrefix(metadata.albumTitle?.toString().orEmpty())
        if (albumCleaned.isNotBlank() && albumCleaned != "null") return albumCleaned
        return context.getString(R.string.metadata_unknown_artist)
    }
}
