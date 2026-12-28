package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReviewDocument
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV1Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV2Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV3Path
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreReviews
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogIndexPath
import app.n_zik.android.core.coroutines.NzikDispatchers

internal const val creatorThemeStoreRepo = "N-Zik-Group/N-Zik-Theme-Store"
internal val creatorThemeStoreHttp = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()

// The caller supplies the login and token already verified by the current OAuth attempt.
internal suspend fun prepareCreatorThemeStoreFork(
    accountId: Long,
    login: String,
    token: String,
    http: OkHttpClient = creatorThemeStoreHttp,
) = withContext(NzikDispatchers.DATA) {
    fun request(path: String, body: JSONObject?, missing: Boolean): String? {
        val request = Request.Builder().url("https://api.github.com/$path")
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer $token")
            .apply { if (body != null) post(body.toString().toRequestBody("application/json".toMediaType())) }
            .build()
        return http.newCall(request).execute().use { response ->
            if (missing && response.code == 404) return@use null
            if (!response.isSuccessful) throw CreatorPublicationHttpError(response.code, "prepare Theme Store fork")
            checkNotNull(response.body).string()
        }
    }
    check(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
    creatorPublicationMutex.withLock {
        ensureCreatorThemeStoreFork(accountId, login, ::request)
    }
}

private suspend fun ensureCreatorThemeStoreFork(
    accountId: Long,
    login: String,
    request: (String, JSONObject?, Boolean) -> String?,
) {
    val fork = "repos/$login/N-Zik-Theme-Store"
    var forkInfo = request(fork, null, true)
    val creatingFork = forkInfo == null
    if (creatingFork) {
        try {
            request("repos/$creatorThemeStoreRepo/forks", JSONObject().put("default_branch_only", true), false)
            forkInfo = request(fork, null, true)
        } catch (error: CreatorPublicationHttpError) {
            if (error.status !in setOf(409, 422)) throw error
            forkInfo = request(fork, null, true)
            if (forkInfo == null && error.status == 422) throw error
        }
    }
    for (attempt in 0 until 14) {
        if (forkInfo != null) break
        delay(2000)
        forkInfo = request(fork, null, true)
    }
    val repository = JSONObject(checkNotNull(forkInfo))
    check(repository.optJSONObject("owner")?.optLong("id") == accountId && accountId > 0)
    check(repository.optJSONObject("parent")?.optString("full_name").equals(creatorThemeStoreRepo, ignoreCase = true))
}

internal data class CreatorSubmission(val number: Int, val title: String, val state: String, val reason: String? = null, val stateDate: String = "")

internal suspend fun creatorSubmissions(
    id: Long,
    login: String,
    publicationToken: String?,
    http: OkHttpClient = creatorThemeStoreHttp,
): List<CreatorSubmission> = withContext(NzikDispatchers.DATA) {
    check(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
    val seenPulls = mutableSetOf<Int>()
    buildList {
        var page = 1
        var hasNext: Boolean
        do {
            currentCoroutineContext().ensureActive()
            val url = "https://api.github.com/repos/$creatorThemeStoreRepo/pulls?state=all&sort=created&direction=desc&per_page=100&base=main&page=$page"
            val list = creatorHistoryRequest(http, url, publicationToken).use {
                check(it.isSuccessful) { "GitHub submission history HTTP ${it.code}" }
                hasNext = it.header("Link").orEmpty().split(',').any { link -> link.contains("rel=\"next\"") }
                JSONArray(checkNotNull(it.body).string())
            }
            for (index in 0 until list.length()) {
                val pull = list.getJSONObject(index)
                if (!seenPulls.add(pull.getInt("number"))) continue
                val submission = creatorSubmission(pull, id) {
                    creatorPullMerged(http, pull.getInt("number"), publicationToken)
                }
                if (submission != null) add(submission)
            }
            page++
        } while (hasNext)
    }
}

private fun creatorSubmission(pull: JSONObject, id: Long, merged: () -> Boolean): CreatorSubmission? {
    if (pull.optJSONObject("user")?.optLong("id") != id) return null
    val labels = pull.optJSONArray("labels") ?: JSONArray()
    val names = (0 until labels.length()).mapNotNull { labels.optJSONObject(it)?.optString("name") }
    val branch = pull.optJSONObject("head")?.optString("ref")
    if (branch != "nzik/creator-profile-$id" && branch?.startsWith("nzik/theme-") != true &&
        branch?.startsWith("nzik/review-") != true && branch?.startsWith("nzik/withdraw-") != true &&
        "new theme" !in names && "theme update" !in names) return null
    val reason = names.singleOrNull { it.startsWith("reason: ") }?.removePrefix("reason: ")
    val state = when {
        pull.optString("state") == "open" -> "open"
        "ban" in names -> "banned"
        "refused" in names -> "refused"
        "merged" in names -> "accepted"
        merged() -> "accepted"
        else -> "closed"
    }
    val timestamp = if (state == "open") pull.optString("updated_at") else pull.optString("closed_at")
    return CreatorSubmission(
        pull.getInt("number"), pull.getString("title"), state,
        reason.takeIf { state == "refused" || state == "banned" }, timestamp,
    )
}

internal suspend fun pendingCreatorSubmissions(
    id: Long,
    numbers: Set<Int>,
    token: String?,
    http: OkHttpClient = creatorThemeStoreHttp,
    onChecked: (Int, CreatorSubmission?) -> Unit = { _, _ -> },
    mayCheck: () -> Boolean = { true },
): List<CreatorSubmission> = withContext(NzikDispatchers.DATA) {
    buildList {
        for (number in numbers) {
            currentCoroutineContext().ensureActive()
            if (!mayCheck()) break
            val result = try {
                val url = "https://api.github.com/repos/$creatorThemeStoreRepo/pulls/$number"
                val pull = creatorHistoryRequest(http, url, token).use {
                    check(it.isSuccessful)
                    JSONObject(checkNotNull(it.body).string())
                }
                currentCoroutineContext().ensureActive()
                val base = pull.getJSONObject("base")
                check(base.getString("ref") == "main")
                check(base.getJSONObject("repo").getString("full_name").equals(creatorThemeStoreRepo, true))
                check(pull.getInt("number") == number && pull.getString("state") in setOf("open", "closed"))
                checkNotNull(creatorSubmission(pull, id) { pull.getBoolean("merged") })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w("Creator decision unavailable (%s)", error.javaClass.simpleName)
                null
            }
            currentCoroutineContext().ensureActive()
            if (!mayCheck()) break
            onChecked(number, result)
            if (result != null) add(result)
        }
    }
}

internal fun creatorPullUrl(number: Int) = "https://github.com/$creatorThemeStoreRepo/pull/$number"

private fun creatorHistoryRequest(http: OkHttpClient, url: String, token: String?): Response {
    val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json")
    if (token == null) return http.newCall(request.build()).execute()
    val response = http.newCall(request.header("Authorization", "Bearer $token").build()).execute()
    if (response.code != 401) return response
    response.close()
    return http.newCall(request.removeHeader("Authorization").build()).execute()
}

private fun creatorPullMerged(http: OkHttpClient, number: Int, token: String?): Boolean =
    creatorHistoryRequest(http, "https://api.github.com/repos/$creatorThemeStoreRepo/pulls/$number", token).use {
        check(it.isSuccessful)
        JSONObject(checkNotNull(it.body).string()).getBoolean("merged")
    }

internal class CreatorPublicationBlocked(val publicMessage: String) : Exception()
internal class CreatorPublicationAccountMismatch : Exception()
internal class CreatorPublicationSessionExpired : Exception()
internal class CreatorPublicationUnchanged : Exception()
internal class CreatorPublicationProfileRequired : Exception()
internal class CreatorPublicationWorkflowPermission : Exception()

private val creatorPublicationMutex = Mutex()
private class CreatorPublicationHttpError(val status: Int, operation: String) :
    IllegalStateException("GitHub HTTP $status during $operation")

internal data class ThemeReviewSubmission(val theme: StoreTheme, val rating: Int, val comment: String)

private class CreatorPublicationDetails(
    val branch: String,
    val title: String,
    val message: String,
    val body: String? = null,
)

private fun publicationDetails(
    id: Long,
    login: String,
    theme: StoreTheme?,
    review: ThemeReviewSubmission?,
    withdrawal: StoreTheme?,
): CreatorPublicationDetails = when {
    withdrawal != null -> {
        val title = "Withdraw theme: ${withdrawal.title}"
        CreatorPublicationDetails(
            branch = "nzik/withdraw-${withdrawal.themeId}",
            title = title,
            message = title,
            body = "The creator requested removal of this theme and all its published revisions from the Theme Store catalog.",
        )
    }
    review != null -> CreatorPublicationDetails(
        branch = "nzik/review-${review.theme.themeId}-${review.theme.revision}-$id",
        title = "Review: ${review.theme.title} · revision ${review.theme.revision}",
        message = "Submit theme review",
        body = "Review submitted from N-Zik for revision ${review.theme.revision}.",
    )
    theme != null -> CreatorPublicationDetails(
        branch = "nzik/theme-${theme.themeId}",
        title = "Theme: ${theme.title}",
        message = "Submit theme ${theme.themeId}",
        body = "Theme submission from N-Zik. Revision ${theme.revision}.",
    )
    else -> CreatorPublicationDetails(
        branch = "nzik/creator-profile-$id",
        title = "Creator profile: @$login",
        message = "Update creator profile for @$login",
    )
}

private fun ThemeReviewSubmission.reviewDocument(
    published: ByteArray?,
    id: Long,
    login: String,
    hasOpenPull: Boolean,
): ByteArray {
    val before = published?.let { parseStoreReviews(it.decodeToString()).comments }.orEmpty()
    val previous = before.firstOrNull { it.author.githubId == id }
    val entry = StoreReview(StoreAuthor(id, login), previous?.kind ?: "community", rating, comment.trim())
    if (entry == previous && !hasOpenPull) throw CreatorPublicationUnchanged()
    val updated = before.filterNot { it.author.githubId == id } + entry
    val source = Json.encodeToString(StoreReviewDocument.serializer(), StoreReviewDocument(1, updated))
    parseStoreReviews(source)
    return (source + "\n").encodeToByteArray()
}

private fun JSONObject.updatedCreatorIndex(id: Long, profile: ByteArray): ByteArray {
    val original = getJSONArray("creators")
    val creators = JSONArray()
    val updatedEntry = JSONObject().put("githubId", id).put("profileSha256", profile.sha256())
    var indexed = false
    for (position in 0 until original.length()) {
        val entry = original.getJSONObject(position)
        if (entry.getLong("githubId") == id) {
            creators.put(updatedEntry)
            indexed = true
        } else {
            creators.put(entry)
        }
    }
    if (!indexed) creators.put(updatedEntry)
    put("creators", creators)
    return toDocumentBytes()
}

internal suspend fun submitCreatorProfile(
    token: String,
    id: Long,
    files: Map<String, ByteArray>,
    theme: StoreTheme? = null,
    review: ThemeReviewSubmission? = null,
    withdrawal: StoreTheme? = null,
    requestClient: OkHttpClient = creatorThemeStoreHttp,
    contributionBlock: suspend (Long) -> String? = ::githubContributionBlock,
): String = withContext(NzikDispatchers.DATA) {
    creatorPublicationMutex.withLock {
        var tokenScopes = emptySet<String>()
        fun api(path: String, body: JSONObject? = null, missing: Boolean = false, patch: Boolean = false): String? {
            val request = Request.Builder().url("https://api.github.com/$path")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
            if (body != null) {
                val payload = body.toString().toRequestBody("application/json".toMediaType())
                if (patch) request.patch(payload) else request.post(payload)
            }
            return requestClient.newCall(request.build()).execute().use {
                if (it.code == 401) throw CreatorPublicationSessionExpired()
                if (path == "user") {
                    tokenScopes = it.header("X-OAuth-Scopes").orEmpty().split(',').map(String::trim).toSet()
                }
                if (body != null && "/git/refs" in path && it.code in setOf(403, 404) &&
                    "public_repo" in tokenScopes && "workflow" !in tokenScopes
                ) {
                    throw CreatorPublicationWorkflowPermission()
                }
                if (missing && it.code == 404) return@use null
                if (!it.isSuccessful) {
                    val operation = path.substringBefore('?').substringAfter("/N-Zik-Theme-Store/", path.substringBefore('?'))
                    throw CreatorPublicationHttpError(it.code, operation)
                }
                checkNotNull(it.body).string()
            }
        }
        fun obj(path: String, body: JSONObject? = null) = JSONObject(checkNotNull(api(path, body)))
        val user = obj("user")
        if (user.getLong("id") != id) throw CreatorPublicationAccountMismatch()
        contributionBlock(id)?.let { throw CreatorPublicationBlocked(it) }
        val login = user.getString("login")
        check(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
        val upstream = "repos/$creatorThemeStoreRepo"
        if (theme != null) {
            val indexContents = obj("$upstream/contents/catalog/creators/index.json?ref=main")
            val index = JSONObject(Base64.decode(indexContents.getString("content"), Base64.DEFAULT).decodeToString())
            check(index.getInt("schemaVersion") == 1)
            val creators = index.getJSONArray("creators")
            if ((0 until creators.length()).none { creators.getJSONObject(it).getLong("githubId") == id }) {
                throw CreatorPublicationProfileRequired()
            }
        }
        require(withdrawal == null || (theme == null && review == null && files.isEmpty()))
        val submittedFiles = if (review == null && withdrawal == null) {
            authenticatedCreatorFiles(files, theme, id, login)
        } else files
        val details = publicationDetails(id, login, theme, review, withdrawal)
        val branch = details.branch
        val head = "$login:$branch"
        fun findOpen(): JSONObject? = JSONArray(checkNotNull(api(
            "$upstream/pulls?state=open&base=main&head=$login%3A${branch.replace("/", "%2F")}"
        ))).optJSONObject(0)
        val existing = findOpen()
        val fork = "repos/$login/N-Zik-Theme-Store"
        ensureCreatorThemeStoreFork(id, login) { path, body, missing -> api(path, body, missing) }
        val latest = obj("$upstream/branches/main").getJSONObject("commit")
        val baseSha = latest.getString("sha")
        // The fork network exposes upstream Git objects even when the fork's main has
        // diverged. Build the submission directly on upstream, leaving the user's main alone.
        val commitPath = "$fork/git/commits/$baseSha"
        var baseAvailable = api(commitPath, missing = true) != null
        for (attempt in 0 until 5) {
            if (baseAvailable) break
            delay(1000)
            baseAvailable = api(commitPath, missing = true) != null
        }
        check(baseAvailable) {
            "The current Theme Store commit is not yet available in the fork"
        }
        fun readContents(path: String, optional: Boolean = false): ByteArray? =
            api("$upstream/contents/$path?ref=$baseSha", missing = optional)?.let {
                Base64.decode(JSONObject(it).getString("content"), Base64.DEFAULT)
            }

        fun readDocument(path: String, optional: Boolean = false): JSONObject? =
            readContents(path, optional)?.let { JSONObject(it.decodeToString()) }

        val profilePath = "catalog/creators/$id/profile.json"
        val published = if (theme == null && review == null && withdrawal == null) {
            readDocument(profilePath, optional = true)
        } else null
        val body = details.body
            ?: creatorProfilePullBody(published, JSONObject(submittedFiles.getValue(profilePath).decodeToString()))
            ?: if (existing == null) throw CreatorPublicationUnchanged()
            else "## Creator profile update\n\nThe profile fields match the currently published version."

        fun verifyPublishedTheme(entry: JSONObject, themeId: String) {
            val revision = entry.getInt("revision")
            val bytes = checkNotNull(readContents("catalog/themes/$themeId/$revision/manifest.json"))
            check(bytes.sha256() == entry.getString("manifestSha256"))
            val manifest = JSONObject(bytes.decodeToString())
            check(manifest.getString("themeId") == themeId && manifest.getInt("revision") == revision)
            if (manifest.getJSONObject("author").getLong("githubId") != id) {
                throw CreatorPublicationAccountMismatch()
            }
        }

        val contributionFiles = if (withdrawal != null) {
            val changes = buildMap {
                for (path in listOf(ThemeCatalogV1Path, ThemeCatalogV2Path, ThemeCatalogV3Path)) {
                    val index = readDocument(path, optional = path != ThemeCatalogV1Path) ?: continue
                    val entry = index.themeEntry(withdrawal.themeId) ?: continue
                    verifyPublishedTheme(entry, withdrawal.themeId)
                    index.put("themes", index.themesWithout(withdrawal.themeId))
                    put(path, index.toDocumentBytes())
                }
            }
            if (changes.isEmpty()) throw CreatorPublicationUnchanged()
            changes
        } else if (review != null) {
            val manifestPath = review.theme.directory + "manifest.json"
            obj("$upstream/contents/$manifestPath?ref=$baseSha")
            val path = review.theme.directory + "reviews.json"
            val publishedReviews = readContents(path, optional = true)
            mapOf(path to review.reviewDocument(publishedReviews, id, login, hasOpenPull = existing != null))
        } else if (theme != null) {
            val path = themeCatalogIndexPath(theme.schemaVersion)
            val indexes = listOf(ThemeCatalogV1Path, ThemeCatalogV2Path, ThemeCatalogV3Path).associateWith { indexPath ->
                readDocument(indexPath, optional = indexPath != ThemeCatalogV1Path && indexPath != path)
            }
            val index = checkNotNull(indexes[path])
            val priorRevisions = indexes.values.mapNotNull { it?.themeEntry(theme.themeId) }
            val previous = priorRevisions.maxByOrNull { it.getInt("revision") }
            check(theme.revision == (previous?.getInt("revision") ?: 0) + 1)
            priorRevisions.distinctBy { it.getInt("revision") to it.getString("manifestSha256") }
                .forEach { verifyPublishedTheme(it, theme.themeId) }
            val updatedEntry = JSONObject().put("themeId", theme.themeId).put("revision", theme.revision)
                .put("manifestSha256", submittedFiles.getValue(theme.directory + "manifest.json").sha256())
            index.put("themes", index.themesWithout(theme.themeId).put(updatedEntry))
            submittedFiles + (path to index.toDocumentBytes())
        } else {
            val path = "catalog/creators/index.json"
            val index = checkNotNull(readDocument(path))
            submittedFiles + (path to index.updatedCreatorIndex(id, submittedFiles.getValue(profilePath)))
        }
        // Each submission replaces the generated branch with one commit on current main.
        val baseTree = latest.getJSONObject("commit").getJSONObject("tree").getString("sha")
        val entries = JSONArray()
        for ((path, bytes) in contributionFiles) {
            val blob = obj("$fork/git/blobs", JSONObject().put("encoding", "base64")
                .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP)))
            entries.put(JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", blob.getString("sha")))
        }
        for (path in supersededCreatorAssets(published, id, submittedFiles.keys)) {
            entries.put(JSONObject().put("path", path).put("mode", "100644")
                .put("type", "blob").put("sha", JSONObject.NULL))
        }
        val tree = obj("$fork/git/trees", JSONObject().put("base_tree", baseTree).put("tree", entries)).getString("sha")
        val ref = api("$fork/git/ref/heads/$branch", missing = true)
        if (tree == baseTree && ref == null) throw CreatorPublicationUnchanged()
        val commit = obj("$fork/git/commits", JSONObject().put("message", details.message)
            .put("tree", tree).put("parents", JSONArray().put(baseSha))).getString("sha")
        fun updateGeneratedRef() {
            api("$fork/git/refs/heads/$branch", JSONObject().put("sha", commit).put("force", true), patch = true)
        }
        if (ref != null) {
            updateGeneratedRef()
        } else {
            val newRef = JSONObject().put("ref", "refs/heads/$branch").put("sha", commit)
            try {
                obj("$fork/git/refs", newRef)
            } catch (error: CreatorPublicationHttpError) {
                if (error.status !in setOf(409, 422) || api("$fork/git/ref/heads/$branch", missing = true) == null) throw error
                updateGeneratedRef()
            }
        }
        val title = details.title
        fun updatePull(open: JSONObject): JSONObject = JSONObject(checkNotNull(api(
            "$upstream/pulls/${open.getInt("number")}",
            JSONObject().put("body", body).put("title", title),
            patch = true,
        )))
        val open = findOpen()
        val updated = open?.let(::updatePull)
        val pull = if (updated?.optString("state") == "open") {
            updated
        } else {
            try {
                obj("$upstream/pulls", JSONObject().put("head", head).put("base", "main").put("title", title).put("body", body))
            } catch (error: CreatorPublicationHttpError) {
                if (error.status != 422) throw error
                val raced = findOpen() ?: throw error
                updatePull(raced)
            }
        }
        val number = pull.getInt("number")
        var confirmed = pull
        repeat(3) {
            if (confirmed.optString("state") == "open" &&
                confirmed.optJSONObject("head")?.optString("sha") == commit
            ) return@withLock creatorPullUrl(number)
            if (confirmed.optString("state") == "closed") {
                error("GitHub closed submission #$number before it was confirmed")
            }
            delay(500)
            confirmed = obj("$upstream/pulls/$number")
        }
        check(confirmed.optString("state") == "open" && confirmed.optJSONObject("head")?.optString("sha") == commit) {
            "GitHub did not confirm the submitted commit on open pull request #$number"
        }
        creatorPullUrl(number)
    }
}
