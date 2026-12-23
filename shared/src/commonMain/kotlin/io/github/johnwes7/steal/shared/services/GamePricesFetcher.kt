package io.github.johnwes7.steal.shared.services

import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.itad.ItadPriceGame
import io.github.johnwes7.steal.shared.models.itad.ItadPriceHistory
import io.github.johnwes7.steal.shared.models.itad.ItadShopRef
import io.github.johnwes7.steal.shared.models.itad.game
import io.github.johnwes7.steal.shared.models.itad.usdLows
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.time.Clock

/**
 * 一个游戏的比价，和其中的历史低价是哪里来的。
 * One game's prices, and where the historical lows among them come from.
 */
data class GamePrices(
    /**
     * 比价；历史低价能不能用看 [lowsSource]。
     * The prices; [lowsSource] says whether the historical lows are usable.
     */
    val prices: ItadPriceGame,

    /**
     * 历史低价的来源。
     * Where the historical lows come from.
     */
    val lowsSource: LowsSource,
) {

    /**
     * 历史低价的几种来源。
     * The possible sources of the historical lows.
     */
    enum class LowsSource {
        /**
         * ITAD 给的，统计了所有商店。
         * Given by ITAD, counting every shop.
         */
        AllShops,

        /**
         * 从 Steam 的变价记录算的，只有美元价格。
         * Worked out from Steam's price changes, US dollar prices only.
         */
        SteamOnly,

        /**
         * 没有能用的：不需要，或没查到；[prices] 里的历史低价不要显示。
         * None usable: not needed, or not fetched; the historical lows in [prices] must not be shown.
         */
        Unavailable,
    }
}

/**
 * 取一个游戏的比价，历史低价按地区选对的那一份。
 * Fetches one game's prices with the right historical lows for the region.
 *
 * 收美元的地区不能用 ITAD 给的历史低价：里面混着 Steam 改收美元之前的当地货币价格，和其他商店的当地低价。
 * Regions charged in US dollars cannot use ITAD's own lows: they mix in local-currency prices from before Steam
 * switched to US dollars, and other shops' local lows.
 */
class GamePricesFetcher(
    private val itadApi: ItadApi,
    private val clock: Clock = Clock.System,
) {

    /**
     * 取 [uuid] 在 [region] 的比价；ITAD 没有这个游戏的价格时返回 `null`。[needsLows] 是 `false` 时不查历史低价。
     * Fetches the prices of [uuid] in [region], or `null` when ITAD has none for it. With [needsLows] `false` the
     * historical lows are not looked up.
     *
     * 比价失败时抛出原异常；只有历史低价没查到时不抛，[GamePrices.lowsSource] 是 `Unavailable`。
     * A failure to fetch the prices throws its original exception; when only the historical lows fail nothing is
     * thrown and [GamePrices.lowsSource] is `Unavailable`.
     */
    suspend fun fetchPrices(uuid: String, region: AppRegion, needsLows: Boolean): GamePrices? {
        if (needsLows && region.isChargedInUsd) {
            return fetchPricesWithSteamLows(uuid = uuid, region = region)
        }

        val priceGames = itadApi.fetchPrices(uuids = listOf(uuid), region = region)
        val prices = priceGames.game(uuid = uuid)
        if (prices == null) {
            return null
        }
        val lowsSource = if (needsLows) GamePrices.LowsSource.AllShops else GamePrices.LowsSource.Unavailable
        return GamePrices(prices = prices, lowsSource = lowsSource)
    }

    private suspend fun fetchPricesWithSteamLows(uuid: String, region: AppRegion): GamePrices? = coroutineScope {
        // 1. 同时查变价记录和比价
        // 1. Fetch the price changes and the prices together
        val pendingLows = async { fetchSteamUsdLows(uuid = uuid, region = region) }
        val priceGames = itadApi.fetchPrices(uuids = listOf(uuid), region = region)
        val prices = priceGames.game(uuid = uuid)
        val steamLows = pendingLows.await()

        // 2. 查到了就换上美元史低
        // 2. Swap in the US dollar lows when they were fetched
        if (prices == null) {
            return@coroutineScope null
        }
        if (steamLows == null) {
            return@coroutineScope GamePrices(prices = prices, lowsSource = GamePrices.LowsSource.Unavailable)
        }
        val pricesWithSteamLows = prices.copy(historyLow = steamLows)
        GamePrices(prices = pricesWithSteamLows, lowsSource = GamePrices.LowsSource.SteamOnly)
    }

    /**
     * Steam 在 [region] 的三档美元最低价；请求失败返回 `null`，只记日志，不连累比价。
     * Steam's three US dollar lows in [region]; a failed request returns `null` and is only logged, so the prices still
     * show.
     */
    private suspend fun fetchSteamUsdLows(uuid: String, region: AppRegion): ItadPriceHistory? {
        try {
            val changes = itadApi.fetchPriceHistory(
                uuid = uuid,
                shopID = ItadShopRef.STEAM_ID,
                region = region,
                since = STEAM_USD_SINCE,
            )
            val lows = changes.usdLows(now = clock.now())
            return lows
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.itad.e(error) { "Steam 变价记录加载失败 / Loading Steam's price changes failed: $uuid" }
            return null
        }
    }

    private companion object {

        /**
         * 变价记录从什么时候查起：Steam 在阿根廷和土耳其 2023 年 11 月改收美元，更早的都不是美元。
         * How far back to read price changes: Steam switched Argentina and Turkey to US dollars in November 2023, so
         * nothing earlier is in dollars.
         */
        const val STEAM_USD_SINCE = "2023-11-01T00:00:00Z"
    }
}
