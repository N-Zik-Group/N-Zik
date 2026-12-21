package app.n_zik.android.playback.utils

import android.content.Context
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Logs an empty result and reports it visibly only for an explicit start. */
internal suspend fun traceEmptyRadioFetch(
    context: Context,
    videoId: String,
    playlistId: String?,
    isExplicit: Boolean,
    source: String,
    reason: String,
) {
    val radioOutcome = when (source) {
        "explicit start" ->
            "radio stays ON; auto-fill can retry on the final track"
        "auto-fill" ->
            "silent fetch (no toast), radio unchanged; auto-fill can retry on the final track"
        else ->
            "silent fetch (no toast), the implicit start stopped the radio first; a retry on the final track needs AutoFill enabled"
    }
    Timber.tag("NZikRadio").e(
        "Radio fetch is empty (videoId=%s, playlistId=%s, source=%s): %s \u2014 queue left intact, %s",
        videoId,
        playlistId,
        source,
        reason,
        radioOutcome
    )
    if (isExplicit) {
        // A5a (offline audit, 2026-10-22): offline -> "No Connection" (a network problem, not
        // a radio fetch problem). Toaster is @MainThread, so the toast hops to the UI dispatcher.
        withContext(NzikDispatchers.UI) {
            if (isRadioFetchNetworkFailure(context)) Toaster.noInternet()
            else Toaster.e(R.string.radio_fetch_empty_queue_preserved_message)
        }
    }
}
