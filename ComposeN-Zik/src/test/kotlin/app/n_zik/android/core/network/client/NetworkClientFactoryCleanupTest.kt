package app.n_zik.android.core.network.client

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NetworkClientFactoryCleanupTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `cleanup removes confirmed entries with an active writer and preserves unconfirmed keys`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val bytes = "payload".encodeToByteArray()
            exchange.responseHeaders.add("Cache-Control", "public, max-age=60")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val directory = temp.newFolder("network").canonicalFile
        val otherDirectory = temp.newFolder("replacement").canonicalFile
        NetworkClientFactory.configure(null, directory)
        val cache = checkNotNull(NetworkClientFactory.getClient().cache)
        var replacementCache: okhttp3.Cache? = null
        val client = OkHttpClient.Builder().cache(cache).build()
        val oldUrl = "http://127.0.0.1:${server.address.port}/confirmed"
        val newUrl = "http://127.0.0.1:${server.address.port}/new"
        fun urls() = cache.urls().asSequence().toSet()
        fun key(url: String) = url.encodeUtf8().md5().hex()
        fun clear(
            keys: Set<String>,
            confirmedOrphan: java.io.File? = null,
            verify: () -> Boolean = { true },
        ) = NetworkClientFactory.clearBoundProfileCache(directory, keys, verify, removeOrphan = { key ->
            confirmedOrphan?.takeIf { it.name.substringBefore('.') == key }?.let { check(it.delete()) }
        }) {
            directory.list().orEmpty().any { it.substringBefore('.') in keys }
        }
        try {
            client.newCall(Request.Builder().url(oldUrl).build()).execute().use {
                assertEquals("payload", it.body.string())
            }
            assertEquals(setOf(oldUrl), urls())
            client.newCall(Request.Builder().url(newUrl).build()).execute().use {
                assertEquals("payload", it.body.string())
            }
            NetworkClientFactory.configure(null, otherDirectory)
            replacementCache = NetworkClientFactory.getClient().cache
            assertSame(cache, NetworkClientFactory.withProfileCacheOwner(directory) { it })
            val replacement = Request.Builder().url(oldUrl).cacheControl(CacheControl.FORCE_NETWORK).build()
            client.newCall(replacement).execute().use {
                val result = clear(setOf(key(oldUrl)))
                assertTrue(result in setOf(NetworkClientFactory.CacheCleanup.COMPLETED, NetworkClientFactory.CacheCleanup.RETRY))
                assertEquals("payload", it.body.string())
            }
            assertEquals(NetworkClientFactory.CacheCleanup.COMPLETED, clear(setOf(key(oldUrl))))
            assertEquals(setOf(newUrl), urls())
            assertEquals(NetworkClientFactory.CacheCleanup.TARGET_CHANGED, clear(setOf(key(newUrl))) { false })
            assertEquals(setOf(newUrl), urls())
            val orphanKey = "1".repeat(32)
            val orphan = directory.resolve("$orphanKey.0").apply { writeText("unindexed") }
            val unconfirmedFile = directory.resolve("${"2".repeat(32)}.1").apply { writeText("unconfirmed") }
            assertEquals(
                NetworkClientFactory.CacheCleanup.COMPLETED,
                clear(setOf(key(oldUrl), key(newUrl), orphanKey), confirmedOrphan = orphan),
            )
            assertTrue(!orphan.exists() && unconfirmedFile.isFile)
            assertTrue(urls().isEmpty())
            assertSame(replacementCache, NetworkClientFactory.getClient().cache)
            NetworkClientFactory.configure(null, directory)
            assertSame(cache, NetworkClientFactory.getClient().cache)
        } finally {
            NetworkClientFactory.configure(null, null)
            replacementCache?.close()
            cache.close()
            server.stop(0)
        }
    }
}
