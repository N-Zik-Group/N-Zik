package app.n_zik.android.components.menu.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.ui.icons.LeadingIconBadge
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.rememberPreference

@Composable
fun SettingIcon(@DrawableRes icon: Int) = LeadingIconBadge(icon, contentDescription = null)

@OptIn(ExperimentalFoundationApi::class)
@ExperimentalTextApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun PlayerMenu(
    navController: NavController,
    binder: PlayerServiceModern.Binder,
    mediaItem: MediaItem,
    onDismiss: () -> Unit,
    onClosePlayer: () -> Unit,
    onMatchingSong: (() -> Unit)? = null,
    onShowSleepTimer: () -> Unit,
    disableScrollingText: Boolean,
    statsMenuControl: State<PlayerStatsMenuControl?>? = null,
    ) {
    
    val menuState = LocalMenuState.current
    val styleState = rememberPreference(menuStyleKey, MenuStyle.List)

    val menu = remember(mediaItem.mediaId, binder, menuState, styleState, statsMenuControl) {
        PlayerItemMenu.create(
            navController = navController,
            binder = binder,
            mediaItem = mediaItem,
            menuState = menuState,
            styleState = styleState,
            onDismiss = onDismiss,
            onClosePlayer = onClosePlayer,
            onShowSleepTimer = onShowSleepTimer,
            statsMenuControl = statsMenuControl,
        )
    }
    
    menu.MenuComponent()
}
