package io.github.johnwes7.steal.views

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.johnwes7.steal.LocalAppContainer
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.navigation.GameDetailRoute
import io.github.johnwes7.steal.platform.requestNotificationPermissionIfNeeded
import io.github.johnwes7.steal.previews.previewDealItems
import io.github.johnwes7.steal.previews.previewGiveaways
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.HomeDealItem
import io.github.johnwes7.steal.shared.models.itad.ItadGiveaway
import io.github.johnwes7.steal.shared.viewmodels.GamesViewModel
import io.github.johnwes7.steal.shared.viewmodels.GamesViewModel.DealLoadState
import io.github.johnwes7.steal.shared.viewmodels.GamesViewModel.GiveawaysLoadState
import io.github.johnwes7.steal.views.components.home.DealsSectionView
import io.github.johnwes7.steal.views.components.home.GamesHeaderView
import io.github.johnwes7.steal.views.components.home.openGameDetailIfResolved
import io.github.johnwes7.steal.views.components.home.giveawaysSectionItems
import io.github.johnwes7.steal.views.components.shared.PageScaffold
import io.github.johnwes7.steal.views.theme.ExtendedTheme
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * Games tab 的根页面：Hot deals 与 Giveaways 两个区块；点查到 appID 的卡片时调 [onOpenGameDetail] 打开详情页，
 * 点 Hot deals 标题调 [onOpenHotDeals] 打开完整列表。
 * The Games tab's root screen: the Hot deals and Giveaways sections; tapping a card whose appID is resolved calls
 * [onOpenGameDetail] to open the detail screen, and tapping the Hot deals title calls [onOpenHotDeals] for the full
 * list.
 */
@Composable
fun GamesView(
    onOpenGameDetail: (GameDetailRoute) -> Unit,
    onOpenHotDeals: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 1. 取这一页的 ViewModel，收集它的状态
    // 1. Get this page's view model and collect its state
    val viewModel: GamesViewModel = viewModel(factory = LocalAppContainer.current.gamesViewModelFactory)
    val dealState by viewModel.dealState.collectAsStateWithLifecycle()
    val giveawaysState by viewModel.giveawaysState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val savedAppIDs by viewModel.savedAppIDs.collectAsStateWithLifecycle()

    // 2. 页面出现时让 ViewModel 开始加载：地区它自己从设置里读，加载过就不再请求
    // 2. Ask the view model to start loading when the page appears; it reads the region itself and won't refetch
    LaunchedEffect(Unit) {
        viewModel.loadIfNeeded()
    }

    // 3. 取打开外部链接用的 UriHandler：giveaway 的领取页在 App 外面打开
    // 3. Get the UriHandler for external links: giveaway claim pages open outside the app
    val uriHandler = LocalUriHandler.current

    // 4. 卡片打不开详情页时用 Snackbar 说明：要它的状态、弹出用的协程和读文案的 Resources
    // 4. Explain with a snackbar when a card can't open its detail: needs its state, a coroutine to show it, and
    //    Resources for the text
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // 5. 第一次加入愿望单时请求通知权限：降价提醒要它
    // 5. Ask for the notification permission on the first wishlist add: price-drop alerts need it
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }
    val activity = LocalActivity.current

    // 6. 状态和操作交给内容函数显示
    // 6. Hand the state and actions to the content function
    GamesContent(
        dealState = dealState,
        giveawaysState = giveawaysState,
        isRefreshing = isRefreshing,
        savedAppIDs = savedAppIDs,
        snackbarHostState = snackbarHostState,
        onRefresh = { viewModel.refresh() },
        onOpenHotDeals = onOpenHotDeals,
        onSelectDeal = { item ->
            openGameDetailIfResolved(
                item = item,
                resources = resources,
                scope = scope,
                snackbarHostState = snackbarHostState,
                onOpenGameDetail = onOpenGameDetail,
                onRetryAppIDs = { viewModel.retryAppIDs() },
            )
        },
        onToggleWishlist = { item ->
            // 是加入（不是移出）才问；appID 还没查到时 ViewModel 不做事，也不问
            // Ask only when adding, not removing; with no appID yet the view model does nothing, so don't ask
            val appID = item.steamAppID
            val isAdding = appID != null && appID !in savedAppIDs
            viewModel.toggleWishlist(item = item)
            if (isAdding) {
                requestNotificationPermissionIfNeeded(
                    activity = activity,
                    launcher = notificationPermissionLauncher,
                )
            }
        },
        onOpenGiveaway = { giveaway -> openClaimPage(uriHandler = uriHandler, url = giveaway.url) },
        onRetryDeals = { viewModel.retryDeals() },
        onRetryGiveaways = { viewModel.retryGiveaways() },
        modifier = modifier,
    )
}

/**
 * 在 App 外打开 giveaway 的领取页（默认浏览器，或能处理这个链接的商店 App）。
 * Opens a giveaway's claim page outside the app, in the default browser or a store app that handles the link.
 *
 * 手机上没有 App 能打开时，[UriHandler.openUri] 抛 `IllegalArgumentException`，这里只记日志、不做别的。
 * When nothing on the phone can open it, [UriHandler.openUri] throws `IllegalArgumentException`; this only logs it.
 */
private fun openClaimPage(uriHandler: UriHandler, url: String) {
    try {
        uriHandler.openUri(url)
    } catch (error: IllegalArgumentException) {
        AppLog.games.e(error) { "打不开领取页 / Can't open the claim page: $url" }
    }
}

/**
 * 页面内容：只接状态和回调，预览直接用它。
 * The screen content, taking only state and callbacks, so previews can use it directly.
 */
@Composable
private fun GamesContent(
    dealState: DealLoadState,
    giveawaysState: GiveawaysLoadState,
    isRefreshing: Boolean,
    savedAppIDs: Set<Int>,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onOpenHotDeals: () -> Unit,
    onSelectDeal: (HomeDealItem) -> Unit,
    onToggleWishlist: (HomeDealItem) -> Unit,
    onOpenGiveaway: (ItadGiveaway) -> Unit,
    onRetryDeals: () -> Unit,
    onRetryGiveaways: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 顶栏在列表滚离顶部时换色，所以列表的滚动状态要交给骨架。
    // The top bar changes color once the list leaves its top, so the scaffold gets the list's scroll state.
    val listState = rememberLazyListState()
    val pullToRefreshState = rememberPullToRefreshState()

    PageScaffold(
        header = { GamesHeaderView() },
        scrollState = listState,
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        // 骨架给的留白加在列表里面，内容才会滚到两条栏后面；再加上列表自己的边距。
        // The scaffold's padding goes inside the list so content scrolls behind both bars, plus the list's own margins.
        val listPadding = contentPadding + PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 24.dp)

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            state = pullToRefreshState,
            indicator = {
                // 刷新指示器从顶栏下沿出现，不被顶栏挡住。
                // The refresh indicator appears from the top bar's bottom edge instead of behind the bar.
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = contentPadding.calculateTopPadding()),
                )
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = listPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "hotDealsHeader") {
                    HotDealsHeader(onClick = onOpenHotDeals)
                }
                item(key = "deals") {
                    DealsSectionView(
                        state = dealState,
                        savedAppIDs = savedAppIDs,
                        onSelect = onSelectDeal,
                        onToggleWishlist = onToggleWishlist,
                        onRetry = onRetryDeals,
                    )
                }
                item(key = "giveawaysHeader") {
                    GiveawaysHeader()
                }
                giveawaysSectionItems(
                    state = giveawaysState,
                    onSelect = onOpenGiveaway,
                    onRetry = onRetryGiveaways,
                )
            }
        }
    }
}

// MARK: - 区块标题 / Section titles

/**
 * 「Hot deals」区块标题：火焰图标 + 标题 + 箭头，整行可点，打开完整的 Hot deals 列表。
 * The Hot deals section title: a flame, the title and a chevron; the whole row is clickable and opens the full
 * Hot deals list.
 */
@Composable
private fun HotDealsHeader(onClick: () -> Unit) {
    SectionHeader(
        title = stringResource(R.string.hot_deals_title),
        iconRes = R.drawable.local_fire_department_fill1_24px,
        iconContainerColor = ExtendedTheme.colors.hotContainer,
        iconColor = ExtendedTheme.colors.onHotContainer,
        onClickLabel = stringResource(R.string.hot_deals_open_label),
        onClick = onClick,
    )
}

/**
 * 「Giveaways」区块标题：礼物图标 + 标题，不可点，上面多留一段和 Hot deals 拉开。
 * The Giveaways section title: a gift and the title, not clickable, with extra space above to set it apart from
 * Hot deals.
 */
@Composable
private fun GiveawaysHeader() {
    SectionHeader(
        title = stringResource(R.string.giveaways_title),
        iconRes = R.drawable.featured_seasonal_and_gifts_24px,
        iconContainerColor = ExtendedTheme.colors.giftContainer,
        iconColor = ExtendedTheme.colors.onGiftContainer,
        modifier = Modifier.padding(top = 16.dp),
    )
}

/**
 * 首页的区块标题：圆底图标 + 标题；给了 [onClick] 时整行可点、右边加箭头，[onClickLabel] 是朗读时说的点了会怎样。
 * A home section title: an icon on a circle and the title; with [onClick] the whole row is clickable and gains a
 * chevron, and [onClickLabel] is what screen readers say the click does.
 */
@Composable
private fun SectionHeader(
    title: String,
    @DrawableRes iconRes: Int,
    iconContainerColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    // 只有可点的标题才裁圆角、加点击：按下的水波纹要有圆角。
    // Only a clickable title gets the rounded clip and the click, so its press ripple has rounded corners.
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickModifier)
            .semantics { heading() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 图标只是装饰，朗读只读标题。
        // The icons are decorative; only the title is read out.
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(color = iconContainerColor, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconColor,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.chevron_right_24px),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview
@Composable
private fun GamesContentPreview() {
    SteaLTheme(darkTheme = true) {
        GamesContent(
            dealState = DealLoadState.Loaded(items = previewDealItems),
            giveawaysState = GiveawaysLoadState.Loaded(giveaways = previewGiveaways),
            isRefreshing = false,
            savedAppIDs = emptySet(),
            snackbarHostState = remember { SnackbarHostState() },
            onRefresh = {},
            onOpenHotDeals = {},
            onSelectDeal = { _ -> },
            onToggleWishlist = { _ -> },
            onOpenGiveaway = { _ -> },
            onRetryDeals = {},
            onRetryGiveaways = {},
        )
    }
}
