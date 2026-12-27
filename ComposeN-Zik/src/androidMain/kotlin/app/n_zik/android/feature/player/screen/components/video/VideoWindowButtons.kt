package app.n_zik.android.feature.player.screen.components.video

import kotlin.math.roundToInt

import android.app.PictureInPictureParams
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import timber.log.Timber
import androidx.compose.foundation.layout.RowScope

import app.n_zik.android.R
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.integration.pip.isPipSupported
import app.n_zik.android.design.glass.overlay.GlassOverlayControls
import app.n_zik.android.design.glass.overlay.GlassOverlayIconButton
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.feature.player.screen.components.clips.ClipOptions

@Composable
internal fun VideoFullscreenCloseButton(session: PlayerMusicVideo) {
    VideoAction(R.drawable.close, R.string.player_video_exit_fullscreen) { session.fullscreen = false }
}

@Composable
internal fun VideoWindowButtons(session: PlayerMusicVideo, modifier: Modifier, onOpenNerds: (() -> Unit)?) {
    val visibility = MediaVisibility.current
    if (visibility.hidden) return
    val activity = LocalContext.current.findActivityNullable()
    val actions: @Composable RowScope.() -> Unit = {
        if (Build.VERSION.SDK_INT >= 26 && isPipSupported && activity != null) {
            VideoAction(R.drawable.images_sharp, R.string.settings_picture_in_picture_open) {
                if (!visibility.permitsMedia() || !session.selected) return@VideoAction
                val ratio = session.ratio.coerceIn(1f / 2.39f, 2.39f)
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational((ratio * 100).roundToInt(), 100))
                    .setSourceRectHint(session.sourceRect?.takeUnless(Rect::isEmpty))
                    .build()
                runCatching { activity.enterPictureInPictureMode(params) }.onFailure {
                    Timber.tag("PlayerMusicVideo").w("Unable to enter video picture-in-picture")
                }
            }
        }
        if (!session.fullscreen) {
            VideoAction(R.drawable.maximize, R.string.player_video_fullscreen) { session.fullscreen = true }
        }
        session.clip?.let { clip ->
            VideoAction(R.drawable.settings, R.string.clip_menu) { clip.menu.display { ClipOptions(clip, onOpenNerds) } }
        }
    }
    if (session.fullscreen) Row(modifier, content = actions)
    else GlassOverlayControls(showThumbnail = false, circularThumbnail = false, modifier = modifier, trailingContent = actions)
}

@Composable
private fun VideoAction(@DrawableRes icon: Int, label: Int, onClick: () -> Unit) {
    GlassOverlayIconButton(
        icon = icon,
        color = DefaultDarkColorPalette.text,
        contentDescription = stringResource(label),
        modifier = Modifier.padding(4.dp),
        iconSize = 24.dp,
        contentPadding = 6.dp,
        settings = rememberGlassSettings(GlassScope.PlayerActions),
        onClick = onClick,
    )
}
