package app.n_zik.android.playback.services.automotive.session.commands

import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

internal fun dispatchAutoPlaybackCommand(
    action: String,
    toggleLike: () -> Unit,
    toggleDownload: () -> Unit,
    toggleShuffle: () -> Unit,
    toggleRepeat: () -> Unit,
    startRadio: () -> Unit,
    actionSearch: () -> Unit,
    toggleDiscover: () -> Unit,
) {
    when (action) {
        AutoSessionConstants.ACTION_TOGGLE_LIKE -> toggleLike()
        AutoSessionConstants.ACTION_TOGGLE_DOWNLOAD -> toggleDownload()
        AutoSessionConstants.ACTION_TOGGLE_SHUFFLE -> toggleShuffle()
        AutoSessionConstants.ACTION_TOGGLE_REPEAT_MODE -> toggleRepeat()
        AutoSessionConstants.ACTION_START_RADIO -> startRadio()
        AutoSessionConstants.ACTION_SEARCH -> actionSearch()
        // Issue #866 (gh-866): discover command button - routed through the service so the
        // central NZikRadio.toggleDiscover() guest guard + radio/auto-fill precheck apply.
        AutoSessionConstants.ACTION_TOGGLE_DISCOVER -> toggleDiscover()
    }
}
