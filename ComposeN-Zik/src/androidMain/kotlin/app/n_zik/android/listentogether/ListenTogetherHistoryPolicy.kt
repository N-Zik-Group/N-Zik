package app.n_zik.android.listentogether

internal fun recordsListenTogetherHistory(
    isListenTogetherItem: Boolean,
    pauseListenHistory: Boolean,
    listenTogetherHistoryEnabled: Boolean,
): Boolean =
    !pauseListenHistory && (!isListenTogetherItem || listenTogetherHistoryEnabled)

internal fun permitsListenTogetherMetadata(
    isListenTogether: Boolean,
    listenTogetherHistoryEnabled: Boolean,
): Boolean =
    !isListenTogether || listenTogetherHistoryEnabled
