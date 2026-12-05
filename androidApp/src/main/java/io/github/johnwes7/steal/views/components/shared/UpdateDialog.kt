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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.previews.previewAppUpdate
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 有新版本时的对话框：版本号、更新内容，按钮「下载」「稍后」，可选「忽略此版本」。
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
 * 对话框正文：版本号 + 更新内容；内容长时可以滚动，按钮一直看得见。
 * The dialog body: the version plus the notes; long notes scroll while the buttons stay visible.
 */
@Composable
private fun UpdateDialogText(update: AppUpdate) {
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
        if (update.notes.isNotBlank()) {
            Text(
                text = update.notes,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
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
