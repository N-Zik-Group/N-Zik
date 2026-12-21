/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop - Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package app.n_zik.android.design.glass.backdrop.drawing

import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.observeReads

/** Observes film reads separately so their updates do not invalidate the optical capture. */
internal class MaterialObserverNode(
    private val changed: () -> Unit,
) : ObserverModifierNode, Modifier.Node() {
    fun observeMaterial(block: () -> Unit) = observeReads(block)

    override fun onObservedReadsChanged() = changed()
}
