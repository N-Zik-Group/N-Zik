package app.n_zik.android.core.network.client

import android.content.Context
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.innertube.Innertube
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Authenticator
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.net.Proxy
import java.nio.file.Files
import java.util.concurrent.TimeUnit

object NetworkClientFactory {
    private const val PROFILE_CACHE_DIRECTORY = "nzik-profile-network"
    private const val PROFILE_CACHE_BYTES = 100L * 1024 * 1024

    private data class Configuration(
        val proxy: Proxy?,
        val cacheDir: File?,
        val connectTimeout: Long,
        val readTimeout: Long,
        val proxyAuthenticator: Authenticator,
    )

    internal fun profileCacheDirectory(context: Context, profileId: String = getActiveProfile(context)): File =
        (context.externalCacheDir ?: context.cacheDir).resolve("$PROFILE_CACHE_DIRECTORY/$profileId")

    internal fun profileCacheRoots(context: Context): List<File> =
        (listOfNotNull(context.cacheDir, context.externalCacheDir) + context.externalCacheDirs.orEmpty().filterNotNull())
            .map { it.canonicalFile }.distinct()

    internal fun profileCacheDirectory(root: File, profileId: String): File =
        root.resolve("$PROFILE_CACHE_DIRECTORY/$profileId")

    // Existing clients can keep using a previous configuration until their requests finish.
    private val cacheOwners = mutableMapOf<File, Cache>()

    private fun cacheOwner(directory: File): Cache? =
        cacheOwners[directory]?.takeUnless { it.isClosed }
            ?: cacheOwners.entries.firstOrNull { (root, cache) ->
                !cache.isClosed && runCatching { Files.isSameFile(root.toPath(), directory.toPath()) }.getOrDefault(false)
            }?.value

    private var appliedConfiguration: Configuration? = null

    @Volatile
    private var client: OkHttpClient? = null

    @Volatile
    private var ktorClient: HttpClient? = null

    @Volatile
    private var ktorCachelessClient: HttpClient? = null

    fun configure(
        proxy: Proxy?,
        cacheDir: File?,
        connectTimeout: Long = 30L,
        readTimeout: Long = 30L,
        proxyAuthenticator: Authenticator = Authenticator.NONE,
    ) {
        synchronized(this) {
            val requested = Configuration(proxy, cacheDir, connectTimeout, readTimeout, proxyAuthenticator)
            if (appliedConfiguration == requested) return
            // A failed reconfiguration can leave the clients partially updated.
            appliedConfiguration = null

            val currentClient = client
            val cache = cacheDir?.canonicalFile?.let { directory ->
                cacheOwner(directory) ?: Cache(directory, PROFILE_CACHE_BYTES).also { cacheOwners[directory] = it }
            }
            if (currentClient == null) {
                val builder = OkHttpClient.Builder()
                    .connectTimeout(connectTimeout, TimeUnit.SECONDS)
                    .readTimeout(readTimeout, TimeUnit.SECONDS)
                    .proxy(proxy)
                    .proxyAuthenticator(proxyAuthenticator)
                    .addInterceptor(NetworkGate.interceptor)
                client = builder.cache(cache).build()
            } else {
                client = currentClient.newBuilder()
                    .proxy(proxy)
                    .proxyAuthenticator(proxyAuthenticator)
                    .cache(cache)
                    .build()
            }
            // Reset Ktor clients to force reconfiguration with new proxy/settings
            ktorClient = null
            ktorCachelessClient = null
            Innertube.configureTransport(proxy, proxyAuthenticator, client?.cache)
            appliedConfiguration = requested
        }
    }

    internal enum class CacheCleanup { COMPLETED, RETRY, TARGET_CHANGED }

    /** Take the same monitor used by writers in both the application and Innertube. */
    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    internal fun <T> withProfileCacheOwner(directory: File, action: (Cache?) -> T): T? = synchronized(this) {
        if (directory.canonicalFile != directory) return@synchronized null
        val cache = cacheOwner(directory)
        // Creation also takes the factory lock, so an unopened location remains closed here.
        if (cache == null) return@synchronized action(null)
        val disk = cache.cache
        synchronized(disk) { action(cache) }
    }

    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    internal fun clearBoundProfileCache(
        directory: File,
        keys: Set<String>,
        verify: () -> Boolean,
        removeOrphan: (String) -> Unit,
        hasPayload: () -> Boolean,
    ): CacheCleanup = withProfileCacheOwner(directory) { cache ->
        if (!verify()) return@withProfileCacheOwner CacheCleanup.TARGET_CHANGED
        val disk = cache?.cache
        // OkHttp detaches the selected editors or defers removal until their handles close.
        // Missing entries can already have been evicted, and new keys are outside this selection.
        keys.forEach { key ->
            if (disk?.remove(key) != true) removeOrphan(key)
        }
        if (hasPayload()) CacheCleanup.RETRY else CacheCleanup.COMPLETED
    } ?: CacheCleanup.RETRY

    private fun buildDefaultClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30L, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .addInterceptor(NetworkGate.interceptor)
            .build()
    }

    fun getClient(): OkHttpClient {
        return client ?: synchronized(this) {
            client ?: buildDefaultClient().also { client = it }
        }
    }

    fun getCachelessClient(): OkHttpClient {
        return getClient().newBuilder()
            .cache(null)
            .build()
    }

    fun getClientWithTimeout(connect: Long, read: Long): OkHttpClient {
        return getClient().newBuilder()
            .connectTimeout(connect, TimeUnit.SECONDS)
            .readTimeout(read, TimeUnit.SECONDS)
            .build()
    }

    fun getTranslatorClient(): OkHttpClient {
        return getClient().newBuilder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    fun getKtorClient(cacheless: Boolean = true): HttpClient {
        return if (cacheless) {
            ktorCachelessClient ?: synchronized(this) {
                ktorCachelessClient ?: HttpClient(OkHttp) {
                    engine {
                        preconfigured = getCachelessClient()
                    }
                }.also { ktorCachelessClient = it }
            }
        } else {
            ktorClient ?: synchronized(this) {
                ktorClient ?: HttpClient(OkHttp) {
                    engine {
                        preconfigured = getClient()
                    }
                }.also { ktorClient = it }
            }
        }
    }
}
