@file:JvmName("ListenTogetherManagerKt")
@file:JvmMultifileClass

// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).
// The guestNeedsTrackReconcile predicate rejects null targets before guarded assertions.
package app.n_zik.android.feature.listentogether.session.playback.sync

private const val ACTIVE_PLAYBACK_SYNC_TOLERANCE_MS = 2_000L

internal fun shouldSeekDuringActivePlayback(
    positionDifferenceMs: Long,
    playbackReady: Boolean,
): Boolean = playbackReady && positionDifferenceMs > ACTIVE_PLAYBACK_SYNC_TOLERANCE_MS
