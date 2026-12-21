package app.n_zik.android.integration.discord.settings

import android.content.Context
import app.n_zik.android.core.network.connectivity.isNetworkAvailable
import app.n_zik.android.core.coroutines.NzikDispatchers
import java.io.IOException
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

internal suspend fun validateDiscordToken(
    context: Context,
    token: String,
    tag: String,
    client: () -> OkHttpClient,
): Boolean? = withContext(NzikDispatchers.DATA) {
    if (!context.isNetworkAvailable) return@withContext null
    val request = Request.Builder()
        .url("https://discord.com/api/v9/users/@me")
        .header("Authorization", token)
        .get()
        .build()

    try {
        client().newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> true
                response.code == HTTP_UNAUTHORIZED -> false
                else -> null
            }
        }
    } catch (exception: IOException) {
        Timber.tag(tag).w(exception, "Could not validate Discord token")
        null
    }
}
