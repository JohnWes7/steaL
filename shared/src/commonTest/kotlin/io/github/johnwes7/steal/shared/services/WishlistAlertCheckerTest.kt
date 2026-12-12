package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.itad.ItadPrice
import io.github.johnwes7.steal.shared.models.itad.ItadPriceDeal
import io.github.johnwes7.steal.shared.models.itad.ItadShopRef
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * 愿望单提醒检查的测试：先是只看数据的降价判断 [priceDropAction]。
 * Tests for the wishlist alert check, starting with the data-only price-drop decision [priceDropAction].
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
    }
}
