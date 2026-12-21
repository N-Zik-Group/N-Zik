package app.n_zik.innertube.requests.playback

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture

internal class InnertubeNextExecutionTest : CatalogueRequestFixture() {
    @Test
    fun `WEB_REMIX receives every Next argument`() = runTest {
        Innertube.next("video", "playlist", "occurrence", 2, "params", "continuation")
        val body = requests.single().payload()
        assertEquals("video", body["videoId"]?.jsonPrimitive?.content)
        assertEquals("playlist", body["playlistId"]?.jsonPrimitive?.content)
        assertEquals("occurrence", body["playlistSetVideoId"]?.jsonPrimitive?.content)
        assertEquals("2", body["index"]?.jsonPrimitive?.content)
        assertEquals("params", body["params"]?.jsonPrimitive?.content)
        assertEquals("continuation", body["continuation"]?.jsonPrimitive?.content)
    }

    @Test
    fun `localized Next keeps the country and rejects a disabled browse session`() = runTest {
        val original = Innertube.locale
        Innertube.useLoginForBrowse = true
        respond = {
            Innertube.useLoginForBrowse = false
            "{}"
        }
        assertTrue(runCatching { Innertube.next("video", hl = "fr", setLogin = true) }.isFailure)
        val client = requests.single().payload().getValue("context").jsonObject.getValue("client").jsonObject
        assertEquals(original.gl, client["gl"]?.jsonPrimitive?.content)
        assertEquals("fr", client["hl"]?.jsonPrimitive?.content)
        assertEquals(original, Innertube.locale)
    }
}
