package io.github.johnwes7.steal.shared.viewmodels

import io.github.johnwes7.steal.shared.models.app.LoadError
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.models.settings.AppSettings
import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.InMemoryPreferencesDataStore
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.viewmodels.SettingsViewModel.UpdateCheckState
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * [SettingsViewModel] 的测试：读到之前是 `null`、别处改了设置也跟着变，以及手动检查更新的各种结果。
 * Tests for [SettingsViewModel]: `null` until read, following changes made elsewhere, and each outcome of the
 * manual update check.
 *
 * [SettingsViewModel.settings] 只在有人收集时才读（`WhileSubscribed`），测试在 `backgroundScope` 里收集它，代替界面。
 * [SettingsViewModel.settings] only reads while collected (`WhileSubscribed`), so tests collect it in
 * `backgroundScope` in place of the UI.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * 读到之前是 `null`，读到后是当前设置。
     * `null` until read, then the current settings.
     */
    @Test
    fun settingsAreNullUntilRead() = runTest {
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
        )
        val initialSettings = viewModel.settings.value

        collectSettings(viewModel)
        advanceUntilIdle()

        assertNull(initialSettings)
        assertEquals(AppSettings.DEFAULT, viewModel.settings.value)
    }

    /**
     * 在别的页面（地区单选页）改了地区，这里也换成新的值。
     * A region changed on another screen (the region page) shows up here too.
     */
    @Test
    fun followsChangesMadeElsewhere() = runTest {
        val repository = SettingsRepository(dataStore = InMemoryPreferencesDataStore())
        val viewModel = makeViewModel(settingsRepository = repository)
        collectSettings(viewModel)
        advanceUntilIdle()

        repository.setRegion(AppRegion.UnitedKingdom)
        advanceUntilIdle()

        assertEquals(AppRegion.UnitedKingdom, viewModel.settings.value?.region)
    }


    // MARK: - 手动检查更新 / Manual update check

    /**
     * GitHub 上的正式版比当前新：`Available`，带上那个版本。
     * The full release on GitHub is newer than the running one: `Available`, carrying that version.
     */
    @Test
    fun newerReleaseIsAvailable() = runTest {
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            handler = { request -> respondGitHubRelease(request = request, tagName = "v1.1.0") },
        )

        viewModel.checkForUpdates()
        val state = viewModel.updateCheckState.first { state -> state !is UpdateCheckState.Checking }

        val availableState = assertIs<UpdateCheckState.Available>(state)
        assertEquals("1.1.0", availableState.update.versionName)
    }

    /**
     * 最新正式版就是当前版本：`UpToDate`。
     * The latest full release is the running version: `UpToDate`.
     */
    @Test
    fun sameReleaseIsUpToDate() = runTest {
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            handler = { request -> respondGitHubRelease(request = request, tagName = "v1.0.0") },
        )

        viewModel.checkForUpdates()
        val state = viewModel.updateCheckState.first { state -> state !is UpdateCheckState.Checking }

        assertEquals(UpdateCheckState.UpToDate, state)
    }

    /**
     * 还没发布过正式版（GitHub、后端都 404）也算 `UpToDate`，不是失败。
     * No full release yet (GitHub and the backend both 404) is `UpToDate` too, not a failure.
     */
    @Test
    fun noReleaseIsUpToDate() = runTest {
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
        )

        viewModel.checkForUpdates()
        val state = viewModel.updateCheckState.first { state -> state !is UpdateCheckState.Checking }

        assertEquals(UpdateCheckState.UpToDate, state)
    }

    /**
     * 两边都失败：`Failed`，错误按 GitHub 的状态码归成 `Server`；关掉后回到 `Idle`。
     * Both sources fail: `Failed`, classified as `Server` with GitHub's status code; dismissing returns to `Idle`.
     */
    @Test
    fun failureIsFailedAndDismissReturnsToIdle() = runTest {
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            handler = { _ -> respond(content = "unavailable", status = HttpStatusCode.ServiceUnavailable) },
        )

        viewModel.checkForUpdates()
        val state = viewModel.updateCheckState.first { state -> state !is UpdateCheckState.Checking }
        viewModel.dismissUpdateCheckResult()

        assertEquals(UpdateCheckState.Failed(LoadError.Server(503)), state)
        assertEquals(UpdateCheckState.Idle, viewModel.updateCheckState.value)
    }

    /**
     * 请求在途中时再点一下不发第二个请求，「关掉」也不会把 `Checking` 清掉。
     * While a request is in flight, a second tap sends nothing and dismissing does not clear `Checking`.
     */
    @Test
    fun checkingIgnoresSecondTapAndDismiss() = runTest {
        val gate = CompletableDeferred<Unit>()
        var gitHubRequestCount = 0
        val viewModel = makeViewModel(
            settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            handler = { request ->
                if (request.url.host == "api.github.com") {
                    gitHubRequestCount += 1
                }
                gate.await()
                respond(content = "", status = HttpStatusCode.NotFound)
            },
        )

        viewModel.checkForUpdates()
        advanceUntilIdle()
        viewModel.checkForUpdates()
        viewModel.dismissUpdateCheckResult()
        val stateWhileChecking = viewModel.updateCheckState.value
        gate.complete(Unit)
        val finalState = viewModel.updateCheckState.first { state -> state !is UpdateCheckState.Checking }

        assertEquals(UpdateCheckState.Checking, stateWhileChecking)
        assertEquals(UpdateCheckState.UpToDate, finalState)
        assertEquals(1, gitHubRequestCount)
    }

    // MARK: - 辅助 / Helpers

    /**
     * 建一个读 [settingsRepository] 的 [SettingsViewModel]，当前版本是 `1.0.0`；检查更新的请求由 [handler] 回答，
     * 默认对所有请求都回 404（没发布过正式版）。
     * Builds a [SettingsViewModel] reading [settingsRepository], running version `1.0.0`; [handler] answers the
     * update check's requests, by default a 404 for everything (no full release yet).
     */
    private fun makeViewModel(
        settingsRepository: SettingsRepository,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { _ ->
            respond(content = "", status = HttpStatusCode.NotFound)
        },
    ): SettingsViewModel {
        val engine = MockEngine(handler)
        val client = HttpClient(engine) {
            installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
        }
        val appUpdateApi = AppUpdateApi(client = client, backendBaseUrl = "https://backend.test/v1")
        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            appUpdateApi = appUpdateApi,
            appVersionName = "1.0.0",
        )
        return viewModel
    }

    /**
     * GitHub 的请求回一个 [tagName] 的正式版，其他请求回 404。
     * Answers GitHub's request with a full release tagged [tagName], and anything else with 404.
     */
    private fun MockRequestHandleScope.respondGitHubRelease(request: HttpRequestData, tagName: String): HttpResponseData {
        if (request.url.host != "api.github.com") {
            return respond(content = "", status = HttpStatusCode.NotFound)
        }
        val releaseJson = """
            {
              "tag_name": "$tagName",
              "body": "",
              "html_url": "https://github.com/JohnWes7/steaL/releases/tag/$tagName",
              "assets": []
            }
        """.trimIndent()
        val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
        return respond(content = releaseJson, status = HttpStatusCode.OK, headers = jsonHeaders)
    }

    /**
     * 代替界面一直收集 [SettingsViewModel.settings]，测试结束时自动停止。
     * Keeps collecting [SettingsViewModel.settings] in place of the UI, stopping when the test ends.
     */
    private fun TestScope.collectSettings(viewModel: SettingsViewModel) {
        backgroundScope.launch {
            viewModel.settings.collect { _ -> }
        }
    }
}
