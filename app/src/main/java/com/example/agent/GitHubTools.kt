package com.example.agent

import com.example.utils.AgentApiException
import com.example.utils.AgentValidationException
import com.example.utils.SecureLogger
import com.example.utils.Validators
import com.example.utils.retryWithBackoff
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * کلاینت کامل GitHub REST API v3 برای تعامل با مخازن، فایل‌ها، شاخه‌ها، Issueها و Pull Requestها.
 * (جایگزین بومی اندرویدی کتابخانه PyGithub با حفظ تمام قابلیت‌ها و مدیریت خطای فارسی).
 */
class GitHubTools(
    private val token: String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    private val listAdapter = moshi.adapter<List<Map<String, Any?>>>(
        Types.newParameterizedType(
            List::class.java,
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
        ),
    )

    suspend fun listRepos(): List<GitHubRepo> = withContext(Dispatchers.IO) {
        ensureValidToken()
        SecureLogger.info("GitHubTools", "دریافت لیست مخازن کاربر با توکن ${SecureLogger.maskSecret(token)}")
        retryWithBackoff(maxAttempts = 3) {
            val request = authorizedRequest("${normalizedBaseUrl()}user/repos?sort=updated&per_page=50")
                .get()
                .build()
            val body = executeRequest(request)
            val items = listAdapter.fromJson(body).orEmpty()
            items.mapNotNull { mapToRepo(it) }
        }
    }

    suspend fun listContents(
        owner: String,
        repo: String,
        path: String = "",
        ref: String? = null,
    ): List<GitHubContentItem> = withContext(Dispatchers.IO) {
        ensureValidToken()
        val cleanPath = path.trimStart('/')
        val encodedPath = encodePathSegments(cleanPath)
        val refParam = ref?.takeIf { it.isNotBlank() }?.let { "?ref=${urlEncode(it)}" }.orEmpty()
        val url = if (encodedPath.isEmpty()) {
            "${normalizedBaseUrl()}repos/$owner/$repo/contents$refParam"
        } else {
            "${normalizedBaseUrl()}repos/$owner/$repo/contents/$encodedPath$refParam"
        }

        retryWithBackoff(maxAttempts = 3) {
            val body = executeRequest(authorizedRequest(url).get().build())
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) {
                listAdapter.fromJson(trimmed).orEmpty().mapNotNull { mapToContentItem(it) }
            } else {
                val single = mapAdapter.fromJson(trimmed)
                listOfNotNull(single?.let { mapToContentItem(it) })
            }
        }
    }

    suspend fun getFileContent(
        owner: String,
        repo: String,
        path: String,
        ref: String? = null,
    ): GitHubFileContent = withContext(Dispatchers.IO) {
        ensureValidToken()
        val cleanPath = path.trimStart('/')
        val encodedPath = encodePathSegments(cleanPath)
        val refParam = ref?.takeIf { it.isNotBlank() }?.let { "?ref=${urlEncode(it)}" }.orEmpty()
        val url = "${normalizedBaseUrl()}repos/$owner/$repo/contents/$encodedPath$refParam"
        SecureLogger.info("GitHubTools", "خواندن فایل $cleanPath از $owner/$repo")

        retryWithBackoff(maxAttempts = 3) {
            val body = executeRequest(authorizedRequest(url).get().build())
            val map = mapAdapter.fromJson(body)
                ?: throw AgentApiException(null, "GitHub", "پاسخ فایل از GitHub نامعتبر است.")

            val encoded = (map["content"] as? String)?.replace("\n", "")?.replace("\r", "").orEmpty()
            val decoded = encoded.decodeBase64()?.utf8() ?: ""
            GitHubFileContent(
                name = (map["name"] as? String) ?: cleanPath.substringAfterLast('/'),
                path = (map["path"] as? String) ?: cleanPath,
                sha = (map["sha"] as? String).orEmpty(),
                decodedContent = decoded,
            )
        }
    }

    suspend fun createBranch(
        owner: String,
        repo: String,
        newBranch: String,
        baseBranch: String,
        accessController: AccessController,
    ): String = withContext(Dispatchers.IO) {
        accessController.requireWrite("ایجاد شاخه جدید «$newBranch»")
        ensureValidToken()

        val baseSha = retryWithBackoff(maxAttempts = 3) {
            val refUrl = "${normalizedBaseUrl()}repos/$owner/$repo/git/ref/heads/${urlEncode(baseBranch)}"
            val refBody = executeRequest(authorizedRequest(refUrl).get().build())
            val refMap = mapAdapter.fromJson(refBody)
            val obj = refMap?.get("object") as? Map<*, *>
            (obj?.get("sha") as? String)
                ?: throw AgentApiException(null, "GitHub", "شناسه SHA شاخه مبدا «$baseBranch» یافت نشد.")
        }

        val createUrl = "${normalizedBaseUrl()}repos/$owner/$repo/git/refs"
        val payload = mapAdapter.toJson(
            mapOf(
                "ref" to "refs/heads/$newBranch",
                "sha" to baseSha,
            ),
        )
        retryWithBackoff(maxAttempts = 3) {
            executeRequest(
                authorizedRequest(createUrl)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
            )
        }
        SecureLogger.info("GitHubTools", "شاخه $newBranch از روی $baseBranch در $owner/$repo ایجاد شد")
        newBranch
    }

    suspend fun createOrUpdateFile(
        owner: String,
        repo: String,
        path: String,
        content: String,
        commitMessage: String,
        branch: String,
        accessController: AccessController,
        existingSha: String? = null,
    ): String = withContext(Dispatchers.IO) {
        accessController.requireWrite("ایجاد یا ویرایش فایل «$path» در شاخه «$branch»")
        ensureValidToken()

        val cleanPath = path.trimStart('/')
        val resolvedSha = existingSha ?: try {
            getFileContent(owner, repo, cleanPath, branch).sha.takeIf { it.isNotBlank() }
        } catch (e: AgentApiException) {
            if (e.httpCode == 404) null else throw e
        }

        val encodedContent = content.encodeUtf8().base64()
        val payload = buildMap<String, Any?> {
            put("message", commitMessage)
            put("content", encodedContent)
            put("branch", branch)
            if (!resolvedSha.isNullOrBlank()) {
                put("sha", resolvedSha)
            }
        }

        val url = "${normalizedBaseUrl()}repos/$owner/$repo/contents/${encodePathSegments(cleanPath)}"
        val responseBody = retryWithBackoff(maxAttempts = 3) {
            executeRequest(
                authorizedRequest(url)
                    .put(mapAdapter.toJson(payload).toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
            )
        }
        val map = mapAdapter.fromJson(responseBody)
        val commit = map?.get("commit") as? Map<*, *>
        val commitSha = (commit?.get("sha") as? String).orEmpty()
        SecureLogger.info("GitHubTools", "فایل $cleanPath در شاخه $branch ذخیره شد (commit: ${commitSha.take(7)})")
        commitSha
    }

    suspend fun createPullRequest(
        owner: String,
        repo: String,
        title: String,
        body: String,
        head: String,
        base: String,
        accessController: AccessController,
    ): GitHubPullRequest = withContext(Dispatchers.IO) {
        accessController.requireWrite("ایجاد Pull Request از «$head» به «$base»")
        ensureValidToken()

        val url = "${normalizedBaseUrl()}repos/$owner/$repo/pulls"
        val payload = mapAdapter.toJson(
            mapOf(
                "title" to title,
                "body" to body,
                "head" to head,
                "base" to base,
            ),
        )
        val responseBody = retryWithBackoff(maxAttempts = 3) {
            executeRequest(
                authorizedRequest(url)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
            )
        }
        val map = mapAdapter.fromJson(responseBody)
            ?: throw AgentApiException(null, "GitHub", "پاسخ ایجاد Pull Request نامعتبر است.")
        mapToPullRequest(map)
            ?: throw AgentApiException(null, "GitHub", "خطا در پردازش اطلاعات Pull Request ایجادشده.")
    }

    suspend fun listIssues(
        owner: String,
        repo: String,
        state: String = "open",
    ): List<GitHubIssue> = withContext(Dispatchers.IO) {
        ensureValidToken()
        val url = "${normalizedBaseUrl()}repos/$owner/$repo/issues?state=${urlEncode(state)}&per_page=30"
        retryWithBackoff(maxAttempts = 3) {
            val body = executeRequest(authorizedRequest(url).get().build())
            listAdapter.fromJson(body).orEmpty()
                .filter { !it.containsKey("pull_request") }
                .mapNotNull { mapToIssue(it) }
        }
    }

    suspend fun createIssue(
        owner: String,
        repo: String,
        title: String,
        body: String,
        accessController: AccessController,
    ): GitHubIssue = withContext(Dispatchers.IO) {
        accessController.requireWrite("ایجاد Issue جدید با عنوان «$title»")
        ensureValidToken()

        val url = "${normalizedBaseUrl()}repos/$owner/$repo/issues"
        val payload = mapAdapter.toJson(mapOf("title" to title, "body" to body))
        val responseBody = retryWithBackoff(maxAttempts = 3) {
            executeRequest(
                authorizedRequest(url)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
            )
        }
        val map = mapAdapter.fromJson(responseBody)
            ?: throw AgentApiException(null, "GitHub", "پاسخ ایجاد Issue نامعتبر است.")
        mapToIssue(map)
            ?: throw AgentApiException(null, "GitHub", "خطا در پردازش اطلاعات Issue ایجادشده.")
    }

    suspend fun updateIssue(
        owner: String,
        repo: String,
        issueNumber: Int,
        title: String? = null,
        body: String? = null,
        state: String? = null,
        accessController: AccessController,
    ): GitHubIssue = withContext(Dispatchers.IO) {
        accessController.requireWrite("به‌روزرسانی Issue شماره $issueNumber")
        ensureValidToken()

        val payloadMap = buildMap<String, Any?> {
            if (!title.isNullOrBlank()) put("title", title)
            if (body != null) put("body", body)
            if (!state.isNullOrBlank()) put("state", state)
        }
        val url = "${normalizedBaseUrl()}repos/$owner/$repo/issues/$issueNumber"
        val responseBody = retryWithBackoff(maxAttempts = 3) {
            executeRequest(
                authorizedRequest(url)
                    .patch(mapAdapter.toJson(payloadMap).toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
            )
        }
        val map = mapAdapter.fromJson(responseBody)
            ?: throw AgentApiException(null, "GitHub", "پاسخ ویرایش Issue نامعتبر است.")
        mapToIssue(map)
            ?: throw AgentApiException(null, "GitHub", "خطا در پردازش Issue به‌روزرسانی‌شده.")
    }

    suspend fun listPullRequests(
        owner: String,
        repo: String,
        state: String = "open",
    ): List<GitHubPullRequest> = withContext(Dispatchers.IO) {
        ensureValidToken()
        val url = "${normalizedBaseUrl()}repos/$owner/$repo/pulls?state=${urlEncode(state)}&per_page=30"
        retryWithBackoff(maxAttempts = 3) {
            val body = executeRequest(authorizedRequest(url).get().build())
            listAdapter.fromJson(body).orEmpty().mapNotNull { mapToPullRequest(it) }
        }
    }

    private fun ensureValidToken() {
        val validation = Validators.validateGitHubToken(token)
        if (!validation.isValid) {
            throw AgentValidationException(validation.errorMessage ?: "توکن GitHub نامعتبر است.")
        }
        if (baseUrl == DEFAULT_BASE_URL && !Validators.isOfficialGitHubUrl(baseUrl)) {
            throw AgentValidationException("آدرس endpoint سرویس GitHub نامعتبر است.")
        }
    }

    private fun authorizedRequest(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${token.trim()}")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .addHeader("User-Agent", "CodeAgent-Android")

    private fun executeRequest(request: Request): String {
        try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    SecureLogger.error("GitHubTools", "خطای HTTP $code از GitHub: ${body.take(180)}")
                    throw mapGitHubError(code, body)
                }
                return body
            }
        } catch (e: AgentApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AgentApiException(
                httpCode = null,
                provider = "GitHub",
                message = "زمان انتظار پاسخ از سرور GitHub به پایان رسید (Timeout ۳۰ ثانیه).",
                retryable = true,
                cause = e,
            )
        } catch (e: IOException) {
            throw AgentApiException(
                httpCode = null,
                provider = "GitHub",
                message = "خطای شبکه در ارتباط با GitHub: ${e.localizedMessage ?: "عدم دسترسی به شبکه"}",
                retryable = true,
                cause = e,
            )
        }
    }

    private fun mapGitHubError(code: Int, rawBody: String): AgentApiException {
        val detail = extractMessage(rawBody)
        return when (code) {
            401 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "توکن GitHub نامعتبر است یا منقضی شده (کد ۴۰۱).",
                retryable = false,
            )
            403 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "دسترسی کافی در GitHub وجود ندارد یا محدودیت نرخ درخواست فعال شده است (کد ۴۰۳).",
                retryable = false,
            )
            404 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "مخزن، شاخه یا فایل مورد نظر در GitHub یافت نشد (کد ۴۰۴).",
                retryable = false,
            )
            422 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "داده‌های ارسالی توسط GitHub پذیرفته نشد (کد ۴۲۲؛ ممکن است شاخه یا PR تکراری باشد).${if (detail.isNotBlank()) " ($detail)" else ""}",
                retryable = false,
            )
            429 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "محدودیت نرخ درخواست GitHub فعال شد (کد ۴۲۹).",
                retryable = true,
            )
            in 500..599 -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "خطای سرور GitHub (کد $code). لطفاً لحظاتی دیگر تلاش کنید.",
                retryable = true,
            )
            else -> AgentApiException(
                httpCode = code,
                provider = "GitHub",
                message = "خطای غیرمنتظره از GitHub (کد $code)${if (detail.isNotBlank()) ": $detail" else ""}",
                retryable = false,
            )
        }
    }

    private fun extractMessage(rawBody: String): String {
        return try {
            (mapAdapter.fromJson(rawBody)?.get("message") as? String).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun mapToRepo(map: Map<String, Any?>): GitHubRepo? {
        val name = map["name"] as? String ?: return null
        val fullName = map["full_name"] as? String ?: return null
        val ownerMap = map["owner"] as? Map<*, *>
        val ownerLogin = (ownerMap?.get("login") as? String) ?: fullName.substringBefore('/')
        return GitHubRepo(
            id = (map["id"] as? Number)?.toLong() ?: 0L,
            name = name,
            fullName = fullName,
            owner = ownerLogin,
            description = (map["description"] as? String).orEmpty(),
            defaultBranch = (map["default_branch"] as? String) ?: "main",
            isPrivate = (map["private"] as? Boolean) ?: false,
            stars = (map["stargazers_count"] as? Number)?.toInt() ?: 0,
            language = (map["language"] as? String).orEmpty(),
            htmlUrl = (map["html_url"] as? String).orEmpty(),
        )
    }

    private fun mapToContentItem(map: Map<String, Any?>): GitHubContentItem? {
        val name = map["name"] as? String ?: return null
        val path = map["path"] as? String ?: name
        return GitHubContentItem(
            name = name,
            path = path,
            type = (map["type"] as? String) ?: "file",
            size = (map["size"] as? Number)?.toLong() ?: 0L,
            sha = (map["sha"] as? String).orEmpty(),
        )
    }

    private fun mapToIssue(map: Map<String, Any?>): GitHubIssue? {
        val number = (map["number"] as? Number)?.toInt() ?: return null
        val userMap = map["user"] as? Map<*, *>
        return GitHubIssue(
            number = number,
            title = (map["title"] as? String).orEmpty(),
            body = (map["body"] as? String).orEmpty(),
            state = (map["state"] as? String) ?: "open",
            author = (userMap?.get("login") as? String).orEmpty(),
            htmlUrl = (map["html_url"] as? String).orEmpty(),
            createdAt = (map["created_at"] as? String).orEmpty(),
        )
    }

    private fun mapToPullRequest(map: Map<String, Any?>): GitHubPullRequest? {
        val number = (map["number"] as? Number)?.toInt() ?: return null
        val userMap = map["user"] as? Map<*, *>
        val headMap = map["head"] as? Map<*, *>
        val baseMap = map["base"] as? Map<*, *>
        return GitHubPullRequest(
            number = number,
            title = (map["title"] as? String).orEmpty(),
            body = (map["body"] as? String).orEmpty(),
            state = (map["state"] as? String) ?: "open",
            headRef = (headMap?.get("ref") as? String).orEmpty(),
            baseRef = (baseMap?.get("ref") as? String).orEmpty(),
            author = (userMap?.get("login") as? String).orEmpty(),
            htmlUrl = (map["html_url"] as? String).orEmpty(),
        )
    }

    private fun normalizedBaseUrl(): String =
        if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

    private fun encodePathSegments(path: String): String =
        path.split('/').filter { it.isNotEmpty() }.joinToString("/") { urlEncode(it) }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        const val DEFAULT_BASE_URL = "https://api.github.com/"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
