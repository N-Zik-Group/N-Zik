package app.n_zik.android.feature.player.components.layout

import kotlinx.coroutines.delay

/** Preserves the sheet when the activity unbinds and waits out transient empty queues. */
internal suspend fun resolvePlayerSheetMediaPresence(readPresence: () -> Boolean?): Boolean? {
    val presence = readPresence()
    if (presence != false) return presence

    // Listen Together can briefly clear the current item while replacing its queue.
    delay(400)
    return readPresence()
}

/** Keeps the sheet mounted through dismissal, even when playback has already cleared its media. */
internal fun shouldComposePlayerSheet(mediaPresent: Boolean, isDismissed: Boolean): Boolean =
    mediaPresent || !isDismissed

/** Do not inflate the hidden player on the same frames as a new mini-player.
 * A drag, an explicit action or a restored expanded state must still open it immediately.
 */
internal fun shouldMountFullPlayer(
    alreadyMounted: Boolean,
    atMiniAnchor: Boolean,
    aboveMini: Boolean,
    pendingAction: Boolean,
): Boolean = alreadyMounted || atMiniAnchor || aboveMini || pendingAction
