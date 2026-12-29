package app.n_zik.android.feature.player.components.background

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.shakeSensitivityThemeKey
import app.n_zik.android.design.theme.options.ShakeSensitivityTheme

internal class ShapeConfig(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val baseSpeed: Float,
    val radiusScale: Float,
    val colorIndex: Int,
    val type: Int,
    val rotation: Float,
    val rotSpeed: Float,
    val pulsePhase: Float,
    val isMorph: Boolean
)

@Composable
internal fun M3EShakeEffect(shapes: List<ShapeConfig>, shapesMoving: Boolean, physicsActive: Boolean) {
    val context = LocalContext.current
    DisposableEffect(shapesMoving, physicsActive) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var listener: SensorEventListener? = null

        if (shapesMoving && physicsActive && accelerometer != null) {
            val sensitivity = context.preferences.getEnum(shakeSensitivityThemeKey, ShakeSensitivityTheme.Disabled)
            if (sensitivity != ShakeSensitivityTheme.Disabled) {
                listener = ShapeShakeListener(shapes, sensitivity)
                sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }

        onDispose {
            listener?.let { sensorManager.unregisterListener(it) }
        }
    }
}

private class ShapeShakeListener(
    private val shapes: List<ShapeConfig>,
    private val sensitivity: ShakeSensitivityTheme,
) : SensorEventListener {
    private var lastShakeTime = 0L

    override fun onSensorChanged(event: SensorEvent?) {
        val x = event?.values?.get(0) ?: return
        val gX = x / SensorManager.GRAVITY_EARTH
        if (abs(gX) > sensitivity.thresholdG) {
            val now = System.currentTimeMillis()
            if (now - lastShakeTime > 1000) {
                lastShakeTime = now
                shapes.forEach { shape ->
                    shape.vx += (Random.nextFloat() - 0.5f) * 1.2f
                    shape.vy += (Random.nextFloat() - 0.5f) * 1.2f
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

internal class M3ECollisionGrid(private val shapes: List<ShapeConfig>) {
    private val gridSize = 8
    private val grid = Array(gridSize * gridSize) { mutableListOf<Int>() }

    fun advance(delta: Float) {
        for (cell in grid) cell.clear()
        for (index in shapes.indices) {
            val shape = shapes[index]
            val cellX = m3eCell(shape.x, gridSize)
            val cellY = m3eCell(shape.y, gridSize)
            grid[cellY * gridSize + cellX].add(index)
        }

        // Each shape moves only after it has visited all its higher-index neighbours.
        for (i in shapes.indices) {
            val shape1 = shapes[i]
            val cellX1 = m3eCell(shape1.x, gridSize)
            val cellY1 = m3eCell(shape1.y, gridSize)

            visitNeighbours(i, cellX1, cellY1, delta)
            shape1.advance(delta)
        }
    }

    private fun visitNeighbours(i: Int, cellX1: Int, cellY1: Int, delta: Float) {
        for (dy in -1..1) {
            for (dx in -1..1) {
                val neighborX = cellX1 + dx
                val neighborY = cellY1 + dy
                if (neighborX in 0 until gridSize && neighborY in 0 until gridSize) {
                    for (j in grid[neighborY * gridSize + neighborX]) {
                        if (j > i) collide(shapes[i], shapes[j], delta)
                    }
                }
            }
        }
    }
}

private fun collide(shape1: ShapeConfig, shape2: ShapeConfig, delta: Float) {
    val ddx = shape2.x - shape1.x
    val ddy = shape2.y - shape1.y
    val distSq = ddx * ddx + ddy * ddy
    val minDist = shape1.radiusScale + shape2.radiusScale
    val minDistSq = minDist * minDist

    if (distSq < minDistSq && distSq > 0.0001f) {
        val dist = sqrt(distSq)
        val force = (minDist - dist) * 0.4f
        val fx = ddx / dist * force
        val fy = ddy / dist * force
        shape1.vx -= fx * delta
        shape1.vy -= fy * delta
        shape2.vx += fx * delta
        shape2.vy += fy * delta
    }
}

internal fun m3eCell(coordinate: Float, gridSize: Int): Int =
    (coordinate * gridSize).toInt().coerceIn(0, gridSize - 1)

private fun ShapeConfig.advance(delta: Float) {
    val currentSpeed = sqrt(vx * vx + vy * vy)
    if (currentSpeed > 0.001f) {
        val speedDiff = baseSpeed - currentSpeed
        vx += vx / currentSpeed * speedDiff * delta * 0.3f
        vy += vy / currentSpeed * speedDiff * delta * 0.3f
    }

    val speedSq = vx * vx + vy * vy
    if (speedSq > 4.0f) {
        val scale = 2.0f / sqrt(speedSq)
        vx *= scale
        vy *= scale
    }

    x += vx * delta
    y += vy * delta

    val margin = 0.08f
    val edgeForce = 0.15f
    if (x < margin) { vx += delta * edgeForce }
    if (x > 1f - margin) { vx -= delta * edgeForce }
    if (y < margin) { vy += delta * edgeForce }
    if (y > 1f - margin) { vy -= delta * edgeForce }

    if (x < -0.1f) { x = -0.1f; vx *= -1f }
    if (x > 1.1f) { x = 1.1f; vx *= -1f }
    if (y < -0.1f) { y = -0.1f; vy *= -1f }
    if (y > 1.1f) { y = 1.1f; vy *= -1f }
}
