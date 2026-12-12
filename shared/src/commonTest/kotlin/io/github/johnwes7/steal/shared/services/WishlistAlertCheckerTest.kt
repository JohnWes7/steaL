package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.models.app.WishlistAlert
import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.itad.ItadPrice
import io.github.johnwes7.steal.shared.models.itad.ItadPriceDeal
import io.github.johnwes7.steal.shared.models.itad.ItadShopRef
import io.github.johnwes7.steal.shared.models.settings.AppRegion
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 愿望单提醒检查的测试：只看数据的降价判断 [priceDropAction]，和 [WishlistAlertChecker.run] 整次检查
 * （假服务器 + 内存数据库 + 记下通知的假 notifier）。
 * Tests for the wishlist alert check: the data-only price-drop decision [priceDropAction], and full
 * [WishlistAlertChecker.run] passes (a fake server, an in-memory database and a fake notifier that records alerts).
 */
class WishlistAlertCheckerTest {

    /**
     * 一行收藏，只有 [knownLow] 由测试决定。
     * A wishlist item where only [knownLow] is up to the test.
     */
    private fun wishlistItem(knownLow: WishlistItem.KnownPrice?): WishlistItem {
        val item = WishlistItem(
            appID = 1245620,
            name = "ELDEN RING",
            headerImageURL = null,
            itadID = "018d937f-21e1-728e-86d7-9acb3c59f2bb",
            isComingSoon = false,
            releaseCheckedAt = null,
            knownLow = knownLow,
            addedAt = ADDED_AT,
        )
        return item
    }

    /**
     * Steam 上的一条澳区报价，现价 [amountInt]（最小货币单位），折扣 [cut]。
     * An Australian offer on Steam priced at [amountInt] (minor units) with a [cut] discount.
     */
    private fun steamDeal(amountInt: Int, cut: Int): ItadPriceDeal {
        val price = ItadPrice(amount = amountInt / 100.0, amountInt = amountInt, currency = "AUD")
        val regular = ItadPrice(amount = REGULAR_AMOUNT / 100.0, amountInt = REGULAR_AMOUNT, currency = "AUD")
        val deal = ItadPriceDeal(
            shop = ItadShopRef(id = ItadShopRef.STEAM_ID, name = "Steam"),
            price = price,
            regular = regular,
            cut = cut,
            voucher = null,
            storeLow = null,
            flag = null,
            drm = emptyList(),
            platforms = emptyList(),
            timestamp = "2026-12-12T00:00:00+00:00",
            expiry = null,
            url = "https://example.com/deal",
        )
        return deal
    }

    // MARK: - 没打折 / Not on sale

    /**
     * 回到原价时清掉已知最低价，别的地区留下的也清。
     * Back at full price, the known low is cleared, including one left by another region.
     */
    @Test
    fun fullPriceClearsKnownLow() {
        val sameRegionLow = WishlistItem.KnownPrice(amount = 3995, region = AppRegion.Australia)
        val otherRegionLow = WishlistItem.KnownPrice(amount = 2999, region = AppRegion.Europe)
        val deal = steamDeal(amountInt = REGULAR_AMOUNT, cut = 0)

        val sameRegionAction = priceDropAction(
            item = wishlistItem(knownLow = sameRegionLow),
            deal = deal,
            region = AppRegion.Australia,
        )
        val otherRegionAction = priceDropAction(
            item = wishlistItem(knownLow = otherRegionLow),
            deal = deal,
            region = AppRegion.Australia,
        )

        assertEquals(PriceDropAction.Clear, sameRegionAction)
        assertEquals(PriceDropAction.Clear, otherRegionAction)
    }

    /**
     * 没打折、也没有已知最低价：什么都不做。
     * Not on sale and no known low: nothing to do.
     */
    @Test
    fun fullPriceWithoutKnownLowKeeps() {
        val action = priceDropAction(
            item = wishlistItem(knownLow = null),
            deal = steamDeal(amountInt = REGULAR_AMOUNT, cut = 0),
            region = AppRegion.Australia,
        )

        assertEquals(PriceDropAction.Keep, action)
    }

    // MARK: - 在打折 / On sale

    /**
     * 在打折又没有已知最低价：提醒，并把现价和当前地区记下来。
     * On sale with no known low: alert, recording the price and the current region.
     */
    @Test
    fun saleWithoutKnownLowNotifies() {
        val action = priceDropAction(
            item = wishlistItem(knownLow = null),
            deal = steamDeal(amountInt = 3995, cut = 50),
            region = AppRegion.Australia,
        )

        val expectedKnownLow = WishlistItem.KnownPrice(amount = 3995, region = AppRegion.Australia)
        assertEquals(PriceDropAction.Notify(newKnownLow = expectedKnownLow), action)
    }

    /**
     * 别的地区记下的最低价不能比（货币不同），当作没有：就算数字更小也照样提醒。
     * A known low from another region can't be compared (another currency), so it counts as none: the alert fires
     * even though its number is smaller.
     */
    @Test
    fun knownLowFromAnotherRegionCountsAsNone() {
        val otherRegionLow = WishlistItem.KnownPrice(amount = 2999, region = AppRegion.Europe)

        val action = priceDropAction(
            item = wishlistItem(knownLow = otherRegionLow),
            deal = steamDeal(amountInt = 3995, cut = 50),
            region = AppRegion.Australia,
        )

        val expectedKnownLow = WishlistItem.KnownPrice(amount = 3995, region = AppRegion.Australia)
        assertEquals(PriceDropAction.Notify(newKnownLow = expectedKnownLow), action)
    }

    /**
     * 同一次打折里降得更多：再提醒一次，记下更低的价格。
     * The same sale goes lower: alert again and record the lower price.
     */
    @Test
    fun lowerThanKnownLowNotifies() {
        val knownLow = WishlistItem.KnownPrice(amount = 3995, region = AppRegion.Australia)

        val action = priceDropAction(
            item = wishlistItem(knownLow = knownLow),
            deal = steamDeal(amountInt = 3196, cut = 60),
            region = AppRegion.Australia,
        )

        val expectedKnownLow = WishlistItem.KnownPrice(amount = 3196, region = AppRegion.Australia)
        assertEquals(PriceDropAction.Notify(newKnownLow = expectedKnownLow), action)
    }

    /**
     * 和已知最低价持平或更贵：不打扰，已知最低价也不动。
     * Equal to or above the known low: stay quiet and leave the known low alone.
     */
    @Test
    fun equalOrHigherThanKnownLowKeeps() {
        val knownLow = WishlistItem.KnownPrice(amount = 3196, region = AppRegion.Australia)
        val item = wishlistItem(knownLow = knownLow)

        val equalAction = priceDropAction(
            item = item,
            deal = steamDeal(amountInt = 3196, cut = 60),
            region = AppRegion.Australia,
        )
        val higherAction = priceDropAction(
            item = item,
            deal = steamDeal(amountInt = 3995, cut = 50),
            region = AppRegion.Australia,
        )

        assertEquals(PriceDropAction.Keep, equalAction)
        assertEquals(PriceDropAction.Keep, higherAction)
    }

    // MARK: - 整次检查 / A full run

    /**
     * 一次检查同时做完两部分：打折的提醒并记下已知最低价，回到原价的清掉；发售了的提醒并回写，
     * 还没发售的只回写（核对时间更新）。
     * One run does both parts: a sale alerts and records the known low, full price clears it; a release alerts and
     * is written back, a still-unreleased game is only written back (its check time moves on).
     */
    @Test
    fun runNotifiesAndWritesBack() = runTest {
        val clock = MovableClock(now = ADDED_CHECK_AT)
        val repository = WishlistRepository(wishlistDao = InMemoryWishlistDao(), clock = clock)
        val hadesLow = WishlistItem.KnownPrice(amount = 499, region = AppRegion.Australia)
        addGame(repository = repository, appID = PORTAL_ID, itadID = PORTAL_UUID, isComingSoon = false)
        addGame(
            repository = repository,
            appID = HADES_ID,
            itadID = HADES_UUID,
            isComingSoon = false,
            knownLow = hadesLow,
        )
        addGame(repository = repository, appID = SILKSONG_ID, itadID = SILKSONG_UUID, isComingSoon = true)
        addGame(repository = repository, appID = UPCOMING_ID, itadID = null, isComingSoon = true)
        val servers = FakeServers()
        servers.salePriceByUUID = mapOf(PORTAL_UUID to 499)
        servers.fullPriceUUIDs = setOf(HADES_UUID)
        servers.comingSoonByAppID = mapOf(SILKSONG_ID to false, UPCOMING_ID to true)
        val notifier = RecordingNotifier()

        clock.now = RUN_AT
        servers.makeChecker(repository = repository).run(
            checksPriceDrops = true,
            checksReleases = true,
            steamLanguage = "english",
            notifier = notifier,
        )

        val savedItems = repository.items.first()
        val savedByAppID = savedItems.associateBy { item -> item.appID }
        val expectedPortalLow = WishlistItem.KnownPrice(amount = 499, region = AppRegion.Australia)
        assertEquals(listOf("PriceDrop $PORTAL_ID 499", "Released $SILKSONG_ID"), notifier.summaries())
        assertEquals(expectedPortalLow, savedByAppID.getValue(PORTAL_ID).knownLow)
        assertNull(savedByAppID.getValue(HADES_ID).knownLow)
        assertEquals(false, savedByAppID.getValue(SILKSONG_ID).isComingSoon)
        assertEquals(true, savedByAppID.getValue(UPCOMING_ID).isComingSoon)
        assertEquals(RUN_AT, savedByAppID.getValue(UPCOMING_ID).releaseCheckedAt)
    }

    /**
     * 连着跑几次走完一轮打折：同一个价格不再提醒，降得更多再提醒，回到原价后下次打折又提醒。
     * Several runs walk through a sale: the same price stays quiet, a lower one alerts again, and after a return to
     * full price the next sale alerts once more.
     */
    @Test
    fun repeatedRunsAlertOncePerSale() = runTest {
        val repository = WishlistRepository(wishlistDao = InMemoryWishlistDao())
        addGame(repository = repository, appID = PORTAL_ID, itadID = PORTAL_UUID, isComingSoon = false)
        val servers = FakeServers()
        val checker = servers.makeChecker(repository = repository)
        val notifier = RecordingNotifier()

        // 1. 半价，跑两次
        // 1. Half price, run twice
        servers.salePriceByUUID = mapOf(PORTAL_UUID to 499)
        runPriceDrops(checker = checker, notifier = notifier)
        runPriceDrops(checker = checker, notifier = notifier)

        // 2. 同一次打折降到 2.99
        // 2. The same sale drops to 2.99
        servers.salePriceByUUID = mapOf(PORTAL_UUID to 299)
        runPriceDrops(checker = checker, notifier = notifier)

        // 3. 回到原价
        // 3. Back to full price
        servers.salePriceByUUID = emptyMap()
        servers.fullPriceUUIDs = setOf(PORTAL_UUID)
        runPriceDrops(checker = checker, notifier = notifier)
        val knownLowAtFullPrice = repository.items.first().first().knownLow

        // 4. 新的一次打折，又是半价
        // 4. A new sale, half price again
        servers.fullPriceUUIDs = emptySet()
        servers.salePriceByUUID = mapOf(PORTAL_UUID to 499)
        runPriceDrops(checker = checker, notifier = notifier)

        val expectedSummaries = listOf(
            "PriceDrop $PORTAL_ID 499",
            "PriceDrop $PORTAL_ID 299",
            "PriceDrop $PORTAL_ID 499",
        )
        assertEquals(expectedSummaries, notifier.summaries())
        assertNull(knownLowAtFullPrice)
    }

    /**
     * 关掉的部分不发请求：两部分都关什么都不发，只查降价不问 Steam，只查发售不查价。
     * A part that is off sends no request: both off sends nothing, price drops alone skip Steam, releases alone
     * skip the prices.
     */
    @Test
    fun partsTurnedOffSendNoRequests() = runTest {
        val repository = WishlistRepository(wishlistDao = InMemoryWishlistDao())
        addGame(repository = repository, appID = PORTAL_ID, itadID = PORTAL_UUID, isComingSoon = false)
        addGame(repository = repository, appID = SILKSONG_ID, itadID = SILKSONG_UUID, isComingSoon = true)

        val noneServers = FakeServers()
        noneServers.makeChecker(repository = repository).run(
            checksPriceDrops = false,
            checksReleases = false,
            steamLanguage = "english",
            notifier = RecordingNotifier(),
        )

        val priceDropServers = FakeServers()
        priceDropServers.makeChecker(repository = repository).run(
            checksPriceDrops = true,
            checksReleases = false,
            steamLanguage = "english",
            notifier = RecordingNotifier(),
        )

        val releaseServers = FakeServers()
        releaseServers.comingSoonByAppID = mapOf(SILKSONG_ID to true)
        releaseServers.makeChecker(repository = repository).run(
            checksPriceDrops = false,
            checksReleases = true,
            steamLanguage = "english",
            notifier = RecordingNotifier(),
        )

        assertEquals(emptyList(), noneServers.requestPaths.value)
        assertEquals(listOf(PRICES_PATH), priceDropServers.requestPaths.value)
        assertEquals(listOf(APP_DETAILS_PATH), releaseServers.requestPaths.value)
    }

    /**
     * 失败只跳过它那一部分或那一行：查价失败不提醒也不动已知最低价，发售照查；Steam 查某个游戏失败或查不到，
     * 那一行不回写，别的行照常。
     * A failure only skips its own part or row: failed prices alert nothing and leave the known low alone while the
     * release check still runs; a game Steam fails on or no longer has is not written back, the others go on.
     */
    @Test
    fun failuresOnlySkipTheirPart() = runTest {
        val clock = MovableClock(now = ADDED_CHECK_AT)
        val repository = WishlistRepository(wishlistDao = InMemoryWishlistDao(), clock = clock)
        addGame(repository = repository, appID = PORTAL_ID, itadID = PORTAL_UUID, isComingSoon = false)
        addGame(repository = repository, appID = SILKSONG_ID, itadID = SILKSONG_UUID, isComingSoon = true)
        addGame(repository = repository, appID = UPCOMING_ID, itadID = null, isComingSoon = true)
        addGame(repository = repository, appID = DELISTED_ID, itadID = null, isComingSoon = true)
        val servers = FakeServers()
        servers.pricesStatus = HttpStatusCode.InternalServerError
        servers.salePriceByUUID = mapOf(PORTAL_UUID to 499)
        servers.comingSoonByAppID = mapOf(SILKSONG_ID to false, UPCOMING_ID to true)
        servers.failingSteamAppIDs = setOf(UPCOMING_ID)
        val notifier = RecordingNotifier()

        clock.now = RUN_AT
        servers.makeChecker(repository = repository).run(
            checksPriceDrops = true,
            checksReleases = true,
            steamLanguage = "english",
            notifier = notifier,
        )

        val savedItems = repository.items.first()
        val savedByAppID = savedItems.associateBy { item -> item.appID }
        assertEquals(listOf("Released $SILKSONG_ID"), notifier.summaries())
        assertNull(savedByAppID.getValue(PORTAL_ID).knownLow)
        assertEquals(false, savedByAppID.getValue(SILKSONG_ID).isComingSoon)
        assertEquals(ADDED_CHECK_AT, savedByAppID.getValue(UPCOMING_ID).releaseCheckedAt)
        assertEquals(ADDED_CHECK_AT, savedByAppID.getValue(DELISTED_ID).releaseCheckedAt)
    }

    private suspend fun addGame(
        repository: WishlistRepository,
        appID: Int,
        itadID: String?,
        isComingSoon: Boolean,
        knownLow: WishlistItem.KnownPrice? = null,
    ) {
        repository.add(
            appID = appID,
            name = "Game $appID",
            headerImageURL = null,
            itadID = itadID,
            isComingSoon = isComingSoon,
            knownLow = knownLow,
        )
    }

    /**
     * 只查降价跑一次。
     * Runs once with only the price-drop part.
     */
    private suspend fun runPriceDrops(checker: WishlistAlertChecker, notifier: WishlistAlertNotifier) {
        checker.run(
            checksPriceDrops = true,
            checksReleases = false,
            steamLanguage = "english",
            notifier = notifier,
        )
    }

    /**
     * 测试手动拨动的时钟：加入收藏时停在一个时间，检查前拨到另一个，好看出哪些行被回写了。
     * A clock the test moves by hand: one time while adding, another before the run, to tell which rows were
     * written back.
     */
    private class MovableClock(var now: Instant) : Clock {
        override fun now(): Instant = now
    }

    /**
     * 不真的发通知，只按顺序记下收到的提醒。
     * Sends nothing; records the alerts it receives, in order.
     */
    private class RecordingNotifier : WishlistAlertNotifier {

        /** 收到的提醒；发售检查是并行的，用 `update` 原子地追加 / Alerts received; release checks run in parallel, so `update` appends atomically. */
        val alerts = MutableStateFlow<List<WishlistAlert>>(emptyList())

        override suspend fun notify(alert: WishlistAlert) {
            alerts.update { received -> received + alert }
        }

        /**
         * 每条提醒写成一行好比较的文字：降价是「PriceDrop appID 现价」，发售是「Released appID」。
         * Each alert as one easy-to-compare line: "PriceDrop appID price" for drops, "Released appID" for releases.
         */
        fun summaries(): List<String> {
            val summaries = alerts.value.map { alert -> summaryOf(alert) }
            return summaries
        }

        private fun summaryOf(alert: WishlistAlert): String {
            val appID = alert.item.appID
            val summary = when (alert) {
                is WishlistAlert.PriceDrop -> "PriceDrop $appID ${alert.deal.price.amountInt}"
                is WishlistAlert.Released -> "Released $appID"
            }
            return summary
        }
    }

    /**
     * 扮演 ITAD 查价（`prices/v3`）和 Steam `appdetails` 的假服务器，记下收到的请求。
     * A fake server playing ITAD prices (`prices/v3`) and Steam `appdetails`, recording the requests it gets.
     */
    private class FakeServers {

        /** 在打折的 UUID 和它的 Steam 现价（最小货币单位，原价 999）/ UUIDs on sale and their Steam price (minor units, regular 999). */
        var salePriceByUUID: Map<String, Int> = emptyMap()

        /** 原价的 UUID；两边都不在的不进响应 / UUIDs at full price; UUIDs in neither are left out of the response. */
        var fullPriceUUIDs: Set<String> = emptySet()

        /** Steam 的 `coming_soon`，按 appID；不在里面的回 `success: false` / Steam's `coming_soon` by appID; others get `success: false`. */
        var comingSoonByAppID: Map<Int, Boolean> = emptyMap()

        /** Steam 回 500 的 appID / AppIDs Steam answers with a 500. */
        var failingSteamAppIDs: Set<Int> = emptySet()

        /** 查价回的状态码 / The status code price requests answer with. */
        var pricesStatus: HttpStatusCode = HttpStatusCode.OK

        /** 收到的请求路径，按到达顺序 / The paths of the requests received, in order. */
        val requestPaths = MutableStateFlow<List<String>>(emptyList())

        fun makeChecker(repository: WishlistRepository): WishlistAlertChecker {
            val engine = MockEngine { request -> answer(request) }
            val client = HttpClient(engine) {
                installAppPlugins(logsRequests = false, cacheStorage = CacheStorage.Unlimited())
            }
            return WishlistAlertChecker(
                wishlistRepository = repository,
                itadApi = ItadApi(client = client, apiKey = "test-key"),
                steamApi = SteamApi(client = client),
                settingsRepository = SettingsRepository(dataStore = InMemoryPreferencesDataStore()),
            )
        }

        private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
            val path = request.url.encodedPath
            requestPaths.update { paths -> paths + path }
            if (path == PRICES_PATH) {
                return answerPrices(request)
            }
            if (path == APP_DETAILS_PATH) {
                return answerDetails(request)
            }
            error("没想到的请求 / Unexpected request: ${request.url}")
        }

        private suspend fun MockRequestHandleScope.answerPrices(request: HttpRequestData): HttpResponseData {
            if (pricesStatus != HttpStatusCode.OK) {
                return respond(content = "", status = pricesStatus, headers = JSON_HEADERS)
            }

            val sentBody = request.body.toByteArray().decodeToString()
            val sentUUIDs = Json.parseToJsonElement(sentBody).jsonArray
            val entries = mutableListOf<String>()
            for (element in sentUUIDs) {
                val uuid = element.jsonPrimitive.content
                val salePrice = salePriceByUUID[uuid]
                if (salePrice != null) {
                    entries.add(priceEntry(uuid = uuid, amountInt = salePrice))
                }
                if (uuid in fullPriceUUIDs) {
                    entries.add(priceEntry(uuid = uuid, amountInt = RUN_REGULAR_AMOUNT))
                }
            }
            val body = entries.joinToString(separator = ",", prefix = "[", postfix = "]")
            return respond(content = body, status = HttpStatusCode.OK, headers = JSON_HEADERS)
        }

        private fun MockRequestHandleScope.answerDetails(request: HttpRequestData): HttpResponseData {
            val appID = request.url.parameters["appids"]?.toInt() ?: error("没有 appids / No appids")
            if (appID in failingSteamAppIDs) {
                return respond(content = "", status = HttpStatusCode.InternalServerError, headers = JSON_HEADERS)
            }
            val comingSoon = comingSoonByAppID[appID]
            val body = if (comingSoon == null) {
                """{"$appID":{"success":false}}"""
            } else {
                """{"$appID":{"success":true,"data":{"type":"game","name":"Game","is_free":false,"release_date":{"coming_soon":$comingSoon,"date":""}}}}"""
            }
            return respond(content = body, status = HttpStatusCode.OK, headers = JSON_HEADERS)
        }

        /**
         * 一个游戏的 `prices/v3` 条目：只有一条 Steam 报价，现价 [amountInt]，原价 9.99，折扣按两者算。
         * One game's `prices/v3` entry: a single Steam offer at [amountInt] against a regular 9.99, with the cut
         * worked out from the two.
         */
        private fun priceEntry(uuid: String, amountInt: Int): String {
            val cut = (RUN_REGULAR_AMOUNT - amountInt) * 100 / RUN_REGULAR_AMOUNT
            val price = priceJSON(amountInt = amountInt)
            val regular = priceJSON(amountInt = RUN_REGULAR_AMOUNT)
            val deal = """{"shop":{"id":61,"name":"Steam"},"price":$price,"regular":$regular,"cut":$cut,""" +
                """"voucher":null,"storeLow":null,"flag":null,"drm":[],"platforms":[],""" +
                """"timestamp":"2026-12-12T00:00:00+00:00","expiry":null,"url":"https://example.com/steam"}"""
            return """{"id":"$uuid","historyLow":{"all":$price,"y1":null,"m3":null},"deals":[$deal]}"""
        }

        private fun priceJSON(amountInt: Int): String {
            val amount = amountInt / 100.0
            return """{"amount":$amount,"amountInt":$amountInt,"currency":"AUD"}"""
        }
    }

    private companion object {
        /**
         * 样例游戏的澳区原价（A$79.95，最小货币单位）。
         * The sample game's regular Australian price (A$79.95, minor units).
         */
        const val REGULAR_AMOUNT = 7995

        /**
         * 样例收藏的加入时间，判断里用不到。
         * The sample item's added time, unused by the decision.
         */
        val ADDED_AT: Instant = Instant.fromEpochMilliseconds(1_764_230_000_000)

        /**
         * 整次检查的测试里，假服务器给的原价（A$9.99，最小货币单位）。
         * The regular price the fake server gives in the full-run tests (A$9.99, minor units).
         */
        const val RUN_REGULAR_AMOUNT = 999

        /**
         * 整次检查的测试里加入收藏的时间，也是加入时记下的发售核对时间。
         * When the full-run tests add their games, which is also the release check time stored on adding.
         */
        val ADDED_CHECK_AT: Instant = Instant.parse("2026-12-11T00:00:00Z")

        /**
         * 整次检查跑的时间；回写过发售状态的行核对时间变成它。
         * When the full run happens; rows whose release status is written back get it as their check time.
         */
        val RUN_AT: Instant = Instant.parse("2026-12-12T00:00:00Z")

        const val PRICES_PATH = "/games/prices/v3"

        const val APP_DETAILS_PATH = "/api/appdetails"

        const val PORTAL_ID = 620

        const val PORTAL_UUID = "portal-uuid"

        const val HADES_ID = 1_145_360

        const val HADES_UUID = "hades-uuid"

        const val SILKSONG_ID = 1_030_300

        const val SILKSONG_UUID = "silksong-uuid"

        /** 还没发售、Steam 也说还没发售的游戏 / A game that is unreleased and Steam agrees. */
        const val UPCOMING_ID = 2_000_000

        /** Steam 上已经没有的游戏 / A game Steam no longer has. */
        const val DELISTED_ID = 999

        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
