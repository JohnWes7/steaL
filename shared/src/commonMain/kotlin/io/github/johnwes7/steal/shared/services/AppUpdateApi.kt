package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.models.update.AppVersionResponse
import io.github.johnwes7.steal.shared.models.update.GitHubRelease
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException

/**
 * 查最新发布的 App 版本：先问 GitHub，GitHub 给不出结果再问自建后端。
 * Looks up the latest published app version: GitHub first, then our backend when GitHub gives no answer.
 *
 * [client] 是全 App 共用的那一个；[backendBaseUrl] 是自建后端到 `/v1` 为止的地址，由创建它的地方传入。
 * GitHub 在国内可能连不上或很慢，所以它的请求超时设得短，失败后很快换到后端。
 * [client] is the one the whole app shares; [backendBaseUrl] is our backend's address up to `/v1`, passed in by
 * whoever creates this. GitHub may be unreachable or slow in mainland China, so its request has a short timeout
 * and a failure moves on to the backend quickly.
 */
class AppUpdateApi(
    private val client: HttpClient,
    private val backendBaseUrl: String,
) {

    /**
     * 取最新的正式版；`null` 表示还没有发布过正式版。
     * Fetches the latest full release; `null` when no full release has been published yet.
     *
     * GitHub 成功就用它的结果。GitHub 返回 404（没有正式版）或失败时问后端：后端成功就用后端的；
     * 后端也失败时，GitHub 是 404 就返回 `null`，GitHub 是失败就抛出 GitHub 的错误（非 2xx 是 [AppUpdateApiException]，
     * 断网、超时、解码失败是 Ktor 自己的异常）。后端没有「没发布过」这种回答，它的 404 当失败处理。
     * GitHub's result wins when it succeeds. On a GitHub 404 (no full release) or failure the backend is asked, and
     * its result is used when it succeeds. When the backend fails too, a GitHub 404 returns `null` and a GitHub
     * failure rethrows GitHub's error ([AppUpdateApiException] for a non-2xx status, Ktor's own exceptions for lost
     * connections, timeouts and decoding failures). The backend has no "never released" answer, so its 404 counts
     * as a failure.
     */
    suspend fun fetchLatestRelease(): AppUpdate? {
        // 1. 先问 GitHub：记下结果或错误
        //    Ask GitHub first: keep the result or the error
        var gitHubUpdate: AppUpdate? = null
        var gitHubError: Exception? = null
        try {
            gitHubUpdate = fetchFromGitHub()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.appUpdate.e(error) { "GitHub 检查更新失败，改问后端 / GitHub check failed, asking the backend" }
            gitHubError = error
        }
        if (gitHubUpdate != null) {
            return gitHubUpdate
        }

        // 2. 再问后端
        //    Then ask the backend
        try {
            val backendUpdate = fetchFromBackend()
            return backendUpdate
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.appUpdate.e(error) { "后端检查更新失败 / Backend check failed" }
        }

        // 3. 两边都没给出版本：GitHub 失败就抛它的错误，GitHub 是 404 就是没发布过
        //    Neither gave a version: rethrow GitHub's error if it failed, otherwise GitHub's 404 means never released
        if (gitHubError != null) {
            throw gitHubError
        }
        return null
    }

    /**
     * 向 GitHub 取最新的正式版；404（没有正式版）返回 `null`，其他非 2xx 抛 [AppUpdateApiException]。
     * Fetches the latest full release from GitHub; a 404 (no full release) returns `null`, any other non-2xx status
     * throws [AppUpdateApiException].
     */
    private suspend fun fetchFromGitHub(): AppUpdate? {
        val response = client.get(GITHUB_LATEST_RELEASE_URL) {
            header(HttpHeaders.Accept, GITHUB_JSON_MEDIA_TYPE)
            timeout {
                requestTimeoutMillis = GITHUB_TIMEOUT_MILLIS
            }
        }
        if (response.status == HttpStatusCode.NotFound) {
            return null
        }
        ensureSuccess(response)

        val release: GitHubRelease = response.body()
        val update = appUpdateFrom(release)
        return update
    }

    /**
     * 向自建后端取最新的正式版（`GET /app/version`）；非 2xx（包括 404）抛 [AppUpdateApiException]。
     * Fetches the latest full release from our backend (`GET /app/version`); any non-2xx status, 404 included,
     * throws [AppUpdateApiException].
     */
    private suspend fun fetchFromBackend(): AppUpdate {
        val response = client.get("$backendBaseUrl/app/version")
        ensureSuccess(response)

        val versionResponse: AppVersionResponse = response.body()
        val update = AppUpdate(
            versionName = versionResponse.versionName,
            notes = versionResponse.notes,
            downloadUrl = versionResponse.downloadUrl,
            releaseUrl = versionResponse.releaseUrl,
        )
        return update
    }

    /**
     * 状态码不是 2xx 就抛 [AppUpdateApiException]，带上请求的地址和服务器返回的原文。
     * Throws [AppUpdateApiException] with the request address and the server's raw reply when the status is not 2xx.
     */
    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.isSuccess()) {
            return
        }
        val body = response.bodyAsText()
        val url = response.call.request.url.toString()
        throw AppUpdateApiException(url = url, statusCode = response.status.value, body = body)
    }
}

/**
 * 把一次 GitHub [release] 转成 [AppUpdate]：版本号去掉 tag 的 `v`，描述去掉自动生成的对比链接，下载地址取第一个 `.apk`。
 * Turns a GitHub [release] into an [AppUpdate]: the version drops the tag's `v`, the notes drop the generated
 * comparison link, and the download address is the first `.apk`.
 */
internal fun appUpdateFrom(release: GitHubRelease): AppUpdate {
    val versionName = release.tagName.removePrefix("v")

    val body = release.body ?: ""
    val notes = releaseNotesWithoutChangelogLink(body)

    val apkAsset = release.assets.firstOrNull { asset -> asset.name.endsWith(".apk", ignoreCase = true) }
    val downloadUrl = apkAsset?.browserDownloadUrl

    val update = AppUpdate(
        versionName = versionName,
        notes = notes,
        downloadUrl = downloadUrl,
        releaseUrl = release.htmlUrl,
    )
    return update
}

/**
 * 去掉 Release 描述 [body] 里 `**Full Changelog**: …` 那一行，再去掉首尾空白。
 * Removes the `**Full Changelog**: …` line from a Release description [body], then trims surrounding whitespace.
 *
 * 那一行是发版时 `--generate-notes` 加的 GitHub 对比链接，App 里没用。
 * That line is the GitHub comparison link `--generate-notes` adds at release time; it is no use inside the app.
 */
internal fun releaseNotesWithoutChangelogLink(body: String): String {
    val lines = body.lines()
    val keptLines = lines.filter { line -> !line.trimStart().startsWith(FULL_CHANGELOG_PREFIX) }
    val joinedNotes = keptLines.joinToString(separator = "\n")
    val notes = joinedNotes.trim()
    return notes
}

/**
 * 检查更新的请求失败：[url] 返回了非 2xx 的状态码 [statusCode]，[body] 是服务器返回的原文。
 * A failed update check request: [url] answered with the non-2xx status [statusCode], and [body] is its raw reply.
 *
 * 只到 ViewModel，由 `LoadError.from` 转成 `LoadError.Server`；原文只进日志，不给用户看。
 * It only reaches view models, where `LoadError.from` turns it into `LoadError.Server`; the raw reply goes to the
 * logs, never to users.
 */
class AppUpdateApiException(
    val url: String,
    val statusCode: Int,
    val body: String,
) : Exception("Update check request to $url failed with HTTP $statusCode: ${body.take(MAX_UPDATE_BODY_IN_MESSAGE)}")

/**
 * 这个仓库最新正式版的 GitHub API 地址。
 * The GitHub API address of this repository's latest full release.
 */
private const val GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/JohnWes7/steaL/releases/latest"

/**
 * GitHub 建议请求时带的 `Accept`。
 * The `Accept` value GitHub recommends sending.
 */
private const val GITHUB_JSON_MEDIA_TYPE = "application/vnd.github+json"

/**
 * GitHub 请求整个过程的超时（毫秒）：连不上时尽快换到后端。
 * The timeout for the whole GitHub request, in milliseconds: when GitHub cannot be reached, move on to the
 * backend soon.
 */
private const val GITHUB_TIMEOUT_MILLIS = 5_000L

/**
 * `--generate-notes` 生成的对比链接那一行的开头。
 * The start of the comparison link line that `--generate-notes` generates.
 */
private const val FULL_CHANGELOG_PREFIX = "**Full Changelog**"

/**
 * 异常消息里最多带多少字符的响应原文，避免日志被长响应刷屏。
 * The most characters of the raw reply kept in the exception message, so long replies do not flood the logs.
 */
private const val MAX_UPDATE_BODY_IN_MESSAGE = 500
