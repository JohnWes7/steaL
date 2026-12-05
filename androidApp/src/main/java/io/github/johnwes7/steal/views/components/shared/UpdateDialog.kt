package io.github.johnwes7.steal.views.components.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.previews.previewAppUpdate
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.models.app.ReleaseNoteCategory
import io.github.johnwes7.steal.shared.models.app.ReleaseNoteLanguage
import io.github.johnwes7.steal.shared.models.app.ReleaseNoteSection
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 有新版本时的对话框：版本号、更新说明，按钮「下载」「稍后」，可选「忽略此版本」。
 * The dialog shown when a new version exists: the version, its notes, "Download" and "Later" buttons, and an
 * optional "Skip this version".
 *
 * 点「稍后」、点对话框外面、按返回都调 [onDismissRequest]。[onSkipVersionClick] 为 `null` 时不显示「忽略此版本」
 * （设置页手动检查不给这个按钮）。打开哪个地址由调用方决定。
 * "Later", a tap outside and the back button all call [onDismissRequest]. "Skip this version" is hidden when
 * [onSkipVersionClick] is `null` (the manual check in Settings has no such button). The caller decides which address
 * to open.
 */
@Composable
fun UpdateDialog(
    update: AppUpdate,
    onDownloadClick: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipVersionClick: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDownloadClick) {
                Text(text = stringResource(R.string.update_download))
            }
        },
        modifier = modifier,
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onSkipVersionClick != null) {
                    TextButton(onClick = onSkipVersionClick) {
                        Text(text = stringResource(R.string.update_skip_version))
                    }
                }
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(R.string.update_later))
                }
            }
        },
        title = {
            Text(text = stringResource(R.string.update_available_title))
        },
        text = {
            UpdateDialogText(update = update)
        },
    )
}

/**
 * 在 App 外打开新版本的下载地址：有 APK 直链就开直链（浏览器直接下载），没有就开 Release 页。
 * Opens the new version's download outside the app: the direct APK link when there is one (the browser downloads
 * it), otherwise the Release page.
 *
 * 手机上没有 App 能打开时，[UriHandler.openUri] 抛 `IllegalArgumentException`，这里只记日志。
 * When nothing on the phone can open it, [UriHandler.openUri] throws `IllegalArgumentException`; this only logs it.
 */
fun openUpdateDownload(uriHandler: UriHandler, update: AppUpdate) {
    val downloadUrl = update.downloadUrl
    val url = if (downloadUrl != null) {
        downloadUrl
    } else {
        update.releaseUrl
    }

    try {
        uriHandler.openUri(url)
    } catch (error: IllegalArgumentException) {
        AppLog.appUpdate.e(error) { "打不开下载地址 / Can't open the download address: $url" }
    }
}

/**
 * 对话框正文：版本号 + 更新说明；内容长时可以滚动，按钮一直看得见。
 * The dialog body: the version plus the notes; long notes scroll while the buttons stay visible.
 *
 * 更新说明只显示界面语言那一块（分类小标题 + 圆点条目）；拆不出来时原样显示。
 * The notes show only the block in the UI language (category headings plus bulleted entries); notes that cannot be
 * split are shown as they are.
 */
@Composable
private fun UpdateDialogText(update: AppUpdate) {
    val noteLanguage = currentReleaseNoteLanguage()
    val sections = update.noteSections(noteLanguage)
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.update_version, update.versionName),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (sections.isNotEmpty()) {
            for (section in sections) {
                ReleaseNoteSectionView(section = section)
            }
        } else if (update.notes.isNotBlank()) {
            Text(
                text = update.notes,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * 一个分类：主色小标题 + 圆点条目。
 * One category: a heading in the primary color plus bulleted entries.
 */
@Composable
private fun ReleaseNoteSectionView(section: ReleaseNoteSection) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = releaseNoteCategoryTitle(section.category),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        for (entry in section.entries) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "•", style = MaterialTheme.typography.bodyMedium)
                Text(text = entry, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * 界面实际显示的那份翻译对应的更新说明语言：读翻译里的 `release_notes_language`，`zh` 看中文块，其他看英文块。
 * The release-note language of the translation the UI actually shows: reads `release_notes_language` from the
 * translation, with `zh` for the Chinese block and anything else for the English one.
 */
@Composable
private fun currentReleaseNoteLanguage(): ReleaseNoteLanguage {
    val languageCode = stringResource(R.string.release_notes_language)
    if (languageCode == "zh") {
        return ReleaseNoteLanguage.Chinese
    }
    return ReleaseNoteLanguage.English
}

@Composable
private fun releaseNoteCategoryTitle(category: ReleaseNoteCategory): String {
    val titleResource = when (category) {
        ReleaseNoteCategory.Added -> R.string.update_notes_added
        ReleaseNoteCategory.Changed -> R.string.update_notes_changed
        ReleaseNoteCategory.Fixed -> R.string.update_notes_fixed
        ReleaseNoteCategory.Removed -> R.string.update_notes_removed
    }
    return stringResource(titleResource)
}

@Preview
@Composable
private fun UpdateDialogPreview() {
    SteaLTheme(darkTheme = true) {
        UpdateDialog(
            update = previewAppUpdate,
            onDownloadClick = {},
            onDismissRequest = {},
        )
    }
}

@Preview
@Composable
private fun UpdateDialogWithSkipPreview() {
    SteaLTheme(darkTheme = true) {
        UpdateDialog(
            update = previewAppUpdate,
            onDownloadClick = {},
            onDismissRequest = {},
            onSkipVersionClick = {},
        )
    }
}
