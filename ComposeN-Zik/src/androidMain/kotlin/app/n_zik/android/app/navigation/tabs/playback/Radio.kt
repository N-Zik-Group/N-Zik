package app.n_zik.android.app.navigation.tabs.playback

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.app.navigation.tabs.toolbar.StatefulMenuIcon
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.icons.radioButtonIconRes
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.media.asMediaItem

@UnstableApi
class Radio internal constructor(
    binder: PlayerServiceModern.Binder?,
    menuState: MenuState,
    pickSeed: () -> MediaItem?
): StatefulMenuIcon(
    menuState = menuState,
    messageId = R.string.radio_action_start,
    readActive = { binder?.isRadioActive == true },
    readIcon = { radioButtonIconRes(binder) },
    readTitle = { binder?.radioActionTextRes ?: R.string.radio_action_start },
    performAction = {
        if (binder?.toggleExplicitRadio(pickSeed) == true) menuState.hide()
    },
) {
    override val isEnabled = binder != null

    override fun onShortClick() {
        if (isEnabled) super.onShortClick()
    }

    companion object {
        @Composable
        operator fun invoke( songs: () -> List<Song> ): Radio =
            Radio(LocalPlayerServiceBinder.current, LocalMenuState.current) { songs().randomOrNull()?.asMediaItem }

        @Composable
        internal fun fromMediaItem(pickSeed: () -> MediaItem?): Radio =
            Radio(LocalPlayerServiceBinder.current, LocalMenuState.current, pickSeed)
    }

    // Radio is host-controlled (spec-listen-together-guest-lock-hardening).
    // Locked guests see a dimmed item. The startRadio() guard shows the shared toast on tap.
    override val modifier: Modifier
        get() = Modifier.alpha(guestLockedAlpha(listenTogetherGuestLock.value))
}

/** The service changes explicit radio state synchronously and owns its feedback. */
@UnstableApi
internal fun PlayerServiceModern.Binder.toggleExplicitRadio(seed: () -> MediaItem?): Boolean {
    if (isRadioActive) {
        stopRadio(showToast = true)
        return !isRadioActive
    }
    startRadio(seed() ?: return false, isExplicit = true)
    return isRadioActive
}

@UnstableApi
internal fun PlayerServiceModern.Binder?.toggleCollectionRadio(targets: () -> List<MediaItem>): Boolean {
    val binder = this ?: return false
    return binder.toggleExplicitRadio {
        val eligible = targets()
        val currentId = binder.player.currentMediaItem?.mediaId
        eligible.firstOrNull { it.mediaId == currentId } ?: eligible.firstOrNull()
    }
}
