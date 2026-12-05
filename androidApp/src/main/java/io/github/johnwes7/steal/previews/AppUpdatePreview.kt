package io.github.johnwes7.steal.previews

import io.github.johnwes7.steal.shared.models.app.AppUpdate

/**
 * 预览用的新版本：描述照发版 workflow 从 `CHANGELOG.md` 截出来的样子（Markdown，英文块在前、中文块在后）。
 * A new version for previews; the notes look like what the release workflow cuts from `CHANGELOG.md` (Markdown, the
 * English blocks first, then the Chinese ones).
 */
internal val previewAppUpdate: AppUpdate = AppUpdate(
    versionName = "1.1.0",
    notes = """
        ### Added

        - Check for updates from Settings.
        - Sale calendar of current and upcoming store-wide sales on Steam, Epic Games Store, itch.io and GOG.

        ### Fixed

        - Prices no longer flash the wrong currency after changing region.

        ### 新增

        - 在设置里检查更新。
        - Sales 页：Steam、Epic、itch.io、GOG 正在进行和即将开始的大促日历。

        ### 修复

        - 换地区后价格不再闪一下旧货币。
    """.trimIndent(),
    downloadUrl = "https://github.com/JohnWes7/steaL/releases/download/v1.1.0/steaL-v1.1.0.apk",
    releaseUrl = "https://github.com/JohnWes7/steaL/releases/tag/v1.1.0",
)
