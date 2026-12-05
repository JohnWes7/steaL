package io.github.johnwes7.steal.shared.models.update

import kotlinx.serialization.Serializable

/**
 * 自建后端 `GET /v1/app/version` 的响应：最新正式版的信息。
 * The response of our backend's `GET /v1/app/version`: the latest full release.
 *
 * 这个格式随 App 发出去，后端以后只能加字段、不能改名或删字段，否则旧版本的 App 解码失败。
 * This shape ships inside the app: the backend may only add fields later, never rename or remove them, or older
 * app versions fail to decode it.
 */
@Serializable
data class AppVersionResponse(
    /**
     * 版本号，不带 `v`，如 `1.2.3`。
     * The version name without the `v`, such as `1.2.3`.
     */
    val versionName: String,

    /**
     * 更新内容（Markdown），没有时是空字符串。
     * The release notes (Markdown); an empty string when there are none.
     */
    val notes: String,

    /**
     * APK 的直接下载地址。
     * The APK's direct download address.
     */
    val downloadUrl: String,

    /**
     * 发布页的地址（GitHub Release 页）。
     * The address of the release page (the GitHub Release page).
     */
    val releaseUrl: String,
)
