package app.n_zik.android.components.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

internal val NativeMiniPlayerNavigationGap = 4.dp

internal fun landscapeMiniPlayerBottomPadding(
    safeBottomInset: Dp,
    dockBottomPadding: Dp = 0.dp,
    dockPresence: Float = 0f,
): Dp = lerp(safeBottomInset + NativeMiniPlayerNavigationGap, dockBottomPadding, dockPresence)
