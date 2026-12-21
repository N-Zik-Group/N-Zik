package app.n_zik.android.feature.home.screen.album

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.data.ondevice.DEVICE_ALBUM_PREFIX
import app.n_zik.android.models.Album

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeAlbumTrackAvailabilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `retained track availability follows a change of album category`() {
        val emptyAlbum = Album("${DEVICE_ALBUM_PREFIX}empty")
        val populatedAlbum = Album("${DEVICE_ALBUM_PREFIX}populated")
        val visibleAlbums = mutableStateOf(listOf(emptyAlbum))
        val preview = ThemePreviewSession(
            ThemePreviewScene.HOME,
            object : SimpleBasePlayer(Looper.getMainLooper()) {
                override fun getState(): State = State.Builder().build()
            },
        )
        lateinit var hasTargets: () -> Boolean
        compose.setContent {
            val visible = visibleAlbums.value
            val actions = rememberHomeAlbumTrackActions(
                context = LocalContext.current,
                preview = preview,
                gridReady = true,
                groups = setOf(populatedAlbum.id),
                actionTargets = { visible },
                selectionActive = { false },
            )
            SideEffect { hasTargets = actions.hasTrackTargets }
        }

        lateinit var retainedAvailability: () -> Boolean
        compose.runOnIdle {
            retainedAvailability = hasTargets
            assertFalse(retainedAvailability())
            visibleAlbums.value = listOf(populatedAlbum)
        }
        compose.runOnIdle { assertTrue(retainedAvailability()) }
    }
}
