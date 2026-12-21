package app.n_zik.android.playback.radio

import android.net.Uri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable

internal fun NZikRadioTest.stubQueue(queue: MutableList<MediaItem>) {
    every { mockPlayer.mediaItemCount } answers { queue.size }
    every { mockPlayer.getMediaItemAt(any()) } answers { queue[firstArg<Int>()] }
    every { mockPlayer.addMediaItems(any<List<MediaItem>>()) } answers {
        queue.addAll(firstArg())
        Unit
    }
    every { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) } answers {
        queue.subList(firstArg<Int>(), secondArg<Int>()).clear()
        Unit
    }
    every { mockPlayer.moveMediaItem(any<Int>(), any<Int>()) } answers {
        queue.add(secondArg<Int>(), queue.removeAt(firstArg<Int>()))
        Unit
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.setupFetchHarness() {
    nZikRadio.fetchDispatcher = UnconfinedTestDispatcher()

    mockkStatic("app.n_zik.innertube.requests.playback.NextPageKt")
    mockkObject(Database)
    every { Database.asyncTransaction(any(), any()) } just Runs
    coEvery { Database.awaitWriteBatch<Boolean>(any(), any()) } coAnswers {
        secondArg<suspend Database.() -> Boolean>()(Database)
    }
    every { Database.songTable } returns mockk<SongTable>(relaxed = true)
    // `asMediaItem` calls `Uri.parse(...)` and `bundleOf(...)` per song - the returned
    // mocks are only ever stored by the MediaItem/MediaMetadata builders.
    mockkStatic(Uri::class)
    every { Uri.parse(any()) } returns mockk(relaxed = true)
    mockkStatic("androidx.core.os.BundleKt")
    // the vararg signature of `bundleOf` requires the spread syntax
    every { bundleOf(*anyVararg<Pair<String, Any?>>()) } returns mockk(relaxed = true)
}

internal fun NZikRadioTest.modelForcePlayReplacesQueue(queue: MutableList<MediaItem>) {
    every { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) } answers {
        queue.clear()
        queue.add(firstArg())
        Unit
    }
}
