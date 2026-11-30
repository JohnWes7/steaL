package io.github.johnwes7.steal.shared.models.app

import io.github.johnwes7.steal.shared.models.app.HomeDealItem.SteamLink
import io.github.johnwes7.steal.shared.models.itad.ItadDeal
import io.github.johnwes7.steal.shared.services.appNetworkJson
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 更新一列条目 Steam 关联的三个函数：只改指定的条目，其他原样留着。
 * The three functions that update a list's Steam links: only the given rows change, the rest stay as they are.
 */
class HomeDealItemTest {

    /**
     * 查到的是 `Resolved`、没查到的是 `NotFound`；不在这一页的条目（还在 `Pending`）不动。
     * Found rows become `Resolved` and missing ones `NotFound`; rows outside this page (still `Pending`) stay.
     */
    @Test
    fun withAppIDsUpdatesOnlyGivenRows() {
        val items = listOf(item(uuid = "a"), item(uuid = "b"), item(uuid = "c"))

        val updatedItems = items.withAppIDs(appIDByUUID = mapOf("a" to 100), uuids = setOf("a", "b"))

        val expectedLinks = listOf(SteamLink.Resolved(appID = 100), SteamLink.NotFound, SteamLink.Pending)
        assertEquals(expectedLinks, steamLinks(updatedItems))
    }

    /**
     * 查询失败只改这一页还在等的条目：已经查到的、不在这一页的都不动。
     * A failed lookup only marks this page's waiting rows: resolved rows and rows outside the page stay.
     */
    @Test
    fun withPendingAsFailedSkipsSettledAndOtherRows() {
        val items = listOf(
            item(uuid = "a"),
            item(uuid = "b", steam = SteamLink.Resolved(appID = 100)),
            item(uuid = "c"),
        )

        val updatedItems = items.withPendingAsFailed(uuids = setOf("a", "b"))

        val expectedLinks = listOf(SteamLink.Failed, SteamLink.Resolved(appID = 100), SteamLink.Pending)
        assertEquals(expectedLinks, steamLinks(updatedItems))
    }

    /**
     * 只有 `Failed` 切回 `Pending`，`NotFound`（重试也没用）不动。
     * Only `Failed` goes back to `Pending`; `NotFound`, which a retry wouldn't change, stays.
     */
    @Test
    fun withFailedAsPendingLeavesNotFound() {
        val items = listOf(
            item(uuid = "a", steam = SteamLink.Failed),
            item(uuid = "b", steam = SteamLink.NotFound),
        )

        val updatedItems = items.withFailedAsPending()

        val expectedLinks = listOf(SteamLink.Pending, SteamLink.NotFound)
        assertEquals(expectedLinks, steamLinks(updatedItems))
    }

    /**
     * 原列表不变，顺序也不变。
     * The original list and its order stay unchanged.
     */
    @Test
    fun originalListIsUntouched() {
        val items = listOf(item(uuid = "a"), item(uuid = "b"))

        val updatedItems = items.withAppIDs(appIDByUUID = mapOf("a" to 100), uuids = setOf("a", "b"))

        assertEquals(listOf(SteamLink.Pending, SteamLink.Pending), steamLinks(items))
        assertEquals(listOf("a", "b"), updatedItems.map { item -> item.itadUUID })
    }

    private fun steamLinks(items: List<HomeDealItem>): List<SteamLink> {
        return items.map { item -> item.steam }
    }

    private fun item(uuid: String, steam: SteamLink = SteamLink.Pending): HomeDealItem {
        val deal = appNetworkJson.decodeFromString<ItadDeal>(dealJSON(id = uuid))
        return HomeDealItem(deal = deal, steam = steam)
    }

    /**
     * 一条最小的 deal：可选字段都不出现（同 `ItadDealsTest` 的稀疏响应）。
     * One minimal deal with every optional field absent (as in `ItadDealsTest`'s sparse response).
     */
    private fun dealJSON(id: String): String {
        return """
        {
          "id": "$id", "slug": "$id", "title": "$id", "type": "game", "mature": false,
          "assets": {},
          "deal": {
            "shop": { "id": 61, "name": "Steam" },
            "price": { "amount": 9.99, "amountInt": 999, "currency": "AUD" },
            "regular": { "amount": 19.99, "amountInt": 1999, "currency": "AUD" },
            "cut": 50,
            "drm": [ { "id": 61, "name": "Steam" } ],
            "platforms": [],
            "timestamp": "2026-11-18T00:00:00+01:00",
            "url": "https://itad.link/example/"
          }
        }
        """
    }
}
