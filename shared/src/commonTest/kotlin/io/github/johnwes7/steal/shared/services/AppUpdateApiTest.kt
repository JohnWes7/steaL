package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.models.update.GitHubRelease
import io.github.johnwes7.steal.shared.models.update.GitHubReleaseAsset
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.cache.storage.CacheStorage
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [AppUpdateApi] 的测试：GitHub 和后端两个来源怎么合并，以及 GitHub Release 怎么转成 [AppUpdate]。用 Ktor 的假引擎，不联网。
 * Tests for [AppUpdateApi]: how the GitHub and backend sources combine, and how a GitHub Release becomes an
 * [AppUpdate]. Uses Ktor's mock engine without the network.
 *
 * 假服务器按请求的主机分成 GitHub 和后端，各自由测试给一个回答。超时（GitHub 5 秒）没有测：假引擎按真实时间等，测试会白等 5 秒。
 * The fake server splits requests by host into GitHub and the backend, each answered as the test says. The timeout
 * (5 seconds for GitHub) is not tested: the mock engine waits in real time, so the test would idle for 5 seconds.
 */
class AppUpdateApiTest {

    // MARK: - 两个来源 / The two sources

    /**
     * GitHub 成功就用 GitHub 的结果，不问后端；请求带 GitHub 建议的 `Accept`。
     * A GitHub success is used without asking the backend; the request carries the `Accept` GitHub recommends.
     */
    @Test
    fun gitHubSuccessSkipsTheBackend() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val api = makeApi(
            requests = requests,
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.OK, body = GITHUB_RELEASE_JSON),
            backendAnswer = FakeAnswer(status = HttpStatusCode.OK, body = BACKEND_VERSION_JSON),
        )

        val update = api.fetchLatestRelease()

        assertEquals("1.1.0", update?.versionName)
        assertEquals(1, requests.size)
        val gitHubRequest = requests[0]
        assertEquals("https://api.github.com/repos/JohnWes7/steaL/releases/latest", gitHubRequest.url.toString())
        val acceptHeader = gitHubRequest.headers[HttpHeaders.Accept] ?: ""
        assertTrue(acceptHeader.contains("application/vnd.github+json"))
    }

    /**
     * GitHub 404（没有正式版）时问后端，后端成功就用后端的结果；后端地址是 `{baseUrl}/app/version`。
     * On a GitHub 404 (no full release) the backend is asked and its success is used; the backend address is
     * `{baseUrl}/app/version`.
     */
    @Test
    fun gitHubNotFoundUsesTheBackend() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val api = makeApi(
            requests = requests,
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.NotFound, body = GITHUB_NOT_FOUND_JSON),
            backendAnswer = FakeAnswer(status = HttpStatusCode.OK, body = BACKEND_VERSION_JSON),
        )

        val update = api.fetchLatestRelease()

        val expectedUpdate = AppUpdate(
            versionName = "1.2.0",
            notes = "### Added\n\n- From the backend.",
            downloadUrl = "https://downloads.example.com/steaL-v1.2.0.apk",
            releaseUrl = "https://github.com/JohnWes7/steaL/releases/tag/v1.2.0",
        )
        assertEquals(expectedUpdate, update)
        assertEquals(2, requests.size)
        assertEquals("$BACKEND_BASE_URL/app/version", requests[1].url.toString())
    }

    /**
     * GitHub 404、后端也失败（后端 404 也算失败）：没发布过正式版，返回 `null`，不抛错。
     * GitHub 404 and a failing backend (its 404 counts as a failure): no full release yet, so `null` without an error.
     */
    @Test
    fun gitHubNotFoundAndBackendFailureIsNull() = runTest {
        val api = makeApi(
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.NotFound, body = GITHUB_NOT_FOUND_JSON),
            backendAnswer = FakeAnswer(status = HttpStatusCode.NotFound, body = """{"message":"Not Found"}"""),
        )

        val update = api.fetchLatestRelease()

        assertNull(update)
    }

    /**
     * GitHub 失败但后端成功：用后端的结果。
     * GitHub fails but the backend succeeds: the backend's result is used.
     */
    @Test
    fun gitHubFailureUsesTheBackend() = runTest {
        val api = makeApi(
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.ServiceUnavailable, body = "unavailable"),
            backendAnswer = FakeAnswer(status = HttpStatusCode.OK, body = BACKEND_VERSION_JSON),
        )

        val update = api.fetchLatestRelease()

        assertEquals("1.2.0", update?.versionName)
    }

    /**
     * 两边都失败：抛 GitHub 的错误（带 GitHub 的状态码），不是后端的。
     * Both fail: GitHub's error is thrown (with GitHub's status code), not the backend's.
     */
    @Test
    fun bothFailingThrowsTheGitHubError() = runTest {
        val api = makeApi(
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.Forbidden, body = """{"message":"rate limited"}"""),
            backendAnswer = FakeAnswer(status = HttpStatusCode.BadGateway, body = "bad gateway"),
        )

        val error = assertFailsWith<AppUpdateApiException> {
            api.fetchLatestRelease()
        }

        assertEquals(403, error.statusCode)
        assertEquals("https://api.github.com/repos/JohnWes7/steaL/releases/latest", error.url)
    }

    // MARK: - GitHub Release 转 AppUpdate / GitHub Release to AppUpdate

    /**
     * 照真实响应的形状：tag 去掉 `v`，描述去掉 Full Changelog 那行，下载地址取 APK，发布页取 `html_url`。
     * Shaped like a real response: the tag loses its `v`, the notes lose the Full Changelog line, the download is the
     * APK, and the release page is `html_url`.
     */
    @Test
    fun gitHubReleaseDecodesIntoAppUpdate() = runTest {
        val api = makeApi(
            gitHubAnswer = FakeAnswer(status = HttpStatusCode.OK, body = GITHUB_RELEASE_JSON),
            backendAnswer = FakeAnswer(status = HttpStatusCode.NotFound, body = ""),
        )

        val update = api.fetchLatestRelease()

        val expectedUpdate = AppUpdate(
            versionName = "1.1.0",
            notes = "### Added\n\n- Check for updates in Settings.\n\n### 新增\n\n- 在设置里检查更新。",
            downloadUrl = "https://github.com/JohnWes7/steaL/releases/download/v1.1.0/steaL-v1.1.0.apk",
            releaseUrl = "https://github.com/JohnWes7/steaL/releases/tag/v1.1.0",
        )
        assertEquals(expectedUpdate, update)
    }

    /**
     * 有多个附件时取第一个 `.apk`（不分大小写）；没有 APK 时下载地址是 `null`；描述是 `null` 时是空字符串。
     * With several assets the first `.apk` (any case) is used; without an APK the download is `null`; a `null` body
     * becomes an empty string.
     */
    @Test
    fun appUpdateFromPicksTheFirstApk() {
        val checksums = GitHubReleaseAsset(name = "checksums.txt", browserDownloadUrl = "https://example.com/checksums.txt")
        val firstApk = GitHubReleaseAsset(name = "steaL-v1.1.0.APK", browserDownloadUrl = "https://example.com/first.apk")
        val secondApk = GitHubReleaseAsset(name = "steaL-v1.1.0-extra.apk", browserDownloadUrl = "https://example.com/second.apk")
        val releaseWithApks = GitHubRelease(
            tagName = "v1.1.0",
            body = null,
            htmlUrl = "https://github.com/JohnWes7/steaL/releases/tag/v1.1.0",
            assets = listOf(checksums, firstApk, secondApk),
        )
        val releaseWithoutApk = releaseWithApks.copy(assets = listOf(checksums))

        val updateWithApk = appUpdateFrom(releaseWithApks)
        val updateWithoutApk = appUpdateFrom(releaseWithoutApk)

        assertEquals("https://example.com/first.apk", updateWithApk.downloadUrl)
        assertEquals("", updateWithApk.notes)
        assertNull(updateWithoutApk.downloadUrl)
    }

    /**
     * 只去掉 Full Changelog 那一行，其他内容和行内的同样文字不动；只有那一行时是空字符串。
     * Only the Full Changelog line is removed, leaving other content (even the same words mid-line) alone; a body
     * with nothing else becomes an empty string.
     */
    @Test
    fun releaseNotesDropOnlyTheFullChangelogLine() {
        val body = "### Added\n\n- See **Full Changelog** below.\n\n**Full Changelog**: https://github.com/JohnWes7/steaL/compare/v1.0.0...v1.1.0"
        val onlyLink = "**Full Changelog**: https://github.com/JohnWes7/steaL/commits/v0.1.0-test"

        val notes = releaseNotesWithoutChangelogLink(body)
        val emptyNotes = releaseNotesWithoutChangelogLink(onlyLink)

        assertEquals("### Added\n\n- See **Full Changelog** below.", notes)
        assertEquals("", emptyNotes)
    }

    // MARK: - 辅助 / Helpers

    /**
     * 假服务器对一个来源的回答。
     * The fake server's answer for one source.
     */
    private data class FakeAnswer(val status: HttpStatusCode, val body: String)

    /**
     * 建一个 [AppUpdateApi]：GitHub 的请求回 [gitHubAnswer]，后端的回 [backendAnswer]，每个请求按顺序记进 [requests]。
     * Builds an [AppUpdateApi] whose GitHub requests get [gitHubAnswer] and backend requests get [backendAnswer],
     * recording every request into [requests] in order.
     */
    private fun makeApi(
        gitHubAnswer: FakeAnswer,
        backendAnswer: FakeAnswer,
        requests: MutableList<HttpRequestData> = mutableListOf(),
    ): AppUpdateApi {
        val handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
            requests.add(request)
            val isGitHub = request.url.host == "api.github.com"
            val answer = if (isGitHub) gitHubAnswer else backendAnswer
            respond(content = answer.body, status = answer.status, headers = JSON_HEADERS)
        }
        val engine = MockEngine(handler)
        val client = HttpClient(engine) {
            installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
        }
        val api = AppUpdateApi(client = client, backendBaseUrl = BACKEND_BASE_URL)
        return api
    }

    private companion object {

        /**
         * 测试用的后端地址。
         * The backend address used in tests.
         */
        const val BACKEND_BASE_URL = "https://backend.test/v1"

        /**
         * JSON 响应头。
         * JSON response headers.
         */
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")

        /**
         * GitHub `releases/latest` 的响应：字段照真实的 `v0.1.0-test` 响应（2026-12-06 取，删减了用不到的字段），
         * tag、描述换成一个正式版的样子（发版 workflow 写的 CHANGELOG 段落 + Full Changelog 行）。
         * A GitHub `releases/latest` response: the fields follow the real `v0.1.0-test` response (fetched 2026-12-06,
         * with unused fields trimmed); the tag and body are changed to look like a full release (the CHANGELOG
         * section the release workflow writes, plus the Full Changelog line).
         */
        val GITHUB_RELEASE_JSON = """
            {
              "html_url": "https://github.com/JohnWes7/steaL/releases/tag/v1.1.0",
              "id": 271234567,
              "tag_name": "v1.1.0",
              "name": "v1.1.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "steaL-v1.1.0.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "size": 9876543,
                  "browser_download_url": "https://github.com/JohnWes7/steaL/releases/download/v1.1.0/steaL-v1.1.0.apk"
                }
              ],
              "body": "### Added\n\n- Check for updates in Settings.\n\n### 新增\n\n- 在设置里检查更新。\n\n**Full Changelog**: https://github.com/JohnWes7/steaL/compare/v1.0.0...v1.1.0"
            }
        """.trimIndent()

        /**
         * 没有正式版时 GitHub `releases/latest` 的 404 响应（2026-12-06 实测的样子）。
         * GitHub's `releases/latest` 404 when there is no full release (as observed on 2026-12-06).
         */
        const val GITHUB_NOT_FOUND_JSON = """{"message":"Not Found","documentation_url":"https://docs.github.com/rest/releases/releases#get-the-latest-release","status":"404"}"""

        /**
         * 后端 `GET /v1/app/version` 的响应（接口还没部署，照约定的四个字段写）。
         * A response from the backend's `GET /v1/app/version` (not deployed yet; written to the four agreed fields).
         */
        val BACKEND_VERSION_JSON = """
            {
              "versionName": "1.2.0",
              "notes": "### Added\n\n- From the backend.",
              "downloadUrl": "https://downloads.example.com/steaL-v1.2.0.apk",
              "releaseUrl": "https://github.com/JohnWes7/steaL/releases/tag/v1.2.0"
            }
        """.trimIndent()
    }
}
