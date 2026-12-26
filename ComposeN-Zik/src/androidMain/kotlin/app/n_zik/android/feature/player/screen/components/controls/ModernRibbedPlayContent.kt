@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.screen.components.controls

import androidx.compose.ui.unit.Dp
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.material.surfaces.playerControlGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceProgressTrackColor
import app.n_zik.android.feature.player.components.controls.PlayerTransportRibbedSurface
import app.n_zik.android.feature.player.components.controls.playerTransportPlayShape
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.design.layout.modifiers.dropShadow

@Composable
internal fun BoxScope.ModernRibbedPlayContent(
    transportGlass: Boolean,
    playFilm: Color,
    transportSettings: GlassSettings,
    playerPlayButtonType: PlayerPlayButtonType,
    rotationAngle: () -> Float,
    isBuffering: Boolean,
    shouldBePlaying: Boolean,
    transportPlate: Color,
    playBackdrop: Color?,
    controlsColorText: Color,
    measurePlayGlyph: Modifier,
) {
    if (transportGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Spacer(Modifier.size(115.dp))
    }
    if (!transportGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S){
        Icon(
            painter = painterResource(R.drawable.a13shape),
            contentDescription = null,
            modifier = Modifier
                .offset(x = (0).dp, y = (0).dp)
                .blur(7.dp)
                .size(115.dp)
                .rotate(rotationAngle()),
            tint = Color.Black.copy(0.75f)
        )
    }
    if (!PlayerTransportRibbedSurface(playFilm,
            Modifier.rotate(rotationAngle()), transportSettings)) Image(
        painter = painterResource(R.drawable.a13shape),
        colorFilter = ColorFilter.tint(playFilm),
        modifier = Modifier
            .rotate(rotationAngle())
            .dropShadow(
                playerTransportPlayShape(playerPlayButtonType),
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Color.Black.copy(0.75f) else Color.Transparent,
                6.dp,
                0.dp,
                0.dp,
                0.dp
            )
            .size(100.dp),
        contentDescription = null,
        contentScale = ContentScale.Fit
    )

    TransportPlayGlyph(
        isBuffering, shouldBePlaying, transportPlate, playBackdrop, measurePlayGlyph,
        size = 30.dp,
        rotationAngle = rotationAngle,
    ) {
        playerControlGlyphColor(controlsColorText, transportPlate, measuredBackdrop = playBackdrop)
    }
}

@Composable
internal fun BoxScope.TransportPlayGlyph(
    isBuffering: Boolean,
    shouldBePlaying: Boolean,
    transportPlate: Color,
    playBackdrop: Color?,
    measurePlayGlyph: Modifier,
    size: Dp,
    rotationAngle: () -> Float,
    glyphColor: @Composable () -> Color,
) {
    if (isBuffering && shouldBePlaying) {
        val arc = if (playBackdrop == null) surfaceGlyphColor(colorPalette().accent, transportPlate)
            else playerControlGlyphColor(colorPalette().accent, transportPlate, measuredBackdrop = playBackdrop)
        val track = if (playBackdrop == null) surfaceGlyphColor(colorPalette().text, transportPlate)
            else playerControlGlyphColor(colorPalette().text, transportPlate, measuredBackdrop = playBackdrop)
        CircularWavyProgressIndicator(
            color = arc,
            trackColor = surfaceProgressTrackColor(arc, track, transportPlate),
            modifier = Modifier
                .align(Alignment.Center)
                .size(size)
                .then(measurePlayGlyph),
            stroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() }),
            trackStroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() })
        )
    } else {
        Image(
            painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
            contentDescription = null,
            colorFilter = ColorFilter.tint(glyphColor()),
            modifier = Modifier
                .rotate(rotationAngle())
                .align(Alignment.Center)
                .size(size)
                .then(measurePlayGlyph)
        )
    }
}
