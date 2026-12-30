package app.n_zik.android.playback.services.video

import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.MusicVideoPositionMap
import app.n_zik.innertube.models.endpoints.NavigationEndpoint.Endpoint.Browse
import app.n_zik.innertube.models.endpoints.NavigationEndpoint.Endpoint.Watch
import app.n_zik.innertube.models.endpoints.NavigationEndpoint.Endpoint.Watch.WatchEndpointMusicSupportedConfigs
import app.n_zik.innertube.models.endpoints.NavigationEndpoint.Endpoint.Watch.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig

class PlayerVideoResolverTest {
    @Test
    fun `stale clip lookup discards the response and skips the next fallback`() {
        var current = true
        val album = currentVideoLookup({ current }) {
            current = false
            "prior album"
        }
        assertNull(album)
        assertNull(currentVideoLookup<String>({ current }) { error("Stale search") })
    }

    @Test
    fun `clip admission reads the target marker independently of the allowed audio`() = runTest {
        val audio = video("abcdefghijk", type = "MUSIC_VIDEO_TYPE_ATV").asAlbumTrack()
        val clip = video("abcdefghijl")
        val clean = checkNotNull(selectAlbumVideoCounterpart(audio.key, "The Song", listOf(audio, clip.asAlbumTrack())))
        val flagged = checkNotNull(selectPlayerVideoCounterpart(
            "The Song", listOf("Artist"), emptySet(), 212_000, listOf(clip, clip.copy(explicit = true)),
        ))
        val albumClip = video(clip.key, title = "e:The Song").asAlbumTrack().copy(explicit = true)
        assertEquals(flagged, selectAlbumVideoCounterpart(audio.key, "The Song", listOf(audio, albumClip)))
        assertTrue(clean.isAllowed(true) { null })
        assertFalse(flagged.isAllowed(true) { CommittedExplicitMarker.Unmarked })
        assertTrue(flagged.isAllowed(true) { CommittedExplicitMarker.ManuallyCleared })
        assertFalse(clean.isAllowed(true) { if (it == clip.key) CommittedExplicitMarker.Explicit else null })
        assertTrue(flagged.isAllowed(false) { error("Disabled policy should skip Room") })
    }

    @Test
    @OptIn(ExperimentalSabrApi::class)
    fun `renewal keeps the same clip height and mapped clock and rejects stale or inconsistent results`() = runTest {
        val owner = capturePlaybackTransportSession()
        val id = "abcdefghijk"
        val bootstrap = mockk<SabrBootstrap> {
            every { videoId } returns id
            every { selectedVideoHeight } returns 720
            every { videoVariants } returns emptyList()
        }
        val fresh = mockk<ExtractedStream> {
            every { videoId } returns id
            every { sabrVideoBootstrap } returns bootstrap
            every { videoContentLengthBytes } returns 123L
            every { videoMimeType } returns "video/mp4"
        }
        val map = mockk<MusicVideoPositionMap> { every { mapPosition(1_000L) } returns 3_000L }
        val source = PlayerVideoSource.Sabr(bootstrap, 123L, owner, "video/mp4")
        var marker = CommittedExplicitMarker.ManuallyCleared
        val clip = PlayerVideoStream(PlayerVideoCandidate(id, true), source, 50_000L, map) { target ->
            target.isAllowed(true) { marker }
        }
        var refreshed = false
        val directSource = PlayerVideoSource.Direct(mockk(), emptyMap(), "video/mp4", owner, 720, listOf(720))
        val direct = PlayerVideoStream(PlayerVideoCandidate(id, true), directSource, 50_000L, map) { true }
        val replacement = direct.renew(null, 1080) { requestedId, _, height ->
            assertEquals(id, requestedId)
            assertEquals(720, height)
            fresh
        }
        assertEquals(3_000L, checkNotNull(replacement).positionForAudio(1_000L))
        assertNull(clip.renew(null, 720) { _, _, _ -> error("SABR requires its own renewal signal") })
        val renewed = clip.renew(SabrAttestationRejectedException { refreshed = true }, 0) { videoId, explicit, height ->
            assertTrue(refreshed)
            assertEquals(id, videoId)
            assertTrue(explicit)
            assertEquals(720, height)
            fresh
        }
        assertEquals(3_000L, checkNotNull(renewed).positionForAudio(1_000L))
        assertTrue(renewed.ownsSession())
        marker = CommittedExplicitMarker.Explicit
        assertFalse(renewed.ownsSession())
        var attempted = false
        assertNull(renewed.renew(SabrBootstrapExpiredException(), 720) { _, _, _ ->
            attempted = true
            fresh
        })
        assertFalse(attempted)
        assertNull(renewed.withQuality(720))
        marker = CommittedExplicitMarker.ManuallyCleared
        every { fresh.videoId } returns "abcdefghijl"
        assertNull(clip.renew(SabrBootstrapExpiredException(), 0) { _, _, _ -> fresh })
        every { fresh.videoId } returns id
        every { bootstrap.selectedVideoHeight } returns 360
        assertNull(clip.renew(SabrBootstrapExpiredException(), 0) { _, _, _ -> fresh })

        val stale = owner.copy(accountGeneration = owner.accountGeneration - 1)
        val old = PlayerVideoSource.Sabr(bootstrap, 123L, stale, "video/mp4")
        val failure = SabrAttestationRejectedException { error("Stale attestation") }
        assertNull(PlayerVideoStream(PlayerVideoCandidate(id, true), old, null).renew(failure, 0) { _, _, _ -> error("Stale request") })
    }

    @Test
    @OptIn(ExperimentalSabrApi::class)
    fun `a profile generation change during extraction invalidates the response despite a frozen process owner`() = runTest {
        val profile = ProfileStorageIdentity("profile", "first")
        var active = profile
        val owner = capturePlaybackTransportSession()
        val bootstrap = mockk<SabrBootstrap> {
            every { videoId } returns "abcdefghijk"
            every { selectedVideoHeight } returns 720
            every { videoVariants } returns emptyList()
        }
        val fresh = mockk<ExtractedStream> {
            every { videoId } returns "abcdefghijk"
            every { sabrVideoBootstrap } returns bootstrap
            every { videoContentLengthBytes } returns 123L
            every { videoMimeType } returns "video/mp4"
        }
        mockkStatic(::boundProcessStorageIdentity)
        mockkStatic(::appContext)
        try {
            every { appContext() } returns mockk()
            every { boundProcessStorageIdentity() } returns profile
            every { isCurrentProcessStorageProfile(any(), profile) } answers { active == profile }
            val source = PlayerVideoSource.Sabr(bootstrap, 123L, owner, "video/mp4")
            val clip = PlayerVideoStream(PlayerVideoCandidate("abcdefghijk", true), source, null) { true }
            assertTrue(clip.ownsSession())
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val result = async {
                clip.renew(SabrBootstrapExpiredException(), 720) { _, _, _ ->
                    started.complete(Unit)
                    resume.await()
                    fresh
                }
            }
            started.await()
            active = profile.copy(generation = "second")
            resume.complete(Unit)
            assertNull(result.await())
            assertTrue(!clip.ownsSession())
        } finally {
            unmockkStatic(::appContext)
            unmockkStatic(::boundProcessStorageIdentity)
        }
    }

    @Test
    fun selectsUniqueOfficialClipWithMatchingMetadata() {
        val official = video("abcdefghijk", title = "Artist - The Song (Official Music Video)")
        val results = listOf(
            video("abcdefghijl", type = "MUSIC_VIDEO_TYPE_UGC"),
            video("abcdefghijm", title = "The Song (Live)"),
            video("abcdefghijn", artist = "Another Artist"),
            video("abcdefghijo", duration = "4:26"),
            official,
            official,
        )

        assertEquals("abcdefghijk", selectPlayerVideoCounterpart("the song", listOf("artist"), emptySet(), 212_000, results)?.videoId)
    }

    @Test
    fun ignoresAmbiguousMatches() {
        val results = listOf(video("abcdefghijk"), video("abcdefghijl"))

        assertNull(selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 212_000, results))
    }

    @Test
    fun requiresKnownDurations() {
        assertNull(selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 0, listOf(video("abcdefghijk"))))
        assertNull(
            selectPlayerVideoCounterpart(
                "The Song", listOf("Artist"), emptySet(), 212_000, listOf(video("abcdefghijk", duration = null)),
            ),
        )
    }

    @Test
    fun linkedArtistIdentityRejectsAnUnrelatedArtistWithTheSameName() {
        val results = listOf(
            video("abcdefghijk", artistId = "different"),
            video("abcdefghijl", artist = "Localized artist name", artistId = "same"),
        )
        assertEquals(
            "abcdefghijl",
            selectPlayerVideoCounterpart("The Song", listOf("Artist"), setOf("same"), 212_000, results)?.videoId,
        )
    }

    @Test
    fun albumLookupSelectsTheVideoVersionOfTheSourceTrack() {
        val source = video("abcdefghijk", type = "MUSIC_VIDEO_TYPE_ATV").asAlbumTrack()
        val clip = video("abcdefghijl", title = "The Song (Music Video)").asAlbumTrack()
        val otherClip = video("abcdefghijm", title = "Different Song").asAlbumTrack()
        assertEquals(
            "abcdefghijl",
            selectAlbumVideoCounterpart("abcdefghijk", "The Song", listOf(source, clip, otherClip))?.videoId,
        )
        assertNull(selectAlbumVideoCounterpart("abcdefghijk", "The Song", listOf(source)))
        assertNull(selectAlbumVideoCounterpart("abcdefghijk", "The Song", listOf(otherClip)))
        assertEquals(clip.key, selectAlbumVideoCounterpart("abcdefghijk", "The Song", listOf(clip))?.videoId)
    }

    @Test
    fun failedAlbumClipDoesNotMakeAnUnrelatedClipTheSingleTrackRelease() {
        val attempted = video("abcdefghijl").asAlbumTrack()
        val other = video("abcdefghijm", title = "Different Song").asAlbumTrack()

        assertNull(
            selectAlbumVideoCounterpart("abcdefghijk", "The Song", listOf(attempted, other), setOf(attempted.key)),
        )
    }

    @Test
    fun selectsYeshTikvahClipPublishedByItsDistributor() {
        val clip = video(
            "PIPCHjFC9yk",
            title = "[Official Music Video] Benny Friedman - Yesh Tikvah",
            artist = "MostlyMusicVideos",
            duration = "4:28",
            type = "MUSIC_VIDEO_TYPE_UGC",
        )
        assertEquals(
            "PIPCHjFC9yk",
            selectPlayerVideoCounterpart("Yesh Tikvah", listOf("Benny Friedman"), emptySet(), 277_000, listOf(clip))?.videoId,
        )
        assertNull(selectPlayerVideoCounterpart("Yesh Tikvah", listOf("Another Artist"), emptySet(), 277_000, listOf(clip)))
        assertNull(selectPlayerVideoCounterpart("Yesh Tikvah", listOf("Benny Friedman"), emptySet(), 350_000, listOf(clip)))
    }

    @Test
    fun `distributor credits accept only supported artist and title separators`() {
        fun match(title: String): String? {
            val clip = video(
                "abcdefghijk",
                title = "[Official Video] $title",
                artist = "Record Label",
                type = "MUSIC_VIDEO_TYPE_UGC",
            )
            return selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 212_000, listOf(clip))?.videoId
        }

        for (dash in listOf('-', 0x2013.toChar(), 0x2014.toChar())) {
            assertEquals("abcdefghijk", match("Artist $dash The Song"))
            assertNull(match("Artist${dash}The Song"))
        }
        assertEquals("abcdefghijk", match("Artist:The Song"))
        assertNull(match("Artist ${0x2015.toChar()} The Song"))
    }

    @Test
    fun distributorClipsRequireExplicitArtistCreditAndAnUnambiguousMatch() {
        val clip = video("abcdefghijk", title = "[Official Video] Artist - The Song",
            artist = "Record Label", type = "MUSIC_VIDEO_TYPE_UGC")
        val duplicate = video("abcdefghijl", title = "[Official Video] Artist - The Song",
            artist = "Another Label", type = "MUSIC_VIDEO_TYPE_UGC")
        assertNull(selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 212_000, listOf(clip, duplicate)))
        assertNull(selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 212_000,
            listOf(video("abcdefghijk", title = "[Official Video] The Song", artist = "Record Label", type = "MUSIC_VIDEO_TYPE_UGC"))))
        val official = video("abcdefghijm")
        assertEquals("abcdefghijm", selectPlayerVideoCounterpart("The Song", listOf("Artist"), emptySet(), 212_000,
            listOf(clip, official))?.videoId)
    }

    @Test
    fun `only one same channel upload with matching title and duration can replace a missing official clip`() {
        val upload = video("abcdefghijk", type = "MUSIC_VIDEO_TYPE_UGC", artistId = "artist")
        fun match(vararg items: Innertube.VideoItem) =
            selectPlayerVideoCounterpart("The Song", listOf("Artist"), setOf("artist"), 210_000, items.toList())
        assertTrue(match(upload, upload)?.strictChannelMatch == true)
        assertNull(match(upload.copy(durationText = "3:32")))
        assertNull(match(video("abcdefghijl", type = "MUSIC_VIDEO_TYPE_UGC", artistId = "other")))
        assertNull(match(video("abcdefghijl", type = "MUSIC_VIDEO_TYPE_UGC")))
        assertNull(match(video("abcdefghijl", type = "LIVE", artistId = "artist")))
        assertNull(match(video("abcdefghijl", "The Song (Remix)", type = "UGC", artistId = "artist")))
        assertNull(match(upload, video("abcdefghijl", type = "UGC", artistId = "artist")))
        assertEquals("abcdefghijm", match(upload, video("abcdefghijm", artistId = "artist"))?.videoId)
        assertNull(selectPlayerVideoCounterpart(
            "The Song", listOf("Artist"), setOf("artist"), 210_000, listOf(upload), allowChannelMatch = false,
        ))
    }

    private fun video(
        id: String,
        title: String = "The Song",
        artist: String = "Artist",
        duration: String? = "3:30",
        type: String = "MUSIC_VIDEO_TYPE_OMV",
        artistId: String? = null,
    ) = Innertube.VideoItem(
        info = Innertube.Info(
            name = title,
            endpoint = Watch(
                videoId = id,
                watchEndpointMusicSupportedConfigs = WatchEndpointMusicSupportedConfigs(WatchEndpointMusicConfig(type)),
            ),
        ),
        authors = listOf(Innertube.Info(name = artist, endpoint = artistId?.let { Browse(browseId = it) })),
        viewsText = null,
        durationText = duration,
        thumbnail = null,
    )

    private fun Innertube.VideoItem.asAlbumTrack() = Innertube.SongItem(
        info = info,
        authors = authors,
        album = null,
        durationText = durationText,
        thumbnail = thumbnail,
    )
}
