package app.n_zik.android.utils

import android.app.Application
import android.content.Context
import androidx.media3.session.MediaConstants.EXTRAS_KEY_IS_EXPLICIT
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.metadata.hasExplicitPrefix
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.streaming.playbackExplicitMarker
import app.n_zik.android.utils.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.Thumbnail

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VideoItemConversionTest {
    @Test
    fun `video provider badge reaches both playback and stored titles without changing video metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val watch = NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghijk")
        for (marked in listOf(false, true)) {
            val video = Innertube.VideoItem(
                info = Innertube.Info("Clip", watch), authors = listOf(Innertube.Info("Artist", null)),
                thumbnail = Thumbnail("https://example.org/cover.jpg", 100, 100),
                viewsText = null, durationText = "3:45", explicit = marked,
            )
            val item = video.asMediaItem
            val extras = requireNotNull(item.mediaMetadata.extras)
            assertEquals(marked, extras.getBoolean(EXPLICIT_BUNDLE_TAG, !marked))
            assertEquals(marked, extras.getBoolean(EXTRAS_KEY_IS_EXPLICIT, !marked))
            assertEquals(marked, item.playbackExplicitMarker(emptyMap()))
            assertEquals(marked, video.asSong.title.hasExplicitPrefix())
            assertEquals(marked, item.asSong.title.hasExplicitPrefix())
            assertEquals("Clip", item.mediaMetadata.title.toString())
            assertEquals("Artist", item.mediaMetadata.artist.toString())
            assertEquals(video.thumbnail?.url, item.mediaMetadata.artworkUri.toString())
            assertEquals("3:45", extras.getString("durationText"))
            assertEquals(true, extras.getBoolean("isVideo"))
            for (enabled in listOf(false, true)) {
                context.preferences.edit().putBoolean(parentalControlEnabledKey, enabled).commit()
                val policy = AutoParentalControl(context)
                assertEquals(!enabled || !marked, policy.allowsItem(item))
                assertEquals(!enabled || !marked, policy.allowsTitle(video.asSong.title))
            }
        }
        context.preferences.edit().remove(parentalControlEnabledKey).commit()
    }
}
