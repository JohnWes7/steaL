package io.github.johnwes7.steal.shared.models.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [AppUpdate] 的测试：版本比较、按语言拆更新说明。
 * Tests for [AppUpdate]: version comparison and splitting the release notes by language.
 */
class AppUpdateTest {

    // MARK: - 版本比较 / Version comparison

    /**
     * 逐段按数字比：`1.10.0` 比 `1.9.0` 新（不按字符串比）。
     * Compares part by part as numbers: `1.10.0` is newer than `1.9.0` (not compared as strings).
     */
    @Test
    fun comparesEachPartAsNumbers() {
        assertTrue(makeUpdate(versionName = "1.10.0").isNewerThan("1.9.0"))
        assertTrue(makeUpdate(versionName = "2.0.0").isNewerThan("1.99.99"))
        assertTrue(makeUpdate(versionName = "1.0.1").isNewerThan("1.0.0"))
        assertFalse(makeUpdate(versionName = "1.0.0").isNewerThan("1.0.1"))
    }

    /**
     * 同一个版本不算新。
     * The same version is not newer.
     */
    @Test
    fun sameVersionIsNotNewer() {
        assertFalse(makeUpdate(versionName = "1.2.3").isNewerThan("1.2.3"))
    }

    /**
     * 数字相同时没有后缀的更新：正式版 `1.0.0` 比本机的 `1.0.0-dev` 新，反过来不新；两边都有后缀算一样新。
     * With equal numbers the one without a suffix is newer: release `1.0.0` beats a local `1.0.0-dev` but not the
     * other way round; two suffixed versions count as equally new.
     */
    @Test
    fun releaseIsNewerThanSuffixedBuildOfSameNumbers() {
        assertTrue(makeUpdate(versionName = "1.0.0").isNewerThan("1.0.0-dev"))
        assertFalse(makeUpdate(versionName = "1.0.0-dev").isNewerThan("1.0.0"))
        assertFalse(makeUpdate(versionName = "1.0.0-beta").isNewerThan("1.0.0-dev"))
        assertTrue(makeUpdate(versionName = "1.0.1").isNewerThan("1.0.0-dev"))
    }

    /**
     * 任何一边认不出（不是三段、有非数字）都不提示更新。
     * Nothing prompts an update when either side is unrecognised (not three parts, or not numbers).
     */
    @Test
    fun unrecognisedVersionsAreNeverNewer() {
        assertFalse(makeUpdate(versionName = "1.1").isNewerThan("1.0.0"))
        assertFalse(makeUpdate(versionName = "1.1.0.0").isNewerThan("1.0.0"))
        assertFalse(makeUpdate(versionName = "v1.1.0").isNewerThan("1.0.0"))
        assertFalse(makeUpdate(versionName = "1.1.0").isNewerThan("unknown"))
    }

    // MARK: - 更新说明 / Release notes

    /**
     * 中英分块的说明：每种语言只拿到自己那几块，分类和条目按原顺序。
     * Notes in language blocks: each language gets only its own blocks, with categories and entries in order.
     */
    @Test
    fun noteSectionsReturnOnlyTheRequestedLanguage() {
        val update = makeUpdate(notes = BILINGUAL_NOTES)

        val englishSections = update.noteSections(ReleaseNoteLanguage.English)
        val chineseSections = update.noteSections(ReleaseNoteLanguage.Chinese)

        val expectedEnglish = listOf(
            ReleaseNoteSection(
                category = ReleaseNoteCategory.Added,
                language = ReleaseNoteLanguage.English,
                entries = listOf(
                    "Check for updates in Settings.",
                    "English and Simplified Chinese, light / dark / system theme.",
                ),
            ),
            ReleaseNoteSection(
                category = ReleaseNoteCategory.Fixed,
                language = ReleaseNoteLanguage.English,
                entries = listOf("Prices no longer flash the wrong currency."),
            ),
        )
        val expectedChinese = listOf(
            ReleaseNoteSection(
                category = ReleaseNoteCategory.Added,
                language = ReleaseNoteLanguage.Chinese,
                entries = listOf(
                    "在设置里检查更新。",
                    "Sales 页：Steam、Epic、itch.io、GOG 的大促日历。",
                ),
            ),
            ReleaseNoteSection(
                category = ReleaseNoteCategory.Fixed,
                language = ReleaseNoteLanguage.Chinese,
                entries = listOf("换地区后价格不再闪一下旧货币。"),
            ),
        )
        assertEquals(expectedEnglish, englishSections)
        assertEquals(expectedChinese, chineseSections)
    }

    /**
     * 只写了英文时，要中文也给英文块（不留空）。
     * With only English written, asking for Chinese still gets the English blocks (not nothing).
     */
    @Test
    fun noteSectionsFallBackToTheOtherLanguage() {
        val notes = """
            ### Changed

            - Faster search.
        """.trimIndent()
        val update = makeUpdate(notes = notes)

        val sections = update.noteSections(ReleaseNoteLanguage.Chinese)

        assertEquals(1, sections.size)
        assertEquals(ReleaseNoteLanguage.English, sections[0].language)
        assertEquals(listOf("Faster search."), sections[0].entries)
    }

    /**
     * 认不出的格式（旧的「English / 中文」没有小标题、空字符串）返回空列表，界面显示原文。
     * Unrecognised formats (old "English / 中文" lines without headings, an empty string) give an empty list, and
     * the UI shows the raw text.
     */
    @Test
    fun noteSectionsAreEmptyWhenNothingCanBeSplit() {
        val oldStyleNotes = "- Check for updates in Settings. / 在设置里检查更新。"

        val oldStyleSections = makeUpdate(notes = oldStyleNotes).noteSections(ReleaseNoteLanguage.English)
        val emptySections = makeUpdate(notes = "").noteSections(ReleaseNoteLanguage.English)

        assertTrue(oldStyleSections.isEmpty())
        assertTrue(emptySections.isEmpty())
    }

    /**
     * 跳过的内容：小标题外的段落、认不出的小标题下的条目、没有条目的小标题；缩进的续行接到上一条。
     * Skipped content: paragraphs outside headings, entries under unknown headings and headings without entries;
     * indented continuation lines join the entry above.
     */
    @Test
    fun parseAllSkipsUnknownContentAndJoinsContinuationLines() {
        val notes = """
            First public release.

            ### Security

            - Not one of our categories.

            ### Removed

            ### Added

            - A long entry
              that wraps onto a second line.
            Not an entry.
        """.trimIndent()

        val sections = ReleaseNoteSection.parseAll(notes)

        val expectedSection = ReleaseNoteSection(
            category = ReleaseNoteCategory.Added,
            language = ReleaseNoteLanguage.English,
            entries = listOf("A long entry that wraps onto a second line."),
        )
        assertEquals(listOf(expectedSection), sections)
    }

    /**
     * 认得四个分类的中文小标题；Windows 换行（`\r\n`）也能拆。
     * The four categories' Chinese headings are recognised; Windows line endings (`\r\n`) split too.
     */
    @Test
    fun parseAllRecognisesChineseHeadingsAndWindowsLineEndings() {
        val notes = "### 新增\r\n\r\n- 一\r\n\r\n### 改进\r\n\r\n- 二\r\n\r\n### 修复\r\n\r\n- 三\r\n\r\n### 移除\r\n\r\n- 四\r\n"

        val sections = ReleaseNoteSection.parseAll(notes)

        val categories = sections.map { section -> section.category }
        val firstEntries = sections.map { section -> section.entries.first() }
        assertEquals(ReleaseNoteCategory.entries.toList(), categories)
        assertEquals(listOf("一", "二", "三", "四"), firstEntries)
        assertTrue(sections.all { section -> section.language == ReleaseNoteLanguage.Chinese })
    }

    // MARK: - 辅助 / Helpers

    /**
     * 建一个只关心 [versionName] / [notes] 的 [AppUpdate]。
     * Builds an [AppUpdate] where only [versionName] / [notes] matter.
     */
    private fun makeUpdate(versionName: String = "1.0.0", notes: String = ""): AppUpdate {
        val update = AppUpdate(
            versionName = versionName,
            notes = notes,
            downloadUrl = null,
            releaseUrl = "https://github.com/JohnWes7/steaL/releases/tag/v$versionName",
        )
        return update
    }

    private companion object {

        /**
         * 照 `CHANGELOG.md` 写法的中英分块说明；英文条目里带 ` / `，中文条目以英文开头。
         * Notes in the language blocks of `CHANGELOG.md`; an English entry contains ` / ` and a Chinese entry starts
         * with English.
         */
        val BILINGUAL_NOTES = """
            ### Added

            - Check for updates in Settings.
            - English and Simplified Chinese, light / dark / system theme.

            ### Fixed

            - Prices no longer flash the wrong currency.

            ### 新增

            - 在设置里检查更新。
            - Sales 页：Steam、Epic、itch.io、GOG 的大促日历。

            ### 修复

            - 换地区后价格不再闪一下旧货币。
        """.trimIndent()
    }
}
