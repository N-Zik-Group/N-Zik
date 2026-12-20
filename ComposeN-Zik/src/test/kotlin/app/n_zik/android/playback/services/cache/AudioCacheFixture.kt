package app.n_zik.android.playback.services.cache

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.rules.TemporaryFolder

@UnstableApi
abstract class AudioCacheFixture {
    @Rule @JvmField val folder = TemporaryFolder()
    protected val cacheDir by lazy { folder.newFolder() }

    protected fun writeCacheSpan(cache: SimpleCache, key: String, bytes: ByteArray) {
        val length = bytes.size.toLong()
        val hole = cache.startReadWrite(key, 0L, length)
        try {
            val file = cache.startFile(key, 0L, length)
            file.writeBytes(bytes)
            cache.commitFile(file, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }

    protected inline fun withCache(evictor: CacheEvictor = NoOpCacheEvictor(), test: (SimpleCache) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(cacheDir, evictor, StandaloneDatabaseProvider(context))
        try {
            test(cache)
        } finally {
            cache.release()
        }
    }

    companion object {
        const val SONG_ID = "abcdefghijk"
    }
}
