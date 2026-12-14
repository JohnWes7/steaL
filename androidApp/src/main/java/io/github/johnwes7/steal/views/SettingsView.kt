package io.github.johnwes7.steal.views

import androidx.annotation.DrawableRes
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.johnwes7.steal.LocalAppContainer
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.platform.BackgroundRunStatus
import io.github.johnwes7.steal.platform.LocalAppLanguageSetting
import io.github.johnwes7.steal.platform.PRICE_DROP_CHANNEL_ID
import io.github.johnwes7.steal.platform.RELEASE_CHANNEL_ID
import io.github.johnwes7.steal.platform.WishlistNotificationStatus
import io.github.johnwes7.steal.platform.openAppNotificationSettings
import io.github.johnwes7.steal.platform.openBackgroundRunSettings
import io.github.johnwes7.steal.platform.openNotificationChannelSettings
import io.github.johnwes7.steal.platform.readBackgroundRunStatus
import io.github.johnwes7.steal.platform.readWishlistNotificationStatus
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
import io.github.johnwes7.steal.views.components.shared.openUpdateDownload
import io.github.johnwes7.steal.views.theme.SteaLTheme
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 设置页在前台时，多久重读一次系统的通知状态和后台运行限制。
 * How often Settings reads the system's notification state and background restriction again while it is resumed.
 */
private val SYSTEM_STATUS_REFRESH_INTERVAL: Duration = 1.seconds

/**
 * Settings tab 的根页面：设置的分组列表，点一行推入那一组的页面（或关于页）；「欢迎使用 steaL」一行弹出欢迎 sheet；
 * 「检查更新」一行手动检查，已是最新 / 失败用 Snackbar 提示，有新版本弹 [UpdateDialog]；「通知」一组显示系统的通知状态和后台运行限制，点了跳到系统设置。
 * The Settings tab's root screen: the list of setting groups, where tapping a row pushes that group's screen (or the
 * About screen); the "Welcome to steaL" row presents the welcome sheet; the "Check for updates" row checks by hand,
 * with a snackbar for up to date / failed and an [UpdateDialog] for a new version; the Notifications group shows the
 * system's notification state and background restriction, and its rows open the system settings.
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

    // 2. 通知状态和后台运行限制：现读系统；页面在前台时每秒重读，离开前台就停
    // 2. The notification state and background restriction, read from the system; read again every second while the
    //    screen is resumed, stopping when it leaves
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationStatus by remember { mutableStateOf(readWishlistNotificationStatus(context = context)) }
    var backgroundRunStatus by remember { mutableStateOf(readBackgroundRunStatus(context = context)) }
    LaunchedEffect(context, lifecycleOwner) {
        // 只在回到页面时读一次不够：有的手机（如小米）改完省电策略要过一两秒才写进系统，用户马上返回就读到旧值。
        // Reading once on resume isn't enough: some phones (such as Xiaomi) take a second or two to apply a battery
        // saver change, so a quick return would read the old value.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                notificationStatus = readWishlistNotificationStatus(context = context)
                backgroundRunStatus = readBackgroundRunStatus(context = context)
                delay(SYSTEM_STATUS_REFRESH_INTERVAL)
            }
        }
    }

    // 3. 外框；设置还没读到（第一次打开的一瞬间）时不画列表，免得摘要后出现、行高跳一下
    // 3. The frame; no list until the settings arrive (a moment on first open), so the summaries don't pop in and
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
                notificationStatus = notificationStatus,
                backgroundRunStatus = backgroundRunStatus,
                listState = listState,
                contentPadding = contentPadding,
                onOpenRegionSettings = onOpenRegionSettings,
                onOpenThemeSettings = onOpenThemeSettings,
                onOpenLanguageSettings = onOpenLanguageSettings,
                onOpenNotificationSettings = { openAppNotificationSettings(context = context) },
                onOpenPriceDropSettings = {
                    openNotificationChannelSettings(context = context, channelID = PRICE_DROP_CHANNEL_ID)
                },
                onOpenReleaseSettings = {
                    openNotificationChannelSettings(context = context, channelID = RELEASE_CHANNEL_ID)
                },
                onOpenBackgroundRunSettings = { openBackgroundRunSettings(context = context) },
                onOpenOnboarding = { isShowingOnboarding = true },
                onOpenAbout = onOpenAbout,
                onCheckForUpdates = { viewModel.checkForUpdates() },
            )
        }
    }

    // 4. 再看一遍欢迎页：只是关掉，不改「看过了」的标记
    // 4. The welcome sheet again: just closes, without touching the "seen" flag
    if (isShowingOnboarding) {
        OnboardingSheet(onDismiss = { isShowingOnboarding = false })
    }

    // 5. 检查更新的结果：已是最新 / 失败弹 Snackbar，消失后再告诉 ViewModel 显示过了；点了 Retry 再查一次
    // 5. The update check's result: a snackbar for up to date / failed, telling the view model once it is gone;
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

    // 6. 有新版本：弹窗，「下载」在浏览器里打开
    // 6. A new version: the dialog, with "Download" opening in the browser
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
 * 设置的分组列表：「偏好设置」「通知」「关于」三组，每行是一张圆角分段卡片（圆形图标 + 标题 + 摘要），标题和打开的页面标题一致。
 * The list of setting groups, "Preferences", "Notifications" and "About": each row is a rounded segmented card
 * (circular icon, title and summary) whose title matches the title of what it opens.
 *
 * 「Region & currency」行的摘要是当前的 [region]；「Language」行的摘要是当前选的 [language]（`null` = 跟随系统）；
 * 「Check for updates」行的摘要是当前版本 [appVersionName]，[isCheckingForUpdates] 时右边转圈。
 * The "Region & currency" row's summary is the current [region]; the "Language" row's summary is the current
 * [language] (`null` follows the system); the "Check for updates" row's summary is the running version
 * [appVersionName], with a spinner on the right while [isCheckingForUpdates].
 *
 * 「通知」一组按 [notificationStatus] 写开 / 关；App 的通知关着时两个渠道行禁用、摘要换成原因；Android 7.x 没有渠道，
 * 没有这两行。最后一行「后台运行」按 [backgroundRunStatus] 写三档之一，不随通知开关禁用。
 * The Notifications group says on or off from [notificationStatus]; while the app's notifications are off the two
 * channel rows are disabled with the reason as their summary; Android 7.x has no channels and so no such rows. The
 * last row, "Run in background", states one of three levels from [backgroundRunStatus] and is never disabled by the
 * notification switch.
 */
@Composable
fun SettingsContent(
    region: AppRegion,
    language: AppLanguage?,
    appVersionName: String,
    isCheckingForUpdates: Boolean,
    notificationStatus: WishlistNotificationStatus,
    backgroundRunStatus: BackgroundRunStatus,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenRegionSettings: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenPriceDropSettings: () -> Unit,
    onOpenReleaseSettings: () -> Unit,
    onOpenBackgroundRunSettings: () -> Unit,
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

        // 通知：App 的通知、两个渠道和后台运行，点了都跳到系统设置
        // Notifications: the app's notifications, the two channels and background running, each opening the system
        // settings
        item {
            SettingsSectionHeader(title = stringResource(R.string.settings_section_notifications))

            NotificationSettingsGroup(
                status = notificationStatus,
                backgroundRunStatus = backgroundRunStatus,
                onOpenNotificationSettings = onOpenNotificationSettings,
                onOpenPriceDropSettings = onOpenPriceDropSettings,
                onOpenReleaseSettings = onOpenReleaseSettings,
                onOpenBackgroundRunSettings = onOpenBackgroundRunSettings,
                modifier = groupModifier,
            )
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
 * 「通知」一组的行：App 的通知一行，8.0+ 再加降价、发售两个渠道行，最后是「后台运行」一行。
 * The Notifications group's rows: one for the app's notifications, plus the price-drop and release channel rows on
 * 8.0 and later, and the "Run in background" row last.
 */
@Composable
private fun NotificationSettingsGroup(
    status: WishlistNotificationStatus,
    backgroundRunStatus: BackgroundRunStatus,
    onOpenNotificationSettings: () -> Unit,
    onOpenPriceDropSettings: () -> Unit,
    onOpenReleaseSettings: () -> Unit,
    onOpenBackgroundRunSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 7.x 没有渠道，两个渠道都是 null，渠道两行不显示
    // Android 7.x has no channels, so both are null and the two channel rows don't show
    val isPriceDropChannelOn = status.isPriceDropChannelOn
    val isReleaseChannelOn = status.isReleaseChannelOn
    val hasChannels = isPriceDropChannelOn != null && isReleaseChannelOn != null
    val rowCount = if (hasChannels) 4 else 2

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        NotificationSettingsItem(
            title = stringResource(R.string.settings_allow_notifications),
            summary = onOffText(isOn = status.areNotificationsEnabled),
            iconRes = R.drawable.notifications_24px,
            index = 0,
            count = rowCount,
            enabled = true,
            onClick = onOpenNotificationSettings,
        )

        if (isPriceDropChannelOn != null && isReleaseChannelOn != null) {
            NotificationSettingsItem(
                title = stringResource(R.string.notification_channel_price_drop),
                summary = channelSummary(status = status, isChannelOn = isPriceDropChannelOn),
                iconRes = R.drawable.trending_down_24px,
                index = 1,
                count = rowCount,
                enabled = status.areNotificationsEnabled,
                onClick = onOpenPriceDropSettings,
            )
            NotificationSettingsItem(
                title = stringResource(R.string.notification_channel_release),
                summary = channelSummary(status = status, isChannelOn = isReleaseChannelOn),
                iconRes = R.drawable.calendar_month_24px,
                index = 2,
                count = rowCount,
                enabled = status.areNotificationsEnabled,
                onClick = onOpenReleaseSettings,
            )
        }

        // 后台检查被推迟、不跑时，通知开着也收不到提醒，但它和通知开关无关，所以不禁用。
        // Alerts don't arrive when background checks are delayed or blocked, even with notifications on, but this is
        // independent of the notification switch, so it is never disabled.
        NotificationSettingsItem(
            title = stringResource(R.string.settings_background_run),
            summary = backgroundRunSummary(status = backgroundRunStatus),
            iconRes = R.drawable.battery_saver_24px,
            index = rowCount - 1,
            count = rowCount,
            enabled = true,
            onClick = onOpenBackgroundRunSettings,
        )
    }
}

/**
 * 「通知」一组的一行：点了离开 App 去系统设置，所以右边是 `open_in_new`；[enabled] 为 `false` 时变淡、点不了。
 * A row in the Notifications group: a tap leaves the app for system settings, hence `open_in_new` on the right;
 * dimmed and not tappable when [enabled] is `false`.
 */
@Composable
private fun NotificationSettingsItem(
    title: String,
    summary: String,
    @DrawableRes iconRes: Int,
    index: Int,
    count: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = settingsItemColors(),
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { SettingsIcon(painter = painterResource(iconRes)) },
        trailingContent = {
            Icon(painter = painterResource(R.drawable.open_in_new_24px), contentDescription = null)
        },
        supportingContent = { Text(text = summary) },
    ) {
        Text(text = title)
    }
}

/**
 * 渠道行的摘要：App 的通知关着时写原因（渠道开着也收不到），否则写这个渠道开 / 关。
 * A channel row's summary: the reason while the app's notifications are off (nothing arrives even with the channel
 * on), otherwise whether this channel is on.
 */
@Composable
private fun channelSummary(status: WishlistNotificationStatus, isChannelOn: Boolean): String {
    if (!status.areNotificationsEnabled) {
        return stringResource(R.string.settings_notifications_off_reason)
    }
    return onOffText(isOn = isChannelOn)
}

/**
 * 「后台运行」行的摘要：三档各一句，没放开时说会怎样、建议怎么设。
 * The "Run in background" row's summary: one line per level, saying what happens and what to set when it isn't
 * unrestricted.
 */
@Composable
private fun backgroundRunSummary(status: BackgroundRunStatus): String {
    val summaryRes = when (status) {
        BackgroundRunStatus.Unrestricted -> R.string.settings_background_run_unrestricted
        BackgroundRunStatus.Optimized -> R.string.settings_background_run_optimized
        BackgroundRunStatus.Restricted -> R.string.settings_background_run_restricted
    }
    return stringResource(summaryRes)
}

/**
 * 「已开启」或「已关闭」。
 * "On" or "Off".
 */
@Composable
private fun onOffText(isOn: Boolean): String {
    if (isOn) {
        return stringResource(R.string.settings_notifications_on)
    }
    return stringResource(R.string.settings_notifications_off)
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

/**
 * 预览：通知开着、降价渠道开、发售渠道关，后台运行是默认的优化。
 * Preview: notifications on, the price-drop channel on, the release channel off, background running at the default
 * optimized level.
 */
@Preview
@Composable
private fun SettingsContentPreview() {
    val notificationStatus = WishlistNotificationStatus(
        areNotificationsEnabled = true,
        isPriceDropChannelOn = true,
        isReleaseChannelOn = false,
    )
    val backgroundRunStatus = BackgroundRunStatus.Optimized
    SteaLTheme(darkTheme = true) {
        SettingsContent(
            region = AppRegion.Australia,
            language = null,
            appVersionName = "1.0.0",
            isCheckingForUpdates = false,
            notificationStatus = notificationStatus,
            backgroundRunStatus = backgroundRunStatus,
            listState = rememberLazyListState(),
            contentPadding = PaddingValues(0.dp),
            onOpenRegionSettings = {},
            onOpenThemeSettings = {},
            onOpenLanguageSettings = {},
            onOpenNotificationSettings = {},
            onOpenPriceDropSettings = {},
            onOpenReleaseSettings = {},
            onOpenBackgroundRunSettings = {},
            onOpenOnboarding = {},
            onOpenAbout = {},
            onCheckForUpdates = {},
        )
    }
}

/**
 * 预览：通知没开，两个渠道行禁用、写原因；后台运行受限，这一行照样能点。
 * Preview: notifications off, with both channel rows disabled and showing the reason; background running restricted,
 * with that row still tappable.
 */
@Preview
@Composable
private fun SettingsContentNotificationsOffPreview() {
    val notificationStatus = WishlistNotificationStatus(
        areNotificationsEnabled = false,
        isPriceDropChannelOn = true,
        isReleaseChannelOn = true,
    )
    val backgroundRunStatus = BackgroundRunStatus.Restricted
    SteaLTheme(darkTheme = true) {
        SettingsContent(
            region = AppRegion.Australia,
            language = null,
            appVersionName = "1.0.0",
            isCheckingForUpdates = false,
            notificationStatus = notificationStatus,
            backgroundRunStatus = backgroundRunStatus,
            listState = rememberLazyListState(),
            contentPadding = PaddingValues(0.dp),
            onOpenRegionSettings = {},
            onOpenThemeSettings = {},
            onOpenLanguageSettings = {},
            onOpenNotificationSettings = {},
            onOpenPriceDropSettings = {},
            onOpenReleaseSettings = {},
            onOpenBackgroundRunSettings = {},
            onOpenOnboarding = {},
            onOpenAbout = {},
            onCheckForUpdates = {},
        )
    }
}

/**
 * 预览：「通知」一组在后台运行三档下的样子，从上到下是不限制、优化、受限。
 * Preview: the Notifications group at each background level, from top to bottom unrestricted, optimized and
 * restricted.
 */
@Preview
@Composable
private fun NotificationSettingsGroupBackgroundRunPreview() {
    val notificationStatus = WishlistNotificationStatus(
        areNotificationsEnabled = true,
        isPriceDropChannelOn = true,
        isReleaseChannelOn = true,
    )
    val backgroundRunStatuses = BackgroundRunStatus.entries
    SteaLTheme(darkTheme = true) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            for (backgroundRunStatus in backgroundRunStatuses) {
                NotificationSettingsGroup(
                    status = notificationStatus,
                    backgroundRunStatus = backgroundRunStatus,
                    onOpenNotificationSettings = {},
                    onOpenPriceDropSettings = {},
                    onOpenReleaseSettings = {},
                    onOpenBackgroundRunSettings = {},
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}
