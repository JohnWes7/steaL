package io.github.johnwes7.steal.shared.models.settings

/**
 * 商店区域：决定 Steam / ITAD 返回的价格、货币与可买的游戏。
 * The store region, which decides the prices, currency and available games Steam and ITAD return.
 *
 * 只放请求价格要用的值；显示名是界面文字，放在 `strings.xml`。
 * Only what price requests need lives here; the display name is UI text and stays in `strings.xml`.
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

    /**
     * Steam 在这个地区是不是收美元，而 ITAD 返回换算成当地货币的价格；是的话要把 ITAD 的价格换回美元再显示。
     * Whether Steam charges US dollars here while ITAD answers with prices converted to the local currency; if so,
     * ITAD's prices must be converted back to US dollars before they are shown.
     */
    val isChargedInUsd: Boolean = false,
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
    Argentina(apiRegionCode = "AR", isChargedInUsd = true),
    Turkey(apiRegionCode = "TR", isChargedInUsd = true),
}
