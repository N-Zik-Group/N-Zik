package app.n_zik.android.feature.settings.components.appearance.preview.creators

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.core.coroutines.NzikDispatchers

private val reportMutex = Mutex()

internal data class ThemeReportResult(val number: Int, val updated: Boolean, val pending: Boolean)

internal suspend fun submitThemeReport(
    token: String, accountId: Long, theme: StoreTheme, review: StoreReview?, allReviews: Boolean, reason: String,
): ThemeReportResult = withContext(NzikDispatchers.DATA) {
    reportMutex.withLock {
        require(reason.isNotBlank() && reason.themeTextLength <= 2000)
        fun api(path: String, payload: JSONObject? = null): String {
            val request = Request.Builder().url("https://api.github.com/$path")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
            if (payload != null) request.post(payload.toString().toRequestBody("application/json".toMediaType()))
            return creatorThemeStoreHttp.newCall(request.build()).execute().use {
                if (it.code == 401) throw CreatorPublicationSessionExpired()
                check(it.isSuccessful) { "GitHub report HTTP ${it.code}" }
                checkNotNull(it.body).string()
            }
        }
        val user = JSONObject(api("user"))
        if (user.getLong("id") != accountId) throw CreatorPublicationAccountMismatch()
        githubContributionBlock(accountId)?.let { throw CreatorPublicationBlocked(it) }
        val login = user.getString("login")
        check(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
        val target = when {
            review != null -> "review:${theme.revision}:${review.author.githubId}"
            allReviews -> "reviews:${theme.revision}"
            else -> "theme"
        }
        val marker = "<!-- nzik-report:${theme.themeId}:$target -->"
        val endpoint = "repos/$creatorThemeStoreRepo/issues"
        var page = 1
        while (true) {
            val issues = JSONArray(api("$endpoint?state=all&creator=$login&per_page=100&page=$page"))
            for (index in 0 until issues.length()) {
                val issue = issues.getJSONObject(index)
                if (issue.has("pull_request") || issue.optJSONObject("user")?.optLong("id") != accountId) continue
                if (issue.optString("body").lineSequence().firstOrNull() != marker) continue
                val number = issue.getInt("number")
                api("$endpoint/$number/comments", JSONObject().put("body", "Follow-up for revision ${theme.revision}:\n\n${reason.trim()}"))
                return@withLock ThemeReportResult(number, updated = true, pending = issue.optString("state") == "open")
            }
            if (issues.length() < 100) break
            page++
        }
        val body = buildString {
            appendLine(marker)
            appendLine("Theme: ${theme.themeId}")
            appendLine("Revision: ${theme.revision}")
            appendLine("Catalog: https://github.com/$creatorThemeStoreRepo/tree/main/${theme.directory.trimEnd('/')}")
            appendLine("N-Zik: `nzik://theme/${theme.themeId}/${theme.revision}`")
            review?.let { appendLine("Reviewer: ${it.author.login} (GitHub ID ${it.author.githubId})") }
            appendLine()
            appendLine("Reason:")
            append(reason.trim())
        }
        val title = when {
            review != null -> "[REPORT] : Review report"
            allReviews -> "[REPORT] : All reviews report"
            else -> "[REPORT] : Theme report"
        }
        val result = JSONObject(api(endpoint, JSONObject().put("title", title).put("body", body)))
        ThemeReportResult(result.getInt("number"), updated = false, pending = true)
    }
}

internal suspend fun pendingThemeStoreReports(accountId: Long, login: String): Set<String> =
    withContext(NzikDispatchers.DATA) {
        require(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
        val prefix = "<!-- nzik-report:"
        buildSet {
            var page = 1
            while (true) {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$creatorThemeStoreRepo/issues?state=open&creator=$login&per_page=100&page=$page")
                    .header("Accept", "application/vnd.github+json")
                    .build()
                val issues = creatorThemeStoreHttp.newCall(request).execute().use {
                    check(it.isSuccessful) { "GitHub report status HTTP ${it.code}" }
                    JSONArray(checkNotNull(it.body).string())
                }
                for (index in 0 until issues.length()) {
                    val issue = issues.getJSONObject(index)
                    if (issue.has("pull_request") || issue.optJSONObject("user")?.optLong("id") != accountId) continue
                    val marker = issue.optString("body").lineSequence().firstOrNull() ?: continue
                    if (marker.startsWith(prefix) && marker.endsWith(" -->")) {
                        add(marker.removePrefix(prefix).removeSuffix(" -->"))
                    }
                }
                if (issues.length() < 100) break
                page++
            }
        }
    }
