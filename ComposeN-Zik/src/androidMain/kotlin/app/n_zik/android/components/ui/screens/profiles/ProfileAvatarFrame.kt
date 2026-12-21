package app.n_zik.android.components.ui.screens.profiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.ui.styling.artistThumbnailShape
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.material.glassEdgeRim
import app.n_zik.android.components.glass.policy.glassTint
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.core.profiles.ProfileFace

internal val ProfileCardAvatarSize = 36.dp

@Composable
internal fun ProfileCardAvatar(
    face: ProfileFace,
    area: GlassArea,
    modifier: Modifier = Modifier,
    slotSize: Dp = ProfileCardAvatarSize,
) {
    ProfileAvatarFrame(
        ProfileCardAvatarSize,
        area,
        modifier.size(slotSize).wrapContentSize(unbounded = true),
    ) {
        ProfileFaceAvatar(avatar = face.avatar, faceName = face.name, size = ProfileCardAvatarSize)
    }
}

/** Follows the image edge at its exact bounds, without applying material effects to the photo. */
@Composable
internal fun ProfileAvatarFrame(
    size: Dp,
    area: GlassArea,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
    shape: Shape = artistThumbnailShape(),
    content: @Composable () -> Unit,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        content()
        if (settings.usesGlassContour(area)) {
            Box(Modifier.matchParentSize().glassEdgeRim(settings, shape, glassTint(settings)))
        }
    }
}
