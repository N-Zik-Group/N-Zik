package app.n_zik.android.listentogether

import app.n_zik.android.R

internal fun dispatchBufferWait(
    payload: BufferWaitPayload,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    eventLog.log(
        LogLevel.DEBUG,
        R.string.listen_together_log_event_waiting_for_buffering,
        eventLog.logDetail(R.string.listen_together_log_detail_waiting_users, payload.waitingFor.size),
    )
    emitEvent(ListenTogetherEvent.BufferWait(payload.trackId, payload.waitingFor))
}

internal fun dispatchBufferComplete(
    payload: BufferCompletePayload,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    eventLog.log(
        LogLevel.INFO,
        R.string.listen_together_log_event_all_users_buffered,
        eventLog.logDetail(R.string.listen_together_log_detail_track, payload.trackId),
    )
    emitEvent(ListenTogetherEvent.BufferComplete(payload.trackId))
}
