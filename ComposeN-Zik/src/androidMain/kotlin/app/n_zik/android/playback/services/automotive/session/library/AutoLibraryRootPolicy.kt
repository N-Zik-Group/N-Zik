package app.n_zik.android.playback.services.automotive.session.library

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.LibraryParams

internal object AutoLibraryRootPolicy {
    private const val GOOGLE_SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"

    fun useSuggestedRoot(
        packageName: String,
        isSuggested: Boolean,
        isRecent: Boolean,
        isOffline: Boolean,
    ): Boolean {
        if (isSuggested) return true
        if (isRecent || isOffline) return false
        // Observed For You host without suggested hints, not an official Android Auto contract:
        // https://github.com/androidx/media/issues/1731. This selects content, never permissions.
        return packageName == GOOGLE_SEARCH_PACKAGE
    }

    @OptIn(UnstableApi::class)
    fun responseParams(params: LibraryParams?, suggested: Boolean): LibraryParams? {
        // Media3 publishes these response flags as legacy BrowserRoot extras.
        return if (suggested && params?.isSuggested != true) {
            LibraryParams.Builder()
                .setSuggested(true)
                .setRecent(params?.isRecent == true)
                .setOffline(params?.isOffline == true)
                .setExtras(Bundle(params?.extras ?: Bundle.EMPTY))
                .build()
        } else params
    }
}
