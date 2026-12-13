package io.github.johnwes7.steal.platform

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.johnwes7.steal.MainActivity
import io.github.johnwes7.steal.R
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

    // 3. 渠道：没建过的发不出去；用户关掉的重要程度是 NONE
    // 3. The channel: one that doesn't exist can't show anything; one the user turned off has importance NONE
    val channel = notificationManager.getNotificationChannelCompat(channelID)
    if (channel == null) {
        return false
    }
    return channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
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
