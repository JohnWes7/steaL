package io.github.johnwes7.steal.shared.models.itad

import kotlinx.serialization.Serializable

// `GET https://api.isthereanydeal.com/games/history/v2?id=<UUID>&country=<CC>` 的响应顶层是 [ItadPriceChange] 的数组，
// 从新到旧排，Service 直接解成 `List<ItadPriceChange>`。
// The response root of `GET https://api.isthereanydeal.com/games/history/v2?id=<UUID>&country=<CC>` is an array of
// [ItadPriceChange], newest first, decoded by the service straight into `List<ItadPriceChange>`.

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
