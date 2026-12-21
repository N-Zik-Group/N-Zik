package app.n_zik.android.design.menu.actions

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock

@SuppressLint("ComposableNaming")
@Composable
fun PlayNext(
    enabled: Boolean = LocalPlayerServiceBinder.current != null,
    dismissOnClick: Boolean = true,
    onClick: () -> Unit,
): MenuIcon = object: MenuIcon, Descriptive {
    override val isEnabled = !rememberListenTogetherGuestLock() && enabled

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.play_skip_forward
    override val messageId: Int = R.string.player_action_play_next
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        if (!isEnabled) return
        onClick()
        if (dismissOnClick) menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun Enqueue(
    dismissOnClick: Boolean = true,
    enabled: Boolean = LocalPlayerServiceBinder.current != null,
    onClick: () -> Unit
): MenuIcon = object : MenuIcon, Descriptive {

    override val isEnabled = !rememberListenTogetherGuestLock() && enabled
    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.enqueue
    override val messageId: Int = R.string.player_action_enqueue
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        if (!isEnabled) return
        onClick()
        if (dismissOnClick) menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun Synchronize(
    onClick: () -> Unit
): MenuIcon = object: MenuIcon, Descriptive {

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.sync
    override val messageId: Int = R.string.sync_action_sync
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        onClick()
        menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun ListenOnYouTube(
    onClick: () -> Unit
): MenuIcon = object : MenuIcon, Descriptive {

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.play
    override val messageId: Int = R.string.player_action_listen_on_youtube
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        onClick()
        menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun ThumbnailPicker(
    onClick: () -> Unit
): MenuIcon = object : MenuIcon, Descriptive {

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.image
    override val messageId: Int = R.string.thumbnail_action_edit
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        onClick()
        menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun Bookmark(
    isBookmarked: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
): MenuIcon = object : MenuIcon, Descriptive {

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline
    override val isEnabled: Boolean = enabled
    override val messageId: Int =
        if (isBookmarked) R.string.library_action_remove_bookmark else R.string.library_action_bookmark
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        if (!isEnabled) return
        onClick()
        menuState.hide()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun ResetThumbnail(
    onClick: () -> Unit
): MenuIcon = object : MenuIcon, Descriptive {

    val menuState: MenuState = LocalMenuState.current
    override val iconId: Int = R.drawable.image
    override val messageId: Int = R.string.thumbnail_action_reset
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        onClick()
        menuState.hide()
    }
}
