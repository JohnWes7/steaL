package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.itad.ItadPriceDeal
import io.github.johnwes7.steal.shared.models.settings.AppRegion

// MARK: - 降价判断 / Price-drop decision

/**
 * 降价判断的结果：一行收藏这次该做什么。
 * The outcome of a price-drop check: what to do with one wishlist item this time.
 */
internal sealed interface PriceDropAction {

    /**
     * 发降价通知，并把 [newKnownLow] 记成新的已知最低价。
     * Send a price-drop notification and record [newKnownLow] as the new known low.
     */
    data class Notify(

        /**
         * 这次的现价，连同当前地区。
         * This time's price, together with the current region.
         */
        val newKnownLow: WishlistItem.KnownPrice,
    ) : PriceDropAction

    /**
     * 回到原价：清掉已知最低价，下次打折还能提醒。
     * Back to full price: clear the known low so the next sale can alert again.
     */
    data object Clear : PriceDropAction

    /**
     * 什么都不做。
     * Do nothing.
     */
    data object Keep : PriceDropAction
}

/**
 * 只看数据，决定 [item] 这次要不要发降价通知；[deal] 是刚查到的、能在 Steam 激活的最便宜报价，[region] 是当前地区。
 * Decides from the data alone whether [item] needs a price-drop notification this time; [deal] is the cheapest
 * Steam-activated offer just fetched and [region] the current region.
 *
 * 同一次打折只提醒一次；这次打折里降得更多会再提醒；回到原价后重置。
 * One alert per sale; another when the same sale goes lower; a reset once the price is back to full.
 */
internal fun priceDropAction(item: WishlistItem, deal: ItadPriceDeal, region: AppRegion): PriceDropAction {
    // 1. 没打折：有已知最低价就清掉（别的地区留下的也清），下次打折还能提醒
    // 1. Not on sale: clear any known low (another region's too) so the next sale can alert again
    val isOnSale = deal.cut > 0
    if (!isOnSale) {
        if (item.knownLow != null) {
            return PriceDropAction.Clear
        }
        return PriceDropAction.Keep
    }

    // 2. 取能比的已知最低价：货币跟着地区走，别的地区的当作没有
    // 2. Find a comparable known low: the currency follows the region, so another region's counts as none
    val knownLow = item.knownLow
    var comparableKnownLow: WishlistItem.KnownPrice? = null
    if (knownLow != null && knownLow.region == region) {
        comparableKnownLow = knownLow
    }

    val currentAmount = deal.price.amountInt
    val newKnownLow = WishlistItem.KnownPrice(amount = currentAmount, region = region)

    // 3. 在打折、又没有能比的已知最低价：用户还不知道这次打折
    // 3. On sale with no comparable known low: the user hasn't heard about this sale
    if (comparableKnownLow == null) {
        return PriceDropAction.Notify(newKnownLow = newKnownLow)
    }

    // 4. 比已知最低价更低才提醒，持平或更贵都不打扰
    // 4. Alert only below the known low; equal or higher stays quiet
    if (currentAmount < comparableKnownLow.amount) {
        return PriceDropAction.Notify(newKnownLow = newKnownLow)
    }
    return PriceDropAction.Keep
}
