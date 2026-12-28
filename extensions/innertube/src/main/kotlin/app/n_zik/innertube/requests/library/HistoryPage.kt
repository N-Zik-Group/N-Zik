package app.n_zik.innertube.requests.library

import java.util.concurrent.atomic.AtomicBoolean

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.transport.innertubeResponseJson
import app.n_zik.innertube.utils.InnertubeLogger

/** A channel-bound result. Feedback stays in memory and never enters a playable item. */
class HistoryPage internal constructor(
    val sections: List<HistorySection>,
    val complete: Boolean,
    private val current: () -> Boolean,
    private val remove: suspend (String) -> Unit,
) {
    class HistorySection internal constructor(val title: String, val events: List<Event>)

    class Event internal constructor(val position: Int, val song: Innertube.SongItem, internal val tokens: Set<String>)

    private val sent = AtomicBoolean()
    private val occurrences = sections.flatMap { it.events }.flatMap { it.tokens }.groupingBy { it }.eachCount()
    private val unique = sections.flatMap { it.events }.filter { event ->
        event.tokens.singleOrNull()?.let { occurrences[it] } == 1
    }.toSet()

    /** Missing and ambiguous removal tokens never enable an action. */
    fun canRemove(event: Event) = complete && !sent.get() && event in unique

    /** Requires a refresh even when the response is lost after sending. */
    suspend fun removeConfirmed(event: Event) {
        currentCoroutineContext().ensureActive()
        check(current() && canRemove(event) && sent.compareAndSet(false, true))
        remove(event.tokens.single())
        check(current())
    }
}

private class Branch(val token: String?, val title: String, val leaving: Boolean = false)

// Response shapes cross-checked against Metrolist e6d3deda, YouTubeHistoryParser (GPL-3.0).
internal suspend fun collectHistory(
    current: () -> Boolean,
    remove: suspend (String) -> Unit,
    read: suspend (String?) -> JsonObject,
): HistoryPage {
    val result = HistoryResults()
    val pending = ArrayDeque<Branch>()
    val active = mutableSetOf<String?>()
    val finished = mutableSetOf<String?>()
    pending.addLast(Branch(null, ""))
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        check(current())
        val branch = pending.removeLast()
        if (branch.leaving) {
            active.remove(branch.token)
            finished.add(branch.token)
            continue
        }
        if (branch.token in finished) continue
        if (!active.add(branch.token)) {
            result.complete = false
            continue
        }
        pending.addLast(Branch(branch.token, branch.title, leaving = true))
        val response = try {
            read(branch.token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (branch.token == null || !current()) throw failure
            result.complete = false
            continue
        }
        check(current())
        result.parse(response, branch.title).asReversed().forEach(pending::addLast)
    }
    check(current())
    return HistoryPage(
        result.sections.map { (title, items) -> HistoryPage.HistorySection(title, items.toList()) },
        result.complete, current, remove,
    )
}

private class HistoryResults {
    val sections = linkedMapOf<String, MutableList<HistoryPage.Event>>()
    var complete = true
    private var position = 0

    private fun appendEvent(row: JsonObject, title: String) {
        val renderer = row.obj("musicResponsiveListItemRenderer") ?: row.obj("musicTwoRowItemRenderer") ?: row
        val song = try {
            renderer.song()
        } catch (_: IllegalArgumentException) {
            InnertubeLogger.d("HistoryPage", "Malformed history row")
            null
        }
        if (song == null || song.key.isBlank() || song.title.isNullOrBlank()) {
            if ("musicResponsiveListItemRenderer" in row || "musicTwoRowItemRenderer" in row ||
                "flexColumns" in renderer || "navigationEndpoint" in renderer
            ) complete = false
            return
        }
        sections.getOrPut(title) { mutableListOf() }
            .add(HistoryPage.Event(position++, song, renderer.removalTokens()))
    }

    private fun appendContinuations(item: JsonObject, title: String, branches: MutableList<Branch>) {
        val cursors = item.array("continuations") + listOfNotNull(item["continuationItemRenderer"])
        for (cursor in cursors) {
            val tokens = cursor.objects().flatMap { node ->
                listOfNotNull(
                    node.obj("nextContinuationData")?.text("continuation"),
                    node.obj("continuationCommand")?.text("token"),
                )
            }.distinct().toList()
            if (tokens.isEmpty()) complete = false
            for (token in tokens) branches.add(Branch(token, title))
        }
    }

    private fun appendRows(items: JsonArray, initialTitle: String, branches: MutableList<Branch>) {
        var title = initialTitle
        for (element in items) {
            val row = element as? JsonObject ?: continue
            val shelf = row.obj("musicShelfRenderer")
            if (shelf != null) {
                title = shelf.title() ?: initialTitle
                appendContinuations(shelf, title, branches)
                val contents = shelf["contents"] as? JsonArray
                if (contents == null) complete = false else appendRows(contents, title, branches)
            } else {
                appendContinuations(row, title, branches)
                if ("continuationItemRenderer" !in row) appendEvent(row, title)
            }
        }
    }

    fun parse(response: JsonObject, inherited: String): List<Branch> {
        val branches = mutableListOf<Branch>()
        var recognized = false

        fun section(section: JsonObject, title: String) {
            appendContinuations(section, title, branches)
            val contents = section["contents"] as? JsonArray
            if (contents == null) {
                complete = false
                return
            }
            recognized = true
            appendRows(contents, title, branches)
        }

        response.obj("contents")?.objects()?.mapNotNull { it.obj("sectionListRenderer") }
            ?.forEach { section(it, inherited) }
        response.obj("continuationContents")?.let { continuation ->
            continuation.obj("sectionListContinuation")?.let { section(it, inherited) }
            continuation.obj("musicShelfContinuation")?.let { section(it, it.title() ?: inherited) }
        }
        val commands = listOf("appendContinuationItemsAction", "reloadContinuationItemsCommand", "appendContinuationItemsCommand")
        for (key in listOf("onResponseReceivedActions", "onResponseReceivedCommands", "onResponseReceivedEndpoints")) {
            for (action in response.array(key).filterIsInstance<JsonObject>()) {
                for (command in commands) {
                    val items = action.obj(command)?.get("continuationItems") as? JsonArray ?: continue
                    recognized = true
                    appendRows(items, inherited, branches)
                }
            }
        }
        if (!recognized) complete = false
        return branches
    }
}

private fun JsonElement.objects(): Sequence<JsonObject> = sequence {
    when (val item = this@objects) {
        is JsonObject -> {
            yield(item)
            item.values.forEach { yieldAll(it.objects()) }
        }
        is JsonArray -> item.forEach { yieldAll(it.objects()) }
        else -> Unit
    }
}

private fun JsonObject.obj(key: String) = this[key] as? JsonObject
private fun JsonObject.array(key: String) = (this[key] as? JsonArray).orEmpty()
private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }
    ?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.title(): String? {
    val title = obj("title") ?: obj("header")?.values?.filterIsInstance<JsonObject>()
        ?.firstNotNullOfOrNull { it.obj("title") } ?: return null
    return title.text("simpleText") ?: title.array("runs").filterIsInstance<JsonObject>()
        .joinToString("") { it.text("text").orEmpty() }.takeIf { it.isNotBlank() }
}

private fun JsonObject.removalTokens(): Set<String> {
    val items = obj("menu")?.obj("menuRenderer")?.array("items").orEmpty()
    return items.filterIsInstance<JsonObject>().flatMap { item ->
        listOfNotNull(item.obj("menuServiceItemRenderer"), item.obj("toggleMenuServiceItemRenderer"))
    }.filter { action ->
        (action.obj("icon") ?: action.obj("defaultIcon"))?.text("iconType") == "REMOVE_FROM_HISTORY"
    }.flatMap { action ->
        listOf("serviceEndpoint", "defaultServiceEndpoint", "toggledServiceEndpoint").mapNotNull { name ->
            action.obj(name)?.obj("feedbackEndpoint")?.text("feedbackToken")
        }
    }.toSet()
}

private fun JsonObject.song(): Innertube.SongItem? {
    if ("flexColumns" in this) {
        val row = innertubeResponseJson.decodeFromJsonElement<MusicResponsiveListItemRenderer>(this)
        val song = PlaylistPage.fromMusicResponsiveListItemRenderer(row)
        val watch = row.navigationEndpoint?.watchEndpoint
        val album = row.flexColumns.getOrNull(3)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
        return song.copy(
            info = if (song.key.isBlank() && watch != null) Innertube.Info(song.title, watch) else song.info,
            album = album?.let { Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint) } ?: song.album,
        )
    }
    if ("navigationEndpoint" !in this) return null
    val item = innertubeResponseJson.decodeFromJsonElement<MusicTwoRowItemRenderer>(JsonObject(this - "menu"))
    val watch = item.navigationEndpoint?.watchEndpoint ?: return null
    return Innertube.SongItem(
        info = Innertube.Info(item.title?.text, watch),
        authors = item.subtitle?.runs?.oddElements()?.map { Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint) },
        album = null,
        durationText = null,
        thumbnail = item.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
        explicit = item.subtitleBadges.orEmpty().any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" },
    )
}
