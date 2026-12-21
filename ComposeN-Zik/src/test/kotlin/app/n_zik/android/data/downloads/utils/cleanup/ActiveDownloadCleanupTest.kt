package app.n_zik.android.data.downloads.utils.cleanup

import java.io.File

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.validation.DownloadRevalidationFixture
import app.n_zik.android.data.downloads.utils.submission.UNCERTAIN_DOWNLOAD_OWNER
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.streaming.ActivePlaybackSourceSessions
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.SourcePeriodFixture

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ActiveDownloadCleanupTest : DownloadRevalidationFixture() {
    @Test
    fun `indexed marked key respects retirement pins and current or fading playback during cleanup`() {
        val id = "song"
        val key = "attempt-A"
        setupCacheWithSpan(key)
        val rows = listOf(entry(id, key).copy(markedOwner = id))
        fun reserve() = ActiveDownloadCleanup.reserveIndexed(cache, rows)
        fun eligible() = ActiveDownloadCleanup.unchangedEntries(rows, rows, null)
        for (alias in listOf(id, key)) {
            StreamingCacheReaders.pinUntilRetirement(cache, alias).use { assertNull(reserve()) }
            StreamingCacheReaders.acquire(cache, alias).use { assertNull(reserve()) }
        }
        val sources = ActivePlaybackSourceSessions()
        val session = PlaybackSourceSession()
        session.selectPeriod(1)
        SourcePeriodFixture(session, 1).publish(
            PlaybackAudioSourceInfo(id, PlaybackSourceType.Downloaded, Format(id, itag = 251), downloadCacheKey = key),
        )
        requireNotNull(reserve()).use {
            assertTrue(StreamingCacheReaders.isReserved(cache, id))
            assertTrue(StreamingCacheReaders.isReserved(cache, key))
            try {
                sources.commit(session)
                assertTrue(eligible().isEmpty())
                sources.commit(null, session)
                assertTrue(eligible().isEmpty())
                sources.finishFade()
                assertEquals(rows.toSet(), eligible())
            } finally {
                sources.clear()
            }
        }
        assertFalse(StreamingCacheReaders.isReserved(cache, id))
        assertFalse(StreamingCacheReaders.isReserved(cache, key))
    }

    @Test
    fun `confirmed marked copy is removed without touching the failed retry or unmarked spans`() {
        val id = "song"
        val original = setupCacheWithSpan(id)
        val unmarked = commitSpan("unmarked")
        cache.applyContentMetadataMutations(id, ContentMetadataMutations().set(UNCERTAIN_DOWNLOAD_OWNER, id))
        val provider = StandaloneDatabaseProvider(context)
        val retry = entry(id, "retry").request
        DefaultDownloadIndex(provider).putDownload(
            Download(retry, Download.STATE_FAILED, 1L, 2L, 1000L, 0, Download.FAILURE_REASON_UNKNOWN),
        )
        val reopened = DefaultDownloadIndex(provider)
        val root = tempFolder.root.canonicalFile
        val copy = ActiveDownloadCleanup.markedEntries(cache, root, setOf("retry")).single()
        assertTrue(copy.cacheOnly)
        assertEquals(id, copy.request.id)
        assertEquals(original.canonicalFile, copy.spans.single().file)
        assertTrue(ActiveDownloadCleanup.unchangedEntries(listOf(copy), listOf(copy), "queue/song").isEmpty())
        fun remove() = ActiveDownloadCleanup.removeCopy(cache, reopened, root, copy) { true }
        StreamingCacheReaders.pinUntilRetirement(cache, id).use {
            assertEquals(ActiveDownloadCleanup.Outcome.SKIPPED, remove())
        }
        StreamingCacheReaders.acquire(cache, id).use {
            assertEquals(ActiveDownloadCleanup.Outcome.SKIPPED, remove())
        }
        assertTrue(original.exists())
        assertEquals(ActiveDownloadCleanup.Outcome.COMPLETED, remove())
        assertFalse(original.exists())
        assertTrue(unmarked.exists())
        assertEquals("retry", reopened.getDownload(id)?.request?.customCacheKey)
    }

    @Test
    fun `missing row allows confirmed removal only while ownership and bytes remain unchanged`() {
        val key = "attempt"
        val original = setupCacheWithSpan(key)
        val root = tempFolder.root.canonicalFile
        val index = DefaultDownloadIndex(StandaloneDatabaseProvider(context))
        fun mark(id: String) {
            cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(UNCERTAIN_DOWNLOAD_OWNER, id))
        }
        mark("song")
        val copy = ActiveDownloadCleanup.markedEntries(cache, root, emptySet()).single()
        fun remove() = ActiveDownloadCleanup.removeCopy(cache, index, root, copy) { true }
        mark("other")
        assertEquals(ActiveDownloadCleanup.Outcome.SKIPPED, remove())
        mark("song")
        index.putDownload(Download(entry("alias", key).request, Download.STATE_COMPLETED, 1L, 2L, 1000L, 0, 0))
        assertEquals(ActiveDownloadCleanup.Outcome.SKIPPED, remove())
        index.removeDownload("alias")
        original.writeBytes(ByteArray(1000) { 1 })
        assertEquals(ActiveDownloadCleanup.Outcome.SKIPPED, remove())
        assertTrue(original.exists())
        original.writeBytes(ByteArray(1000))
        assertEquals(ActiveDownloadCleanup.Outcome.COMPLETED, remove())
        assertFalse(original.exists())
    }

    @Test
    fun `replacement ids and files changed by a stopping transfer are excluded`() {
        val replaced = entry("replaced")
        val growing = entry("growing")
        val untouched = entry("untouched")
        val current = listOf(replaced.copy(startTime = 2L), growing.copy(spans = listOf(
            ActiveDownloadCleanup.Span(File("new-span"), "new"),
        )), untouched)

        assertEquals(setOf(untouched), ActiveDownloadCleanup.unchangedEntries(
            listOf(replaced, growing, untouched), current, null,
        ))
    }

    @Test
    fun `a new alias and the now playing entry preserve their physical cache keys`() {
        val aliased = entry("aliased", key = "shared")
        val playing = entry("playing", key = "current")
        val untouched = entry("untouched")
        val confirmed = listOf(aliased, playing, untouched)

        assertEquals(setOf(untouched), ActiveDownloadCleanup.unchangedEntries(
            confirmed, confirmed + entry("new", key = "shared"), "current",
        ))
    }

    @Test
    fun `playing a request ID protects other IDs sharing its physical key before a reader opens`() {
        val playing = entry("playing", key = "shared")
        val alias = entry("alias", key = "shared")
        val untouched = entry("untouched")
        val entries = listOf(playing, alias, untouched)
        val owner = ProfileStorageIdentity("default", "legacy")
        val target = ActiveDownloadCleanup.Target(
            ProfileDownloadCommands(owner, owner), File("downloads"), null, entries, "playing",
        )

        assertEquals(listOf(untouched), target.eligibleEntries)
        assertEquals(setOf(untouched), ActiveDownloadCleanup.unchangedEntries(entries, entries, "playing"))
    }

    @Test
    fun `confirmed restart includes the current download and all requests sharing its bytes`() {
        val playing = entry("playing", key = "shared")
        val alias = entry("alias", key = "shared")
        val owner = ProfileStorageIdentity("default", "legacy")
        val entries = listOf(playing, alias)
        val target = ActiveDownloadCleanup.Target(
            ProfileDownloadCommands(owner, owner), File("downloads"), null, entries, "queue/playing",
        )

        assertTrue(target.protects("queue/playing"))
        assertEquals(emptyList<ActiveDownloadCleanup.Entry>(), target.confirmedEntries(includesPlaying = false))
        assertEquals(entries, target.confirmedEntries(includesPlaying = true))
        assertEquals(entries.toSet(), ActiveDownloadCleanup.unchangedEntries(entries, entries, null))
        assertEquals(emptySet<ActiveDownloadCleanup.Entry>(), ActiveDownloadCleanup.unchangedEntries(
            entries, listOf(playing, alias.copy(startTime = 2L)), null,
        ))
    }

    private fun entry(id: String, key: String = id) = ActiveDownloadCleanup.Entry(
        DownloadRequest.Builder(id, Uri.parse("https://example.invalid/$id")).setCustomCacheKey(key).build(),
        1L,
        emptyList(),
    )
}
