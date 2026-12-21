package app.n_zik.android.playback.services.automotive.session.queue

import android.content.ContextWrapper
import android.os.Binder
import androidx.media3.session.MediaController
import app.n_zik.android.playback.services.automotive.session.artwork.autoQueueLimit
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.preferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf

internal fun AutoRealSessionQueueOwnershipTest.limitsRealControllerAppends() {
    val autoPackage = "com.google.android.projection.gearhead"
    shadowOf(context.packageManager).setPackagesForUid(Binder.getCallingUid(), context.packageName, autoPackage)
    val autoContext = object : ContextWrapper(context) {
        override fun getPackageName(): String = autoPackage
    }
    val firstAuto = await(MediaController.Builder(autoContext, session.token).buildAsync())
    val secondAuto = await(MediaController.Builder(autoContext, session.token).buildAsync())
    try {
        assertEquals(2, session.connectedControllers.count(session::isAutoCompanionController))
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        every { songs.observePlaybackTracks(any()) } returns flowOf(emptyList())
        val original = (0 until 49).map { item("existing-$it") }
        player.setMediaItems(original)
        pumpUntil { firstAuto.mediaItemCount == original.size && secondAuto.mediaItemCount == original.size }
        context.preferences.edit().putString(maxSongsInQueueAndroidAutoKey, "50").commit()
        val additions = browseTree().selectionStore.capture(
            "album/append", listOf("indexed-first", "indexed-second", "tail-first", "tail-second", "phone").map(::item),
        )
        firstAuto.addMediaItems(0, additions.take(2))
        secondAuto.addMediaItems(additions.subList(2, 4))
        pumpUntil { observed.queueChangeControllers.count { it == autoPackage } == 2 && player.mediaItemCount >= 50 }

        assertEquals(50, player.mediaItemCount)
        val bounded = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val originalIds = original.map { it.mediaId }
        val accepted = (bounded - originalIds.toSet()).single()
        when (accepted) {
            "indexed-first" -> assertEquals(listOf(accepted) + originalIds, bounded)
            "tail-first" -> assertEquals(originalIds + accepted, bounded)
            else -> throw AssertionError("Unexpected accepted item: $accepted")
        }

        second.addMediaItem(additions.last())
        pumpUntil { player.mediaItemCount >= 51 }
        assertEquals("phone", player.getMediaItemAt(50).mediaId)
        context.preferences.edit().remove(maxSongsInQueueAndroidAutoKey).commit()
        assertEquals(Int.MAX_VALUE, context.autoQueueLimit())
        firstAuto.addMediaItem(additions.last())
        pumpUntil { player.mediaItemCount >= 52 }
        assertEquals("phone", player.getMediaItemAt(51).mediaId)
    } finally {
        firstAuto.release()
        secondAuto.release()
    }
}
