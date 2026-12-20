package app.n_zik.android.components.dialog.common.selection

import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toRect
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DefaultDialog
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape

/** HSV color picker on the shared [DefaultDialog] (moved from the legacy tree). */
@Composable
fun DialogColorPicker(
    onDismiss: () -> Unit,
    initialColor: Color,
    onColorSelected: (Color) -> Unit
) {
    val hsv = remember {
        val hsv = floatArrayOf(0f, 0f, 0f)
        AndroidColor.colorToHSV(initialColor.toArgb(), hsv)
        mutableStateOf(
            Triple(hsv[0], hsv[1], hsv[2])
        )
    }
    val backgroundColor = remember(hsv.value) {
        mutableStateOf(Color.hsv(hsv.value.first, hsv.value.second, hsv.value.third, initialColor.alpha))
    }

    DefaultDialog(
            title = stringResource(R.string.common_color_picker_title),
        onDismiss = onDismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(text = stringResource(R.string.common_action_cancel), onClick = onDismiss, danger = true),
                DialogButton(text = stringResource(R.string.common_action_apply), primary = true, onClick = {
                    onColorSelected(backgroundColor.value)
                    onDismiss()
                })
            ))
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            SatValPanel(hue = hsv.value.first, saturation = hsv.value.second, brightness = hsv.value.third) { sat, value ->
                hsv.value = Triple(hsv.value.first, sat, value)
            }

            Spacer(modifier = Modifier.height(32.dp))

            HueBar(selectedHue = hsv.value.first) { hue ->
                hsv.value = Triple(hue, hsv.value.second, hsv.value.third)
            }

            Spacer(modifier = Modifier.height(32.dp))

            ColorPreviewSwatch(backgroundColor.value, Modifier.size(50.dp))


        }
    }
}



@Composable
internal fun ColorPreviewSwatch(color: Color, modifier: Modifier = Modifier) {
    val shape = uiRoundnessShape()
    Box(modifier.background(color, shape).border(1.dp, colorPalette().textSecondary.copy(alpha = 0.3f), shape))
}

@Composable
private fun SatValPanel(
    hue: Float,
    saturation: Float,
    brightness: Float,
    setSatVal: (Float, Float) -> Unit
) {
    val interactionSource = remember {
        MutableInteractionSource()
    }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val onChange by rememberUpdatedState(setSatVal)
    val panelLabel = stringResource(R.string.common_color_picker_sat_val)
    val panelValue = stringResource(
        R.string.common_color_picker_sat_val_state,
        (saturation * 100).roundToInt(),
        (brightness * 100).roundToInt(),
    )
    fun adjust(sat: Float = saturation, value: Float = brightness): Boolean {
        val nextSaturation = sat.coerceIn(0f, 1f)
        val nextBrightness = value.coerceIn(0f, 1f)
        if (nextSaturation == saturation && nextBrightness == brightness) return false
        onChange(nextSaturation, nextBrightness)
        return true
    }
    val increaseSaturation = stringResource(R.string.common_color_picker_increase_saturation)
    val decreaseSaturation = stringResource(R.string.common_color_picker_decrease_saturation)
    val increaseBrightness = stringResource(R.string.common_color_picker_increase_brightness)
    val decreaseBrightness = stringResource(R.string.common_color_picker_decrease_brightness)
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            (interaction as? PressInteraction.Press)?.pressPosition?.let { position ->
                val size = panelSize
                if (size.width > 0 && size.height > 0) {
                    onChange(
                        (position.x / size.width).coerceIn(0f, 1f),
                        (1f - position.y / size.height).coerceIn(0f, 1f),
                    )
                }
            }
        }
    }
    Canvas(
        modifier = Modifier
            .size(300.dp)
            .onSizeChanged { panelSize = it }
            .onKeyEvent { event ->
                event.type == KeyEventType.KeyDown && when (event.key) {
                    Key.DirectionLeft -> adjust(sat = saturation - .05f)
                    Key.DirectionRight -> adjust(sat = saturation + .05f)
                    Key.DirectionDown -> adjust(value = brightness - .05f)
                    Key.DirectionUp -> adjust(value = brightness + .05f)
                    else -> false
                }
            }
            .focusable()
            .clearAndSetSemantics {
                contentDescription = panelLabel
                stateDescription = panelValue
                customActions = listOf(
                    CustomAccessibilityAction(increaseSaturation) { adjust(sat = saturation + .05f) },
                    CustomAccessibilityAction(decreaseSaturation) { adjust(sat = saturation - .05f) },
                    CustomAccessibilityAction(increaseBrightness) { adjust(value = brightness + .05f) },
                    CustomAccessibilityAction(decreaseBrightness) { adjust(value = brightness - .05f) },
                )
            }
            .emitDragGesture(interactionSource)
            .clip(uiRoundnessShape())
    ) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val cornerRadius = 12.dp.toPx()
        val bitmap = Bitmap.createBitmap(size.width.toInt(), size.height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val satValPanel = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        val rgb = AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f))
        val satShader = LinearGradient(
            satValPanel.left, satValPanel.top, satValPanel.right, satValPanel.top,
            -0x1, rgb, Shader.TileMode.CLAMP
        )
        val valShader = LinearGradient(
            satValPanel.left, satValPanel.top, satValPanel.left, satValPanel.bottom,
            -0x1, -0x1000000, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            satValPanel,
            cornerRadius,
            cornerRadius,
            Paint().apply {
                shader = ComposeShader(
                    valShader,
                    satShader,
                    PorterDuff.Mode.MULTIPLY
                )
            }
        )

        drawBitmap(
            bitmap = bitmap,
            panel = satValPanel
        )

        val selection = Offset(saturation * size.width, (1f - brightness) * size.height)
        drawCircle(
            color = Color.White,
            radius = 8.dp.toPx(),
            center = selection,
            style = Stroke(
                width = 2.dp.toPx()
            )
        )
        drawCircle(
            color = Color.White,
            radius = 2.dp.toPx(),
            center = selection,
        )

    }
}

@Composable
private fun Modifier.emitDragGesture(
    interactionSource: MutableInteractionSource
): Modifier = composed {
    val scope = rememberCoroutineScope()
    pointerInput(Unit) {
        detectDragGestures { input, _ ->
            scope.launch {
                interactionSource.emit(PressInteraction.Press(input.position))
            }
        }
    }.clip(uiRoundnessShape()).clickable(interactionSource, null) {
    }
}

@Composable
private fun HueBar(
    selectedHue: Float,
    setColor: (Float) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val onChange by rememberUpdatedState(setColor)
    val hueLabel = stringResource(R.string.common_color_picker_hue)
    val hueValue = stringResource(R.string.common_color_picker_hue_state, selectedHue.roundToInt())
    fun adjustHue(hue: Float): Boolean {
        val nextHue = hue.coerceIn(0f, 360f)
        if (nextHue == selectedHue) return false
        onChange(nextHue)
        return true
    }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            (interaction as? PressInteraction.Press)?.pressPosition?.let { position ->
                if (panelSize.width > 0) onChange((position.x / panelSize.width).coerceIn(0f, 1f) * 360f)
            }
        }
    }
    Canvas(
        modifier = Modifier
            .height(40.dp)
            .width(300.dp)
            .onSizeChanged { panelSize = it }
            .clip(uiRoundnessShape())
            .onKeyEvent { event ->
                event.type == KeyEventType.KeyDown && when (event.key) {
                    Key.DirectionLeft -> adjustHue(selectedHue - 5f)
                    Key.DirectionRight -> adjustHue(selectedHue + 5f)
                    else -> false
                }
            }
            .focusable()
            .clearAndSetSemantics {
                contentDescription = hueLabel
                stateDescription = hueValue
                progressBarRangeInfo = ProgressBarRangeInfo(selectedHue, 0f..360f)
                setProgress { adjustHue(it) }
            }
            .emitDragGesture(interactionSource)
    ) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val bitmap = Bitmap.createBitmap(size.width.toInt(), size.height.toInt(), Bitmap.Config.ARGB_8888)
        val hueCanvas = Canvas(bitmap)
        val huePanel = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        val hueColors = IntArray((huePanel.width()).toInt())
        var hue = 0f
        for (i in hueColors.indices) {
            hueColors[i] = AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f))
            hue += 360f / hueColors.size
        }
        val linePaint = Paint()
        linePaint.strokeWidth = 0F
        for (i in hueColors.indices) {
            linePaint.color = hueColors[i]
            hueCanvas.drawLine(i.toFloat(), 0F, i.toFloat(), huePanel.bottom, linePaint)
        }
        drawBitmap(
            bitmap = bitmap,
            panel = huePanel
        )
        drawCircle(
            Color.White,
            radius = size.height/2,
            center = Offset(selectedHue / 360f * size.width, size.height / 2),
            style = Stroke(
                width = 2.dp.toPx()
            )
        )
    }
}

private fun DrawScope.drawBitmap(
    bitmap: Bitmap,
    panel: RectF
) {
    drawIntoCanvas {
        it.nativeCanvas.drawBitmap(
            bitmap,
            null,
            panel.toRect(),
            null
        )
    }
}
