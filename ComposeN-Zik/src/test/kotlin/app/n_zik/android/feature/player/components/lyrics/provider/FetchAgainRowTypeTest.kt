package app.n_zik.android.feature.player.components.lyrics.provider

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.player.components.lyrics.fetching.globalLastKaraokeAttemptMediaId
import app.n_zik.android.feature.player.components.lyrics.fetching.globalLastSyncedAttemptMediaId
import app.n_zik.android.feature.player.components.lyrics.fetching.globalLastUnSyncedAttemptMediaId
import app.n_zik.android.feature.player.components.lyrics.fetching.resetGlobalAttemptForType
import app.n_zik.android.feature.lyrics.options.LyricsType

class FetchAgainRowTypeTest {

    @Test
    fun `manual retry resets the selected mode and auto resets all provider attempts`() {
        val previous = listOf(globalLastKaraokeAttemptMediaId, globalLastSyncedAttemptMediaId, globalLastUnSyncedAttemptMediaId)
        try {
            for (mode in LyricsType.entries) {
                globalLastKaraokeAttemptMediaId = "karaoke"
                globalLastSyncedAttemptMediaId = "synced"
                globalLastUnSyncedAttemptMediaId = "unsynced"
                resetGlobalAttemptForType(mode)
                val auto = mode == LyricsType.Auto
                assertEquals("karaoke".takeUnless { auto || mode == LyricsType.Karaoke }, globalLastKaraokeAttemptMediaId)
                assertEquals("synced".takeUnless { auto || mode == LyricsType.Synced }, globalLastSyncedAttemptMediaId)
                assertEquals("unsynced".takeUnless { auto || mode == LyricsType.Unsynced }, globalLastUnSyncedAttemptMediaId)
            }
        } finally {
            globalLastKaraokeAttemptMediaId = previous[0]
            globalLastSyncedAttemptMediaId = previous[1]
            globalLastUnSyncedAttemptMediaId = previous[2]
        }
    }
}
