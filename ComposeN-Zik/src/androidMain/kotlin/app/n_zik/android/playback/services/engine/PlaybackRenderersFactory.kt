package app.n_zik.android.playback.services.engine

import android.content.Context
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor

import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.playback.audio.MuteAudioProcessor
import app.n_zik.android.playback.audio.MuteAudioProcessorChain
import app.n_zik.android.core.configuration.isAtLeastAndroid10
import app.n_zik.android.data.settings.minimumSilenceDurationKey
import app.n_zik.android.data.settings.preferences

@UnstableApi
internal class PlaybackRenderersFactory(private val serviceContext: Context) : DefaultRenderersFactory(serviceContext) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val minimumSilenceDuration = serviceContext.preferences.getLong(
            minimumSilenceDurationKey, 2_000_000L
        ).coerceIn(1000L..2_000_000L)

        // Captured once per sink: the mute predicate runs on the audio thread, per buffer
        val audioOutput = BridgeServerController.audioOutput
        return DefaultAudioSink.Builder(serviceContext.applicationContext)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioOffloadSupportProvider(
                DefaultAudioOffloadSupportProvider(serviceContext.applicationContext)
            )
            .setAudioProcessorChain(
                // PC bridge (contract §8.5): silent while the audio output is the PC, last in
                // the chain; both the main and the crossfade player are built here
                MuteAudioProcessorChain(
                    DefaultAudioProcessorChain(
                        arrayOf(),
                        SilenceSkippingAudioProcessor(
                            /* minimumSilenceDurationUs = */ minimumSilenceDuration,
                            /* silenceRetentionRatio = */ 0.01f,
                            /* maxSilenceToKeepDurationUs = */ minimumSilenceDuration,
                            /* minVolumeToKeepPercentageWhenMuting = */ 0,
                            /* silenceThresholdLevel = */ 256
                        ),
                        SonicAudioProcessor()
                    ),
                    MuteAudioProcessor { audioOutput.value == AudioOutput.PC }
                )
            )
            .build()
            .apply {
                if (isAtLeastAndroid10) setOffloadMode(AudioSink.OFFLOAD_MODE_DISABLED)
            }
    }
}
