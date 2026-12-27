package app.n_zik.android.core.coil.request

import coil3.Extras
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import kotlinx.coroutines.CancellationException
import app.n_zik.android.data.settings.MediaVisibility

/** Intercepts before Coil memory/disk lookups, and rejects late results from an earlier profile or mode. */
internal class MediaArtworkInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        if (chain.request.extras[nonMediaImage] == true || chain.request.data is Int) return chain.proceed()
        val visibility = MediaVisibility.current
        if (!visibility.permitsMedia()) throw CancellationException("Media hidden")
        val result = chain.proceed()
        if (!visibility.permitsMedia()) throw CancellationException("Media visibility changed")
        return result
    }

    companion object {
        val nonMediaImage = Extras.Key(false)
    }
}
