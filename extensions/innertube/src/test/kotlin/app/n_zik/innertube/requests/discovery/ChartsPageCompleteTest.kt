package app.n_zik.innertube.requests.discovery

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.Innertube

internal class ChartsPageCompleteTest : CatalogueRequestFixture() {
    private val artistChart = """
        {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[
          {"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
            {"musicCarouselShelfRenderer":{"contents":[
              {"musicResponsiveListItemRenderer":{
                "navigationEndpoint":{"browseEndpoint":{"browseId":"UCartist"}},
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"}]}}}]
              }}
            ]}}
          ]}}}}
        ]}}}
    """.trimIndent()

    @Test
    fun `country form varies independently of locale for guest and delegated charts`() = runTest {
        respond = { artistChart }
        for (authenticated in listOf(false, true)) {
            Innertube.useLoginForBrowse = authenticated
            requests.clear()
            for (country in listOf("FR", "CA", "")) {
                val chart = Innertube.chartsPageComplete(country).getOrThrow()
                assertEquals("UCartist", chart.artists.orEmpty().single().key)
                val request = requests.last()
                assertEquals(selected.dataSyncId.takeIf { authenticated }, request.header("X-Goog-PageId"))
                val body = request.payload()
                assertEquals("FEmusic_charts", body.getValue("browseId").jsonPrimitive.content)
                assertFalse("params" in body)
                val values = body.getValue("formData").jsonObject.getValue("selectedValues").jsonArray
                assertEquals(country.ifEmpty { "ZZ" }, values.single().jsonPrimitive.content)
                assertEquals(requests.first().payload()["context"], body["context"])
            }
        }
    }

    @Test
    fun `empty charts remain retryable and a stale account cannot publish the result`() = runTest {
        respond = { """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[]}}}""" }
        assertTrue(Innertube.chartsPageComplete().isFailure)
        respond = { artistChart }
        assertTrue(Innertube.chartsPageComplete().isSuccess)
        respond = {
            Innertube.replaceYouTubeSession(selected.copy(delegated = false))
            artistChart
        }
        assertTrue(Innertube.chartsPageComplete().isFailure)
    }
}
