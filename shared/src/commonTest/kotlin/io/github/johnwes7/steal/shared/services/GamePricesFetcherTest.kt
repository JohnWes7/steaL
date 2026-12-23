package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.services.GamePrices.LowsSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.cache.storage.CacheStorage
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * [GamePricesFetcher] 选历史低价的测试：一个假引擎扮演 ITAD，按路径回答，不联网。
 * Tests for how [GamePricesFetcher] picks the historical lows: a mock engine plays ITAD, answering by path, without the
 * network.
 */
class GamePricesFetcherTest {

    /**
     * 土耳其：历史低价换成从 Steam 变价记录算出的美元价，变价记录只查一次。
     * Turkey: the historical lows become the US dollar ones worked out from Steam's price changes, requested once.
     */
    @Test
    fun usdRegionUsesSteamLows() = runTest {
        val server = FakeItad()

        val result = server.makeFetcher().fetchPrices(uuid = GAME_UUID, region = AppRegion.Turkey, needsLows = true)

        assertNotNull(result)
        assertEquals(LowsSource.SteamOnly, result.lowsSource)
        val lows = result.prices.historyLow
        assertEquals(299, lows.all?.amountInt)
        assertEquals(299, lows.y1?.amountInt)
        assertEquals(359, lows.m3?.amountInt)
        assertEquals("USD", lows.all?.currency)
        assertEquals(listOf("TR/61"), server.historyRequests.value)
    }

    /**
     * 变价记录查失败：不抛错，报价照样返回，历史低价标成没有能用的。
     * The price changes fail: nothing is thrown, the offers still come back, and the lows are marked unusable.
     */
    @Test
    fun failedSteamLowsKeepOffers() = runTest {
        val server = FakeItad(historyStatus = HttpStatusCode.InternalServerError)

        val result = server.makeFetcher().fetchPrices(uuid = GAME_UUID, region = AppRegion.Turkey, needsLows = true)

        assertNotNull(result)
        assertEquals(LowsSource.Unavailable, result.lowsSource)
        assertEquals(1, result.prices.deals.size)
    }

    /**
     * 比价失败：抛出原异常，不管变价记录有没有查到。
     * The prices fail: the original exception is thrown whether or not the price changes were fetched.
     */
    @Test
    fun failedPricesThrow() = runTest {
        val server = FakeItad(pricesStatus = HttpStatusCode.InternalServerError)
        val fetcher = server.makeFetcher()

        for (region in listOf(AppRegion.Turkey, AppRegion.Australia)) {
            val error = assertFailsWith<ItadApiException> {
                fetcher.fetchPrices(uuid = GAME_UUID, region = region, needsLows = true)
            }
            assertEquals(500, error.statusCode)
        }
    }

    /**
     * 其他地区：直接用 ITAD 给的历史低价，不查变价记录。
     * Other regions: ITAD's own lows are used as they are, and the price changes are not requested.
     */
    @Test
    fun otherRegionsUseItadLows() = runTest {
        val server = FakeItad()

        val result = server.makeFetcher().fetchPrices(uuid = GAME_UUID, region = AppRegion.Australia, needsLows = true)

        assertNotNull(result)
        assertEquals(LowsSource.AllShops, result.lowsSource)
        assertEquals(999, result.prices.allTimeLow?.amountInt)
        assertEquals(emptyList(), server.historyRequests.value)
    }

    /**
     * 不需要历史低价（永久免费的游戏）：收美元的地区也不查变价记录。
     * The lows are not needed (a free-forever game): the price changes are not requested even where US dollars are
     * charged.
     */
    @Test
    fun skipsLowsWhenNotNeeded() = runTest {
        val server = FakeItad()
        val fetcher = server.makeFetcher()

        for (region in listOf(AppRegion.Turkey, AppRegion.Australia)) {
            val result = fetcher.fetchPrices(uuid = GAME_UUID, region = region, needsLows = false)
            assertEquals(LowsSource.Unavailable, result?.lowsSource)
        }
        assertEquals(emptyList(), server.historyRequests.value)
    }

    /**
     * ITAD 没有这个游戏的价格：返回 `null`，不管变价记录里有没有价格。
     * ITAD has no prices for the game: `null`, whatever the price changes hold.
     */
    @Test
    fun missingPricesAreNull() = runTest {
        val server = FakeItad(hasPrices = false)
        val fetcher = server.makeFetcher()

        for (region in listOf(AppRegion.Turkey, AppRegion.Australia)) {
            assertNull(fetcher.fetchPrices(uuid = GAME_UUID, region = region, needsLows = true))
        }
    }

    // MARK: - 假服务器 / Fake server

    /**
     * 固定在 2026-12-23 的时钟，和变价记录的样例对应。
     * A clock stopped at 2026-12-23, matching the sample price changes.
     */
    private object FixedClock : Clock {
        override fun now(): Instant = Instant.parse("2026-12-23T00:00:00Z")
    }

    /**
     * 一次测试里的假 ITAD：算汇率的参照游戏总是成功，被测的游戏按设好的内容回答。
     * The fake ITAD for one test: the reference game for the exchange rate always succeeds, and the tested game is
     * answered as configured.
     */
    private class FakeItad(
        val hasPrices: Boolean = true,
        val pricesStatus: HttpStatusCode = HttpStatusCode.OK,
        val historyStatus: HttpStatusCode = HttpStatusCode.OK,
    ) {

        /** 收到的被测游戏的变价记录请求，「地区/商店」/ Price change requests for the tested game, as "region/shop". */
        val historyRequests = MutableStateFlow<List<String>>(emptyList())

        /**
         * 建一个连着这个假服务器的 [GamePricesFetcher]。
         * Builds a [GamePricesFetcher] wired to this fake server.
         */
        fun makeFetcher(): GamePricesFetcher {
            val engine = MockEngine { request ->
                val country = request.url.parameters["country"]
                if (request.url.encodedPath == "/games/history/v2") {
                    if (request.url.parameters["id"] == ItadApi.RATE_REFERENCE_UUID) {
                        respond(content = REFERENCE_HISTORY, status = HttpStatusCode.OK, headers = JSON_HEADERS)
                    } else {
                        val shop = request.url.parameters["shops"]
                        historyRequests.update { requests -> requests + "$country/$shop" }
                        respond(content = GAME_HISTORY, status = historyStatus, headers = JSON_HEADERS)
                    }
                } else {
                    val sentBody = request.body.toByteArray().decodeToString()
                    if (ItadApi.RATE_REFERENCE_UUID in sentBody) {
                        respond(content = REFERENCE_PRICES, status = HttpStatusCode.OK, headers = JSON_HEADERS)
                    } else {
                        val body = if (hasPrices) GAME_PRICES else "[]"
                        respond(content = body, status = pricesStatus, headers = JSON_HEADERS)
                    }
                }
            }
            val client = HttpClient(engine) {
                installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
            }
            val itadApi = ItadApi(client = client, apiKey = "test-key")
            return GamePricesFetcher(itadApi = itadApi, clock = FixedClock)
        }
    }

    private companion object {

        /** 被测游戏的 ITAD UUID / The tested game's ITAD UUID. */
        const val GAME_UUID = "game-uuid"

        /** 参照游戏的变价记录：10 美元 / The reference game's price changes: 10 US dollars. */
        const val REFERENCE_HISTORY = """[
            {"timestamp":"2026-12-01T00:00:00Z","shop":{"id":61,"name":"Steam"},
             "deal":{"price":{"amount":10,"amountInt":1000,"currency":"USD"},
                     "regular":{"amount":10,"amountInt":1000,"currency":"USD"},"cut":0}}
        ]"""

        /** 参照游戏的比价：500 里拉，汇率就是 50 / The reference game's prices: 500 lira, so the rate is 50. */
        const val REFERENCE_PRICES = """[
            {"id":"${ItadApi.RATE_REFERENCE_UUID}","historyLow":{"all":null,"y1":null,"m3":null},"deals":[
                {"shop":{"id":61,"name":"Steam"},"price":{"amount":500,"amountInt":50000,"currency":"TRY"},
                 "regular":{"amount":500,"amountInt":50000,"currency":"TRY"},"cut":0,"voucher":null,"storeLow":null,
                 "flag":null,"drm":[],"platforms":[],"timestamp":"2026-12-01T00:00:00Z","expiry":null,
                 "url":"https://example.com/reference"}
            ]}
        ]"""

        /**
         * 这款游戏在土耳其 Steam 的变价记录：现价 3.59 美元，5 月最低 2.99，更早是里拉。
         * This game's price changes on Steam in Turkey: 3.59 US dollars now, a 2.99 low in May, and lira before that.
         */
        const val GAME_HISTORY = """[
            {"timestamp":"2026-12-17T19:21:04+01:00","shop":{"id":61,"name":"Steam"},
             "deal":{"price":{"amount":3.59,"amountInt":359,"currency":"USD"},
                     "regular":{"amount":5.99,"amountInt":599,"currency":"USD"},"cut":40}},
            {"timestamp":"2026-05-21T19:17:07+02:00","shop":{"id":61,"name":"Steam"},
             "deal":{"price":{"amount":5.99,"amountInt":599,"currency":"USD"},
                     "regular":{"amount":5.99,"amountInt":599,"currency":"USD"},"cut":0}},
            {"timestamp":"2026-05-14T19:18:22+02:00","shop":{"id":61,"name":"Steam"},
             "deal":{"price":{"amount":2.99,"amountInt":299,"currency":"USD"},
                     "regular":{"amount":5.99,"amountInt":599,"currency":"USD"},"cut":50}},
            {"timestamp":"2023-11-01T01:00:00+01:00","shop":{"id":61,"name":"Steam"},
             "deal":{"price":{"amount":24,"amountInt":2400,"currency":"TRY"},
                     "regular":{"amount":24,"amountInt":2400,"currency":"TRY"},"cut":0}}
        ]"""

        /** 被测游戏的比价：一条 Steam 报价，全史最低 9.99 / The tested game's prices: one Steam offer and a 9.99 all-time low. */
        const val GAME_PRICES = """[
            {"id":"$GAME_UUID","historyLow":{"all":{"amount":9.99,"amountInt":999,"currency":"AUD"},"y1":null,"m3":null},
             "deals":[
                {"shop":{"id":61,"name":"Steam"},"price":{"amount":19.99,"amountInt":1999,"currency":"AUD"},
                 "regular":{"amount":19.99,"amountInt":1999,"currency":"AUD"},"cut":0,"voucher":null,"storeLow":null,
                 "flag":null,"drm":[],"platforms":[],"timestamp":"2026-12-01T00:00:00Z","expiry":null,
                 "url":"https://example.com/steam"}
            ]}
        ]"""

        /** JSON 响应头 / The JSON response header. */
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
