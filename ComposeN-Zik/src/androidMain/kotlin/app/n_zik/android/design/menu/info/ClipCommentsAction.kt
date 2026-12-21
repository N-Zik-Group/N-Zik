package app.n_zik.android.design.menu.info

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.feature.player.screen.components.clips.ClipCommentsPanel

private val youtubeId = Regex("[A-Za-z0-9_-]{11}")

@Composable
internal fun rememberClipCommentsAction(song: Song, offline: Boolean, menuState: MenuState): MenuIcon? {
    val id = song.id
    if (offline || song.isLocal || song.isUnmatchedImport || !youtubeId.matches(id)) return null
    return remember(id, menuState) {
        object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.text
            override val messageId: Int = R.string.clip_comments
            @get:Composable
            override val menuIconTitle: String get() = stringResource(messageId)

            override fun onShortClick() {
                menuState.display { ClipCommentsPanel(id) }
            }

            override fun onLongClick() {}
        }
    }
}
