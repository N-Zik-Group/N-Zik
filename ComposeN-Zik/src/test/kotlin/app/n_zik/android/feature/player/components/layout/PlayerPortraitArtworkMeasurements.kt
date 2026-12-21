package app.n_zik.android.feature.player.components.layout

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.test.junit4.ComposeContentTestRule

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class)
internal class PlayerPortraitArtworkMeasurements(
    private val compose: ComposeContentTestRule,
) {

    fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    fun paintedCoverSize(tag: String = "real.thumbnail"): Pair<Int, Int> {
        val pixels = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        fun red(x: Int, y: Int) = pixels[x, y].let { it.red > .9f && it.green < .1f && it.blue < .1f }
        return (0 until pixels.width).count { red(it, pixels.height / 2) } to
            (0 until pixels.height).count { red(pixels.width / 2, it) }
    }
}
