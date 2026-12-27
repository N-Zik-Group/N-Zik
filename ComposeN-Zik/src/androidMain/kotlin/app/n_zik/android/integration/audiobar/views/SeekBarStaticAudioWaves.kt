package app.n_zik.android.integration.audiobar.views

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.integration.audiobar.waveform.WaveformResult
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.services.cache.hasCompleteStreamingEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.abs
import app.n_zik.android.feature.player.components.timeline.PlayerSeekGlassThumb
import app.n_zik.android.feature.player.components.timeline.PlayerSeekOpticalThumb
import app.n_zik.android.feature.player.components.timeline.playerSeekTrack
import app.n_zik.android.feature.player.components.timeline.playerSeekWaveMarkerHeight
import java.util.Random

@Composable
fun SeekBarStaticAudioWaves(
    modifier: Modifier = Modifier,
    uiMedia: UiMedia?,
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    onPositionChange: (Long) -> Unit,
    onPositionChangeFinished: (() -> Unit)? = null,
    unplayedColor: Color = Color.Unspecified,
    glassThumb: PlayerSeekGlassThumb? = null,
    durationHintMs: Long = 0L,
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    var caches by remember(binder) {
        mutableStateOf(
            listOfNotNull(
                binder?.downloadCache,
                binder?.cache
            )
        )
    }

    LaunchedEffect(binder, context) {
        if (binder?.downloadCache == null) {
            runCatching {
                val helperCache = withContext(NzikDispatchers.DATA) {
                    MyDownloadHelper.getDownloadCache(context)
                }
                caches = listOfNotNull(helperCache, binder?.cache)
            }.onFailure { e ->
                if (e is CancellationException) throw e
                Timber.tag("SeekBarStaticAudioWaves").e(e, "Download cache init failed")
            }
        }
    }
    
    var amplitudes by remember { mutableStateOf<List<Int>?>(null) }

    val currentSongStateDownload by binder?.service?.currentSongStateDownload?.collectAsStateWithLifecycle() 
        ?: mutableStateOf(androidx.media3.exoplayer.offline.Download.STATE_STOPPED)

    val refreshSignal by WaveformExtractor.refreshSignal.collectAsStateWithLifecycle(initialValue = 0L)

    LaunchedEffect(uiMedia?.id, durationHintMs, currentSongStateDownload, refreshSignal, caches, binder) {
        amplitudes = null
        if (uiMedia == null) return@LaunchedEffect
        val result = WaveformExtractor.staticWaveform(
            revisions = binder?.streamingCacheTotals,
            isComplete = {
                withContext(NzikDispatchers.DATA) {
                    try {
                        binder?.cache?.hasCompleteStreamingEntry(uiMedia.id) == true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalStateException) {
                        Timber.tag("SeekBarStaticAudioWaves").d("Streaming cache closed before waveform extraction")
                        false
                    }
                }
            },
        ) {
            WaveformExtractor.getOrExtractWaveform(context, uiMedia.id, caches, durationHintMs = durationHintMs)
        }
        amplitudes = (result as? WaveformResult.Success)?.amplitudes
    }

    val playedColor = colorPalette().accent
    val defaultUnplayedColor = if (unplayedColor != Color.Unspecified) unplayedColor else colorPalette().textSecondary.copy(alpha = 0.3f)

    val displayAmplitudes = amplitudes ?: remember(uiMedia?.id) {
        val seed = uiMedia?.id?.hashCode()?.toLong() ?: System.currentTimeMillis()
        val random = Random(seed)
        
        List(150) { i ->
            val wavePosition = i + 1
            val centerPoint = 150 / 2
            val distanceFromCenterPoint = kotlin.math.abs(centerPoint - wavePosition)
            val percentageToCenterPoint = ((centerPoint - distanceFromCenterPoint).toFloat() / centerPoint)
            
            // Interpolate max height from 10% at edges to 85% at center
            val maxHeightFraction = lerp(
                0.1f,
                0.85f,
                percentageToCenterPoint
            )
            
            val validMaxHeightFraction = if (maxHeightFraction.isNaN()) 0.1f else maxHeightFraction
            
            val amplitude = if (validMaxHeightFraction <= 0.05f) {
                0.05f
            } else {
                0.05f + random.nextFloat() * (validMaxHeightFraction - 0.05f)
            }
            
            // Map fraction to 0-100 amplitude
            (amplitude * 100f).toInt().coerceIn(5, 100)
        }
    }

    if (displayAmplitudes.isNotEmpty()) {
        // Draw static waves
        val progress = glassThumb?.motion?.value
            ?: if (duration > 0) position.toFloat() / duration.toFloat() else 0f
        
        val waveAmplitudeMultiplier by animateFloatAsState(
            targetValue = if (isPlaying) 1f else 0f,
            animationSpec = tween(durationMillis = 300)
        )
        
        val updatedOnPositionChange by rememberUpdatedState(onPositionChange)
        val updatedOnPositionChangeFinished by rememberUpdatedState(onPositionChangeFinished)

        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(30.dp)
                .pointerInput(duration) {
                    detectTapGestures(
                        onPress = { offset ->
                            val newPosition = (offset.x / size.width) * duration
                            updatedOnPositionChange(newPosition.toLong())
                        },
                        onTap = { offset ->
                            val newPosition = (offset.x / size.width) * duration
                            updatedOnPositionChange(newPosition.toLong())
                            updatedOnPositionChangeFinished?.invoke()
                        }
                    )
                }
                .pointerInput(duration) {
                    var dragPosition: Float = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragPosition = offset.x
                            val newPosition = (dragPosition / size.width) * duration
                            updatedOnPositionChange(newPosition.toLong())
                        },
                        onDragEnd = {
                            updatedOnPositionChangeFinished?.invoke()
                        },
                        onHorizontalDrag = { change: PointerInputChange, _ ->
                            change.consume()
                            dragPosition = change.position.x.coerceIn(0f, size.width.toFloat())
                            val newPosition = (dragPosition / size.width) * duration
                            updatedOnPositionChange(newPosition.toLong())
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight().playerSeekTrack(glassThumb)) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                if (canvasWidth <= 0f || canvasHeight <= 0f) return@Canvas
                
                val maxAmp = displayAmplitudes.maxOrNull()?.toFloat()?.coerceAtLeast(1f) ?: 1f
                
                val barCount = 150 // We draw 150 bars across the width
                val barWidth = canvasWidth / (barCount * 1.5f) // Leave space between bars
                val spacing = (canvasWidth - (barWidth * barCount)) / (barCount - 1).coerceAtLeast(1)
                
                // Group the amplitudes into 150 chunks
                val chunkSize = (displayAmplitudes.size.toFloat() / barCount).coerceAtLeast(1f)
                
                for (i in 0 until barCount) {
                    val startIdx = (i * chunkSize).toInt().coerceIn(0, displayAmplitudes.size - 1)
                    val endIdx = ((i + 1) * chunkSize).toInt().coerceIn(0, displayAmplitudes.size)
                    
                    var chunkMax = 0
                    if (startIdx < endIdx) {
                        for (j in startIdx until endIdx) {
                            if (displayAmplitudes[j] > chunkMax) chunkMax = displayAmplitudes[j]
                        }
                    } else {
                        chunkMax = displayAmplitudes[startIdx]
                    }
                    
                    // Normalize chunk amplitude between 0.1 and 1.0
                    val normalizedAmp = (chunkMax / maxAmp).coerceIn(0.1f, 1.0f)
                    val currentAmp = 0.05f + (normalizedAmp - 0.05f) * waveAmplitudeMultiplier
                    val barHeight = canvasHeight * currentAmp
                    
                    val x = i * (barWidth + spacing)
                    val y = (canvasHeight - barHeight) / 2f
                    
                    val isPlayed = (i.toFloat() / barCount) <= progress
                    val barColor = if (isPlayed) playedColor else defaultUnplayedColor
                    
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
                    )
                }
                
                if (!isPlaying) {
                    val thumbWidthPx = 2.dp.toPx()
                    val thumbX = (canvasWidth * progress) - (thumbWidthPx / 2f)
                    val maxThumbX = (canvasWidth - thumbWidthPx).coerceAtLeast(0f)
                    val safeThumbX = thumbX.coerceIn(0f, maxThumbX)
                    val thumbHeight = playerSeekWaveMarkerHeight(canvasHeight.toDp(), glassThumb).toPx()
                    drawRoundRect(
                        color = playedColor,
                        topLeft = Offset(safeThumbX, (canvasHeight - thumbHeight) / 2f),
                        size = Size(thumbWidthPx, thumbHeight),
                        cornerRadius = CornerRadius(thumbWidthPx / 2, thumbWidthPx / 2)
                    )
                }
            }
            PlayerSeekOpticalThumb(glassThumb,
                if (duration > 0) position.toFloat() / duration else 0f)
        }
    }
}
