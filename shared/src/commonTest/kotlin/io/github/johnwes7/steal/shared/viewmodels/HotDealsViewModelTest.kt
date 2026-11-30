package io.github.johnwes7.steal.shared.viewmodels

import io.github.johnwes7.steal.shared.models.app.DealGenre
import io.github.johnwes7.steal.shared.models.app.HomeDealItem
import io.github.johnwes7.steal.shared.models.app.HomeDealItem.SteamLink
import io.github.johnwes7.steal.shared.models.app.LoadError
import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.services.InMemoryPreferencesDataStore
import io.github.johnwes7.steal.shared.services.InMemoryWishlistDao
import io.github.johnwes7.steal.shared.services.ItadApi
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.services.SteamApi
import io.github.johnwes7.steal.shared.services.SteamAppIDResolver
import io.github.johnwes7.steal.shared.services.WishlistRepository
import io.github.johnwes7.steal.shared.services.installAppPlugins
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel.DealLoadState
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel.NextPageState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.cache.storage.CacheStorage
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * [HotDealsViewModel] 的状态测试：一个假引擎扮演 ITAD，按 offset 一页两条回答 deals，并回答 lookup，不联网。
 * State tests for [HotDealsViewModel]: one mock engine plays ITAD, answering deals two per page by offset and the
 * lookups, without the network.
 *
 * 调度器和等状态的写法同 `GamesViewModelTest`。
 * The dispatcher setup and the way tests wait for state follow `GamesViewModelTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HotDealsViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // MARK: - 第一页 / First page

    /**
     * 第一页按热度、每页 20 条、只要 Steam 激活的游戏、不带类型；先发布再补 appID，记下下一页的位置。
     * The first page asks for 20 Steam-activated games by popularity with no genre; it is published, then the
     * appIDs resolve, and the next page's offset is kept.
     */
    @Test
    fun firstPageLoadsThenResolvesAppIDs() = runTest {
        val servers = FakeServers()
        val viewModel = servers.makeViewModel()

        viewModel.loadIfNeeded()

        val settled = viewModel.dealState.first { state -> isSettled(state) } as DealLoadState.Loaded
        assertEquals(listOf("AU-all-0-found", "AU-all-0-missing"), itadUUIDs(settled))
        assertEquals(listOf(SteamLink.Resolved(appID = FOUND_APP_ID), SteamLink.NotFound), steamLinks(settled))
        assertEquals(2, settled.nextOffset)

        val sent = servers.sentBodies.value.single()
        assertEquals(20, sent.getValue("limit").jsonPrimitive.int)
        assertEquals("-hot", sent.getValue("sort").jsonPrimitive.content)
        val filter = sent.getValue("filter").jsonObject
        assertEquals("[1]", filter.getValue("type").toString())
        assertEquals("[61]", filter.getValue("drm").toString())
        assertNull(filter["tags"])
    }

    /**
     * 页面每次出现都调 `loadIfNeeded`，第二次不再请求。
     * The page calls `loadIfNeeded` on every appearance; the second call requests nothing.
     */
    @Test
    fun secondLoadIfNeededDoesNotRequestAgain() = runTest {
        val servers = FakeServers()
        val viewModel = servers.makeViewModel()

        viewModel.loadIfNeeded()
        viewModel.dealState.first { state -> isSettled(state) }
        viewModel.loadIfNeeded()
        advanceUntilIdle()

        assertEquals(listOf("AU/all/0"), servers.dealsRequests.value)
    }

    /**
     * 第一页失败是 `Failed(Server(500))`；重试按同样的条件重新请求并成功。
     * A failed first page is `Failed(Server(500))`; the retry requests the same conditions again and succeeds.
     */
    @Test
    fun firstPageFailureThenRetry() = runTest {
        val servers = FakeServers()
        servers.failingOffsets.add(0)
        val viewModel = servers.makeViewModel()

        viewModel.loadIfNeeded()
        val failed = viewModel.dealState.first { state -> state is DealLoadState.Failed }
        assertEquals(DealLoadState.Failed(error = LoadError.Server(statusCode = 500)), failed)

        servers.failingOffsets.clear()
        viewModel.retry()

        val settled = viewModel.dealState.first { state -> isSettled(state) }
        assertEquals(listOf("AU-all-0-found", "AU-all-0-missing"), itadUUIDs(settled))
        assertEquals(listOf("AU/all/0", "AU/all/0"), servers.dealsRequests.value)
    }

    // MARK: - 下一页 / Next page

    /**
     * 下一页拼在后面；只查这一页的 appID，前面的不重查；最后一页之后没有下一页。
     * The next page is appended; only its appIDs are looked up, not the earlier ones; after the last page there is
     * no next page.
     */
    @Test
    fun nextPageAppendsAndResolvesOnlyItsRows() = runTest {
        val servers = FakeServers()
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        viewModel.dealState.first { state -> isSettled(state) }

        viewModel.loadNextPage()

        val settled = viewModel.dealState.first { state -> isSettled(state) && itadUUIDs(state).size == 4 }
        val expectedUUIDs = listOf("AU-all-0-found", "AU-all-0-missing", "AU-all-2-found", "AU-all-2-missing")
        assertEquals(expectedUUIDs, itadUUIDs(settled))
        assertNull((settled as DealLoadState.Loaded).nextOffset)
        assertEquals(NextPageState.Idle, viewModel.nextPageState.value)
        assertEquals(listOf("AU-all-2-found", "AU-all-2-missing"), servers.lookedUpUUIDs.value.last())
    }

    /**
     * 新一页带着已有的游戏（热度排序变了）：重复的不再加一次。
     * A new page repeats a game already listed (the popularity order shifted): the repeat isn't added again.
     */
    @Test
    fun nextPageDropsRepeatedGames() = runTest {
        val servers = FakeServers()
        servers.repeatsFirstGame = true
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        viewModel.dealState.first { state -> isSettled(state) }

        viewModel.loadNextPage()

        val settled = viewModel.dealState.first { state -> isSettled(state) && itadUUIDs(state).size > 2 }
        val expectedUUIDs = listOf("AU-all-0-found", "AU-all-0-missing", "AU-all-2-found", "AU-all-2-missing")
        assertEquals(expectedUUIDs, itadUUIDs(settled))
    }

    /**
     * 下一页失败：列表留着、状态是 `Failed`；自动加载不再请求，按钮的重试会请求并成功。
     * A failed next page keeps the list and becomes `Failed`; the automatic load requests nothing, while the
     * button's retry requests again and succeeds.
     */
    @Test
    fun nextPageFailureKeepsListUntilRetry() = runTest {
        val servers = FakeServers()
        servers.failingOffsets.add(2)
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        val firstPage = viewModel.dealState.first { state -> isSettled(state) }

        viewModel.loadNextPage()
        viewModel.nextPageState.first { state -> state == NextPageState.Failed }
        assertSame(firstPage, viewModel.dealState.value)

        viewModel.loadNextPageIfNeeded()
        advanceUntilIdle()
        assertEquals(listOf("AU/all/0", "AU/all/2"), servers.dealsRequests.value)

        servers.failingOffsets.clear()
        viewModel.loadNextPage()
        viewModel.dealState.first { state -> isSettled(state) && itadUUIDs(state).size == 4 }
        assertEquals(NextPageState.Idle, viewModel.nextPageState.value)
    }

    /**
     * 没有下一页时，两个加载入口都不请求。
     * With no next page, neither loading entry point requests anything.
     */
    @Test
    fun noNextPageRequestsNothing() = runTest {
        val servers = FakeServers()
        servers.pageCount = 1
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        val settled = viewModel.dealState.first { state -> isSettled(state) }
        assertNull((settled as DealLoadState.Loaded).nextOffset)

        viewModel.loadNextPageIfNeeded()
        viewModel.loadNextPage()
        advanceUntilIdle()

        assertEquals(listOf("AU/all/0"), servers.dealsRequests.value)
    }

    // MARK: - 换条件 / New conditions

    /**
     * 下一页还在途中就换了类型：旧请求被取消，列表是新类型的第一页，请求带上类型标签，下一页回到 `Idle`。
     * The genre changes while a next page is in flight: the old request is cancelled, the list is the new genre's
     * first page, the request carries the genre tag, and the next page is back to `Idle`.
     */
    @Test
    fun genreChangeCancelsInFlightNextPage() = runTest {
        val servers = FakeServers()
        servers.dealsGates["AU/all/2"] = CompletableDeferred()
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        viewModel.dealState.first { state -> isSettled(state) }
        viewModel.loadNextPage()
        servers.dealsRequests.first { requests -> requests.contains("AU/all/2") }

        viewModel.selectGenre(DealGenre.Rpg)

        val settled = viewModel.dealState.first { state -> isSettled(state) && itadUUIDs(state).first().contains("RPG") }
        assertEquals(listOf("AU-RPG-0-found", "AU-RPG-0-missing"), itadUUIDs(settled))
        assertEquals(DealGenre.Rpg, viewModel.selectedGenre.value)
        assertEquals(NextPageState.Idle, viewModel.nextPageState.value)
        val sentTags = servers.sentBodies.value.last().getValue("filter").jsonObject.getValue("tags")
        assertEquals("[\"RPG\"]", sentTags.toString())
        servers.cancelledRequests.first { requests -> requests.contains("AU/all/2") }
        assertSame(settled, viewModel.dealState.value)
    }

    /**
     * 在设置里换地区：按新地区从第一页重新加载，类型保持不变。
     * Changing the region in the settings reloads from the first page for the new region, keeping the genre.
     */
    @Test
    fun regionChangeReloadsKeepingGenre() = runTest {
        val settings = SettingsRepository(dataStore = InMemoryPreferencesDataStore())
        val servers = FakeServers()
        val viewModel = servers.makeViewModel(settingsRepository = settings)
        viewModel.selectGenre(DealGenre.Indie)
        viewModel.loadIfNeeded()
        viewModel.dealState.first { state -> isSettled(state) }

        settings.setRegion(AppRegion.UnitedStates)

        val settled = viewModel.dealState.first { state -> isSettled(state) && itadUUIDs(state).first().startsWith("US") }
        assertEquals(listOf("US-Indie-0-found", "US-Indie-0-missing"), itadUUIDs(settled))
    }

    // MARK: - appID 与愿望单 / AppIDs and wishlist

    /**
     * 补 appID 失败：卡片是 `Failed`；重试只把它们查回来。
     * A failed appID lookup leaves the cards `Failed`; the retry looks just them up again.
     */
    @Test
    fun retryAppIDsResolvesFailedRows() = runTest {
        val servers = FakeServers()
        servers.lookupStatus = HttpStatusCode.InternalServerError
        val viewModel = servers.makeViewModel()
        viewModel.loadIfNeeded()
        val failed = viewModel.dealState.first { state -> isSettled(state) }
        assertEquals(listOf(SteamLink.Failed, SteamLink.Failed), steamLinks(failed))

        servers.lookupStatus = HttpStatusCode.OK
        viewModel.retryAppIDs()

        val settled = viewModel.dealState.first { state ->
            steamLinks(state).none { link -> link == SteamLink.Failed || link == SteamLink.Pending }
        }
        assertEquals(listOf(SteamLink.Resolved(appID = FOUND_APP_ID), SteamLink.NotFound), steamLinks(settled))
        assertEquals(2, (settled as DealLoadState.Loaded).nextOffset)
    }

    /**
     * 点心形加入愿望单，已知低价记成这张卡的折扣和当前地区；再点移出。
     * Tapping the heart adds the game with this card's sale and the current region as the known low; tapping again
     * removes it.
     */
    @Test
    fun toggleAddsDealThenRemoves() = runTest {
        val servers = FakeServers()
        val wishlistDao = InMemoryWishlistDao()
        val viewModel = servers.makeViewModel(wishlistDao = wishlistDao)
        viewModel.loadIfNeeded()
        val settled = viewModel.dealState.first { state -> isSettled(state) }
        val foundItem = itemWithUUID(state = settled, uuid = "AU-all-0-found")

        viewModel.toggleWishlist(item = foundItem)

        viewModel.savedAppIDs.first { appIDs -> appIDs == setOf(FOUND_APP_ID) }
        val saved = wishlistDao.rows.value.single()
        assertEquals("AU-all-0-found", saved.itadID)
        assertEquals(WishlistItem.KnownPrice(amount = 999, region = AppRegion.Australia), saved.knownLow)

        viewModel.toggleWishlist(item = foundItem)

        viewModel.savedAppIDs.first { appIDs -> appIDs.isEmpty() }
    }

    // MARK: - 小工具 / Helpers

    private fun itemWithUUID(state: DealLoadState, uuid: String): HomeDealItem {
        val loaded = state as DealLoadState.Loaded
        return loaded.items.first { item -> item.itadUUID == uuid }
    }

    /**
     * [state] 是不是已发布、且每条的 appID 都查完了。
     * Whether [state] is published with every row's appID settled.
     */
    private fun isSettled(state: DealLoadState): Boolean {
        if (state !is DealLoadState.Loaded) {
            return false
        }
        return state.items.none { item -> item.steam == SteamLink.Pending }
    }

    private fun steamLinks(state: DealLoadState): List<SteamLink> {
        if (state !is DealLoadState.Loaded) {
            return emptyList()
        }
        return state.items.map { item -> item.steam }
    }

    private fun itadUUIDs(state: DealLoadState): List<String> {
        if (state !is DealLoadState.Loaded) {
            return emptyList()
        }
        return state.items.map { item -> item.itadUUID }
    }

    // MARK: - 假服务器 / Fake servers

    /**
     * 一次测试里的假 ITAD。deals 一页两条：`<地区>-<类型>-<offset>-found` 在 lookup 里有 `app/100`，`-missing` 没有；
     * 类型没选是 `all`。每个请求记成 `<地区>/<类型>/<offset>`。
     * The fake ITAD for one test. Deals come two per page: `<region>-<genre>-<offset>-found` has `app/100` in the
     * lookup and `-missing` has none; no genre is `all`. Each request is recorded as `<region>/<genre>/<offset>`.
     */
    private class FakeServers {

        /** 一共几页 / How many pages there are. */
        var pageCount: Int = 2

        /** 为 `true` 时第二页起多带一条第一页的游戏 / When `true`, later pages also carry the first page's game. */
        var repeatsFirstGame: Boolean = false

        /** 回答 500 的 offset / The offsets answered with 500. */
        val failingOffsets = mutableSetOf<Int>()

        /** 按请求卡住 deals 的闸门 / Gates holding deals requests, by request. */
        val dealsGates = mutableMapOf<String, CompletableDeferred<Unit>>()

        /** lookup 接口的状态码 / The lookup endpoint's status code. */
        var lookupStatus: HttpStatusCode = HttpStatusCode.OK

        /** 收到的 deals 请求，按顺序 / The deals requests received, in order. */
        val dealsRequests = MutableStateFlow<List<String>>(emptyList())

        /** 收到的 deals 请求体 / The deals request bodies received. */
        val sentBodies = MutableStateFlow<List<JsonObject>>(emptyList())

        /** 在闸门上被取消的 deals 请求 / The deals requests cancelled at their gates. */
        val cancelledRequests = MutableStateFlow<List<String>>(emptyList())

        /** 每次 lookup 查的 UUID / The UUIDs of each lookup. */
        val lookedUpUUIDs = MutableStateFlow<List<List<String>>>(emptyList())

        /**
         * 建一个连着这个假服务器的 [HotDealsViewModel]，Service 用和正式 App 一样的插件配置。
         * Builds a [HotDealsViewModel] wired to this fake server, with services using the app's real plugin setup.
         */
        fun makeViewModel(
            settingsRepository: SettingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            wishlistDao: InMemoryWishlistDao = InMemoryWishlistDao(),
        ): HotDealsViewModel {
            val engine = MockEngine { request -> answer(request) }
            val client = HttpClient(engine) {
                installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
            }
            val itadApi = ItadApi(client = client, apiKey = "test-key")
            val steamApi = SteamApi(client = client)
            val resolver = SteamAppIDResolver(itadApi = itadApi, steamApi = steamApi)
            return HotDealsViewModel(
                itadApi = itadApi,
                steamAppIDResolver = resolver,
                settingsRepository = settingsRepository,
                wishlistRepository = WishlistRepository(wishlistDao = wishlistDao),
            )
        }

        private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
            val path = request.url.encodedPath
            if (path == "/deals/v2") {
                return answerDeals(request)
            }
            if (path.startsWith("/lookup/shop/")) {
                return answerLookup(request)
            }
            error("没想到的请求 / Unexpected request: ${request.url}")
        }

        /**
         * 回答 deals：记下请求，有闸门就等；失败的 offset 回 500，否则回这一页。
         * Answers deals: records the request and waits at its gate if any; a failing offset gets 500, otherwise
         * the page.
         */
        private suspend fun MockRequestHandleScope.answerDeals(request: HttpRequestData): HttpResponseData {
            // 1. 读出地区、类型、offset 并记下
            // 1. Read the region, genre and offset, and record them
            val sentText = request.body.toByteArray().decodeToString()
            val sent = Json.parseToJsonElement(sentText).jsonObject
            val country = sent.getValue("country").jsonPrimitive.content
            val offset = sent.getValue("offset").jsonPrimitive.int
            val tags = sent.getValue("filter").jsonObject["tags"]
            val genre = if (tags == null) {
                "all"
            } else {
                tags.jsonArray.first().jsonPrimitive.content
            }
            val key = "$country/$genre/$offset"
            dealsRequests.update { requests -> requests + key }
            sentBodies.update { bodies -> bodies + sent }

            // 2. 有闸门就等
            // 2. Wait at the gate if any
            val gate = dealsGates[key]
            if (gate != null) {
                try {
                    gate.await()
                } catch (cancellation: CancellationException) {
                    cancelledRequests.update { requests -> requests + key }
                    throw cancellation
                }
            }

            // 3. 回答
            // 3. Answer
            if (offset in failingOffsets) {
                return respond(content = "", status = HttpStatusCode.InternalServerError, headers = JSON_HEADERS)
            }
            val body = pageBody(prefix = "$country-$genre", offset = offset)
            return respond(content = body, status = HttpStatusCode.OK, headers = JSON_HEADERS)
        }

        private fun pageBody(prefix: String, offset: Int): String {
            val deals = mutableListOf<String>()
            if (repeatsFirstGame && offset > 0) {
                deals.add(dealJSON(id = "$prefix-0-found"))
            }
            deals.add(dealJSON(id = "$prefix-$offset-found"))
            deals.add(dealJSON(id = "$prefix-$offset-missing"))
            val list = deals.joinToString(separator = ",")

            val nextOffset = offset + 2
            val hasMore = nextOffset < pageCount * 2
            return """{"nextOffset":$nextOffset,"hasMore":$hasMore,"list":[$list]}"""
        }

        /**
         * 回答 lookup：记下查的 UUID；成功时 `-found` 结尾的给 `app/100`，其余给 `null`。
         * Answers a lookup: records the UUIDs; on success, those ending in `-found` get `app/100` and the rest
         * `null`.
         */
        private suspend fun MockRequestHandleScope.answerLookup(request: HttpRequestData): HttpResponseData {
            val sentText = request.body.toByteArray().decodeToString()
            val uuids = Json.parseToJsonElement(sentText).jsonArray.map { element -> element.jsonPrimitive.content }
            lookedUpUUIDs.update { lookups -> lookups + listOf(uuids) }

            if (lookupStatus != HttpStatusCode.OK) {
                return respond(content = "", status = lookupStatus, headers = JSON_HEADERS)
            }

            val entries = uuids.map { uuid -> lookupEntry(uuid = uuid) }
            val body = entries.joinToString(separator = ",", prefix = "{", postfix = "}")
            return respond(content = body, status = HttpStatusCode.OK, headers = JSON_HEADERS)
        }

        private fun lookupEntry(uuid: String): String {
            if (uuid.endsWith("-found")) {
                return "\"$uuid\":[\"app/$FOUND_APP_ID\"]"
            }
            return "\"$uuid\":null"
        }

        /**
         * 一条最小的 deal（同 `GamesViewModelTest`）。
         * One minimal deal (as in `GamesViewModelTest`).
         */
        private fun dealJSON(id: String): String {
            return """
            {
              "id": "$id", "slug": "$id", "title": "$id", "type": "game", "mature": false,
              "assets": { "banner400": "https://example.com/banner400.jpg" },
              "deal": {
                "shop": { "id": 61, "name": "Steam" },
                "price": { "amount": 9.99, "amountInt": 999, "currency": "AUD" },
                "regular": { "amount": 19.99, "amountInt": 1999, "currency": "AUD" },
                "cut": 50,
                "drm": [ { "id": 61, "name": "Steam" } ],
                "platforms": [],
                "timestamp": "2026-11-18T00:00:00+01:00",
                "url": "https://itad.link/example/"
              }
            }
            """
        }
    }

    private companion object {

        /** `-found` 查到的 appID / The appID `-found` resolves to. */
        const val FOUND_APP_ID = 100

        /** JSON 响应头 / The JSON response header. */
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
