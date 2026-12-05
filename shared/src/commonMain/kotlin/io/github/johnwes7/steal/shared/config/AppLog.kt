package io.github.johnwes7.steal.shared.config

import co.touchlab.kermit.Logger

/**
 * 各模块的日志分类。
 * Log categories for each part of the app.
 *
 * 每个分类是一个带固定 tag 的 Kermit [Logger]：Android 写到 Logcat，iOS 写到系统日志，都能按 tag 筛选。
 * 失败用 `e`，请求与响应这类调试输出用 `d`。
 * Each category is a Kermit [Logger] with a fixed tag: Android writes to Logcat and iOS to the system log,
 * and both can be filtered by tag. Failures use `e`; debugging output such as requests and responses uses `d`.
 */
object AppLog {

    /**
     * Steam 请求。
     * Steam requests.
     */
    val steam: Logger = Logger.withTag("Steam")

    /**
     * ITAD 请求与解码。
     * ITAD requests and decoding.
     */
    val itad: Logger = Logger.withTag("ITAD")

    /**
     * 所有请求与响应的原文（只在调试版打开）。
     * The raw text of every request and response (debug builds only).
     *
     * 各 Service 共用一个 `HttpClient`，它的日志插件分不出请求属于哪个接口，所以单独一个分类；
     * 接口自己的失败仍记在 `steam` / `itad`。
     * Every service shares one `HttpClient`, whose logging plugin cannot tell which API a request belongs to,
     * so it gets its own category; each API's own failures still go to `steam` / `itad`.
     */
    val http: Logger = Logger.withTag("HTTP")

    /**
     * 首页（含 Hot Deals）：加载 deals、giveaways 与补 appID 的失败。
     * The home page, Hot Deals included: failures loading deals and giveaways or resolving appIDs.
     */
    val games: Logger = Logger.withTag("Games")

    /**
     * Sales 页：加载促销活动、打开来源网页的失败。
     * The Sales page: failures loading sale events or opening their source pages.
     */
    val saleEvents: Logger = Logger.withTag("SaleEvents")

    /**
     * 游戏详情页：加载 Steam 详情、查 ITAD UUID、比价和游戏信息的失败。
     * The game detail page: failures loading the Steam details, looking up the ITAD UUID, the prices and the game
     * info.
     */
    val gameDetail: Logger = Logger.withTag("GameDetail")

    /**
     * Search 页：搜索 Steam 商店的失败。
     * The Search page: failures searching the Steam store.
     */
    val search: Logger = Logger.withTag("Search")

    /**
     * 愿望单页：查 ITAD UUID、查价、核对发售状态和回写的失败。
     * The wishlist page: failures looking up ITAD UUIDs, fetching prices, checking release status and writing back.
     */
    val wishlist: Logger = Logger.withTag("Wishlist")

    /**
     * 设置：读写存储的失败。
     * Settings: failures reading or writing storage.
     */
    val settings: Logger = Logger.withTag("Settings")

    /**
     * 检查更新：GitHub 和自建后端各自的请求失败。
     * Update checks: failed requests to GitHub and to our backend.
     */
    val appUpdate: Logger = Logger.withTag("AppUpdate")
}
