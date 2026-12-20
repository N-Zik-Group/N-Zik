package app.n_zik.android.components.player.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.inScope
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial

/** A slot is added only after the original visibility and offline conditions pass. */
class PlayerActionSlot(
    val id: String,
    val nativeHeight: Dp = 24.dp,
    val spansTwoCells: Boolean = false,
    internal val changingWidth: Boolean = false,
    val content: @Composable () -> Unit,
) {
    internal val bottomTouchWidth: Dp
        get() = if (spansTwoCells) PlayerBottomActionCellHeight * 2 else maxOf(PlayerBottomActionCellHeight, nativeHeight)
}

internal fun playerBottomToolbarHeight(nativeHeight: Dp, decorated: Boolean): Dp =
    if (decorated) PlayerActionToolbarHeight else maxOf(nativeHeight, PlayerActionToolbarHeight)

/** Keeps the standalone portrait row at the navigation inset and preserves legacy panel spacing. */
class PlayerActionToolbarLayout {
    private var nativeHeight by mutableStateOf<Dp?>(24.dp)
    private var surfaceEnabled by mutableStateOf(false)
    private var standalonePortrait by mutableStateOf(false)

    fun configure(settings: GlassSettings, standalonePortrait: Boolean = this.standalonePortrait) {
        val scoped = settings.inScope(GlassScope.PlayerActions)
        surfaceEnabled = scoped.usesGlassMaterial(GlassArea.ActionButtons) ||
            scoped.usesGlassContour(GlassArea.ActionButtons)
        this.standalonePortrait = standalonePortrait
    }

    fun reconcile(actions: List<PlayerActionSlot>) {
        nativeHeight = actions.maxOfOrNull { it.nativeHeight }
    }

    fun hostHeight(nativeHeight: Dp): Dp =
        if (standalonePortrait) maxOf(nativeHeight, toolbarHeight())
        else nativeHeight + (toolbarHeight() - (this.nativeHeight ?: 0.dp)).coerceAtLeast(0.dp)

    fun toolbarHeight(): Dp =
        nativeHeight?.let { playerBottomToolbarHeight(it, surfaceEnabled) } ?: 0.dp
}
