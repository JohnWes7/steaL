package io.github.johnwes7.steal.views

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.johnwes7.steal.LocalAppContainer
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.navigation.GameDetailRoute
import io.github.johnwes7.steal.previews.previewDealItems
import io.github.johnwes7.steal.shared.models.app.DealGenre
import io.github.johnwes7.steal.shared.models.app.HomeDealItem
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel.DealLoadState
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel.NextPageState
import io.github.johnwes7.steal.views.components.home.DealGridCardView
import io.github.johnwes7.steal.views.components.home.openGameDetailIfResolved
import io.github.johnwes7.steal.views.components.shared.ContentUnavailableView
import io.github.johnwes7.steal.views.components.shared.LoadErrorView
import io.github.johnwes7.steal.views.components.shared.PageBackButton
import io.github.johnwes7.steal.views.components.shared.PageScaffold
import io.github.johnwes7.steal.views.components.shared.PageTopBarStyle
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 完整的 Hot Deals 列表：按热度排的打折游戏网格，滑到底自动加载下一页；点卡片调 [onOpenGameDetail]，返回调 [onBack]。
 * The full Hot Deals list: a grid of discounted games by popularity that loads the next page as it nears the end;
 * tapping a card calls [onOpenGameDetail], and back calls [onBack].
 */
@Composable
fun HotDealsView(
    onBack: () -> Unit,
    onOpenGameDetail: (GameDetailRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 1. 取这一页的 ViewModel，收集它的状态
    // 1. Get this page's view model and collect its state
    val viewModel: HotDealsViewModel = viewModel(factory = LocalAppContainer.current.hotDealsViewModelFactory)
    val dealState by viewModel.dealState.collectAsStateWithLifecycle()
    val nextPageState by viewModel.nextPageState.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val savedAppIDs by viewModel.savedAppIDs.collectAsStateWithLifecycle()

    // 2. 页面出现时让 ViewModel 开始加载：地区它自己从设置里读，加载过就不再请求
    // 2. Ask the view model to start loading when the page appears; it reads the region itself and won't refetch
    LaunchedEffect(Unit) {
        viewModel.loadIfNeeded()
    }

    // 3. 卡片打不开详情页时用 Snackbar 说明：要它的状态、弹出用的协程和读文案的 Resources
    // 3. Explain with a snackbar when a card can't open its detail: needs its state, a coroutine to show it, and
    //    Resources for the text
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // 4. 状态和操作交给内容函数显示
    // 4. Hand the state and actions to the content function
    HotDealsContent(
        dealState = dealState,
        nextPageState = nextPageState,
        selectedGenre = selectedGenre,
        savedAppIDs = savedAppIDs,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onSelectGenre = { genre -> viewModel.selectGenre(genre = genre) },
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
        onToggleWishlist = { item -> viewModel.toggleWishlist(item = item) },
        onRetry = { viewModel.retry() },
        onNearEnd = { viewModel.loadNextPageIfNeeded() },
        onLoadNextPage = { viewModel.loadNextPage() },
        modifier = modifier,
    )
}

/**
 * 页面内容：只接状态和回调，预览直接用它。
 * The screen content, taking only state and callbacks, so previews can use it directly.
 *
 * [onNearEnd] 在列表滑到离最后一张不远时调用（列表变长后还在末尾附近会再调一次）；[onLoadNextPage] 是底部按钮。
 * [onNearEnd] is called when the list scrolls close to its last card (and again if it is still close after the list
 * grows); [onLoadNextPage] is the footer button.
 */
@Composable
private fun HotDealsContent(
    dealState: DealLoadState,
    nextPageState: NextPageState,
    selectedGenre: DealGenre?,
    savedAppIDs: Set<Int>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSelectGenre: (DealGenre?) -> Unit,
    onSelectDeal: (HomeDealItem) -> Unit,
    onToggleWishlist: (HomeDealItem) -> Unit,
    onRetry: () -> Unit,
    onNearEnd: () -> Unit,
    onLoadNextPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 顶栏在列表滚离顶部时换色、收起，所以网格的滚动状态要交给骨架。
    // The top bar changes color and collapses once the grid leaves its top, so the scaffold gets its scroll state.
    val gridState = rememberLazyGridState()
    LoadNextPageNearEnd(gridState = gridState, dealState = dealState, onNearEnd = onNearEnd)

    PageScaffold(
        header = { Text(text = stringResource(R.string.hot_deals_title)) },
        scrollState = gridState,
        modifier = modifier,
        navigationIcon = { PageBackButton(onClick = onBack) },
        actions = {
            // TEMP 3e：方案 B 的筛选菜单
            if (GENRE_FILTER_VARIANT == GenreFilterVariant.B) {
                GenreFilterMenu(selectedGenre = selectedGenre, onSelectGenre = onSelectGenre)
            }
        },
        topBarStyle = PageTopBarStyle.Collapsing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        // 骨架给的留白加在网格里面，内容才会滚到两条栏后面；再加上网格自己的边距。
        // The scaffold's padding goes inside the grid so content scrolls behind both bars, plus the grid's own margins.
        val gridPadding = contentPadding + PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 24.dp)

        // 加载中、失败、空列表占满可见区域：网格的项没有「父容器高度」可用，只好从外面量。
        // Loading, failure and empty states fill the visible area: grid items can't read their parent's height, so
        // it is measured from outside.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val topPadding = gridPadding.calculateTopPadding()
            val bottomPadding = gridPadding.calculateBottomPadding()
            val stateItemHeight = maxHeight - topPadding - bottomPadding

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = MIN_GRID_CARD_WIDTH),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(GRID_SPACING),
                verticalArrangement = Arrangement.spacedBy(GRID_SPACING),
            ) {
                // TEMP 3e：方案 A 的 chip 行
                if (GENRE_FILTER_VARIANT == GenreFilterVariant.A) {
                    fullWidthItem(key = "genres") {
                        GenreFilterChips(selectedGenre = selectedGenre, onSelectGenre = onSelectGenre)
                    }
                }
                when (dealState) {
                    DealLoadState.Loading -> fullWidthItem(key = "loading") {
                        CenteredStateItem(height = stateItemHeight) {
                            HotDealsLoading()
                        }
                    }
                    is DealLoadState.Failed -> fullWidthItem(key = "failed") {
                        CenteredStateItem(height = stateItemHeight) {
                            LoadErrorView(error = dealState.error, onRetry = onRetry)
                        }
                    }
                    is DealLoadState.Loaded -> {
                        if (dealState.items.isEmpty()) {
                            fullWidthItem(key = "empty") {
                                CenteredStateItem(height = stateItemHeight) {
                                    HotDealsEmpty(
                                        selectedGenre = selectedGenre,
                                        onRetry = onRetry,
                                        onShowAllGenres = { onSelectGenre(null) },
                                    )
                                }
                            }
                        } else {
                            dealItems(
                                state = dealState,
                                nextPageState = nextPageState,
                                savedAppIDs = savedAppIDs,
                                onSelectDeal = onSelectDeal,
                                onToggleWishlist = onToggleWishlist,
                                onLoadNextPage = onLoadNextPage,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val GRID_SPACING = 12.dp

/**
 * 网格每列的最小宽度，同首页：所有手机竖屏都是两列，横屏放得下更多列。
 * The minimum width of a grid column, as on the home page: two columns on every phone in portrait, more in landscape.
 */
private val MIN_GRID_CARD_WIDTH = 160.dp

/**
 * 离最后一张还剩几张时开始加载下一页。
 * How many cards before the last one the next page starts loading.
 */
private const val NEAR_END_THRESHOLD = 6

// MARK: - 下一页 / Next page

/**
 * 列表滑到离最后一张不到 [NEAR_END_THRESHOLD] 张时调 [onNearEnd]；加载出新的一页后如果还在末尾附近，会再调一次。
 * Calls [onNearEnd] once the grid scrolls within [NEAR_END_THRESHOLD] cards of the last one; if it is still near the
 * end after a new page arrives, it calls again.
 */
@Composable
private fun LoadNextPageNearEnd(gridState: LazyGridState, dealState: DealLoadState, onNearEnd: () -> Unit) {
    val dealCount = if (dealState is DealLoadState.Loaded) {
        dealState.items.size
    } else {
        0
    }

    // 只在「到没到末尾附近」变了才通知，不是滚动的每一帧。
    // Only a change in "near the end or not" is reported, not every scroll frame.
    val isNearEnd by remember(gridState, dealCount) {
        derivedStateOf { isNearEnd(gridState = gridState, dealCount = dealCount) }
    }

    // 张数也是 key：新一页拼上来后如果还在末尾附近（一页不够填满屏幕），再要一页。
    // The count is a key too: if the grid is still near the end after a page lands (one page didn't fill the
    // screen), ask for another.
    LaunchedEffect(isNearEnd, dealCount) {
        if (isNearEnd) {
            onNearEnd()
        }
    }
}

private fun isNearEnd(gridState: LazyGridState, dealCount: Int): Boolean {
    if (dealCount == 0) {
        return false
    }
    val visibleItems = gridState.layoutInfo.visibleItemsInfo
    val lastVisibleItem = visibleItems.lastOrNull()
    if (lastVisibleItem == null) {
        return false
    }
    val triggerIndex = dealCount - NEAR_END_THRESHOLD
    return lastVisibleItem.index >= triggerIndex
}

// MARK: - 网格的项 / Grid items

/**
 * 卡片网格，后面跟着下一页的入口（还有下一页时）。
 * The card grid, followed by the next page's footer while there is a next page.
 */
private fun LazyGridScope.dealItems(
    state: DealLoadState.Loaded,
    nextPageState: NextPageState,
    savedAppIDs: Set<Int>,
    onSelectDeal: (HomeDealItem) -> Unit,
    onToggleWishlist: (HomeDealItem) -> Unit,
    onLoadNextPage: () -> Unit,
) {
    // 按 UUID 认卡片：拼上下一页时已有的卡片不重建，图片和点按状态跟着游戏走。
    // Cards are keyed by UUID, so appending a page doesn't rebuild existing cards and images follow the game.
    items(items = state.items, key = { item -> item.itadUUID }) { item ->
        DealGridCardView(
            deal = item.deal,
            isSaved = isSaved(item = item, savedAppIDs = savedAppIDs),
            isWishlistEnabled = item.steamAppID != null,
            onClick = { onSelectDeal(item) },
            onToggleWishlist = { onToggleWishlist(item) },
            modifier = Modifier.animateItem(),
        )
    }

    if (state.nextOffset != null) {
        fullWidthItem(key = "nextPage") {
            NextPageFooter(state = nextPageState, onLoadNextPage = onLoadNextPage)
        }
    }
}

/**
 * 这张卡的游戏在不在愿望单里；还没有 Steam appID 的一定不在。
 * Whether this card's game is on the wishlist; one without a Steam appID never is.
 */
private fun isSaved(item: HomeDealItem, savedAppIDs: Set<Int>): Boolean {
    val appID = item.steamAppID
    if (appID == null) {
        return false
    }
    return appID in savedAppIDs
}

/**
 * 占满一整行的项（不分列）。
 * An item spanning a whole row instead of one column.
 */
private fun LazyGridScope.fullWidthItem(key: String, content: @Composable LazyGridItemScope.() -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, content = content)
}

/**
 * 高 [height]、内容居中的一项，放加载中、失败和空状态；出现和消失时淡入淡出。
 * An item [height] tall with its content centered, for loading, failure and empty states; it fades in and out.
 */
@Composable
private fun LazyGridItemScope.CenteredStateItem(height: Dp, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .animateItem()
            .fillMaxWidth()
            .heightIn(min = height),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 列表底部的下一页入口：空闲时是「加载更多」，加载中转圈，失败时是重试；三种一样高，切换时上面的卡片不跳。
 * The list footer for the next page: Load more while idle, a spinner while loading, and a retry after a failure;
 * all three share one height so the cards above don't jump.
 */
@Composable
private fun NextPageFooter(state: NextPageState, onLoadNextPage: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            NextPageState.Idle -> TextButton(onClick = onLoadNextPage) {
                Text(text = stringResource(R.string.hot_deals_load_more))
            }
            NextPageState.Loading -> HotDealsLoading()
            NextPageState.Failed -> TextButton(onClick = onLoadNextPage) {
                Icon(
                    painter = painterResource(R.drawable.refresh_24px),
                    contentDescription = null,
                    modifier = Modifier.padding(end = ButtonDefaults.IconSpacing),
                )
                Text(text = stringResource(R.string.hot_deals_load_more_failed))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HotDealsLoading() {
    LoadingIndicator()
}

/**
 * 请求成功但列表为空：选了类型时给「显示全部类型」，否则给刷新。
 * A successful but empty list: Show all genres when a genre is selected, otherwise Refresh.
 */
@Composable
private fun HotDealsEmpty(selectedGenre: DealGenre?, onRetry: () -> Unit, onShowAllGenres: () -> Unit) {
    if (selectedGenre == null) {
        ContentUnavailableView(
            iconRes = R.drawable.money_off_24px,
            title = stringResource(R.string.deals_empty_title),
            message = stringResource(R.string.deals_empty_message),
            actionLabel = stringResource(R.string.action_refresh),
            onAction = onRetry,
        )
        return
    }

    val genreLabel = stringResource(genreLabelRes(genre = selectedGenre))
    ContentUnavailableView(
        iconRes = R.drawable.money_off_24px,
        title = stringResource(R.string.hot_deals_genre_empty_title, genreLabel),
        message = stringResource(R.string.hot_deals_genre_empty_message, genreLabel),
        actionLabel = stringResource(R.string.hot_deals_show_all_genres),
        onAction = onShowAllGenres,
    )
}

// MARK: - TEMP 3e：类型筛选的两套方案 / Two genre filter variants

private enum class GenreFilterVariant { A, B }

private val GENRE_FILTER_VARIANT = GenreFilterVariant.B

/**
 * 方案 A：一排横向滑动的单选 chip，「全部类型」在最前面。
 * Variant A: a horizontally scrolling row of single-select chips, with All genres first.
 */
@Composable
private fun GenreFilterChips(selectedGenre: DealGenre?, onSelectGenre: (DealGenre?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GenreChip(
            label = stringResource(R.string.hot_deals_all_genres),
            isSelected = selectedGenre == null,
            onClick = { onSelectGenre(null) },
        )
        for (genre in DealGenre.entries) {
            GenreChip(
                label = stringResource(genreLabelRes(genre = genre)),
                isSelected = genre == selectedGenre,
                onClick = { onSelectGenre(genre) },
            )
        }
    }
}

@Composable
private fun GenreChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val leadingIcon: (@Composable () -> Unit)? = if (isSelected) {
        {
            Icon(
                painter = painterResource(R.drawable.check_24px),
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        }
    } else {
        null
    }
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { Text(text = label) },
        leadingIcon = leadingIcon,
    )
}

/**
 * 方案 B：顶栏右边的筛选按钮，点开是类型菜单；选了某个类型时按钮变成有底色的。
 * Variant B: a filter button at the top bar's end that opens a genre menu; it gains a filled background once a genre
 * is selected.
 */
@Composable
private fun GenreFilterMenu(selectedGenre: DealGenre?, onSelectGenre: (DealGenre?) -> Unit) {
    var isExpanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.hot_deals_filter_label)

    Box {
        if (selectedGenre == null) {
            IconButton(onClick = { isExpanded = true }) {
                Icon(painter = painterResource(R.drawable.filter_list_24px), contentDescription = label)
            }
        } else {
            FilledTonalIconButton(onClick = { isExpanded = true }) {
                Icon(painter = painterResource(R.drawable.filter_list_24px), contentDescription = label)
            }
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            GenreMenuItem(
                label = stringResource(R.string.hot_deals_all_genres),
                isSelected = selectedGenre == null,
                onClick = {
                    isExpanded = false
                    onSelectGenre(null)
                },
            )
            for (genre in DealGenre.entries) {
                GenreMenuItem(
                    label = stringResource(genreLabelRes(genre = genre)),
                    isSelected = genre == selectedGenre,
                    onClick = {
                        isExpanded = false
                        onSelectGenre(genre)
                    },
                )
            }
        }
    }
}

@Composable
private fun GenreMenuItem(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val trailingIcon: (@Composable () -> Unit)? = if (isSelected) {
        { Icon(painter = painterResource(R.drawable.check_24px), contentDescription = null) }
    } else {
        null
    }
    DropdownMenuItem(
        text = { Text(text = label) },
        onClick = onClick,
        trailingIcon = trailingIcon,
    )
}

/**
 * 游戏类型的显示名。
 * The display name of a genre.
 */
@StringRes
private fun genreLabelRes(genre: DealGenre): Int {
    return when (genre) {
        DealGenre.Action -> R.string.genre_action
        DealGenre.Adventure -> R.string.genre_adventure
        DealGenre.Rpg -> R.string.genre_rpg
        DealGenre.Strategy -> R.string.genre_strategy
        DealGenre.Simulation -> R.string.genre_simulation
        DealGenre.Racing -> R.string.genre_racing
        DealGenre.Sports -> R.string.genre_sports
        DealGenre.Horror -> R.string.genre_horror
        DealGenre.Indie -> R.string.genre_indie
        DealGenre.Casual -> R.string.genre_casual
    }
}

// MARK: - 预览 / Previews

@Preview
@Composable
private fun HotDealsContentLoadedPreview() {
    SteaLTheme(darkTheme = true) {
        HotDealsContent(
            dealState = DealLoadState.Loaded(items = previewDealItems, nextOffset = 20),
            nextPageState = NextPageState.Failed,
            selectedGenre = null,
            savedAppIDs = emptySet(),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onSelectGenre = { _ -> },
            onSelectDeal = { _ -> },
            onToggleWishlist = { _ -> },
            onRetry = {},
            onNearEnd = {},
            onLoadNextPage = {},
        )
    }
}

@Preview
@Composable
private fun HotDealsContentGenreEmptyPreview() {
    SteaLTheme(darkTheme = true) {
        HotDealsContent(
            dealState = DealLoadState.Loaded(items = emptyList(), nextOffset = null),
            nextPageState = NextPageState.Idle,
            selectedGenre = DealGenre.Rpg,
            savedAppIDs = emptySet(),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onSelectGenre = { _ -> },
            onSelectDeal = { _ -> },
            onToggleWishlist = { _ -> },
            onRetry = {},
            onNearEnd = {},
            onLoadNextPage = {},
        )
    }
}
