package io.github.johnwes7.steal.platform

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.SteaLApplication
import java.util.concurrent.TimeUnit

/**
 * 周期任务的唯一名字：存在 WorkManager 的数据库里，改了会多排一份任务、旧的还在跑。
 * The periodic work's unique name: stored in WorkManager's database, so renaming it schedules a second copy while
 * the old one keeps running.
 */
private const val WISHLIST_ALERT_WORK_NAME = "wishlist_alert_check"

/**
 * 多久查一次（D2）。
 * How often to check (D2).
 */
private const val CHECK_INTERVAL_HOURS = 12L

/**
 * 排好愿望单提醒的周期检查：每 12 小时一次，有网才跑。
 * Schedules the periodic wishlist alert check: every 12 hours, only with a network connection.
 *
 * 每次启动都调：已经排好的任务按新设定更新（`UPDATE`），下次运行时间不重算；还没有就新排一个。
 * Called on every launch: work that is already scheduled is updated to the new settings (`UPDATE`) without
 * resetting its next run; otherwise new work is scheduled.
 */
fun scheduleWishlistAlertWork(context: Context) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request = PeriodicWorkRequestBuilder<WishlistAlertWorker>(CHECK_INTERVAL_HOURS, TimeUnit.HOURS)
        .setConstraints(constraints)
        .build()

    val workManager = WorkManager.getInstance(context)
    workManager.enqueueUniquePeriodicWork(WISHLIST_ALERT_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
}

/**
 * 愿望单降价 / 发售提醒的后台定时检查：由 WorkManager 到点叫醒，调 shared 的检查并传入 Android 的发通知方式。
 * The background periodic check for wishlist price-drop and release alerts: WorkManager wakes it on schedule, and
 * it runs the shared check with Android's way of posting notifications.
 *
 * 整个流程：
 * ```
 * WorkManager 到点叫醒
 *   └► WishlistAlertWorker（这个类）
 *        ├─ 读权限、两个渠道开没开 → 决定 checksPriceDrops / checksReleases
 *        ├─ 建一个 WishlistNotifier(context)   ← Android 版的「发通知」
 *        └─ appContainer.wishlistAlertChecker.run(…, notifier = 它)
 *               └► checker（shared）：读愿望单 → 查价 / 查发售 → 判断
 *                     └─ 要提醒时调 notifier.notify(alert)
 *                           └► WishlistNotifier：NotificationManager 发出 Android 通知
 *                     └─ 再回写已知最低价 / 发售状态
 * ```
 * The whole flow:
 * ```
 * WorkManager wakes it on schedule
 *   └► WishlistAlertWorker (this class)
 *        ├─ read the permission and both channels → decide checksPriceDrops / checksReleases
 *        ├─ build a WishlistNotifier(context)   ← Android's way of posting notifications
 *        └─ appContainer.wishlistAlertChecker.run(…, notifier = it)
 *               └► checker (shared): read the wishlist → fetch prices / releases → decide
 *                     └─ calls notifier.notify(alert) when an alert is due
 *                           └► WishlistNotifier: NotificationManager posts the Android notification
 *                     └─ then writes back the known low / release status
 * ```
 *
 * 由 WorkManager 按类名建（默认工厂，要 public、构造参数固定），`SteaLApplication` 排周期任务。类名和包名存在
 * WorkManager 的数据库里，改了已排好的任务会找不到这个类，不要改。
 * WorkManager creates it by class name (the default factory, so it must be public with this exact constructor), and
 * `SteaLApplication` schedules the periodic work. The class and package names are stored in WorkManager's database,
 * so renaming either breaks work that is already scheduled.
 */
class WishlistAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // 1. 换成 App 语言，下面都用它：通知文案、价格格式和 Steam 的语言都按界面实际显示的那份翻译
        // 1. Switch to the app's language and use it below: notification text, price format and Steam's language
        //    all follow the translation the UI actually shows
        val application = applicationContext as SteaLApplication
        val localizedContext = application.localeController.wrapBaseContext(base = applicationContext)

        // 2. 看用户还收哪种提醒：权限 / 总开关 + 渠道；都不收就不发请求
        // 2. See which alerts the user still wants: permission / master switch + channel; send no request for none
        val checksPriceDrops = isWishlistAlertEnabled(context = localizedContext, channelID = PRICE_DROP_CHANNEL_ID)
        val checksReleases = isWishlistAlertEnabled(context = localizedContext, channelID = RELEASE_CHANNEL_ID)
        if (!checksPriceDrops && !checksReleases) {
            return Result.success()
        }

        // 3. 准备检查要用的语言和发通知方式
        // 3. Prepare the language and the notifier for the check
        val steamLanguage = localizedContext.getString(R.string.steam_api_language)
        val notifier = WishlistNotifier(context = localizedContext)

        // 4. 跑检查：失败都在 checker 里记日志、跳过，下一个周期再查，所以这里总是成功、不重试
        // 4. Run the check: failures are logged and skipped inside the checker and the next period tries again, so
        //    this always succeeds without retrying
        application.appContainer.wishlistAlertChecker.run(
            checksPriceDrops = checksPriceDrops,
            checksReleases = checksReleases,
            steamLanguage = steamLanguage,
            notifier = notifier,
        )
        return Result.success()
    }
}
