package io.github.johnwes7.steal.shared.models.itad

import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

// `GET https://api.isthereanydeal.com/games/history/v2?id=<UUID>&country=<CC>` 的响应顶层是 [ItadPriceChange] 的数组，
// 从新到旧排，Service 直接解成 `List<ItadPriceChange>`。
// The response root of `GET https://api.isthereanydeal.com/games/history/v2?id=<UUID>&country=<CC>` is an array of
// [ItadPriceChange], newest first, decoded by the service straight into `List<ItadPriceChange>`.

// MARK: - 美元史低 / US dollar lows

/**
 * 从一家商店的变价记录（从新到旧）算出截至 [now] 的三档美元最低价，其他货币的记录不算；某一档没有美元价格时是 `null`。
 * Works out the three US dollar lows up to [now] from one shop's price changes, newest first, skipping changes in other
 * currencies; a window without a US dollar price is `null`.
 */
fun List<ItadPriceChange>.usdLows(now: Instant): ItadPriceHistory {
    return ItadPriceHistory(
        all = usdLow(since = Instant.DISTANT_PAST),
        y1 = usdLow(since = now - 365.days),
        m3 = usdLow(since = now - 90.days),
    )
}

private fun List<ItadPriceChange>.usdLow(since: Instant): ItadPrice? {
    // 1. 取 since 之后的变价，加上 since 之前最近的一次：那个价格到 since 时还有效
    // 1. Take the changes after since, plus the latest one before it, whose price was still in effect at since
    val changesInWindow = filter { change -> Instant.parse(change.timestamp) > since }
    val changeBeforeWindow = firstOrNull { change -> Instant.parse(change.timestamp) <= since }
    val changesInEffect = changesInWindow + listOfNotNull(changeBeforeWindow)

    // 2. 只留美元价格，取最低的
    // 2. Keep only the US dollar prices and pick the lowest
    val prices = changesInEffect.mapNotNull { change -> change.deal?.price }
    val usdPrices = prices.filter { price -> price.currency == "USD" }
    val lowestPrice = usdPrices.minByOrNull { price -> price.amountInt }
    return lowestPrice
}

// MARK: - 变价记录 / Price changes

/**
 * 一家商店的一次变价。
 * One price change at one shop.
 */
@Serializable
data class ItadPriceChange(
    /**
     * 变价时间，ISO 8601 字符串。
     * When the price changed, as an ISO 8601 string.
     */
    val timestamp: String,

    /**
     * 变价的商店。
     * The shop whose price changed.
     */
    val shop: ItadShopRef,

    /**
     * 变价后的价格；`null` 表示从这时起这家商店没有报价。
     * The price after the change, or `null` when the shop has no offer from then on.
     */
    val deal: ItadPriceChangeDeal?,
)

/**
 * 变价后的价格。
 * The price after a change.
 *
 * 金额是商店实际收的货币，和 `prices/v3`、`deals/v2` 换算过的不同：土耳其区的 Steam 这里是 `USD`，那边是 `TRY`。
 * Amounts are in the currency the shop charges, unlike the converted ones in `prices/v3` and `deals/v2`: Steam in
 * Turkey is `USD` here and `TRY` there.
 */
@Serializable
data class ItadPriceChangeDeal(
    /**
     * 现价。
     * The current price.
     */
    val price: ItadPrice,

    /**
     * 原价。
     * The regular price.
     */
    val regular: ItadPrice,

    /**
     * 折扣百分比，`40` 表示 -40%。
     * The discount in percent; `40` means -40%.
     */
    val cut: Int,
)
