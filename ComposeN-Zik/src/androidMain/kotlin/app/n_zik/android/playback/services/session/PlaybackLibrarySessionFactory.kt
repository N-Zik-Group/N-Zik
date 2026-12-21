package app.n_zik.android.playback.services.session

import android.app.PendingIntent
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.MainActivity
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.artwork.SessionBitmapLoader

@OptIn(UnstableApi::class)
internal fun createPlaybackLibrarySession(
    service: MediaLibraryService,
    player: Player,
    callback: AutoSessionCallback,
    scope: CoroutineScope,
    openPlayerToken: Long,
): MediaLibrarySession {
    val openPlayerSessionActivity = PendingIntent.getActivity(
        service,
        PlayerServiceModern.OpenPlayerSessionActivityRequestCode,
        Intent(service, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER_TOKEN, openPlayerToken),
        FLAG_ACTIVITY_NEW_TASK or PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    return MediaLibrarySession.Builder(service, player, callback)
        .setCommandButtonsForMediaItems(listOf(AutoSessionConstants.removeContainerDislikeButton(service)))
        .setBitmapLoader(
            SessionBitmapLoader(service, scope, 250 * service.resources.displayMetrics.density.toInt())
        )
        .setPeriodicPositionUpdateEnabled(false)
        .setSessionActivity(openPlayerSessionActivity)
        .build()
}
