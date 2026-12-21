package app.n_zik.android.playback.services.automotive.models.selection

import java.util.UUID

import androidx.media3.common.MediaItem

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.innertube.Innertube

/** Binds playback to the immutable list that the controller actually browsed. */
class AutoSelectionStore(
    private val profile: () -> String = { getActiveProfile(appContext()) },
    internal val maxEntries: Int = 32,
    private val maxRetainedItems: Int = 50_000,
    private val browseGeneration: () -> Long = { Innertube.browseSessionGeneration.value },
) {
    /** Canonical playback items and the exact selected index. */
    data class Selection(val items: List<MediaItem>, val startIndex: Int, val parentId: String)

    private data class Snapshot(
        val parent: String,
        val items: List<MediaItem>,
        val profile: String,
        val generation: Long?,
        val actionItems: List<MediaItem>,
    )

    internal fun quickPicksGeneration(parentId: String): Long? =
        if (parentId == AutoSessionConstants.ID_QUICK_PICKS) browseGeneration() else null

    private fun Snapshot.current() = profile == activeProfile && generation == quickPicksGeneration(parent)

    private val entries = LinkedHashMap<String, Snapshot>()
    private val publications = ArrayDeque<List<String>>()
    private var activeProfile: String? = null
    private var retainedItemCount = 0L

    init {
        require(maxEntries > 0 && maxRetainedItems > 0)
    }

    /** Retains the complete displayed queue and assigns scoped selection IDs. */
    @Synchronized
    fun capture(
        parentId: String,
        items: List<MediaItem>,
        expectedProfile: String? = null,
        expectedGeneration: Long? = quickPicksGeneration(parentId),
    ): List<MediaItem> = captureSections(parentId, listOf(items), expectedProfile, expectedGeneration)

    /** Evict whole pages so a later Home section cannot invalidate earlier controls on the same page. */
    @Synchronized
    internal fun captureSections(
        parentId: String,
        sections: List<List<MediaItem>>,
        expectedProfile: String?,
        expectedGeneration: Long?,
    ): List<MediaItem> {
        if (sections.isEmpty() || expectedGeneration != quickPicksGeneration(parentId)) return emptyList()
        val capturedProfile = checkProfile()
        if (expectedProfile != null && expectedProfile != capturedProfile) return emptyList()
        val pending = linkedMapOf<String, Snapshot>()
        val rows = sections.flatMap { items ->
            captureRows(parentId, items, capturedProfile, expectedGeneration, pending)
        }
        entries.putAll(pending)
        publications.addLast(pending.keys.toList())
        retainedItemCount += pending.values.sumOf { it.actionItems.size.toLong() }
        while (publications.size > 1 && (entries.size > maxEntries || retainedItemCount > maxRetainedItems)) {
            for (token in publications.removeFirst()) {
                retainedItemCount -= entries.remove(token)?.actionItems?.size ?: 0
            }
        }
        return rows
    }

    private fun captureRows(
        parentId: String,
        items: List<MediaItem>,
        capturedProfile: String,
        expectedGeneration: Long?,
        pending: MutableMap<String, Snapshot>,
    ): List<MediaItem> {
        val playable = items.filter { it.mediaMetadata.isPlayable == true && !AutoMediaIdContract.isQueueAction(it.mediaId) }
        val canonical = playable.map { item ->
            val songId = item.localConfiguration?.customCacheKey ?: item.mediaId.substringAfterLast('/')
            item.buildUpon().setMediaId(songId).setMediaMetadata(
                item.mediaMetadata.buildUpon().setArtworkData(null, null).build()
            ).build()
        }
        val token = UUID.randomUUID().toString()
        val actionItems = if (parentId == AutoSessionConstants.ID_QUICK_PICKS &&
            items.any { it.mediaMetadata.isBrowsable == true }
        ) items.filterNot { AutoMediaIdContract.isQueueAction(it.mediaId) } else canonical
        pending[token] = Snapshot(parentId, canonical, capturedProfile, expectedGeneration, actionItems)
        var index = 0
        return items.map { item ->
            when {
                AutoMediaIdContract.isQueueAction(item.mediaId) && actionItems.isNotEmpty() -> item.buildUpon().setMediaId(
                    AutoMediaIdContract.scopedAction(token, AutoMediaIdContract.isShuffle(item.mediaId))
                ).build()
                item.mediaMetadata.isPlayable == true && !AutoMediaIdContract.isQueueAction(item.mediaId) -> {
                    val occurrence = index++
                    item.buildUpon().setMediaId(
                        AutoMediaIdContract.selection(token, canonical[occurrence].mediaId, occurrence)
                    ).build()
                }
                else -> item
            }
        }
    }

    /** Resolves only a retained selection belonging to the active profile. */
    @Synchronized
    fun resolve(mediaId: String): Selection? {
        checkProfile()
        val id = AutoMediaIdContract.parseSelection(mediaId) ?: return null
        val snapshot = entries[id.token]?.takeIf { it.current() } ?: return null
        if (snapshot.items.getOrNull(id.index)?.mediaId != id.songId) return null
        return Selection(snapshot.items, id.index, snapshot.parent)
    }

    /** Resolves an action against its displayed capture, including after a refresh. */
    @Synchronized
    fun resolveAction(mediaId: String): Selection? {
        checkProfile()
        val id = AutoMediaIdContract.parseScopedAction(mediaId) ?: return null
        val snapshot = entries[id.token]?.takeIf { it.current() } ?: return null
        return Selection(snapshot.actionItems, 0, snapshot.parent)
    }

    /** Prevents a later page from publishing scoped rows after their capture was evicted. */
    @Synchronized
    internal fun retains(items: List<MediaItem>): Boolean {
        checkProfile()
        return items.all { item ->
            val token = AutoMediaIdContract.parseSelection(item.mediaId)?.token
                ?: AutoMediaIdContract.parseScopedAction(item.mediaId)?.token
            token == null || entries[token]?.current() == true
        }
    }

    /** Supplies the newest displayed list for legacy container playback actions. */
    @Synchronized
    fun itemsForParent(parentId: String): List<MediaItem>? {
        checkProfile()
        return entries.values.lastOrNull { it.parent == parentId && it.current() }?.items
    }

    /** Invalidates all selections when their owning session ends. */
    @Synchronized
    fun clear() {
        entries.clear()
        publications.clear()
        retainedItemCount = 0L
        activeProfile = null
    }

    private fun checkProfile(): String {
        val current = profile()
        if (current != activeProfile) {
            entries.clear()
            publications.clear()
            retainedItemCount = 0L
            activeProfile = current
        }
        return current
    }
}
