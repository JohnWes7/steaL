package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.WishlistAlert
import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.itad.ItadPriceDeal
import io.github.johnwes7.steal.shared.models.itad.ItadPriceGame
import io.github.johnwes7.steal.shared.models.itad.game
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.models.steam.SteamAppDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// MARK: - 发通知 / Sending notifications

/**
 * 把 [WishlistAlert] 显示成系统通知：由平台实现（Android 用 `NotificationManager`），shared 只决定发什么。
 * Shows a [WishlistAlert] as a system notification: the platform implements it (Android with
 * `NotificationManager`), while shared only decides what to send.
 */
interface WishlistAlertNotifier {

    /**
     * 立即发一条通知；同一个游戏、同一种提醒的新通知要替换旧的，不能叠加。
     * Sends a notification right away; a newer one of the same kind for the same game must replace the older one
     * rather than pile up.
     */
    suspend fun notify(alert: WishlistAlert)
}

// MARK: - 检查 / The check

/**
 * 检查愿望单的降价与发售：需要时经 [WishlistAlertNotifier] 发通知，再回写已知最低价和发售状态。
 * Checks the wishlist for price drops and releases: notifies through a [WishlistAlertNotifier] when needed, then
 * writes back the known low and the release status.
 *
 * 不依赖界面，后台定时任务和以后的前台补查共用；全 App 一份，由 `AppContainer` 建。
 * It has no UI dependency, so the background periodic task and a later foreground check share it; the app has one,
 * created by `AppContainer`.
 */
class WishlistAlertChecker(
    private val wishlistRepository: WishlistRepository,
    private val itadApi: ItadApi,
    private val steamApi: SteamApi,
    private val settingsRepository: SettingsRepository,
) {

    /**
     * 跑一次完整检查：[checksPriceDrops] / [checksReleases] 决定查哪部分，[steamLanguage] 是 Steam 的 `l=` 代码，
     * 通知经 [notifier] 发出。
     * Runs one full check: [checksPriceDrops] / [checksReleases] choose the parts, [steamLanguage] is Steam's `l=`
     * code, and notifications go out through [notifier].
     *
     * 读不到愿望单、请求失败、回写失败都只记日志，跳过那一部分或那一行，不往外抛：下次检查会再试。
     * An unreadable wishlist, a failed request or a failed write-back is only logged and skips that part or row
     * instead of throwing: the next check tries again.
     */
    suspend fun run(
        checksPriceDrops: Boolean,
        checksReleases: Boolean,
        steamLanguage: String,
        notifier: WishlistAlertNotifier,
    ) {
        // 1. 两部分都不查就结束，不发请求
        // 1. Stop without any request when neither part is wanted
        if (!checksPriceDrops && !checksReleases) {
            return
        }

        // 2. 读当前地区和整张愿望单
        // 2. Read the current region and the whole wishlist
        val region: AppRegion
        val items: List<WishlistItem>
        try {
            val settings = settingsRepository.settings.first()
            region = settings.region
            items = wishlistRepository.items.first()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：读愿望单失败 / Alert check: reading the wishlist failed" }
            return
        }

        // 3. 查降价
        // 3. Check for price drops
        if (checksPriceDrops) {
            checkPriceDrops(items = items, region = region, notifier = notifier)
        }

        // 4. 查发售
        // 4. Check for releases
        if (checksReleases) {
            checkReleases(items = items, region = region, steamLanguage = steamLanguage, notifier = notifier)
        }
    }

    // MARK: - 降价 / Price drops

    /**
     * 批量查价，逐行按 [priceDropAction] 发通知、回写或清空已知最低价。
     * Fetches prices in batches, then notifies, writes back or clears the known low row by row per
     * [priceDropAction].
     *
     * 没有 `itadID` 的行跳过：愿望单页打开时会补上。
     * Rows without an `itadID` are skipped: the wishlist page fills it in when opened.
     */
    private suspend fun checkPriceDrops(
        items: List<WishlistItem>,
        region: AppRegion,
        notifier: WishlistAlertNotifier,
    ) {
        // 1. 只留有 itadID 的行，没有就不发请求
        // 1. Keep only rows with an itadID; send no request when there are none
        val itemsWithItadID = items.filter { item -> item.itadID != null }
        if (itemsWithItadID.isEmpty()) {
            return
        }

        // 2. 分批查价：两个 appID 可能对应同一个 UUID，先去重；任何一批失败就整次放弃
        // 2. Fetch in batches: two appIDs can share a UUID, so dedupe first; give up on any failed batch
        val uuids = itemsWithItadID.mapNotNull { item -> item.itadID }
        val distinctUUIDs = uuids.distinct()
        val batches = distinctUUIDs.chunked(PRICES_BATCH_LIMIT)
        val games = mutableListOf<ItadPriceGame>()
        try {
            for (batch in batches) {
                val batchGames = itadApi.fetchPrices(uuids = batch, region = region)
                games.addAll(batchGames)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：查价失败 / Alert check: fetching prices failed" }
            return
        }

        // 3. 逐行判断并执行；响应是稀疏的，没有条目或没有 Steam 激活的报价就跳过
        // 3. Decide and act row by row; the response is sparse, so skip rows with no entry or no Steam offer
        for (item in itemsWithItadID) {
            val itadID = item.itadID
            if (itadID == null) {
                continue
            }
            val game = games.game(uuid = itadID)
            val deal = game?.bestSteamDeal
            if (deal == null) {
                continue
            }
            val action = priceDropAction(item = item, deal = deal, region = region)
            applyPriceDropAction(action = action, item = item, deal = deal, notifier = notifier)
        }
    }

    /**
     * 执行一行的降价判断结果：提醒时先发通知再记新的已知最低价，回到原价时清空。
     * Carries out one row's price-drop outcome: on an alert, notify first and then record the new known low; back at
     * full price, clear it.
     *
     * 先发再写：检查中途被系统停掉时，最坏是下次再发一条（同一个游戏会替换旧通知），而不是漏掉提醒。
     * Notify before writing: if the system stops the check midway, the worst case is one more notification next time
     * (replacing the old one for that game) rather than a missed alert.
     */
    private suspend fun applyPriceDropAction(
        action: PriceDropAction,
        item: WishlistItem,
        deal: ItadPriceDeal,
        notifier: WishlistAlertNotifier,
    ) {
        when (action) {
            is PriceDropAction.Notify -> {
                val alert = WishlistAlert.PriceDrop(item = item, deal = deal)
                notifier.notify(alert)
                saveKnownLow(appID = item.appID, knownLow = action.newKnownLow)
            }

            PriceDropAction.Clear -> clearKnownLow(appID = item.appID)

            PriceDropAction.Keep -> Unit
        }
    }

    private suspend fun saveKnownLow(appID: Int, knownLow: WishlistItem.KnownPrice) {
        try {
            wishlistRepository.updateKnownLow(appID = appID, knownLow = knownLow)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：回写已知最低价失败 / Alert check: saving the known low failed: $appID" }
        }
    }

    private suspend fun clearKnownLow(appID: Int) {
        try {
            wishlistRepository.clearKnownLow(appID = appID)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：清空已知最低价失败 / Alert check: clearing the known low failed: $appID" }
        }
    }

    // MARK: - 发售 / Releases

    /**
     * 并行向 Steam 核对标着未发售的行，发售了就发通知；核对结果都回写。
     * Checks the rows marked unreleased with Steam in parallel, notifying for any that came out; every result is
     * written back.
     *
     * 不知道发售状态的行（`null`）留给愿望单页核对。
     * Rows with an unknown release status (`null`) are left to the wishlist page.
     */
    private suspend fun checkReleases(
        items: List<WishlistItem>,
        region: AppRegion,
        steamLanguage: String,
        notifier: WishlistAlertNotifier,
    ) {
        val upcomingItems = items.filter { item -> item.isComingSoon == true }
        coroutineScope {
            for (item in upcomingItems) {
                launch {
                    checkRelease(item = item, region = region, steamLanguage = steamLanguage, notifier = notifier)
                }
            }
        }
    }

    private suspend fun checkRelease(
        item: WishlistItem,
        region: AppRegion,
        steamLanguage: String,
        notifier: WishlistAlertNotifier,
    ) {
        // 1. 向 Steam 查：失败只记日志，下次检查再查
        // 1. Ask Steam: a failure is only logged, and the next check asks again
        val details: SteamAppDetails?
        try {
            details = steamApi.fetchAppDetails(appID = item.appID, region = region, steamLanguage = steamLanguage)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：核对发售状态失败 / Alert check: checking the release failed: ${item.appID}" }
            return
        }

        // 2. Steam 上已经没有了（下架）：不提醒也不回写
        // 2. Steam no longer has it (delisted): no alert and no write
        if (details == null) {
            return
        }

        // 3. 发售了就先发通知
        // 3. Notify first when it came out
        if (!details.isComingSoon) {
            val alert = WishlistAlert.Released(item = item)
            notifier.notify(alert)
        }

        // 4. 回写发售状态；还没发售也写，核对时间往前走，愿望单页一天内就不再查
        // 4. Write the release status back; still unreleased is written too, so the check time moves on and the
        //    wishlist page skips it for a day
        saveReleaseStatus(appID = item.appID, isComingSoon = details.isComingSoon)
    }

    private suspend fun saveReleaseStatus(appID: Int, isComingSoon: Boolean) {
        try {
            wishlistRepository.updateReleaseStatus(appID = appID, isComingSoon = isComingSoon)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.wishlist.e(error) { "提醒检查：回写发售状态失败 / Alert check: saving the release status failed: $appID" }
        }
    }

    private companion object {

        /**
         * `prices/v3` 一次最多 200 个 UUID。
         * `prices/v3` takes at most 200 UUIDs per request.
         */
        const val PRICES_BATCH_LIMIT: Int = 200
    }
}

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
