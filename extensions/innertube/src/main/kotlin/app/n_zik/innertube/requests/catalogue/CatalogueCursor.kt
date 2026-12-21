package app.n_zik.innertube.requests.catalogue

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.utils.sha1
import app.n_zik.innertube.requests.clips.items

// Callers already retain completed cursors. Keep only a fixed window of token fingerprints in each cursor.
private const val RECENT_TOKEN_LIMIT = 32

private fun fingerprint(token: String) = sha1(token).take(24)

// Keep the opaque Android cursor stable across retries without retaining credentials or a global token map.
internal class CatalogueCursor(private val search: Boolean) {
    private val browseGeneration = Innertube.browseSessionGeneration.value
    private val searchGeneration = if (search) Innertube.searchSessionGeneration.value else null
    private val sessionGeneration = Innertube.innerTubeX.sessionSnapshot().generation
    private val prefix = "nzik:$browseGeneration:$searchGeneration:$sessionGeneration:"

    fun checkCurrent() {
        if (sessionGeneration != Innertube.innerTubeX.sessionSnapshot().generation ||
            browseGeneration != Innertube.browseSessionGeneration.value ||
            search && searchGeneration != Innertube.searchSessionGeneration.value
        ) throw CancellationException("Catalogue session changed")
    }

    fun decode(value: String): CataloguePosition {
        checkCurrent()
        if (!value.startsWith(prefix)) throw CancellationException("Catalogue cursor expired")
        return Json.decodeFromString<CataloguePosition>(value.removePrefix(prefix)).also { position ->
            check(position.tokens.isNotEmpty() && position.tokens.none(String::isBlank)) { "Invalid catalogue cursor" }
        }
    }

    fun <T : Innertube.Item> page(
        slice: CatalogueSlice<T>,
        previous: CataloguePosition? = null,
    ): Innertube.ItemsPage<T> {
        checkCurrent()
        val flow = previous?.flow ?: slice.flow
        check(slice.flow == null || slice.flow == flow) { "Catalogue flow changed" }
        val recent = previous?.let { (it.recent + fingerprint(it.tokens.first())).takeLast(RECENT_TOKEN_LIMIT) }.orEmpty()
        val pending = (previous?.tokens.orEmpty().drop(1) + slice.tokens).distinct()
            .filterNot { fingerprint(it) in recent }
        val targets = (slice.targets + previous?.targets.orEmpty()).filterKeys { it in pending }
        val cursor = when {
            pending.isNotEmpty() -> prefix + Json.encodeToString(CataloguePosition(pending, flow, recent, targets))
            // Both callers keep the failed cursor for retry when it is returned unchanged.
            previous != null && slice.tokens.isNotEmpty() -> prefix + Json.encodeToString(previous)
            else -> null
        }
        return Innertube.ItemsPage(slice.items, cursor)
    }
}

@Serializable
internal data class CataloguePosition(
    val tokens: List<String>,
    val flow: String?,
    val recent: List<String> = emptyList(),
    val targets: Map<String, String> = emptyMap(),
)

internal data class CatalogueSlice<T : Innertube.Item>(
    val items: List<T>,
    val tokens: List<String>,
    val flow: String? = null,
    val targets: Map<String, String> = emptyMap(),
)
