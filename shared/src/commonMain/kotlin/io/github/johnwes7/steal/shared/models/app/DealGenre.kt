package io.github.johnwes7.steal.shared.models.app

/**
 * Hot Deals 页可选的游戏类型，[itadTag] 是 ITAD `deals/v2` 请求里 `filter.tags` 的取值。
 * The game genres offered on the Hot Deals page; [itadTag] is the `filter.tags` value of an ITAD `deals/v2` request.
 *
 * ITAD 没有列出全部标签的接口，标签拼错不报错、只返回空列表，所以清单写死在这里，只放结果可靠的大类；顺序就是菜单里的顺序。
 * 显示名是界面文字，不放这里。
 * ITAD has no endpoint listing its tags, and a misspelled tag returns an empty list instead of an error, so the list
 * is fixed here with only broad genres that give reliable results; the order is the menu order. Display names are UI
 * text and live elsewhere.
 */
enum class DealGenre(
    /**
     * ITAD 的标签名，如 `RPG`（不分大小写）。
     * The ITAD tag name, such as `RPG` (case-insensitive).
     */
    val itadTag: String,
) {
    Action(itadTag = "Action"),
    Adventure(itadTag = "Adventure"),
    Rpg(itadTag = "RPG"),
    Strategy(itadTag = "Strategy"),
    Simulation(itadTag = "Simulation"),
    Racing(itadTag = "Racing"),
    Sports(itadTag = "Sports"),
    Horror(itadTag = "Horror"),
    Indie(itadTag = "Indie"),
    Casual(itadTag = "Casual"),
}
