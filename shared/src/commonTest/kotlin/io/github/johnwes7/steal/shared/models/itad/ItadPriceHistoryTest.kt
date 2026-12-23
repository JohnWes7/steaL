package io.github.johnwes7.steal.shared.models.itad

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * 从 `games/history/v2` 的变价记录算美元史低的测试。
 * Tests for working out the US dollar lows from the `games/history/v2` price changes.
 */
class ItadPriceHistoryTest {

    /**
     * 土耳其的《星露谷物语》（真实记录的节选）：三档各取窗口里最低的美元价，更便宜的里拉旧价不算。
     * Stardew Valley in Turkey (an excerpt of real changes): each window takes its lowest US dollar price, and the
     * cheaper old lira price is left out.
     */
    @Test
    fun picksLowestUsdPriceInEachWindow() {
        val changes = listOf(
            change(timestamp = "2026-12-17T19:21:04+01:00", amountInt = 359),
            change(timestamp = "2026-10-08T19:28:23+02:00", amountInt = 599),
            change(timestamp = "2026-10-01T19:36:39+02:00", amountInt = 419),
            change(timestamp = "2026-05-21T19:17:07+02:00", amountInt = 599),
            change(timestamp = "2026-05-14T19:18:22+02:00", amountInt = 319),
            change(timestamp = "2026-03-26T18:24:38+01:00", amountInt = 599),
            change(timestamp = "2024-02-27T19:15:19+01:00", amountInt = 599),
            change(timestamp = "2024-02-26T19:18:41+01:00", amountInt = 299),
            change(timestamp = "2024-02-11T03:02:30+01:00", amountInt = 599),
            change(timestamp = "2023-11-01T01:00:00+01:00", amountInt = 24, currency = "TRY"),
        )

        val lows = changes.usdLows(now = NOW)

        assertEquals(299, lows.all?.amountInt)
        assertEquals(319, lows.y1?.amountInt)
        assertEquals(359, lows.m3?.amountInt)
        assertEquals("USD", lows.all?.currency)
    }

    /**
     * 窗口开始前最后一次变价的价格到窗口里还有效：最近三个月没变过价，三个月最低就是它。
     * The last change before a window is still in effect inside it: with no change in the last three months, it is the
     * three-month low.
     */
    @Test
    fun countsPriceStillInEffectAtWindowStart() {
        val changes = listOf(
            change(timestamp = "2026-07-09T19:24:05+02:00", amountInt = 599),
            change(timestamp = "2026-06-25T20:23:53+02:00", amountInt = 359),
        )

        val lows = changes.usdLows(now = NOW)

        assertEquals(599, lows.m3?.amountInt)
        assertEquals(359, lows.y1?.amountInt)
    }

    /**
     * 窗口开始时已经没有报价了：下架前的价格只算进更长的窗口。
     * Already without an offer when the window starts: the price before the delisting only counts in longer windows.
     */
    @Test
    fun ignoresPriceEndedBeforeWindow() {
        val changes = listOf(
            change(timestamp = "2026-07-09T19:24:05+02:00", amountInt = null),
            change(timestamp = "2026-06-25T20:23:53+02:00", amountInt = 359),
        )

        val lows = changes.usdLows(now = NOW)

        assertNull(lows.m3)
        assertEquals(359, lows.y1?.amountInt)
    }

    /**
     * 没有美元记录，或根本没有记录：三档都没有。
     * No US dollar changes, or no changes at all: every window is missing.
     */
    @Test
    fun noUsdPricesMeansNoLows() {
        val liraChanges = listOf(change(timestamp = "2026-12-01T00:00:00Z", amountInt = 2400, currency = "TRY"))
        val noLows = ItadPriceHistory(all = null, y1 = null, m3 = null)

        assertEquals(noLows, liraChanges.usdLows(now = NOW))
        assertEquals(noLows, emptyList<ItadPriceChange>().usdLows(now = NOW))
    }

    /**
     * 一次 Steam 变价；[amountInt] 是 `null` 表示从这时起没有报价。
     * One change on Steam; a `null` [amountInt] means no offer from then on.
     */
    private fun change(timestamp: String, amountInt: Int?, currency: String = "USD"): ItadPriceChange {
        val shop = ItadShopRef(id = ItadShopRef.STEAM_ID, name = "Steam")
        if (amountInt == null) {
            return ItadPriceChange(timestamp = timestamp, shop = shop, deal = null)
        }
        val price = ItadPrice(amount = amountInt / 100.0, amountInt = amountInt, currency = currency)
        val deal = ItadPriceChangeDeal(price = price, regular = price, cut = 0)
        return ItadPriceChange(timestamp = timestamp, shop = shop, deal = deal)
    }

    private companion object {

        /** 测试里的「现在」/ "Now" in the tests. */
        val NOW = Instant.parse("2026-12-23T00:00:00Z")
    }
}
