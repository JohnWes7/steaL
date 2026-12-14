package io.github.johnwes7.steal.platform

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.johnwes7.steal.MainActivity
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.WishlistAlert
import io.github.johnwes7.steal.shared.services.WishlistAlertNotifier
import io.github.johnwes7.steal.views.components.shared.currencyText

// MARK: - 通知渠道 / Notification channels
// 渠道 id 存在用户手机的系统设置里：改名等于建新渠道，用户原来的开关会丢。
// Channel ids are stored in the system settings on users' phones: renaming one creates a new channel and loses the
// user's existing choice.

/**
 * 降价提醒的通知渠道 id。
 * The notification channel id for price-drop alerts.
 */
const val PRICE_DROP_CHANNEL_ID: String = "wishlist_price_drop"

/**
 * 发售提醒的通知渠道 id。
 * The notification channel id for release alerts.
 */
const val RELEASE_CHANNEL_ID: String = "wishlist_release"

/**
 * 建好愿望单提醒的两个通知渠道；已经有了就只更新名字和说明（用户改过的开关、声音不变）。
 * Creates the two notification channels for wishlist alerts; existing ones only get their name and description
 * updated (the user's own settings stay).
 *
 * 每次启动都调：名字和说明按 [context] 的语言写，换了 App 语言后下次启动跟着变。Android 7.x 没有渠道，什么也不做。
 * Called on every launch: the name and description follow [context]'s language, so they catch up with a language
 * change at the next launch. Android 7.x has no channels, so nothing happens there.
 */
fun createWishlistNotificationChannels(context: Context) {
    val priceDropChannel = NotificationChannelCompat.Builder(
        PRICE_DROP_CHANNEL_ID,
        NotificationManagerCompat.IMPORTANCE_DEFAULT,
    )
        .setName(context.getString(R.string.notification_channel_price_drop))
        .setDescription(context.getString(R.string.notification_channel_price_drop_description))
        .build()
    val releaseChannel = NotificationChannelCompat.Builder(
        RELEASE_CHANNEL_ID,
        NotificationManagerCompat.IMPORTANCE_DEFAULT,
    )
        .setName(context.getString(R.string.notification_channel_release))
        .setDescription(context.getString(R.string.notification_channel_release_description))
        .build()

    val notificationManager = NotificationManagerCompat.from(context)
    notificationManager.createNotificationChannelsCompat(listOf(priceDropChannel, releaseChannel))
}

/**
 * 现在能不能发 [channelID] 这一种提醒：App 的通知开着（13+ 含通知权限），这个渠道也没被用户关掉。
 * Whether alerts of [channelID]'s kind can be shown now: the app's notifications are on (including the permission on
 * 13+) and the user hasn't turned this channel off.
 *
 * 用户随时可能在系统设置里改，系统不会告诉 App，所以每次用都现读。
 * The user can change these in system settings at any time without the app being told, so read it on every use.
 */
fun isWishlistAlertEnabled(context: Context, channelID: String): Boolean {
    // 1. 整个 App 的通知：13+ 没有权限、或用户关了总开关都是 false
    // 1. The app's notifications as a whole: false without the permission on 13+ or with the master switch off
    val notificationManager = NotificationManagerCompat.from(context)
    if (!notificationManager.areNotificationsEnabled()) {
        return false
    }

    // 2. 7.x 没有渠道，只看总开关
    // 2. Android 7.x has no channels, so the master switch decides
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        return true
    }

    // 3. 再看这个渠道
    // 3. Then this channel
    return isChannelOn(notificationManager = notificationManager, channelID = channelID)
}

/**
 * 设置页「通知」分组要显示的系统状态：App 的通知和两个渠道各自开没开。
 * The system state the Notifications group in Settings shows: whether the app's notifications and each of the two
 * channels are on.
 *
 * 两层分开记：App 的通知关着时渠道照样可能是开的，设置页据此禁用渠道那两行、写明原因。
 * The two levels are kept apart: a channel can still be on while the app's notifications are off, which Settings
 * uses to disable the two channel rows and say why.
 */
data class WishlistNotificationStatus(
    /**
     * App 的通知开没开：13+ 包括通知权限，以及系统设置里这个 App 的总开关。
     * Whether the app's notifications are on: on 13+ this includes the permission, plus the app's master switch in
     * system settings.
     */
    val areNotificationsEnabled: Boolean,
    /**
     * 降价提醒渠道开没开；Android 7.x 没有渠道，是 `null`。
     * Whether the price-drop channel is on; `null` on Android 7.x, which has no channels.
     */
    val isPriceDropChannelOn: Boolean?,
    /**
     * 发售提醒渠道开没开；Android 7.x 没有渠道，是 `null`。
     * Whether the release channel is on; `null` on Android 7.x, which has no channels.
     */
    val isReleaseChannelOn: Boolean?,
)

/**
 * 现读系统，得到设置页要显示的 [WishlistNotificationStatus]。
 * Reads the system now for the [WishlistNotificationStatus] that Settings shows.
 *
 * 用户随时可能在系统设置里改，所以设置页每次回到前台都重读。
 * The user can change these in system settings at any time, so Settings reads again each time it comes back.
 */
fun readWishlistNotificationStatus(context: Context): WishlistNotificationStatus {
    // 1. App 的通知
    // 1. The app's notifications
    val notificationManager = NotificationManagerCompat.from(context)
    val areNotificationsEnabled = notificationManager.areNotificationsEnabled()

    // 2. 7.x 没有渠道
    // 2. Android 7.x has no channels
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        return WishlistNotificationStatus(
            areNotificationsEnabled = areNotificationsEnabled,
            isPriceDropChannelOn = null,
            isReleaseChannelOn = null,
        )
    }

    // 3. 两个渠道各自的开关
    // 3. Each channel's own switch
    val isPriceDropChannelOn = isChannelOn(notificationManager = notificationManager, channelID = PRICE_DROP_CHANNEL_ID)
    val isReleaseChannelOn = isChannelOn(notificationManager = notificationManager, channelID = RELEASE_CHANNEL_ID)
    return WishlistNotificationStatus(
        areNotificationsEnabled = areNotificationsEnabled,
        isPriceDropChannelOn = isPriceDropChannelOn,
        isReleaseChannelOn = isReleaseChannelOn,
    )
}

/**
 * 渠道本身开没开（不看 App 的总开关）：没建过的算关；用户关掉的重要程度是 NONE。只在 8.0+ 调。
 * Whether the channel itself is on, ignoring the app's master switch: one never created counts as off, and one the
 * user turned off has importance NONE. Only call on 8.0+.
 */
private fun isChannelOn(notificationManager: NotificationManagerCompat, channelID: String): Boolean {
    val channel = notificationManager.getNotificationChannelCompat(channelID)
    if (channel == null) {
        return false
    }
    return channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
}

// MARK: - 打开系统设置 / Opening system settings

/**
 * 打开系统设置里本 App 的通知页；Android 7.x 没有这一页，打开 App 详情页。
 * Opens this app's notification page in system settings; Android 7.x has no such page, so it opens the app's details
 * page.
 *
 * 13+ 那一页的总开关就是通知权限：没问过、拒绝过的用户都在这里打开。手机上没有这个页面时只记日志。
 * On 13+ that page's master switch is the notification permission, so users never asked or who denied it turn it on
 * here. If the phone has no such page, this only logs.
 */
fun openAppNotificationSettings(context: Context) {
    val packageName = context.packageName
    val intent: Intent
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        val packageUri = Uri.fromParts("package", packageName, null)
        intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    }
    startSettingsActivity(context = context, intent = intent)
}

/**
 * 打开系统设置里 [channelID] 这个通知渠道的页面；Android 7.x 没有渠道，什么也不做。
 * Opens the page for the [channelID] notification channel in system settings; does nothing on Android 7.x, which has
 * no channels.
 */
fun openNotificationChannelSettings(context: Context, channelID: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        return
    }
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
    intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    intent.putExtra(Settings.EXTRA_CHANNEL_ID, channelID)
    startSettingsActivity(context = context, intent = intent)
}

/**
 * 打开系统设置里能改本 App 后台运行限制的页面，按顺序试，打开一个就停：
 * 小米的「省电策略」页 → 系统的电池优化列表 → 本 App 的详情页。都打不开时只记日志。
 * Opens a system settings page where this app's background restriction can be changed, trying in order and stopping
 * at the first that opens: Xiaomi's battery saver page → the system's battery optimization list → this app's details
 * page. If none opens, this only logs.
 *
 * 小米上系统的列表设的「无限制」会被小米自己的页面覆盖回去，所以小米先去它自己的页面；那一页没有公开的 action，
 * 只能按组件名打开，系统改版改了名字就退回系统的列表。
 * On Xiaomi a "no restrictions" set in the system list gets overwritten by Xiaomi's own page, so Xiaomi phones go to
 * that page first; it has no public action and is opened by component name, falling back to the system list if an
 * update renames it.
 */
fun openBackgroundRunSettings(context: Context) {
    val packageName = context.packageName
    val packageUri = Uri.fromParts("package", packageName, null)

    // 1. 小米：「省电策略」页，直接是本 App 的
    // 1. Xiaomi: the battery saver page, already for this app
    val isXiaomi = Build.MANUFACTURER.equals(XIAOMI_MANUFACTURER, ignoreCase = true)
    if (isXiaomi) {
        val xiaomiIntent = Intent()
        xiaomiIntent.component = ComponentName(XIAOMI_SECURITY_CENTER_PACKAGE, XIAOMI_POWER_DETAIL_ACTIVITY)
        xiaomiIntent.data = packageUri
        val didOpenXiaomiPage = startSettingsActivity(context = context, intent = xiaomiIntent)
        if (didOpenXiaomiPage) {
            return
        }
    }

    // 2. 系统的电池优化列表：所有 App，用户要自己找到 steaL
    // 2. The system's battery optimization list: all apps, so the user finds steaL there
    val optimizationListIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    val didOpenList = startSettingsActivity(context = context, intent = optimizationListIntent)
    if (didOpenList) {
        return
    }

    // 3. 本 App 的详情页：电池设置在它里面
    // 3. This app's details page, which holds the battery setting
    val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    startSettingsActivity(context = context, intent = detailsIntent)
}

/**
 * `Build.MANUFACTURER` 在小米、Redmi、POCO 手机上都是这个值。
 * The `Build.MANUFACTURER` value on Xiaomi, Redmi and POCO phones.
 */
private const val XIAOMI_MANUFACTURER = "Xiaomi"

/**
 * 小米「手机管家」的包名，「省电策略」页在它里面。
 * The package of Xiaomi's Security app, which holds the battery saver page.
 */
private const val XIAOMI_SECURITY_CENTER_PACKAGE = "com.miui.securitycenter"

/**
 * 小米「电量详情」页（里面是这个 App 的「省电策略」）的类名，`package:` 数据指定是哪个 App。
 * The class of Xiaomi's battery details page, which holds the app's battery saver setting; `package:` data picks the
 * app.
 */
private const val XIAOMI_POWER_DETAIL_ACTIVITY = "com.miui.powercenter.legacypowerrank.PowerDetailActivity"

/**
 * 打开系统设置的某一页，返回打开了没有；改过系统的手机可能没有这一页（`ActivityNotFoundException`），
 * 别的 App 的页面也可能不让打开（`SecurityException`），这两种都只记日志、返回 `false`。
 * Opens a system settings page and returns whether it opened; a modified system may lack the page
 * (`ActivityNotFoundException`) and another app's page may refuse to open (`SecurityException`), both of which only
 * log and return `false`.
 */
private fun startSettingsActivity(context: Context, intent: Intent): Boolean {
    try {
        context.startActivity(intent)
        return true
    } catch (error: ActivityNotFoundException) {
        AppLog.settings.e(error) { "打不开系统设置 / Can't open system settings: $intent" }
        return false
    } catch (error: SecurityException) {
        AppLog.settings.e(error) { "不让打开系统设置 / Not allowed to open system settings: $intent" }
        return false
    }
}

// MARK: - 后台运行 / Background running

/**
 * 系统对本 App 后台运行的限制，对应 Android 12+「电池使用」的三档。
 * How much the system restricts this app in the background, matching the three battery-usage options on Android 12+.
 */
enum class BackgroundRunStatus {
    /**
     * 不限制：在系统的省电白名单里，后台检查按时跑。
     * Unrestricted: on the system's power allowlist, so background checks run on time.
     */
    Unrestricted,

    /**
     * 优化（默认）：系统按使用情况推迟后台检查，有的手机推迟很久。厂商自己的更严的选项（如小米「禁止后台运行」）
     * 系统接口看不出来，也读成这一档。
     * Optimized (the default): the system defers background checks by usage, for a long time on some phones. Stricter
     * vendor options (such as Xiaomi's "no background activity") are invisible to the system APIs and read as this too.
     */
    Optimized,

    /**
     * 受限：用户限制了本 App 的后台活动，后台检查基本不跑。
     * Restricted: the user has restricted this app's background activity, so background checks barely run.
     */
    Restricted,
}

/**
 * 现读系统，得到本 App 现在是 [BackgroundRunStatus] 的哪一档。
 * Reads the system now for this app's current [BackgroundRunStatus].
 *
 * 用户随时可能在系统设置里改，所以设置页每次回到前台都重读。厂商自己的省电页（如小米「省电策略」）选「无限制」时
 * 也会把 App 加进系统的省电白名单，所以同样读成 [BackgroundRunStatus.Unrestricted]。
 * The user can change it in system settings at any time, so Settings reads it again each time it comes back. Vendor
 * power pages (such as Xiaomi's battery saver) also put the app on the system's power allowlist when set to no
 * restrictions, so that reads as [BackgroundRunStatus.Unrestricted] too.
 */
fun readBackgroundRunStatus(context: Context): BackgroundRunStatus {
    // 1. 受限：9.0 起才有；最严的一档先判断
    // 1. Restricted: only on 9.0+; the strictest option is checked first
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val isRestricted = activityManager.isBackgroundRestricted
        if (isRestricted) {
            return BackgroundRunStatus.Restricted
        }
    }

    // 2. 不限制：在省电白名单里
    // 2. Unrestricted: on the power allowlist
    val powerManager = context.getSystemService(PowerManager::class.java)
    val isIgnoringOptimizations = powerManager.isIgnoringBatteryOptimizations(context.packageName)
    if (isIgnoringOptimizations) {
        return BackgroundRunStatus.Unrestricted
    }

    // 3. 两样都不是就是默认的优化
    // 3. Neither means the default, optimized
    return BackgroundRunStatus.Optimized
}

// MARK: - 通知权限 / Notification permission

/**
 * 该问就弹系统的通知权限框：Android 13+、还没有权限、也没被拒绝过才弹，所以只会问一次。
 * Shows the system notification permission dialog if the user should be asked: only on Android 13+, without the
 * permission, and when it hasn't been denied before, so the user is asked once.
 *
 * 页面自己用 `rememberLauncherForActivityResult(RequestPermission())` 登记 [launcher]（结果不用处理），
 * [activity] 取 `LocalActivity.current`，预览里是 `null`、什么也不做。拒绝过一次后不再弹，用户要开就去设置页跳到系统设置；
 * 弹框时划掉没选的，下次还会弹。
 * The screen registers [launcher] itself with `rememberLauncherForActivityResult(RequestPermission())` (its result
 * needs no handling) and passes `LocalActivity.current` as [activity], which is `null` in previews, where nothing
 * happens. Once denied it isn't shown again, and the user turns notifications on from Settings, which opens the
 * system settings; a dialog dismissed without a choice shows again next time.
 */
fun requestNotificationPermissionIfNeeded(activity: Activity?, launcher: ActivityResultLauncher<String>) {
    // 1. 13 以下通知不用申请；预览里没有 Activity
    // 1. No runtime permission before 13; no activity in previews
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return
    }
    if (activity == null) {
        return
    }

    // 2. 已经有权限就不问
    // 2. Don't ask when it is already granted
    val permission = ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
    if (permission == PackageManager.PERMISSION_GRANTED) {
        return
    }

    // 3. 拒绝过一次（rationale 是 true）就不再问；没问过是 false
    // 3. Don't ask again after one denial (the rationale is true); it is false when never asked
    val wasDenied = ActivityCompat.shouldShowRequestPermissionRationale(
        activity,
        Manifest.permission.POST_NOTIFICATIONS,
    )
    if (wasDenied) {
        return
    }

    // 4. 弹框：永久拒绝时系统不弹、直接返回，用户看不到
    // 4. Show the dialog: when permanently denied the system returns at once without showing anything
    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
}

// MARK: - 发通知 / Posting notifications

/**
 * 把 [WishlistAlert] 发成系统通知：文案和价格按 [context] 的语言写，点了打开 App。
 * Posts a [WishlistAlert] as a system notification: text and prices follow [context]'s language, and a tap opens
 * the app.
 *
 * 每次检查建一个，[context] 传已经换成 App 语言的那个（Android 12 及以下要经 `AppLocaleController` 包一层）。
 * 同一个游戏、同一种提醒用同一个 tag + id，新通知替换旧的。没有通知权限时不发、也不报错。
 * Build one per check, passing a [context] already in the app's language (on Android 12 and earlier it goes through
 * `AppLocaleController`). The same game and kind share a tag + id, so a newer notification replaces the older one.
 * Without the notification permission nothing is posted and nothing is thrown.
 */
class WishlistNotifier(private val context: Context) : WishlistAlertNotifier {

    override suspend fun notify(alert: WishlistAlert) {
        // 1. 没权限就不发：13+ 用户可以拒绝或之后关掉（12 及以下安装时就有）
        // 1. No permission, no notification: on 13+ the user can deny or revoke it (granted at install on 12-)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            if (permission != PackageManager.PERMISSION_GRANTED) {
                return
            }
        }

        // 2. 按提醒种类选渠道、tag 和文案
        // 2. Pick the channel, tag and text for the alert kind
        val channelID: String
        val tag: String
        val title: String
        val text: String
        when (alert) {
            is WishlistAlert.PriceDrop -> {
                channelID = PRICE_DROP_CHANNEL_ID
                tag = PRICE_DROP_TAG
                title = context.getString(R.string.notification_price_drop_title)
                text = priceDropText(alert = alert)
            }

            is WishlistAlert.Released -> {
                channelID = RELEASE_CHANNEL_ID
                tag = RELEASE_TAG
                title = context.getString(R.string.notification_release_title)
                text = context.getString(R.string.notification_release_text, alert.item.name)
            }
        }

        // 3. 建通知：游戏名可能很长，展开时显示全文
        // 3. Build the notification: titles can be long, so the expanded view shows the full text
        val notification = NotificationCompat.Builder(context, channelID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()

        // 4. 发出：同一个游戏、同一种提醒用同一个 tag + id，替换旧的
        // 4. Post it: the same game and kind share a tag + id, replacing the older one
        val notificationManager = NotificationManagerCompat.from(context)
        notificationManager.notify(tag, alert.item.appID, notification)
    }

    /**
     * 降价通知的正文：游戏名、现价、折扣；降到 0 写「Free」。
     * The price-drop body: title, current price and discount; "Free" when the price is zero.
     */
    private fun priceDropText(alert: WishlistAlert.PriceDrop): String {
        val price = alert.deal.price
        val priceText = if (price.amountInt == 0) {
            context.getString(R.string.price_free)
        } else {
            val locale = context.resources.configuration.locales[0]
            currencyText(price = price, locale = locale)
        }
        val text = context.getString(
            R.string.notification_price_drop_text,
            alert.item.name,
            priceText,
            alert.deal.cut,
        )
        return text
    }

    /**
     * 点通知时打开 App：和点桌面图标一样，App 还在就回到原来的页面，不在就从头启动。
     * Opens the app on tap, just like the launcher icon: back to where the user was if the app is still around,
     * a fresh start otherwise.
     */
    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        intent.action = Intent.ACTION_MAIN
        intent.addCategory(Intent.CATEGORY_LAUNCHER)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return pendingIntent
    }

    private companion object {

        /**
         * 降价通知的 tag，配 appID 当 id。
         * The tag for price-drop notifications, paired with the appID as the id.
         */
        const val PRICE_DROP_TAG = "price_drop"

        /**
         * 发售通知的 tag，配 appID 当 id。
         * The tag for release notifications, paired with the appID as the id.
         */
        const val RELEASE_TAG = "release"
    }
}
