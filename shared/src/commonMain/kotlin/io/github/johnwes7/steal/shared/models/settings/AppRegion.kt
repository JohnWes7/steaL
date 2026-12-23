package io.github.johnwes7.steal.shared.models.settings

/**
 * 商店区域：决定 Steam / ITAD 返回的价格、货币与可买的游戏。
 * The store region, which decides the prices, currency and available games Steam and ITAD return.
 *
 * 只放请求要用的 [apiRegionCode]；iOS 上的显示名是界面文字（Android 放 `strings.xml`），货币代码与符号做价格显示时再加。
 * Only [apiRegionCode], which requests need, lives here; iOS's display name is UI text (Android keeps it in
 * `strings.xml`), and the currency code and symbol come with price formatting.
 *
 * 只加 ITAD 有当地价格的地区：别的国家代码 ITAD 也接受，但返回的是美国等其他地区的价格。
 * Add only regions ITAD has local prices for: it accepts other country codes too, but answers with another region's
 * prices, such as the US ones.
 */
enum class AppRegion(
    /**
     * 拼 Steam / ITAD 请求时用的国家或地区代码，如 `AU`。
     * The country or region code used in Steam and ITAD requests, such as `AU`.
     */
    val apiRegionCode: String,
) {
    Australia(apiRegionCode = "AU"),
    China(apiRegionCode = "CN"),
    UnitedStates(apiRegionCode = "US"),
    UnitedKingdom(apiRegionCode = "GB"),
    Japan(apiRegionCode = "JP"),
    Korea(apiRegionCode = "KR"),

    // EU 不是国家代码（ITAD 返回 400，Steam 退回美元），用法国代表欧元区；不用德国，Steam 德国区会少一些游戏。
    // EU is not a country code (ITAD answers 400, Steam falls back to US dollars), so France stands in for the
    // eurozone; not Germany, whose Steam store lacks some games.
    Europe(apiRegionCode = "FR"),
    Canada(apiRegionCode = "CA"),
    Brazil(apiRegionCode = "BR"),
    India(apiRegionCode = "IN"),
    Indonesia(apiRegionCode = "ID"),
    NewZealand(apiRegionCode = "NZ"),
    Philippines(apiRegionCode = "PH"),
    Poland(apiRegionCode = "PL"),
    Taiwan(apiRegionCode = "TW"),
}
