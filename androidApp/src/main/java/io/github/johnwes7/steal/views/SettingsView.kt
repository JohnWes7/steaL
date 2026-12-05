package io.github.johnwes7.steal.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.johnwes7.steal.LocalAppContainer
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.platform.LocalAppLanguageSetting
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.models.settings.AppLanguage
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.viewmodels.SettingsViewModel
import io.github.johnwes7.steal.shared.viewmodels.SettingsViewModel.UpdateCheckState
import io.github.johnwes7.steal.views.components.settings.SettingsIcon
import io.github.johnwes7.steal.views.components.settings.SettingsSectionHeader
import io.github.johnwes7.steal.views.components.settings.settingsItemColors
import io.github.johnwes7.steal.views.components.shared.PageHeaderView
import io.github.johnwes7.steal.views.components.shared.PageScaffold
import io.github.johnwes7.steal.views.components.shared.UpdateDialog
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * Settings tab 的根页面：设置的分组列表，点一行推入那一组的页面（或关于页）；「欢迎使用 steaL」一行弹出欢迎 sheet；
 * 「检查更新」一行手动检查，已是最新 / 失败用 Snackbar 提示，有新版本弹 [UpdateDialog]。
 * The Settings tab's root screen: the list of setting groups, where tapping a row pushes that group's screen (or the
 * About screen); the "Welcome to steaL" row presents the welcome sheet; the "Check for updates" row checks by hand,
 * with a snackbar for up to date / failed and an [UpdateDialog] for a new version.
 *
 * 这一层只是外框（顶栏 + 毛玻璃），列表在 [SettingsContent]：以后设置入口挪到别处时只换外框。
 * This layer is only the frame (top bar and frosted glass); the list lives in [SettingsContent], so moving the
 * settings entry point elsewhere later only replaces the frame.
 */
@Composable
fun SettingsView(
    onOpenRegionSettings: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 1. 摘要要用的值：设置来自 ViewModel，App 语言来自根上的 LocalAppLanguageSetting
    // 1. The values the summaries need: settings from the view model, the app language from LocalAppLanguageSetting
    val viewModel: SettingsViewModel = viewModel(factory = LocalAppContainer.current.settingsViewModelFactory)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()
    val language = LocalAppLanguageSetting.current.language

    // 2. 外框；设置还没读到（第一次打开的一瞬间）时不画列表，免得摘要后出现、行高跳一下
    // 2. The frame; no list until the settings arrive (a moment on first open), so the summaries don't pop in and
    //    change the row heights
    val listState = rememberLazyListState()
    var isShowingOnboarding by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    PageScaffold(
        header = { PageHeaderView(title = stringResource(R.string.tab_settings)) },
        scrollState = listState,
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        val currentSettings = settings
        if (currentSettings != null) {
            SettingsContent(
                region = currentSettings.region,
                language = language,
                appVersionName = viewModel.appVersionName,
                isCheckingForUpdates = updateCheckState is UpdateCheckState.Checking,
                listState = listState,
                contentPadding = contentPadding,
                onOpenRegionSettings = onOpenRegionSettings,
                onOpenThemeSettings = onOpenThemeSettings,
                onOpenLanguageSettings = onOpenLanguageSettings,
                onOpenOnboarding = { isShowingOnboarding = true },
                onOpenAbout = onOpenAbout,
                onCheckForUpdates = { viewModel.checkForUpdates() },
            )
        }
    }

    // 3. 再看一遍欢迎页：只是关掉，不改「看过了」的标记
    // 3. The welcome sheet again: just closes, without touching the "seen" flag
    if (isShowingOnboarding) {
        OnboardingSheet(onDismiss = { isShowingOnboarding = false })
    }

    // 4. 检查更新的结果：已是最新 / 失败弹 Snackbar，消失后再告诉 ViewModel 显示过了；点了 Retry 再查一次
    // 4. The update check's result: a snackbar for up to date / failed, telling the view model once it is gone;
    //    Retry checks again
    val upToDateMessage = stringResource(R.string.update_up_to_date)
    val checkFailedMessage = stringResource(R.string.update_check_failed)
    val retryLabel = stringResource(R.string.action_retry)
    LaunchedEffect(updateCheckState) {
        val state = updateCheckState
        if (state is UpdateCheckState.UpToDate) {
            snackbarHostState.showSnackbar(message = upToDateMessage, duration = SnackbarDuration.Short)
            viewModel.dismissUpdateCheckResult()
        } else if (state is UpdateCheckState.Failed) {
            // 带按钮的默认一直不消失，改成长时间。
            // One with an action stays forever by default, so it is shown for the long duration instead.
            val result = snackbarHostState.showSnackbar(
                message = checkFailedMessage,
                actionLabel = retryLabel,
                duration = SnackbarDuration.Long,
            )
            viewModel.dismissUpdateCheckResult()
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.checkForUpdates()
            }
        }
    }

    // 5. 有新版本：弹窗，「下载」在浏览器里打开
    // 5. A new version: the dialog, with "Download" opening in the browser
    val uriHandler = LocalUriHandler.current
    val currentUpdateCheckState = updateCheckState
    if (currentUpdateCheckState is UpdateCheckState.Available) {
        val update = currentUpdateCheckState.update
        UpdateDialog(
            update = update,
            onDownloadClick = {
                openUpdateDownload(uriHandler = uriHandler, update = update)
                viewModel.dismissUpdateCheckResult()
            },
            onDismissRequest = { viewModel.dismissUpdateCheckResult() },
        )
    }
}

/**
 * 在 App 外打开新版本的下载地址：有 APK 直链就开直链（浏览器直接下载），没有就开 Release 页。
 * Opens the new version's download outside the app: the direct APK link when there is one (the browser downloads
 * it), otherwise the Release page.
 *
 * 手机上没有 App 能打开时，[UriHandler.openUri] 抛 `IllegalArgumentException`，这里只记日志。
 * When nothing on the phone can open it, [UriHandler.openUri] throws `IllegalArgumentException`; this only logs it.
 */
private fun openUpdateDownload(uriHandler: UriHandler, update: AppUpdate) {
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
 * 设置的分组列表：「偏好设置」和「关于」两组，每行是一张圆角分段卡片（圆形图标 + 标题 + 摘要），标题和打开的页面标题一致。
 * The list of setting groups, "Preferences" and "About": each row is a rounded segmented card (circular icon, title
 * and summary) whose title matches the title of what it opens.
 *
 * 「Region & currency」行的摘要是当前的 [region]；「Language」行的摘要是当前选的 [language]（`null` = 跟随系统）；
 * 「Check for updates」行的摘要是当前版本 [appVersionName]，[isCheckingForUpdates] 时右边转圈。
 * The "Region & currency" row's summary is the current [region]; the "Language" row's summary is the current
 * [language] (`null` follows the system); the "Check for updates" row's summary is the running version
 * [appVersionName], with a spinner on the right while [isCheckingForUpdates].
 */
@Composable
fun SettingsContent(
    region: AppRegion,
    language: AppLanguage?,
    appVersionName: String,
    isCheckingForUpdates: Boolean,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenRegionSettings: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenAbout: () -> Unit,
    onCheckForUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val segmentedListItemColors = settingsItemColors()
    val groupModifier = Modifier.padding(horizontal = 16.dp)
    val groupArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    
    LazyColumn(
        state = listState,
        contentPadding = contentPadding + PaddingValues(bottom = 24.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // 偏好设置：地区、主题与色彩、语言
        // Preferences: region, theme & color, language
        item {
            SettingsSectionHeader(title = stringResource(R.string.settings_section_preferences))

            Column(modifier = groupModifier, verticalArrangement = groupArrangement) {
                SegmentedListItem(
                    onClick = onOpenRegionSettings,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.globe_asia_24px)) },
                    supportingContent = { Text(text = regionLabel(region = region)) },
                ) {
                    Text(text = stringResource(R.string.settings_region))
                }

                SegmentedListItem(
                    onClick = onOpenThemeSettings,
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.palette_24px)) },
                    supportingContent = { Text(text = stringResource(R.string.settings_theme_and_color_summary)) },
                ) {
                    Text(text = stringResource(R.string.settings_theme_and_color))
                }

                SegmentedListItem(
                    onClick = onOpenLanguageSettings,
                    shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.language_24px)) },
                    supportingContent = { Text(text = languageLabel(language = language)) },
                ) {
                    Text(text = stringResource(R.string.settings_language))
                }
            }
        }

        // 关于：再看一遍欢迎页、关于页、检查更新
        // About: the welcome screen again, the About screen, checking for updates
        item {
            SettingsSectionHeader(title = stringResource(R.string.settings_section_about))

            Column(modifier = groupModifier, verticalArrangement = groupArrangement) {
                SegmentedListItem(
                    onClick = onOpenOnboarding,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.waving_hand_24px)) },
                    supportingContent = { Text(text = stringResource(R.string.settings_onboarding_summary)) },
                ) {
                    Text(text = stringResource(R.string.onboarding_title))
                }

                SegmentedListItem(
                    onClick = onOpenAbout,
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.info_24px)) },
                    supportingContent = { Text(text = stringResource(R.string.about_summary)) },
                ) {
                    Text(text = stringResource(R.string.about_title))
                }

                // 只在检查中给右边的槽，平时行里没有右边那一块。
                // The trailing slot only exists while checking; otherwise the row has no trailing part.
                val updateCheckTrailing: (@Composable () -> Unit)? = if (isCheckingForUpdates) {
                    { UpdateCheckProgress() }
                } else {
                    null
                }

                SegmentedListItem(
                    onClick = onCheckForUpdates,
                    shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                    colors = segmentedListItemColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SettingsIcon(painter = painterResource(R.drawable.refresh_24px)) },
                    trailingContent = updateCheckTrailing,
                    supportingContent = { Text(text = stringResource(R.string.update_version, appVersionName)) },
                ) {
                    Text(text = stringResource(R.string.settings_check_for_updates))
                }
            }
        }
    }
}

/**
 * 「检查更新」行右边的转圈，和图标一样大。
 * The spinner on the right of the "Check for updates" row, the size of an icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateCheckProgress() {
    LoadingIndicator(modifier = Modifier.size(24.dp))
}

@Preview
@Composable
private fun SettingsContentPreview() {
    SteaLTheme(darkTheme = true) {
        SettingsContent(
            region = AppRegion.Australia,
            language = null,
            appVersionName = "1.0.0",
            isCheckingForUpdates = false,
            listState = rememberLazyListState(),
            contentPadding = PaddingValues(0.dp),
            onOpenRegionSettings = {},
            onOpenThemeSettings = {},
            onOpenLanguageSettings = {},
            onOpenOnboarding = {},
            onOpenAbout = {},
            onCheckForUpdates = {},
        )
    }
}
