package io.github.johnwes7.steal.shared.models.app

/**
 * 最新发布的 App 版本，来自 GitHub Release 或自建后端。
 * The latest published app version, from a GitHub Release or our backend.
 *
 * 不一定比正在运行的版本新，用 [isNewerThan] 判断。
 * It is not necessarily newer than the running version; check with [isNewerThan].
 */
data class AppUpdate(
    /**
     * 版本号，不带 `v`，如 `1.2.3`。
     * The version name without the `v`, such as `1.2.3`.
     */
    val versionName: String,

    /**
     * 更新内容（Markdown），可能为空字符串。
     * The release notes (Markdown); may be an empty string.
     */
    val notes: String,

    /**
     * APK 的直接下载地址；`null` 表示这次发布没有 APK，只能打开 [releaseUrl]。
     * The APK's direct download address; `null` when the release has no APK, leaving only [releaseUrl].
     */
    val downloadUrl: String?,

    /**
     * 发布页的地址（GitHub Release 页）。
     * The address of the release page (the GitHub Release page).
     */
    val releaseUrl: String,
) {

    /**
     * 这个版本是否比 [currentVersionName] 新。
     * Whether this version is newer than [currentVersionName].
     *
     * 任何一边不是「主.次.修订」格式就返回 `false`：认不出的版本号不提示更新。
     * Returns `false` when either side is not in major.minor.patch form: unrecognised versions never prompt an update.
     */
    fun isNewerThan(currentVersionName: String): Boolean {
        val latestVersion = AppVersion.parse(versionName)
        val currentVersion = AppVersion.parse(currentVersionName)
        if (latestVersion == null || currentVersion == null) {
            return false
        }
        val isNewer = latestVersion > currentVersion
        return isNewer
    }

    /**
     * [notes] 里 [language] 那一块的分类和条目；没有这种语言就给另一种，完全拆不出来返回空列表（调用方显示原文）。
     * The categories and entries of the [language] block in [notes]; falls back to the other language when that one
     * is missing, and returns an empty list when nothing can be split (callers then show the raw text).
     */
    fun noteSections(language: ReleaseNoteLanguage): List<ReleaseNoteSection> {
        val allSections = ReleaseNoteSection.parseAll(notes)
        val sectionsInLanguage = allSections.filter { section -> section.language == language }
        if (sectionsInLanguage.isNotEmpty()) {
            return sectionsInLanguage
        }
        return allSections
    }
}

/**
 * 拆成数字的版本号：主.次.修订，加上有没有 `-xxx` 后缀。
 * A version name split into numbers: major.minor.patch, plus whether it has a `-xxx` suffix.
 *
 * 比较时先逐段比数字；数字相同时没有后缀的更新（`1.0.0` 比 `1.0.0-dev` 新，同语义化版本）；
 * 两边都有后缀算一样新，不比较后缀内容。
 * Compares the numbers part by part first; with equal numbers the one without a suffix is newer (`1.0.0` beats
 * `1.0.0-dev`, as in semantic versioning); two suffixed versions count as equally new, without comparing the suffixes.
 */
internal data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val hasSuffix: Boolean,
) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) {
            return major.compareTo(other.major)
        }
        if (minor != other.minor) {
            return minor.compareTo(other.minor)
        }
        if (patch != other.patch) {
            return patch.compareTo(other.patch)
        }
        if (hasSuffix == other.hasSuffix) {
            return 0
        }
        // 没有后缀的更新 / The one without a suffix is newer
        val suffixOrder = if (hasSuffix) -1 else 1
        return suffixOrder
    }

    companion object {

        /**
         * 把 `1.2.3` / `1.2.3-dev` 这样的 [versionName] 拆开；格式不对返回 `null`。
         * Splits a [versionName] such as `1.2.3` / `1.2.3-dev`; returns `null` when the format is wrong.
         */
        fun parse(versionName: String): AppVersion? {
            val coreVersion = versionName.substringBefore("-")
            val hasSuffix = versionName.contains("-")
            val parts = coreVersion.split(".")
            if (parts.size != 3) {
                return null
            }

            val numbers = parts.map { part -> part.toIntOrNull() }
            val major = numbers[0]
            val minor = numbers[1]
            val patch = numbers[2]
            if (major == null || minor == null || patch == null) {
                return null
            }

            val version = AppVersion(major = major, minor = minor, patch = patch, hasSuffix = hasSuffix)
            return version
        }
    }
}
