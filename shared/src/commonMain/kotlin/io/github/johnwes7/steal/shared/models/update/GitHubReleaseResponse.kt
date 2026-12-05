package io.github.johnwes7.steal.shared.models.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// `GET https://api.github.com/repos/{owner}/{repo}/releases/latest` 的响应，只取检查更新要用的字段。
// 这个接口只返回最新的正式版（不含 pre-release 和草稿），一个都没有时返回 404。
// The response of `GET https://api.github.com/repos/{owner}/{repo}/releases/latest`, keeping only the fields the
// update check needs. The endpoint returns only the latest full release (no pre-releases or drafts) and 404 when
// there is none.

/**
 * 一次 GitHub Release。
 * One GitHub Release.
 */
@Serializable
data class GitHubRelease(
    /**
     * tag 名，如 `v1.2.3`。
     * The tag name, such as `v1.2.3`.
     */
    @SerialName("tag_name")
    val tagName: String,

    /**
     * 描述（Markdown）；没写描述时是 `null`。
     * The description (Markdown); `null` when it has none.
     */
    val body: String?,

    /**
     * Release 页面的地址。
     * The address of the Release page.
     */
    @SerialName("html_url")
    val htmlUrl: String,

    /**
     * 附带的文件（APK）。
     * The attached files (the APK).
     */
    val assets: List<GitHubReleaseAsset>,
)

/**
 * Release 附带的一个文件。
 * One file attached to a Release.
 */
@Serializable
data class GitHubReleaseAsset(
    /**
     * 文件名，如 `steaL-v1.2.3.apk`。
     * The file name, such as `steaL-v1.2.3.apk`.
     */
    val name: String,

    /**
     * 浏览器直接下载的地址。
     * The address a browser downloads it from directly.
     */
    @SerialName("browser_download_url")
    val browserDownloadUrl: String,
)
