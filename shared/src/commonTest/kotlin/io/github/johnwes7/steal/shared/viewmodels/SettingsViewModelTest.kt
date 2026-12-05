package io.github.johnwes7.steal.shared.viewmodels

import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.models.settings.AppSettings
import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.InMemoryPreferencesDataStore
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.services.installAppPlugins
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.cache.storage.CacheStorage
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertNull

/**
 * [SettingsViewModel] 的测试：读到之前是 `null`，别处改了设置也跟着变。
 * Tests for [SettingsViewModel]: `null` until read, and following changes made elsewhere.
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

    /**
     * 建一个读 [settingsRepository] 的 [SettingsViewModel]；检查更新的假服务器对所有请求都回 404（这两个测试不检查更新）。
     * Builds a [SettingsViewModel] reading [settingsRepository]; the update check's fake server answers every request
     * with 404 (these tests never check for updates).
     */
    private fun makeViewModel(settingsRepository: SettingsRepository): SettingsViewModel {
        val engine = MockEngine { _ -> respond(content = "", status = HttpStatusCode.NotFound) }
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
     * 代替界面一直收集 [SettingsViewModel.settings]，测试结束时自动停止。
     * Keeps collecting [SettingsViewModel.settings] in place of the UI, stopping when the test ends.
     */
    private fun TestScope.collectSettings(viewModel: SettingsViewModel) {
        backgroundScope.launch {
            viewModel.settings.collect { _ -> }
        }
    }
}
