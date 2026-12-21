package app.n_zik.android.feature.listentogether.session.playback.guest

/** Prevents host actions from adjusting the wrong local track. */
internal fun guestNeedsTrackReconcile(
    actionTrackId: String?,
    localMediaId: String?,
): Boolean {
    val expected = actionTrackId?.takeIf { it.isNotEmpty() } ?: return false
    return localMediaId == null || localMediaId != expected
}
