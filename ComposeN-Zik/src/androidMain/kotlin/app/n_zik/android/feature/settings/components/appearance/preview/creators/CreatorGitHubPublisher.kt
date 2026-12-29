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
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreReviews
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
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
        val api = CreatorPublicationApi(token, requestClient)
        val login = api.verifiedLogin(id, contributionBlock)
        if (theme != null) api.requireProfile(id)
        require(withdrawal == null || (theme == null && review == null && files.isEmpty()))
        val submittedFiles = if (review == null && withdrawal == null) {
            authenticatedCreatorFiles(files, theme, id, login)
        } else files
        val details = publicationDetails(id, login, theme, review, withdrawal)
        val branch = CreatorPublicationBranch(api, login, details)
        val existing = branch.findOpen()
        ensureCreatorThemeStoreFork(id, login) { path, body, missing -> api.request(path, body, missing) }
        val latest = branch.currentBase()
        val catalog = CreatorPublicationCatalog(id, latest.getString("sha")) { path, optional ->
            api.request(path, missing = optional)
        }
        val published = if (theme == null && review == null && withdrawal == null) {
            catalog.readDocument("catalog/creators/$id/profile.json", optional = true)
        } else null
        val body = details.body ?: creatorProfileSubmissionBody(id, published, submittedFiles, existing)
        val changes = catalog.contributionFiles(id, login, theme, review, withdrawal, submittedFiles, existing)
        val commit = branch.commit(latest, changes) { supersededCreatorAssets(published, id, submittedFiles.keys) }
        branch.confirmPull(branch.openPull(body), commit)
    }
}

private fun CreatorPublicationCatalog.contributionFiles(
    id: Long,
    login: String,
    theme: StoreTheme?,
    review: ThemeReviewSubmission?,
    withdrawal: StoreTheme?,
    submittedFiles: Map<String, ByteArray>,
    existing: JSONObject?,
): Map<String, ByteArray> = when {
    withdrawal != null -> withdrawalFiles(withdrawal)
    review != null -> {
        val path = review.theme.directory + "reviews.json"
        val previous = publishedReviews(review.theme)
        mapOf(path to review.reviewDocument(previous, id, login, hasOpenPull = existing != null))
    }
    theme != null -> themeFiles(theme, submittedFiles)
    else -> {
        val profilePath = "catalog/creators/$id/profile.json"
        val path = "catalog/creators/index.json"
        val index = checkNotNull(readDocument(path))
        submittedFiles + (path to index.updatedCreatorIndex(id, submittedFiles.getValue(profilePath)))
    }
}

private class CreatorPublicationApi(private val token: String, private val requestClient: OkHttpClient) {
    private var tokenScopes = emptySet<String>()
    private val upstream = "repos/$creatorThemeStoreRepo"

    fun request(path: String, body: JSONObject? = null, missing: Boolean = false, patch: Boolean = false): String? {
        val request = Request.Builder().url("https://api.github.com/$path")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
        if (body != null) {
            val payload = body.toString().toRequestBody("application/json".toMediaType())
            if (patch) request.patch(payload) else request.post(payload)
        }
        return requestClient.newCall(request.build()).execute().use {
            readResponse(it, path, body, missing)
        }
    }

    private fun readResponse(response: Response, path: String, body: JSONObject?, missing: Boolean): String? {
        if (response.code == 401) throw CreatorPublicationSessionExpired()
        if (path == "user") {
            tokenScopes = response.header("X-OAuth-Scopes").orEmpty().split(',').map(String::trim).toSet()
        }
        if (body != null && "/git/refs" in path && response.code in setOf(403, 404) &&
            "public_repo" in tokenScopes && "workflow" !in tokenScopes
        ) {
            throw CreatorPublicationWorkflowPermission()
        }
        if (missing && response.code == 404) return null
        if (!response.isSuccessful) {
            val operation = path.substringBefore('?').substringAfter("/N-Zik-Theme-Store/", path.substringBefore('?'))
            throw CreatorPublicationHttpError(response.code, operation)
        }
        return checkNotNull(response.body).string()
    }

    fun obj(path: String, body: JSONObject? = null) = JSONObject(checkNotNull(request(path, body)))

    suspend fun verifiedLogin(id: Long, contributionBlock: suspend (Long) -> String?): String {
        val user = obj("user")
        if (user.getLong("id") != id) throw CreatorPublicationAccountMismatch()
        contributionBlock(id)?.let { throw CreatorPublicationBlocked(it) }
        val login = user.getString("login")
        check(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
        return login
    }

    fun requireProfile(id: Long) {
        val indexContents = obj("$upstream/contents/catalog/creators/index.json?ref=main")
        val index = JSONObject(Base64.decode(indexContents.getString("content"), Base64.DEFAULT).decodeToString())
        check(index.getInt("schemaVersion") == 1)
        val creators = index.getJSONArray("creators")
        if ((0 until creators.length()).none { creators.getJSONObject(it).getLong("githubId") == id }) {
            throw CreatorPublicationProfileRequired()
        }
    }
}

private class CreatorPublicationBranch(
    private val api: CreatorPublicationApi,
    private val login: String,
    private val details: CreatorPublicationDetails,
) {
    private val upstream = "repos/$creatorThemeStoreRepo"
    private val fork = "repos/$login/N-Zik-Theme-Store"
    private val branch = details.branch

    fun findOpen(): JSONObject? = JSONArray(checkNotNull(api.request(
        "$upstream/pulls?state=open&base=main&head=$login%3A${branch.replace("/", "%2F")}"
    ))).optJSONObject(0)

    suspend fun currentBase(): JSONObject {
        val latest = api.obj("$upstream/branches/main").getJSONObject("commit")
        val baseSha = latest.getString("sha")
        // The fork network exposes upstream Git objects even when the fork's main has
        // diverged. Build the submission directly on upstream, leaving the user's main alone.
        val commitPath = "$fork/git/commits/$baseSha"
        var baseAvailable = api.request(commitPath, missing = true) != null
        repeat(5) {
            if (baseAvailable) return latest
            delay(1000)
            baseAvailable = api.request(commitPath, missing = true) != null
        }
        check(baseAvailable) {
            "The current Theme Store commit is not yet available in the fork"
        }
        return latest
    }

    fun commit(latest: JSONObject, contributionFiles: Map<String, ByteArray>, removals: () -> Set<String>): String {
        val baseSha = latest.getString("sha")
        // Each submission replaces the generated branch with one commit on current main.
        val baseTree = latest.getJSONObject("commit").getJSONObject("tree").getString("sha")
        val entries = JSONArray()
        for ((path, bytes) in contributionFiles) {
            val blob = api.obj("$fork/git/blobs", JSONObject().put("encoding", "base64")
                .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP)))
            entries.put(JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", blob.getString("sha")))
        }
        for (path in removals()) {
            entries.put(JSONObject().put("path", path).put("mode", "100644")
                .put("type", "blob").put("sha", JSONObject.NULL))
        }
        val tree = api.obj("$fork/git/trees", JSONObject().put("base_tree", baseTree).put("tree", entries)).getString("sha")
        val ref = api.request("$fork/git/ref/heads/$branch", missing = true)
        if (tree == baseTree && ref == null) throw CreatorPublicationUnchanged()
        val commit = api.obj("$fork/git/commits", JSONObject().put("message", details.message)
            .put("tree", tree).put("parents", JSONArray().put(baseSha))).getString("sha")
        if (ref != null) updateGeneratedRef(commit) else createGeneratedRef(commit)
        return commit
    }

    private fun updateGeneratedRef(commit: String) {
        api.request("$fork/git/refs/heads/$branch", JSONObject().put("sha", commit).put("force", true), patch = true)
    }

    private fun createGeneratedRef(commit: String) {
        val newRef = JSONObject().put("ref", "refs/heads/$branch").put("sha", commit)
        try {
            api.obj("$fork/git/refs", newRef)
        } catch (error: CreatorPublicationHttpError) {
            if (error.status !in setOf(409, 422) || api.request("$fork/git/ref/heads/$branch", missing = true) == null) throw error
            updateGeneratedRef(commit)
        }
    }

    fun openPull(body: String): JSONObject {
        val head = "$login:$branch"
        val title = details.title
        val open = findOpen()
        val updated = open?.let { updatePull(it, body) }
        return if (updated?.optString("state") == "open") {
            updated
        } else {
            try {
                api.obj("$upstream/pulls", JSONObject().put("head", head).put("base", "main").put("title", title).put("body", body))
            } catch (error: CreatorPublicationHttpError) {
                if (error.status != 422) throw error
                val raced = findOpen() ?: throw error
                updatePull(raced, body)
            }
        }
    }

    private fun updatePull(open: JSONObject, body: String): JSONObject = JSONObject(checkNotNull(api.request(
        "$upstream/pulls/${open.getInt("number")}",
        JSONObject().put("body", body).put("title", details.title),
        patch = true,
    )))

    suspend fun confirmPull(pull: JSONObject, commit: String): String {
        val number = pull.getInt("number")
        var confirmed = pull
        repeat(3) {
            if (confirmed.optString("state") == "open" &&
                confirmed.optJSONObject("head")?.optString("sha") == commit
            ) return creatorPullUrl(number)
            if (confirmed.optString("state") == "closed") {
                error("GitHub closed submission #$number before it was confirmed")
            }
            delay(500)
            confirmed = api.obj("$upstream/pulls/$number")
        }
        check(confirmed.optString("state") == "open" && confirmed.optJSONObject("head")?.optString("sha") == commit) {
            "GitHub did not confirm the submitted commit on open pull request #$number"
        }
        return creatorPullUrl(number)
    }
}
