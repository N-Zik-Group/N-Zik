package app.n_zik.android.playback.services.streaming

import java.io.Closeable
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicReference
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import app.n_zik.android.playback.services.audio.sourceBitDepth
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.metadata.withMissingPlaybackFields
import app.n_zik.android.models.Format
import androidx.media3.common.Format as TrackFormat

private val activePlaybackSourceOwner = AtomicReference<ActivePlaybackSourceSessions?>()

internal fun isCurrentPlaybackCacheKey(key: String): Boolean =
    activePlaybackSourceOwner.get()?.protectsDownload(key) == true

/** Selects the primary engine for diagnostics and keeps the outgoing download alive during a fade. */
@UnstableApi
internal class ActivePlaybackSourceSessions {
    private val current = MutableStateFlow<PlaybackSourceSession?>(null)
    val session = current.asStateFlow()
    @Volatile private var fading: PlaybackSourceSession? = null

    fun commit(incoming: PlaybackSourceSession?, outgoing: PlaybackSourceSession? = null) {
        fading = outgoing
        current.value = incoming
        activePlaybackSourceOwner.set(this)
    }

    fun finishFade() { fading = null }

    fun clear() {
        activePlaybackSourceOwner.compareAndSet(this, null)
        current.value = null
        fading = null
    }

    fun protectsDownload(key: String): Boolean =
        current.value?.selected?.value?.downloadCacheKey == key ||
            fading?.selected?.value?.downloadCacheKey == key
}

/** Source state for one ExoPlayer, keyed by Media3's occurrence number within that engine. */
@UnstableApi
internal class PlaybackSourceSession : DefaultAnalyticsCollector(Clock.DEFAULT) {
    private class PeriodSource(val sequence: Long) {
        var info: PlaybackAudioSourceInfo? = null
        var downstreamTrack: TrackFormat? = null
        var decoderTrack: TrackFormat? = null
        var streamingCacheLease: Closeable? = null
    }

    private val creatingPeriod = ThreadLocal<PeriodSource>()
    private val periods = mutableMapOf<Long, PeriodSource>()
    private var selectedSequence: Long? = null
    private var selectedDurationMs: Long? = null
    private val current = MutableStateFlow<PlaybackAudioSourceInfo?>(null)
    val selected = current.asStateFlow()

    init {
        addListener(object : AnalyticsListener {
            override fun onEvents(player: Player, events: AnalyticsListener.Events) {
                val eventTime = generateCurrentPlayerMediaPeriodEventTime()
                val sequence = eventTime.currentMediaPeriodId?.windowSequenceNumber
                    ?.takeUnless { eventTime.currentTimeline.isEmpty || player.playbackState == Player.STATE_IDLE }
                selectPeriod(sequence, if (sequence != null) player.duration else null)
            }

            override fun onDownstreamFormatChanged(eventTime: AnalyticsListener.EventTime, mediaLoadData: MediaLoadData) {
                val track = mediaLoadData.trackFormat ?: return
                if (track.sampleMimeType?.startsWith("audio/") != true) return
                recordTrack(eventTime, track, decoderInput = false)
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: TrackFormat,
                decoderReuseEvaluation: DecoderReuseEvaluation?,
            ) {
                recordTrack(eventTime, format, decoderInput = true)
            }
        })
    }

    fun wrap(factory: MediaSource.Factory): MediaSource.Factory = object : MediaSource.Factory by factory {
        override fun createMediaSource(mediaItem: MediaItem): MediaSource =
            object : WrappingMediaSource(factory.createMediaSource(mediaItem)) {
                private val ownedPeriods = IdentityHashMap<MediaPeriod, PeriodSource>()

                override fun createPeriod(id: MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod {
                    val source = registerPeriod(id.windowSequenceNumber)
                    creatingPeriod.set(source)
                    try {
                        return super.createPeriod(id, allocator, startPositionUs).also { ownedPeriods[it] = source }
                    } catch (failure: Throwable) {
                        releasePublication(source)
                        throw failure
                    } finally {
                        creatingPeriod.remove()
                    }
                }

                override fun releasePeriod(mediaPeriod: MediaPeriod) {
                    try {
                        super.releasePeriod(mediaPeriod)
                    } finally {
                        ownedPeriods.remove(mediaPeriod)?.let(::releasePublication)
                    }
                }
            }
    }

    /** ProgressiveMediaSource creates its reader during createPeriod, before the loader opens it. */
    fun publisherForCreatingPeriod(streamingCache: Cache? = null): (PlaybackAudioSourceInfo) -> Unit =
        creatingPeriod.get()?.let { publisherFor(it, streamingCache) } ?: {}

    fun metadataPublisherForCreatingPeriod(): (PlaybackAudioSourceInfo, Format) -> Unit {
        val source = creatingPeriod.get() ?: return { _, _ -> }
        return { observed, format ->
            synchronized(periods) {
                val current = source.info
                if (periods[source.sequence] === source && current != null &&
                    current.songId == observed.songId && current.type == observed.type &&
                    current.downloadCacheKey == observed.downloadCacheKey &&
                    current.storedRepresentation == observed.storedRepresentation
                ) {
                    source.info = current.copy(format = current.format?.withMissingPlaybackFields(format))
                    if (source.sequence == selectedSequence) publishSelected()
                }
            }
        }
    }

    private fun registerPeriod(sequence: Long): PeriodSource = synchronized(periods) {
        PeriodSource(sequence).also { periods[sequence] = it }
    }

    private fun publisherFor(source: PeriodSource, streamingCache: Cache?): (PlaybackAudioSourceInfo) -> Unit = { info ->
        synchronized(periods) {
            if (periods[source.sequence] === source) {
                val usesStreamingCache = info.type == PlaybackSourceType.Cached ||
                    (info.type == PlaybackSourceType.Stream && info.storedRepresentation != null)
                if (streamingCache != null && usesStreamingCache && source.streamingCacheLease == null) {
                    // The open DataSource already holds the key. Retain it across seeks until the period is released.
                    source.streamingCacheLease = StreamingCacheReaders.acquire(streamingCache, info.songId)
                }
                source.info = info
                if (source.sequence == selectedSequence) publishSelected()
            }
        }
    }

    private fun releasePublication(source: PeriodSource) {
        val lease = synchronized(periods) {
            if (periods[source.sequence] === source) {
                // The playback thread can release the outgoing period before the app thread commits
                // the new sequence. The current snapshot stays readable until that commit.
                periods.remove(source.sequence)
            }
            source.streamingCacheLease.also { source.streamingCacheLease = null }
        }
        lease?.close()
    }

    internal fun selectPeriod(sequence: Long?, durationMs: Long? = null) {
        val duration = durationMs?.takeIf { sequence != null && it > 0 }
        synchronized(periods) {
            if (selectedSequence != sequence || selectedDurationMs != duration) {
                selectedSequence = sequence
                selectedDurationMs = duration
                publishSelected()
            }
        }
    }

    private fun publishSelected() {
        val period = periods[selectedSequence]
        current.value = period?.info?.let { info ->
            val transport = info.streamTransport
            val track = period.decoderTrack ?: period.downstreamTrack
            if (track == null && (transport == PlaybackTransportKind.Hls || transport == PlaybackTransportKind.Sabr)) {
                return@let null
            }
            track?.let {
                val input = period.downstreamTrack ?: it
                info.withMeasuredFormat(it).copy(
                    bitDepth = input.sourceBitDepth(),
                    sourceMime = input.sampleMimeType,
                    localDurationMs = if (info.type == PlaybackSourceType.OnDevice) selectedDurationMs else null,
                )
            } ?: info
        }
    }

    private fun recordTrack(eventTime: AnalyticsListener.EventTime, track: TrackFormat, decoderInput: Boolean) {
        val sequence = eventTime.mediaPeriodId?.windowSequenceNumber ?: return
        synchronized(periods) {
            val period = periods[sequence] ?: return
            if (decoderInput) period.decoderTrack = track else period.downstreamTrack = track
            if (sequence == selectedSequence) publishSelected()
        }
    }
}

internal fun PlaybackAudioSourceInfo.withMeasuredFormat(track: TrackFormat): PlaybackAudioSourceInfo {
    val known = format ?: Format(songId)
    return copy(
        format = known.copy(
            mimeType = known.mimeType ?: if (streamTransport == PlaybackTransportKind.Hls) {
                track.containerMimeType?.takeUnless { it == MimeTypes.APPLICATION_M3U8 } ?: track.sampleMimeType
            } else track.containerMimeType,
            codecs = track.codecs ?: known.codecs ?: track.sampleMimeType?.substringAfter('/'),
            bitrate = track.averageBitrate.takeIf { it > 0 }?.toLong() ?: known.bitrate,
            sampleRate = track.sampleRate.takeIf { it > 0 } ?: known.sampleRate,
            audioChannels = track.channelCount.takeIf { it > 0 } ?: known.audioChannels,
        ),
    )
}
