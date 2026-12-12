package io.github.johnwes7.steal.shared.models.app

import io.github.johnwes7.steal.shared.models.itad.ItadPriceDeal

/**
 * 愿望单提醒检查决定要发的一条通知：只说发什么，怎么显示（文案、价格格式、通知渠道）由平台决定。
 * One notification the wishlist alert check decided to send: it says only what to send, while the platform decides
 * how it looks (wording, price format, notification channel).
 */
sealed interface WishlistAlert {

    /**
     * 提醒的是哪一行收藏；通知用它的名字，同一个游戏的新通知替换旧的。
     * The wishlist item the alert is about; the notification uses its name, and a newer one for the same game replaces
     * the older.
     */
    val item: WishlistItem

    /**
     * 降价：用户还不知道的折扣，或者比已知最低价更低。
     * A price drop: a sale the user hasn't heard about, or one below the known low.
     */
    data class PriceDrop(
        override val item: WishlistItem,

        /**
         * 这次查到的、能在 Steam 激活的最便宜报价；通知里显示它的现价和折扣。
         * The cheapest Steam-activated offer just fetched; the notification shows its price and discount.
         */
        val deal: ItadPriceDeal,
    ) : WishlistAlert

    /**
     * 已发售：之前标着未发售的游戏，这次向 Steam 核对到已经发售。
     * Released: a game marked as unreleased that Steam now reports as out.
     */
    data class Released(
        override val item: WishlistItem,
    ) : WishlistAlert
}
