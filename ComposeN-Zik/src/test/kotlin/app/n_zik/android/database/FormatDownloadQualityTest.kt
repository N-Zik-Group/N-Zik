package app.n_zik.android.database

import java.security.MessageDigest
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.download.utils.DownloadValidator
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.cacheKey
import app.n_zik.android.download.utils.downloadAttemptCacheKey
import app.n_zik.android.download.utils.encodeDownloadDisplayName
import app.n_zik.android.download.utils.recoverCompletedDownloadFormat
import app.n_zik.android.download.utils.stageReplacement
import app.n_zik.android.download.utils.storeDownloadTechnicalFormat
import app.n_zik.android.download.utils.publishCachedDownloadFormat
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.playback.services.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.saveFormatSafe
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FormatDownloadQualityTest {

    @Rule
    @JvmField
    val temp = TemporaryFolder()

    private lateinit var db: DatabaseInitializer
    private lateinit var formatDao: FormatTable

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        formatDao = db.formatTable
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun insertSong(id: String) = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder(id))
    }

    private fun insertFormat(songId: String, downloadQuality: String?) = runBlocking<Unit> {
        formatDao.upsert(Format(songId = songId, itag = 251, downloadQuality = downloadQuality))
    }

    @Test
    fun `a download tracked with the current setting is compliant`() = runTest {
        insertSong("s1")
        insertFormat("s1", "High")

        assertEquals(emptyList<String>(), formatDao.findNonCompliantSongIds(listOf("s1"), "High"))
        assertEquals(0, formatDao.countNonCompliantDownloaded(listOf("s1"), "High"))
    }

    @Test
    fun `a download tracked with a different setting is non-compliant`() = runTest {
        insertSong("s1")
        insertFormat("s1", "Low")

        assertEquals(listOf("s1"), formatDao.findNonCompliantSongIds(listOf("s1"), "High"))
        assertEquals(1, formatDao.countNonCompliantDownloaded(listOf("s1"), "High"))
    }

    @Test
    fun `a download with a null tracking value is non-compliant`() = runTest {
        insertSong("s1")
        insertFormat("s1", null)

        assertEquals(listOf("s1"), formatDao.findNonCompliantSongIds(listOf("s1"), "High"))
        assertEquals(1, formatDao.countNonCompliantDownloaded(listOf("s1"), "High"))
    }

    @Test
    fun `an auto tracked download is compliant with the auto setting`() = runTest {
        insertSong("s1")
        insertFormat("s1", "Auto")

        assertEquals(emptyList<String>(), formatDao.findNonCompliantSongIds(listOf("s1"), "Auto"))
        assertEquals(0, formatDao.countNonCompliantDownloaded(listOf("s1"), "Auto"))
    }

    @Test
    fun `a mixed batch reports only the non-compliant downloads`() = runTest {
        insertSong("compliant")
        insertSong("different")
        insertSong("nullTracked")
        insertSong("alsoCompliant")
        insertFormat("compliant", "High")
        insertFormat("different", "Low")
        insertFormat("nullTracked", null)
        insertFormat("alsoCompliant", "High")

        val nonCompliant = formatDao.findNonCompliantSongIds(
            listOf("compliant", "different", "nullTracked", "alsoCompliant"), "High"
        )
        assertEquals(setOf("different", "nullTracked"), nonCompliant.toSet())
        assertEquals(2, formatDao.countNonCompliantDownloaded(
            listOf("compliant", "different", "nullTracked", "alsoCompliant"), "High"
        ))
    }

    @Test
    fun `songs without a format row are excluded from the tracked set`() = runTest {
        insertSong("tracked")
        insertSong("untracked")
        insertFormat("tracked", "High")

        assertEquals(listOf("tracked"), formatDao.findSongIdsWithFormat(listOf("tracked", "untracked")))
        assertEquals(emptyList<String>(), formatDao.findNonCompliantSongIds(listOf("untracked"), "High"))
        assertEquals(0, formatDao.countNonCompliantDownloaded(listOf("untracked"), "High"))
    }

    @Test
    fun `startup repairs stale Room fields from a different completed rendition with the same quality`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temp.root, NoOpCacheEvictor(), provider)
        val index = DefaultDownloadIndex(provider)
        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            val stream = Format(songId = "ABXtWqmArUU", itag = 140, mimeType = "audio/mp4",
                contentLength = 21L, bitrate = 111L, lastModified = 987L, downloadQuality = "High",
                playbackUrl = "https://example.test/different-rendition")
            insertSong(stream.songId)
            formatDao.upsert(stream)
            val first = completedAttempt(cache, "ABXtWqmArUV", "251|audio/webm|8|123456789")
            val streamed = completedAttempt(cache, stream.songId, "251|audio/webm|8|123456789", promoted = true)
            val wrongBytes = completedAttempt(cache, "ABXtWqmArUW", "250|audio/webm|9|123456790")
            val digest = MessageDigest.getInstance("SHA-256").digest(ByteArray(8)).toHexString()
            val sabr = completedAttempt(cache, "ABXtWqmArUZ", "251|audio/webm|8|sabr:123456789:$digest")
            val tracked = Format(
                sabr.request.id, itag = 251, mimeType = "audio/webm", contentLength = 8L,
                lastModified = 123456789L, bitrate = 160L, downloadQuality = "High",
                playbackUrl = "https://example.test/same-attempt",
            )
            insertSong(tracked.songId)
            formatDao.upsert(tracked)
            val attempts = listOf(first, streamed, wrongBytes, sabr)
            attempts.forEach { index.putDownload(it) }

            for (download in attempts) {
                val length = checkNotNull(DownloadValidator.validatedDownloadLength(
                    cache, download.request.cacheKey, download.contentLength,
                ))
                recoverCompletedDownloadFormat(cache, index, download, length) { true }
            }

            assertEquals(Format(songId = stream.songId, itag = 251, mimeType = "audio/webm",
                contentLength = 8L, lastModified = 123456789L, downloadQuality = "High"),
                formatDao.findBySongIdDirect(stream.songId))
            assertEquals(Format(songId = first.request.id, itag = 251, mimeType = "audio/webm",
                contentLength = 8L, lastModified = 123456789L, downloadQuality = "High"),
                formatDao.findBySongIdDirect(first.request.id))
            assertEquals(tracked.copy(bitrate = null), formatDao.findBySongIdDirect(tracked.songId))
            assertNull(formatDao.findBySongIdDirect(wrongBytes.request.id))
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
            cache.release()
        }
    }

    @Test
    fun `streaming preserves a present download and updates technical fields after removal`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(temp.root, NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        val id = "ABXtWqmArUY"
        val durable = Format(id, itag = 251, mimeType = "audio/webm", contentLength = 8L, downloadQuality = "High")
        val stream = Format(id, itag = 140, mimeType = "audio/mp4", contentLength = 14L)
        val current = MutableStateFlow(mapOf(id to completedAttempt(cache, id, "251|audio/webm|8|123456789")))
        mockkObject(DatabaseInitializer.Companion, MyDownloadHelper)
        try {
            every { DatabaseInitializer.Instance } returns db
            every { MyDownloadHelper.downloads } returns current
            insertSong(id)
            formatDao.upsert(durable)

            saveFormatSafe(stream, isCurrent = { true })
            assertEquals(durable, formatDao.findBySongIdDirect(id))
            current.value = emptyMap()
            saveFormatSafe(stream, isCurrent = { true })
            assertEquals(stream.copy(downloadQuality = "High"), formatDao.findBySongIdDirect(id))
        } finally {
            unmockkObject(DatabaseInitializer.Companion, MyDownloadHelper)
            cache.release()
        }
    }

    @Test
    fun `completed legacy request saves verified fields without inheriting an unrelated format or quality`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temp.root, NoOpCacheEvictor(), provider)
        val index = DefaultDownloadIndex(provider)
        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            val id = "ABXtWqmArUY"
            val identity = "251|audio/webm|8|123456789"
            val download = completedAttempt(cache, id, identity, quality = null)
            index.putDownload(download)
            val actual = Format(id, itag = 251, mimeType = "audio/webm", contentLength = 8L,
                lastModified = 123456789L, bitrate = 150_000L)
            val differentCopy = actual.copy(bitrate = 99L, loudnessDb = -17f, downloadQuality = "High")
            insertSong(id)
            cache.storeDownloadTechnicalFormat(download.request.cacheKey, identity, actual)

            formatDao.upsert(differentCopy)
            recoverCompletedDownloadFormat(cache, index, download, 8L) { true }
            assertEquals(actual, formatDao.findBySongIdDirect(id))

            formatDao.upsert(differentCopy)
            assertTrue(publishCachedDownloadFormat(cache, download) { true })
            assertEquals(actual, formatDao.findBySongIdDirect(id))
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
            cache.release()
        }
    }

    private fun completedAttempt(
        cache: SimpleCache,
        id: String,
        descriptor: String,
        promoted: Boolean = false,
        quality: DownloadQualityFormat? = DownloadQualityFormat.High,
    ): Download {
        val token = "12345678-1234-1234-1234-123456789abc"
        val initial = DownloadRequest.Builder(id, Uri.parse("https://example.test/$id"))
            .setCustomCacheKey(downloadAttemptCacheKey(id, token))
            .setData(encodeDownloadDisplayName("Track", token, quality))
            .build()
        val request = if (promoted) initial.stageReplacement().copyWithId(id) else initial
        val key = request.cacheKey
        val hole = cache.startReadWrite(key, 0L, 8L)
        try {
            val file = cache.startFile(key, 0L, 8L)
            file.writeBytes(ByteArray(8))
            cache.commitFile(file, 8L)
        } finally {
            cache.releaseHoleSpan(hole)
        }
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, descriptor))
        return Download(request, Download.STATE_COMPLETED, 10L, 20L, 8L,
            Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
    }

    @Test
    fun `a verified cache-only completion publishes both the rendition and pinned quality`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(temp.root, NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            val existing = Format(songId = "streamed", itag = 140, mimeType = "audio/mp4",
                contentLength = 21L, bitrate = 111L, lastModified = 987L, downloadQuality = "Low")
            insertSong(existing.songId)
            formatDao.upsert(existing)
            val reports = listOf(existing.songId, "first-download").map { id ->
                val key = "attempt-$id"
                val request = DownloadRequest.Builder(id, Uri.parse("https://example.test/$id"))
                    .setCustomCacheKey(key)
                    .setData(encodeDownloadDisplayName("Track", quality = DownloadQualityFormat.High))
                    .build()
                val hole = cache.startReadWrite(key, 0L, 8L)
                try {
                    val file = cache.startFile(key, 0L, 8L)
                    file.writeBytes(ByteArray(8))
                    cache.commitFile(file, 8L)
                } finally {
                    cache.releaseHoleSpan(hole)
                }
                cache.applyContentMetadataMutations(key, ContentMetadataMutations()
                    .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|8|123456789"))
                Download(request, Download.STATE_COMPLETED, 0L, 0L, 8L,
                    Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            }
            reports.forEach { publishCachedDownloadFormat(cache, it) { true } }

            val fromCache = Format(songId = "first-download", itag = 251, mimeType = "audio/webm",
                contentLength = 8L, lastModified = 123456789L, downloadQuality = "High")
            assertEquals(fromCache, formatDao.findBySongIdDirect(fromCache.songId))
            assertEquals(fromCache.copy(songId = existing.songId), formatDao.findBySongIdDirect(existing.songId))
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
            cache.release()
        }
    }
}
