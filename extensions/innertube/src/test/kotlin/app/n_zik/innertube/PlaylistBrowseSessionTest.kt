package app.n_zik.innertube

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlaylistBrowseSessionTest {
    @Test
    fun `active reader stays pinned across account switches and a new reader uses the guest session`() {
        val originalSession = Innertube.youtubeSessionSnapshot()
        val originalBrowseMode = Innertube.useLoginForBrowse
        val firstAccount = YouTubeSession("SAPISID=first", "visitor-A", "channel-A", "2")
        val guest = YouTubeSession(null, null, null, null)

        try {
            Innertube.useLoginForBrowse = false
            Innertube.replaceYouTubeSession(firstAccount)
            val firstGeneration = Innertube.browseSessionGeneration.value
            val firstReader = checkNotNull(Innertube.isolatedPlaylistBrowseSession(firstGeneration))
            try {
                Innertube.replaceYouTubeSession(guest)
                val guestGeneration = Innertube.browseSessionGeneration.value

                assertNull(Innertube.isolatedPlaylistBrowseSession(firstGeneration))
                val pinned = firstReader.sessionSnapshot()
                assertEquals(firstAccount.cookie, pinned.cookie)
                assertEquals(firstAccount.dataSyncId, pinned.dataSyncId)
                assertEquals(firstAccount.authUser, pinned.authUser)
                val guestReader = checkNotNull(Innertube.isolatedPlaylistBrowseSession(guestGeneration))
                try {
                    assertNull(guestReader.sessionSnapshot().cookie)
                } finally {
                    guestReader.close()
                }

                Innertube.replaceYouTubeSession(firstAccount)
                assertNull(Innertube.isolatedPlaylistBrowseSession(firstGeneration))
                val replacementGeneration = Innertube.browseSessionGeneration.value
                Innertube.useLoginForBrowse = true
                assertNull(Innertube.isolatedPlaylistBrowseSession(replacementGeneration))
            } finally {
                firstReader.close()
            }
        } finally {
            Innertube.replaceYouTubeSession(originalSession)
            Innertube.useLoginForBrowse = originalBrowseMode
        }
    }
}
