package io.github.johnwes7.steal.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.DealGenre
import io.github.johnwes7.steal.shared.models.app.HomeDealItem
import io.github.johnwes7.steal.shared.models.app.LoadError
import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.app.withAppIDs
import io.github.johnwes7.steal.shared.models.app.withFailedAsPending
import io.github.johnwes7.steal.shared.models.app.withPendingAsFailed
import io.github.johnwes7.steal.shared.models.itad.ItadDealsFilter
import io.github.johnwes7.steal.shared.models.itad.ItadDealsRequest
import io.github.johnwes7.steal.shared.models.itad.ItadDealsResponse
import io.github.johnwes7.steal.shared.models.itad.ItadShopRef
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import io.github.johnwes7.steal.shared.services.ItadApi
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.services.SteamAppIDResolver
import io.github.johnwes7.steal.shared.services.WishlistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Hot Deals 列表页的状态：按热度排的打折游戏，一页 20 条往下翻，可按游戏类型筛选。
 * The Hot Deals list screen's state: discounted games by popularity, 20 per page, filterable by genre.
 *
 * 地区由 ViewModel 自己订阅设置，类型由页面经 [selectGenre] 设置；两者合成请求条件，变了就从第一页重新加载。
 * The view model subscribes to the region in the settings itself, and the page sets the genre with [selectGenre];
 * together they form the request, and a new request reloads from the first page.
 */
class HotDealsViewModel(
    private val itadApi: ItadApi,
    private val steamAppIDResolver: SteamAppIDResolver,
    private val settingsRepository: SettingsRepository,
    private val wishlistRepository: WishlistRepository,
) : ViewModel() {

    // MARK: - 状态类型 / State types

    /**
     * 列表的状态。
     * The state of the list.
     */
    sealed interface DealLoadState {

        /**
         * 第一页加载中：第一次、换了地区或类型、或重试。
         * The first page is loading: the first time, after a new region or genre, or on a retry.
         */
        data object Loading : DealLoadState

        /**
         * 已加载的 [items]（可能为空，每条的 Steam appID 可能还在补）；[nextOffset] 是下一页从哪开始，`null` 是没有下一页。
         * The loaded [items] (possibly empty, with Steam appIDs possibly still resolving); [nextOffset] is where the
         * next page starts, or `null` when there is none.
         */
        data class Loaded(val items: List<HomeDealItem>, val nextOffset: Int?) : DealLoadState

        /**
         * 第一页请求失败，原因在 [error]。
         * The first page failed; [error] says why.
         */
        data class Failed(val error: LoadError) : DealLoadState
    }

    /**
     * 下一页的状态，列表底部按它显示按钮、转圈或重试。
     * The next page's state, which the list footer shows as a button, a spinner or a retry.
     */
    enum class NextPageState {
        Idle,
        Loading,

        /**
         * 请求失败：已有的列表留着，等用户点重试，不自动再请求。
         * The request failed: the list stays and nothing is requested again until the user retries.
         */
        Failed,
    }

    /**
     * 一份列表的请求条件，变了就从第一页重新加载。
     * The conditions of one list; a change reloads from the first page.
     */
    private data class HotDealsRequest(val region: AppRegion, val genre: DealGenre?)

    // MARK: - 对外状态 / Exposed state

    private val _dealState = MutableStateFlow<DealLoadState>(DealLoadState.Loading)

    /**
     * 列表当前的状态。
     * The list's current state.
     */
    val dealState: StateFlow<DealLoadState> = _dealState.asStateFlow()

    private val _nextPageState = MutableStateFlow(NextPageState.Idle)

    /**
     * 下一页当前的状态；换了列表时回到 `Idle`。
     * The next page's current state; back to `Idle` when the list is replaced.
     */
    val nextPageState: StateFlow<NextPageState> = _nextPageState.asStateFlow()

    private val _selectedGenre = MutableStateFlow<DealGenre?>(null)

    /**
     * 选中的游戏类型，`null` 是全部类型。
     * The selected genre, or `null` for all genres.
     */
    val selectedGenre: StateFlow<DealGenre?> = _selectedGenre.asStateFlow()

    /**
     * 已收藏的 appID，给卡片上的心形判断实心还是空心。
     * The saved appIDs, which the cards' hearts use to decide between filled and outlined.
     *
     * 初始是空集合：卡片要等网络上的 deals 回来才出现，那时本机数据库早就读完了。
     * It starts empty: the cards only appear once the deals arrive over the network, long after the on-device
     * database has been read.
     */
    val savedAppIDs: StateFlow<Set<Int>> = wishlistRepository.savedAppIDs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = emptySet(),
    )

    // MARK: - 内部记录 / Internal bookkeeping

    /**
     * 是否已经开始订阅请求条件，保证只订阅一次。
     * Whether the request subscription has started, so it starts only once.
     */
    private var isObservingRequests: Boolean = false

    /**
     * 当前列表的请求条件；`null` 是还没收到地区。
     * The current list's request; `null` until the region arrives.
     */
    private var listRequest: HotDealsRequest? = null

    /**
     * 当前列表的所有协程（第一页、下一页、补 appID）都跑在这里；换列表时整个取消，旧请求不会写进新列表。
     * Every coroutine of the current list (first page, next pages, appID lookups) runs here; replacing the list
     * cancels it all, so no old request writes into the new list.
     */
    private var listScope: CoroutineScope? = null

    /**
     * 正在收藏或取消收藏的 appID，写完前同一张卡的点击不算；按 appID 分开记，写一张时点别的卡照常。
     * The appIDs being added or removed; taps on the same card are ignored until the write lands. Kept per appID, so
     * other cards still respond meanwhile.
     */
    private val writingAppIDs = mutableSetOf<Int>()

    // MARK: - 界面调用 / Called by the UI

    /**
     * 开始加载：第一次调用时订阅地区和类型，之后再调用什么也不做。
     * Starts loading: the first call subscribes to the region and genre, and later calls do nothing.
     */
    fun loadIfNeeded() {
        if (isObservingRequests) {
            return
        }
        isObservingRequests = true

        viewModelScope.launch {
            observeRequests()
        }
    }

    /**
     * 选一个游戏类型（`null` 是全部）；和当前不同时从第一页重新加载。
     * Selects a genre (`null` for all); a different one reloads from the first page.
     */
    fun selectGenre(genre: DealGenre?) {
        _selectedGenre.value = genre
    }

    /**
     * 第一页失败或列表为空时的重试：按当前条件从第一页重新加载；还没收到地区时不做事。
     * Retries after a failed first page or an empty list, reloading from the first page with the current request;
     * does nothing before the region arrives.
     */
    fun retry() {
        val request = listRequest
        if (request == null) {
            return
        }
        startList(request = request)
    }

    /**
     * 列表快到底时自动加载下一页：只在下一页 `Idle` 时加载，失败后等用户点重试。
     * Loads the next page automatically as the list nears its end: only while the next page is `Idle`; after a
     * failure it waits for the user's retry.
     */
    fun loadNextPageIfNeeded() {
        if (_nextPageState.value != NextPageState.Idle) {
            return
        }
        loadNextPage()
    }

    /**
     * 加载下一页并拼到列表后面，底部的「加载更多」和失败后的重试调它；没有下一页或已经在加载时不做事。
     * Loads the next page and appends it, called by the footer's Load more and its retry; does nothing when there is
     * no next page or one is already loading.
     */
    fun loadNextPage() {
        // 1. 不该加载就跳过：列表还没出来、没有下一页、或已经在加载
        // 1. Skip when there is nothing to load: no list yet, no next page, or already loading
        val request = listRequest
        val scope = listScope
        if (request == null || scope == null) {
            return
        }
        val state = _dealState.value
        if (state !is DealLoadState.Loaded) {
            return
        }
        val offset = state.nextOffset
        if (offset == null) {
            return
        }
        if (_nextPageState.value == NextPageState.Loading) {
            return
        }

        // 2. 在当前列表的作用域里请求：换列表时会被一起取消
        // 2. Request inside the current list's scope, so replacing the list cancels it too
        _nextPageState.value = NextPageState.Loading
        scope.launch {
            updateNextPage(request = request, offset = offset)
        }
    }

    /**
     * 补 appID 失败后的重试：把所有 `Failed` 的卡片切回 `Pending` 再重查它们；列表还没出来或没有失败的卡片时不做事。
     * Retries the appID lookup after a failure: puts every `Failed` card back to `Pending` and looks them up again;
     * does nothing without a list or a failed card.
     */
    fun retryAppIDs() {
        // 1. 找出失败的卡片
        // 1. Find the failed cards
        val request = listRequest
        val scope = listScope
        if (request == null || scope == null) {
            return
        }
        val state = _dealState.value
        if (state !is DealLoadState.Loaded) {
            return
        }
        val failedItems = state.items.filter { item -> item.steam == HomeDealItem.SteamLink.Failed }
        if (failedItems.isEmpty()) {
            return
        }
        val failedUUIDs = failedItems.map { item -> item.itadUUID }

        // 2. 切回 Pending：重查期间点它们先不做事
        // 2. Back to Pending: taps on them do nothing during the lookup
        updateLoadedItems { items -> items.withFailedAsPending() }

        // 3. 只重查这些卡片
        // 3. Look up only these cards
        scope.launch {
            resolveAppIDs(region = request.region, uuids = failedUUIDs)
        }
    }

    /**
     * 卡片上的心形被点了：在愿望单里就移出，不在就加入；appID 还没查到、或这张卡上一次点击还没写完时不做事。
     * A card's heart was tapped: removes the game when it is on the wishlist and adds it otherwise; does nothing
     * while the appID is unresolved or this card's previous tap is still being written.
     */
    fun toggleWishlist(item: HomeDealItem) {
        val appID = item.steamAppID
        if (appID == null) {
            return
        }
        if (appID in writingAppIDs) {
            return
        }
        writingAppIDs.add(appID)

        viewModelScope.launch {
            try {
                updateWishlist(item = item, appID = appID)
            } finally {
                writingAppIDs.remove(appID)
            }
        }
    }

    // MARK: - 订阅请求条件 / Request subscription

    /**
     * 一直收集地区和类型，每来一组和上次不同的就从第一页加载；`viewModelScope` 取消时才结束。
     * Collects the region and genre until `viewModelScope` is cancelled, loading from the first page for each pair
     * that differs from the last.
     */
    private suspend fun observeRequests() {
        val regions = settingsRepository.settings.map { settings -> settings.region }
        val requests = combine(regions, _selectedGenre) { region, genre ->
            HotDealsRequest(region = region, genre = genre)
        }
        // 改深浅这些别的设置时整份设置会再发一次，条件没变就跳过。
        // Changing another setting (such as the theme) emits the whole settings again; skip an unchanged request.
        val changedRequests = requests.distinctUntilChanged()
        changedRequests.collect { request -> startList(request = request) }
    }

    // MARK: - 第一页 / First page

    /**
     * 换成 [request] 的新列表：取消旧列表的所有协程，切到 `Loading`，在新的作用域里加载第一页。
     * Replaces the list with one for [request]: cancels all of the old list's coroutines, shows `Loading`, and loads
     * the first page in a new scope.
     */
    private fun startList(request: HotDealsRequest) {
        // 1. 取消旧列表的所有协程
        // 1. Cancel all of the old list's coroutines
        val oldScope = listScope
        if (oldScope != null) {
            oldScope.cancel()
        }

        // 2. 新建这份列表的作用域：挂在 viewModelScope 下，页面出栈时也会取消
        // 2. Create this list's scope under viewModelScope, so popping the page cancels it too
        val parentJob = viewModelScope.coroutineContext.job
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(parent = parentJob))
        listScope = scope
        listRequest = request

        // 3. 立刻切到 Loading，再请求第一页
        // 3. Show Loading at once, then request the first page
        _dealState.value = DealLoadState.Loading
        _nextPageState.value = NextPageState.Idle
        scope.launch {
            updateFirstPage(request = request)
        }
    }

    private suspend fun updateFirstPage(request: HotDealsRequest) {
        // 1. 请求第一页并马上发布：appID 还是 Pending
        // 1. Fetch and publish the first page at once: appIDs still Pending
        val items: List<HomeDealItem>
        try {
            val response = itadApi.fetchDeals(request = itadRequest(request = request, offset = 0))
            items = response.list.map { deal -> HomeDealItem(deal = deal) }
            _dealState.value = DealLoadState.Loaded(items = items, nextOffset = nextOffsetOf(response = response))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.games.e(error) { "Hot Deals 第一页加载失败 / Loading the first Hot Deals page failed" }
            _dealState.value = DealLoadState.Failed(error = LoadError.from(error))
            return
        }

        // 2. 补 Steam appID：不挡首屏
        // 2. Resolve the Steam appIDs: never delays the cards
        val uuids = items.map { item -> item.itadUUID }
        resolveAppIDs(region = request.region, uuids = uuids)
    }

    // MARK: - 下一页 / Next page

    private suspend fun updateNextPage(request: HotDealsRequest, offset: Int) {
        // 1. 请求下一页；失败时列表留着，只有底部显示重试
        // 1. Fetch the next page; on failure the list stays and only the footer shows a retry
        val response: ItadDealsResponse
        try {
            response = itadApi.fetchDeals(request = itadRequest(request = request, offset = offset))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.games.e(error) { "Hot Deals 下一页加载失败 / Loading the next Hot Deals page failed: $offset" }
            _nextPageState.value = NextPageState.Failed
            return
        }

        // 2. 重新读当前列表：请求期间上一页的 appID 可能已经写回
        // 2. Re-read the current list: the previous page's appIDs may have landed meanwhile
        val state = _dealState.value
        if (state !is DealLoadState.Loaded) {
            _nextPageState.value = NextPageState.Idle
            return
        }

        // 3. 按 UUID 去重后拼到后面：-hot 排序在两次请求之间会变，新一页可能带着已有的游戏
        // 3. Dedupe by UUID and append: the -hot order shifts between requests, so a page may repeat games
        val existingUUIDList = state.items.map { item -> item.itadUUID }
        val existingUUIDs = existingUUIDList.toSet()
        val newDeals = response.list.filter { deal -> deal.id !in existingUUIDs }
        val newItems = newDeals.map { deal -> HomeDealItem(deal = deal) }
        val allItems = state.items + newItems
        _dealState.value = DealLoadState.Loaded(items = allItems, nextOffset = nextOffsetOf(response = response))
        _nextPageState.value = NextPageState.Idle

        // 4. 只给这一页补 appID
        // 4. Resolve appIDs for this page only
        val newUUIDs = newItems.map { item -> item.itadUUID }
        resolveAppIDs(region = request.region, uuids = newUUIDs)
    }

    /**
     * 下一页从哪开始；`hasMore` 是 `false` 或接口没给时是 `null`（没有下一页）。
     * Where the next page starts; `null` (no next page) when `hasMore` is `false` or the response gives none.
     */
    private fun nextOffsetOf(response: ItadDealsResponse): Int? {
        if (!response.hasMore) {
            return null
        }
        return response.nextOffset
    }

    private fun itadRequest(request: HotDealsRequest, offset: Int): ItadDealsRequest {
        val genre = request.genre
        val tags = if (genre == null) {
            null
        } else {
            listOf(genre.itadTag)
        }
        val filter = ItadDealsFilter(
            // 1 是游戏。
            // 1 means games.
            type = listOf(1),
            drm = listOf(ItadShopRef.STEAM_ID),
            tags = tags,
        )
        return ItadDealsRequest(
            country = request.region.apiRegionCode,
            offset = offset,
            limit = PAGE_SIZE,
            sort = "-hot",
            nondeals = false,
            filter = filter,
        )
    }

    // MARK: - 补 Steam appID / Steam appID resolution

    /**
     * 查 [uuids] 这些条目的 appID 并写回列表；只改这些条目。
     * Looks up the appIDs of the rows in [uuids] and writes them back; only those rows change.
     */
    private suspend fun resolveAppIDs(region: AppRegion, uuids: List<String>) {
        if (uuids.isEmpty()) {
            return
        }
        val uuidSet = uuids.toSet()

        val appIDByUUID: Map<String, Int>
        try {
            appIDByUUID = steamAppIDResolver.resolveAppIDs(uuids = uuids, region = region)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.games.e(error) { "Hot Deals 的 Steam appID 补全失败 / Resolving Hot Deals' Steam appIDs failed" }
            updateLoadedItems { items -> items.withPendingAsFailed(uuids = uuidSet) }
            return
        }

        updateLoadedItems { items -> items.withAppIDs(appIDByUUID = appIDByUUID, uuids = uuidSet) }
    }

    /**
     * 用 [transform] 改已加载的列表，下一页的位置不变；不是 `Loaded` 时不做事。
     * Changes the loaded list with [transform], keeping the next page's offset; does nothing unless `Loaded`.
     */
    private fun updateLoadedItems(transform: (List<HomeDealItem>) -> List<HomeDealItem>) {
        val state = _dealState.value
        if (state !is DealLoadState.Loaded) {
            return
        }

        val updatedItems = transform(state.items)
        _dealState.value = DealLoadState.Loaded(items = updatedItems, nextOffset = state.nextOffset)
    }

    // MARK: - 愿望单 / Wishlist

    private suspend fun updateWishlist(item: HomeDealItem, appID: Int) {
        try {
            // 1. 从数据库读现在在不在：不用 savedAppIDs，它没人订阅时不更新
            // 1. Read from the database whether it is saved: not savedAppIDs, which stops updating with no subscriber
            val currentAppIDs = wishlistRepository.savedAppIDs.first()
            if (appID in currentAppIDs) {
                wishlistRepository.remove(appID = appID)
                return
            }

            // 2. 不在就加入：只有 ITAD 的 deal，拿不到 Steam 的发售状态，愿望单页核对后回写
            // 2. Otherwise add it: only ITAD's deal is here, without Steam's release status, which the wishlist page
            //    checks and writes back
            wishlistRepository.add(
                appID = appID,
                name = item.deal.title,
                // 要和详情页存的 Steam header 同比例，愿望单的行才能完整显示。
                // The same ratio as the Steam header the detail page saves, so wishlist rows show it whole.
                headerImageURL = item.deal.assets.headerRatioArtworkUrl,
                itadID = item.itadUUID,
                isComingSoon = null,
                knownLow = knownLowOf(item = item),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.games.e(error) { "愿望单写入失败 / Writing the wishlist failed: $appID" }
        }
    }

    /**
     * 用户正看着的这个折扣，作为已知低价：没打折或还没收到地区时是 `null`。
     * The sale the user is looking at, as the known low: `null` when it isn't on sale or before the region arrives.
     *
     * 这一页只请求 Steam 能激活的 deal，所以这个价格可以拿来和以后的 Steam 价格比。
     * This page only requests Steam-activated deals, so this price compares with later Steam prices.
     */
    private fun knownLowOf(item: HomeDealItem): WishlistItem.KnownPrice? {
        val request = listRequest
        if (request == null) {
            return null
        }
        val info = item.deal.deal
        val knownLow = WishlistItem.KnownPrice.fromSaleOrNull(
            price = info.price,
            cut = info.cut,
            region = request.region,
        )
        return knownLow
    }

    private companion object {

        /**
         * 每页几条。
         * How many deals per page.
         */
        const val PAGE_SIZE = 20
    }
}
