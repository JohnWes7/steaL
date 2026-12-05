package io.github.johnwes7.steal.shared.viewmodels

import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.InMemoryPreferencesDataStore
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.services.installAppPlugins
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * [AppUpdateViewModel] 的测试：什么时候提示新版本、什么时候不出声，以及「稍后」「忽略」。
 * Tests for [AppUpdateViewModel]: when a new version is offered, when it stays silent, and "Later" / "Skip".
 *
 * 假服务器跑在测试的调度器上（[makeViewModel] 给引擎设了 `dispatcher`），所以 `advanceUntilIdle()` 之后整个检查都已跑完，
 * 「什么都没提示」可以直接断言。[offersNewerRelease] 用同样的方式等到了提示，证明这个等法有效。
 * The fake server runs on the test's scheduler ([makeViewModel] sets the engine's `dispatcher`), so the whole check
 * has finished after `advanceUntilIdle()` and "nothing was offered" can be asserted directly.
 * [offersNewerRelease] waits the same way and does see the offer, which shows the wait works.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // MARK: - 什么时候提示 / When to offer

    /**
     * GitHub 上的正式版比当前新：放进 [AppUpdateViewModel.availableUpdate]。
     * The full release on GitHub is newer than the running one: it goes into [AppUpdateViewModel.availableUpdate].
     */
    @Test
    fun offersNewerRelease() = runTest {
        val server = FakeServer(gitHubTagName = "v1.1.0")
        val viewModel = makeViewModel(server = server)

        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals("1.1.0", viewModel.availableUpdate.value?.versionName)
    }

    /**
     * 本机开发版（`-dev`）一个请求都不发，也不提示。
     * A local development build (`-dev`) sends no request at all and offers nothing.
     */
    @Test
    fun devBuildNeverChecks() = runTest {
        val server = FakeServer(gitHubTagName = "v1.1.0")
        val viewModel = makeViewModel(server = server, appVersionName = "0.0.1-dev")

        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(0, server.requestCount)
        assertNull(viewModel.availableUpdate.value)
    }

    /**
     * 调多少次都只查一次；关掉后再调也不会重新提示。
     * However often it is called it checks once; calling again after dismissing does not offer again.
     */
    @Test
    fun checksOnlyOnce() = runTest {
        val server = FakeServer(gitHubTagName = "v1.1.0")
        val viewModel = makeViewModel(server = server)

        viewModel.loadIfNeeded()
        viewModel.loadIfNeeded()
        advanceUntilIdle()
        viewModel.dismissUpdate()
        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(1, server.requestCount)
        assertNull(viewModel.availableUpdate.value)
    }

    /**
     * 不比当前新（同一个版本）：不提示。
     * Not newer (the same version): nothing offered.
     */
    @Test
    fun sameVersionIsNotOffered() = runTest {
        val server = FakeServer(gitHubTagName = "v1.0.0")
        val viewModel = makeViewModel(server = server)

        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(1, server.requestCount)
        assertNull(viewModel.availableUpdate.value)
    }

    /**
     * 没发布过正式版（GitHub、后端都 404）：不提示。
     * No full release yet (GitHub and the backend both 404): nothing offered.
     */
    @Test
    fun noReleaseIsNotOffered() = runTest {
        val server = FakeServer(gitHubTagName = null)
        val viewModel = makeViewModel(server = server)

        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(2, server.requestCount)
        assertNull(viewModel.availableUpdate.value)
    }

    /**
     * 两边都失败：不出声，不提示。
     * Both sources fail: silent, nothing offered.
     */
    @Test
    fun failureIsSilent() = runTest {
        val server = FakeServer(gitHubTagName = "v1.1.0", failsEverything = true)
        val viewModel = makeViewModel(server = server)

        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(2, server.requestCount)
        assertNull(viewModel.availableUpdate.value)
    }

    /**
     * 用户忽略过这个版本：不提示；出了比它新的版本照样提示。
     * The user skipped this version: nothing offered; a version newer than it is still offered.
     */
    @Test
    fun skippedVersionIsNotOfferedButNewerOneIs() = runTest {
        val repository = SettingsRepository(dataStore = InMemoryPreferencesDataStore())
        repository.setSkippedUpdateVersion("1.1.0")
        val skippedViewModel = makeViewModel(
            server = FakeServer(gitHubTagName = "v1.1.0"),
            settingsRepository = repository,
        )
        val newerViewModel = makeViewModel(
            server = FakeServer(gitHubTagName = "v1.2.0"),
            settingsRepository = repository,
        )

        skippedViewModel.loadIfNeeded()
        newerViewModel.loadIfNeeded()
        advanceUntilIdle()

        assertNull(skippedViewModel.availableUpdate.value)
        assertEquals("1.2.0", newerViewModel.availableUpdate.value?.versionName)
    }

    // MARK: - 稍后、忽略 / Later and Skip

    /**
     * 「稍后」：清掉提示，不写设置。
     * "Later": clears the offer without writing any setting.
     */
    @Test
    fun dismissClearsWithoutSaving() = runTest {
        val repository = SettingsRepository(dataStore = InMemoryPreferencesDataStore())
        val viewModel = makeViewModel(server = FakeServer(gitHubTagName = "v1.1.0"), settingsRepository = repository)
        viewModel.loadIfNeeded()
        advanceUntilIdle()

        viewModel.dismissUpdate()
        advanceUntilIdle()

        assertNull(viewModel.availableUpdate.value)
        assertNull(repository.settings.first().skippedUpdateVersion)
    }

    /**
     * 「忽略」：马上清掉提示，并记下这个版本号。
     * "Skip": clears the offer at once and records the version.
     */
    @Test
    fun skipClearsAndSavesTheVersion() = runTest {
        val repository = SettingsRepository(dataStore = InMemoryPreferencesDataStore())
        val viewModel = makeViewModel(server = FakeServer(gitHubTagName = "v1.1.0"), settingsRepository = repository)
        viewModel.loadIfNeeded()
        advanceUntilIdle()

        viewModel.skipUpdate()
        val offerRightAfterSkip = viewModel.availableUpdate.value
        advanceUntilIdle()

        assertNull(offerRightAfterSkip)
        assertEquals("1.1.0", repository.settings.first().skippedUpdateVersion)
    }

    // MARK: - 辅助 / Helpers

    /**
     * 假服务器：GitHub 回 [gitHubTagName] 的正式版（`null` 回 404），后端一律 404；[failsEverything] 时两边都回 503。
     * A fake server: GitHub answers with a full release tagged [gitHubTagName] (404 when `null`) and the backend
     * always 404s; with [failsEverything] both answer 503.
     */
    private class FakeServer(
        private val gitHubTagName: String?,
        private val failsEverything: Boolean = false,
    ) {

        /** 收到的请求数（GitHub 和后端一起算）。 */
        var requestCount = 0
            private set

        /** 回答一个请求。 */
        fun respondTo(scope: MockRequestHandleScope, request: HttpRequestData): HttpResponseData {
            requestCount += 1
            if (failsEverything) {
                return scope.respond(content = "unavailable", status = HttpStatusCode.ServiceUnavailable)
            }
            val isGitHub = request.url.host == "api.github.com"
            if (!isGitHub || gitHubTagName == null) {
                return scope.respond(content = "", status = HttpStatusCode.NotFound)
            }
            val releaseJson = """
                {
                  "tag_name": "$gitHubTagName",
                  "body": "",
                  "html_url": "https://github.com/JohnWes7/steaL/releases/tag/$gitHubTagName",
                  "assets": []
                }
            """.trimIndent()
            val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
            return scope.respond(content = releaseJson, status = HttpStatusCode.OK, headers = jsonHeaders)
        }
    }

    /**
     * 建一个 [AppUpdateViewModel]：请求由 [server] 回答，假引擎跑在测试的调度器上；默认当前版本 `1.0.0`、全新的设置。
     * Builds an [AppUpdateViewModel] whose requests [server] answers, with the mock engine on the test's scheduler;
     * by default running version `1.0.0` with fresh settings.
     */
    private fun TestScope.makeViewModel(
        server: FakeServer,
        appVersionName: String = "1.0.0",
        settingsRepository: SettingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
    ): AppUpdateViewModel {
        val engineDispatcher = StandardTestDispatcher(testScheduler)
        val engine = MockEngine.create {
            dispatcher = engineDispatcher
            addHandler { request -> server.respondTo(scope = this, request = request) }
        }
        val client = HttpClient(engine) {
            installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
        }
        val appUpdateApi = AppUpdateApi(client = client, backendBaseUrl = "https://backend.test/v1")
        val viewModel = AppUpdateViewModel(
            settingsRepository = settingsRepository,
            appUpdateApi = appUpdateApi,
            appVersionName = appVersionName,
        )
        return viewModel
    }
}
