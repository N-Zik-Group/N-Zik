/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package app.n_zik.android.components.glass.backdrop.backdrops

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.internal.InverseLayerScope

private val DefaultOnDraw: ContentDrawScope.() -> Unit = { drawContent() }

// A coordinate argument can describe the sampling origin without owning the destination.
internal val opticalRecordingCoordinates = ThreadLocal<LayoutCoordinates?>()

/** Remembers a backdrop for the graphics layer and recording callback. */
@Composable
fun rememberLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw
): LayerBackdrop {
    return remember(graphicsLayer, onDraw) {
        LayerBackdrop(graphicsLayer, onDraw)
    }
}

/** Lets Glass surfaces sample recorded content in their own coordinate space. */
@Stable
class LayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    internal val onDraw: ContentDrawScope.() -> Unit
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    // A snapshot write per recording would invalidate sampling draws and re-record this layer.
    // The feedback loop caused 394 draws in 5s on a static settings list without recomposition or layout.
    private var recordingVersion: Int = 0
    private var materialRevision by mutableIntStateOf(0)
    private var pendingMaterialChange: Boolean = false

    // Ordinary recordings advance a draw-local generation. Material changes publish a snapshot
    // revision after recording so retained children sample the new layer.
    override val contentVersion: Int get() = recordingVersion + materialRevision

    internal fun materialChanged() {
        pendingMaterialChange = true
    }

    // NZik: never let a descendant put this RenderNode into its own display list.
    internal var isRecording: Boolean = false
    internal var capturesSubtree: Boolean = false

    /** Called by the recording node after a successful record. */
    internal fun contentRecorded() {
        recordingVersion++
        if (pendingMaterialChange) {
            pendingMaterialChange = false
            materialRevision++
        }
    }

    /** Prevents freezing before there is a capture to replay. */
    internal val hasRecording: Boolean get() = recordingVersion > 0

    private var inverseLayerScope: InverseLayerScope? = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        if (isRecording) return
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return
        val layerCoordinates = layerCoordinates?.takeIf { it.isAttached } ?: return
        // Even a retained child draw that runs outside the parent record must never
        // capture the parent display list. HWUI replays these layers by reference.
        if (capturesSubtree && generateSequence(opticalRecordingCoordinates.get()) { it.parentCoordinates }
                .any { it === layerCoordinates }) return
        withTransform({
            if (layerBlock != null) {
                with(obtainInverseLayerScope()) { inverseTransform(density, layerBlock) }
            }
            val offset =
                try {
                    layerCoordinates.localPositionOf(coordinates)
                } catch (_: Exception) {
                    // Window coordinates are a fallback and may differ when outer layers are transformed.
                    coordinates.positionInWindow() - layerCoordinates.positionInWindow()
                }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    private fun obtainInverseLayerScope(): InverseLayerScope {
        return inverseLayerScope?.apply { reset() }
            ?: InverseLayerScope().also { inverseLayerScope = it }
    }
}
