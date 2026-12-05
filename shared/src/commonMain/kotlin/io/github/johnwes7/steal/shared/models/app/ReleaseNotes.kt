package io.github.johnwes7.steal.shared.models.app

/**
 * 更新说明的语言。
 * The language of release notes.
 */
enum class ReleaseNoteLanguage {
    English,
    Chinese,
}

/**
 * 更新说明里的分类，带它在 `CHANGELOG.md` 里的英文、中文小标题。
 * A release-note category, with its English and Chinese headings in `CHANGELOG.md`.
 */
enum class ReleaseNoteCategory(
    /**
     * 英文块的小标题（`### Added` 里的 `Added`）。
     * The heading of the English block (`Added` in `### Added`).
     */
    val englishHeading: String,

    /**
     * 中文块的小标题（`### 新增` 里的 `新增`）。
     * The heading of the Chinese block (`新增` in `### 新增`).
     */
    val chineseHeading: String,
) {
    Added(englishHeading = "Added", chineseHeading = "新增"),
    Changed(englishHeading = "Changed", chineseHeading = "改进"),
    Fixed(englishHeading = "Fixed", chineseHeading = "修复"),
    Removed(englishHeading = "Removed", chineseHeading = "移除"),
}

/**
 * 更新说明里一个小标题下的条目。
 * The entries under one heading of the release notes.
 */
data class ReleaseNoteSection(
    /**
     * 分类。
     * The category.
     */
    val category: ReleaseNoteCategory,

    /**
     * 这一块的语言（由小标题决定）。
     * The language of this block (decided by its heading).
     */
    val language: ReleaseNoteLanguage,

    /**
     * 条目文字，不带开头的 `- `，至少一条。
     * The entry texts without the leading `- `; at least one.
     */
    val entries: List<String>,
) {

    companion object {

        /**
         * 把 `CHANGELOG.md` 格式的 [notes] 拆成各小标题下的条目，按出现顺序。
         * Splits [notes] in `CHANGELOG.md` form into the entries under each heading, in order of appearance.
         *
         * 只认 [ReleaseNoteCategory] 里的小标题；认不出的小标题下的内容、小标题外的段落、没有条目的小标题都跳过。
         * 条目换行后缩进的续行接到上一条后面。
         * Only the headings in [ReleaseNoteCategory] count; content under an unknown heading, paragraphs outside any
         * heading and headings with no entries are skipped. Indented continuation lines join the entry above.
         */
        fun parseAll(notes: String): List<ReleaseNoteSection> {
            val sections = mutableListOf<ReleaseNoteSection>()
            var currentHeading: ReleaseNoteHeading? = null
            var currentEntries = mutableListOf<String>()

            for (rawLine in notes.lines()) {
                val line = rawLine.trimEnd()

                if (line.startsWith("#")) {
                    // 1. 小标题：收起上一块，开始新的一块
                    // 1. A heading: close the previous block and start a new one
                    appendSection(sections = sections, heading = currentHeading, entries = currentEntries)
                    currentHeading = ReleaseNoteHeading.from(line)
                    currentEntries = mutableListOf()
                } else if (currentHeading == null) {
                    continue
                } else if (line.startsWith("- ")) {
                    // 2. 条目
                    // 2. An entry
                    val entry = line.removePrefix("- ").trim()
                    currentEntries.add(entry)
                } else if (line.startsWith(" ") && line.isNotBlank() && currentEntries.isNotEmpty()) {
                    // 3. 续行：接到上一条后面
                    // 3. A continuation line: join the entry above
                    val lastIndex = currentEntries.lastIndex
                    val joinedEntry = currentEntries[lastIndex] + " " + line.trim()
                    currentEntries[lastIndex] = joinedEntry
                }
            }
            appendSection(sections = sections, heading = currentHeading, entries = currentEntries)
            return sections
        }

        private fun appendSection(
            sections: MutableList<ReleaseNoteSection>,
            heading: ReleaseNoteHeading?,
            entries: List<String>,
        ) {
            if (heading == null || entries.isEmpty()) {
                return
            }
            val section = ReleaseNoteSection(
                category = heading.category,
                language = heading.language,
                entries = entries.toList(),
            )
            sections.add(section)
        }
    }
}

/**
 * 认出来的一个小标题：哪个分类、哪种语言。
 * A recognised heading: which category, in which language.
 */
private data class ReleaseNoteHeading(
    val category: ReleaseNoteCategory,
    val language: ReleaseNoteLanguage,
) {

    companion object {

        /** `### Added` / `### 新增` 这样的 [line] 对应的小标题；认不出返回 `null`。 */
        fun from(line: String): ReleaseNoteHeading? {
            val title = line.trimStart('#').trim()
            for (category in ReleaseNoteCategory.entries) {
                if (title == category.englishHeading) {
                    return ReleaseNoteHeading(category = category, language = ReleaseNoteLanguage.English)
                }
                if (title == category.chineseHeading) {
                    return ReleaseNoteHeading(category = category, language = ReleaseNoteLanguage.Chinese)
                }
            }
            return null
        }
    }
}
