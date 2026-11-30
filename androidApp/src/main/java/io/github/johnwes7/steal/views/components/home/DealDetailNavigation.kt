package io.github.johnwes7.steal.views.components.home

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.navigation.GameDetailRoute
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.HomeDealItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 点了一张 deal 卡片：查到 Steam appID 就调 [onOpenGameDetail] 打开详情页；Steam 上没有、或查询失败时弹 Snackbar 说明；
 * 还在查时不做事。
 * Handles a tapped deal card: calls [onOpenGameDetail] to open the detail screen when the Steam appID is resolved;
 * shows a snackbar when the game isn't on Steam or the lookup failed; does nothing while still resolving.
 *
 * 查询失败的 Snackbar 带重试按钮，按了调 [onRetryAppIDs]；查到后不自动打开，用户再点一次卡片。
 * The lookup-failed snackbar has a retry action that calls [onRetryAppIDs]; a resolved card doesn't open by itself,
 * the user taps it again.
 */
internal fun openGameDetailIfResolved(
    item: HomeDealItem,
    resources: Resources,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    onOpenGameDetail: (GameDetailRoute) -> Unit,
    onRetryAppIDs: () -> Unit,
) {
    val title = item.deal.title
    when (val steam = item.steam) {
        is HomeDealItem.SteamLink.Resolved -> {
            val route = GameDetailRoute(appID = steam.appID, uuid = item.itadUUID, title = title)
            onOpenGameDetail(route)
        }
        // 补 appID 几百毫秒就回来，这期间点了不做事。
        // Resolving lands within a few hundred milliseconds; taps in between do nothing.
        HomeDealItem.SteamLink.Pending -> AppLog.games.d { "appID 还在查，先不打开 / Still resolving the appID: $title" }
        HomeDealItem.SteamLink.NotFound -> {
            val message = resources.getString(R.string.deal_not_on_steam, title)
            scope.launch {
                showLatestSnackbar(snackbarHostState = snackbarHostState, message = message)
            }
        }
        HomeDealItem.SteamLink.Failed -> {
            val message = resources.getString(R.string.deal_steam_lookup_failed, title)
            val retryLabel = resources.getString(R.string.action_retry)
            scope.launch {
                val result = showLatestSnackbar(
                    snackbarHostState = snackbarHostState,
                    message = message,
                    actionLabel = retryLabel,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onRetryAppIDs()
                }
            }
        }
    }
}

/**
 * 关掉正在显示的 Snackbar 再弹一条新的，返回它是怎么消失的（按了 [actionLabel] 还是超时 / 被划掉）。
 * Dismisses the snackbar on screen and shows a new one, returning how it went away (its [actionLabel] was tapped,
 * or it timed out / was swiped away).
 *
 * `showSnackbar` 会排队等前一条消失，连点几张卡片时只该看到最新那条。带按钮的默认一直不消失，这里改成长时间。
 * `showSnackbar` queues behind the one on screen, but tapping several cards should only show the latest. One with an
 * action stays forever by default, so it is shown for the long duration instead.
 */
private suspend fun showLatestSnackbar(
    snackbarHostState: SnackbarHostState,
    message: String,
    actionLabel: String? = null,
): SnackbarResult {
    val current = snackbarHostState.currentSnackbarData
    if (current != null) {
        current.dismiss()
    }

    val duration = if (actionLabel == null) {
        SnackbarDuration.Short
    } else {
        SnackbarDuration.Long
    }
    return snackbarHostState.showSnackbar(message = message, actionLabel = actionLabel, duration = duration)
}
