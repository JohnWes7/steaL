package io.github.johnwes7.steal.shared.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.GamePricesFetcher
import io.github.johnwes7.steal.shared.services.ItadApi
import io.github.johnwes7.steal.shared.services.SaleEventsApi
import io.github.johnwes7.steal.shared.services.SettingsRepository
import io.github.johnwes7.steal.shared.services.SteamApi
import io.github.johnwes7.steal.shared.services.SteamAppIDResolver
import io.github.johnwes7.steal.shared.services.WishlistAlertChecker
import io.github.johnwes7.steal.shared.services.WishlistRepository
import io.github.johnwes7.steal.shared.services.createHttpClient
import io.github.johnwes7.steal.shared.services.database.AppDatabase
import io.github.johnwes7.steal.shared.viewmodels.AppUpdateViewModel
import io.github.johnwes7.steal.shared.viewmodels.GameDetailViewModel
import io.github.johnwes7.steal.shared.viewmodels.GamesViewModel
import io.github.johnwes7.steal.shared.viewmodels.HotDealsViewModel
import io.github.johnwes7.steal.shared.viewmodels.RegionSettingsViewModel
import io.github.johnwes7.steal.shared.viewmodels.RootViewModel
import io.github.johnwes7.steal.shared.viewmodels.SaleEventsViewModel
import io.github.johnwes7.steal.shared.viewmodels.SearchViewModel
import io.github.johnwes7.steal.shared.viewmodels.SettingsViewModel
import io.github.johnwes7.steal.shared.viewmodels.ThemeSettingsViewModel
import io.github.johnwes7.steal.shared.viewmodels.WishlistViewModel
import io.ktor.client.HttpClient

/**
 * 建好全 App 共用的 Service 与各页面 ViewModel 的工厂。
 * Creates the app-wide services and each screen's view model factory.
 *
 * 平台入口只建一份（Android 在 `SteaLApplication`）：每建一份就多一个 HTTP 客户端和一套 Service。
 * The platform entry point creates exactly one (in `SteaLApplication` on Android): every instance brings its own
 * HTTP client and set of services.
 *
 * [logsRequests] 决定是否打印 HTTP 请求与响应，调试版传 `true`；[httpCacheDirectory] 是 HTTP 缓存的目录；
 * [appVersionName]（正在运行的版本号，如 `1.2.3` / `0.0.1-dev`）、[itadApiKey] 和自建后端的地址 [backendBaseUrl]
 * （到 `/v1` 为止）由平台从自己的配置读出来传入；
 * [settingsDataStore] 和 [appDatabase] 由平台建好传入（文件放在哪里各平台不同），容器只用这一份。
 * [logsRequests] decides whether HTTP requests and responses are logged (debug builds pass `true`);
 * [httpCacheDirectory] is where the HTTP cache lives; the platform reads [appVersionName] (the running version,
 * such as `1.2.3` / `0.0.1-dev`), [itadApiKey] and our backend's address [backendBaseUrl] (up to `/v1`) from its
 * own configuration; the platform creates [settingsDataStore] and [appDatabase] (where the files live differs per
 * platform), and the container uses only those.
 */
class AppContainer(
    logsRequests: Boolean,
    httpCacheDirectory: String,
    appVersionName: String,
    itadApiKey: String,
    backendBaseUrl: String,
    settingsDataStore: DataStore<Preferences>,
    appDatabase: AppDatabase,
) {

    /**
     * 所有 Service 共用的 HTTP 客户端，连接和缓存可以复用。
     * The HTTP client every service shares, so connections and the cache are reused.
     */
    private val httpClient: HttpClient = createHttpClient(
        logsRequests = logsRequests,
        cacheDirectory = httpCacheDirectory,
    )

    /**
     * 正在运行的 App 版本号，如 `1.2.3`；本机开发版带 `-dev`。
     * The running app's version name, such as `1.2.3`; local development builds end in `-dev`.
     */
    val appVersionName: String = appVersionName

    /**
     * IsThereAnyDeal 接口：deals、giveaways、appID 查询。
     * The IsThereAnyDeal API: deals, giveaways and appID lookups.
     */
    val itadApi: ItadApi = ItadApi(client = httpClient, apiKey = itadApiKey)

    /**
     * Steam 商店接口。
     * The Steam store API.
     */
    val steamApi: SteamApi = SteamApi(client = httpClient)

    /**
     * 把 ITAD 游戏 UUID 换成 Steam appID。
     * Turns ITAD game UUIDs into Steam appIDs.
     */
    val steamAppIDResolver: SteamAppIDResolver = SteamAppIDResolver(itadApi = itadApi, steamApi = steamApi)

    /**
     * 取一个游戏的比价和按地区选对的历史低价，详情页用。
     * Fetches one game's prices with the right historical lows for the region, for the game detail page.
     */
    val gamePricesFetcher: GamePricesFetcher = GamePricesFetcher(itadApi = itadApi)

    /**
     * 自建后端的促销活动接口。
     * Our backend's sale events API.
     */
    val saleEventsApi: SaleEventsApi = SaleEventsApi(client = httpClient, baseUrl = backendBaseUrl)

    /**
     * 检查更新：GitHub 优先、自建后端兜底。
     * Update checks: GitHub first, our backend as the fallback.
     */
    val appUpdateApi: AppUpdateApi = AppUpdateApi(client = httpClient, backendBaseUrl = backendBaseUrl)

    /**
     * 用户设置的读写。
     * Reads and writes the user's settings.
     */
    val settingsRepository: SettingsRepository = SettingsRepository(dataStore = settingsDataStore)

    /**
     * 愿望单的读写，ViewModel 只通过它碰本地数据库。
     * Reads and writes the wishlist; ViewModels reach the local database only through it.
     */
    val wishlistRepository: WishlistRepository = WishlistRepository(wishlistDao = appDatabase.wishlistDao())

    /**
     * 检查愿望单的降价与发售，交给平台的后台定时任务。
     * Checks the wishlist for price drops and releases, used by the platform's background periodic task.
     */
    val wishlistAlertChecker: WishlistAlertChecker = WishlistAlertChecker(
        wishlistRepository = wishlistRepository,
        itadApi = itadApi,
        steamApi = steamApi,
        settingsRepository = settingsRepository,
    )

    /**
     * App 最外层 [RootViewModel] 的工厂，交给平台入口。
     * The factory for the app's outermost [RootViewModel], used by the platform entry point.
     */
    val rootViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            RootViewModel(settingsRepository = settingsRepository)
        }
    }

    /**
     * 启动时自动检查更新的 [AppUpdateViewModel] 的工厂，交给平台入口。
     * The factory for [AppUpdateViewModel], the automatic update check at launch, used by the platform entry point.
     */
    val appUpdateViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            AppUpdateViewModel(
                settingsRepository = settingsRepository,
                appUpdateApi = appUpdateApi,
                appVersionName = appVersionName,
            )
        }
    }

    /**
     * 首页 [GamesViewModel] 的工厂，交给页面的 `viewModel(factory = …)`。
     * The factory for the home page's [GamesViewModel], passed to the page's `viewModel(factory = …)`.
     */
    val gamesViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            GamesViewModel(
                itadApi = itadApi,
                steamAppIDResolver = steamAppIDResolver,
                settingsRepository = settingsRepository,
                wishlistRepository = wishlistRepository,
            )
        }
    }

    /**
     * Hot Deals 列表页 [HotDealsViewModel] 的工厂。
     * The factory for the Hot Deals list page's [HotDealsViewModel].
     */
    val hotDealsViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            HotDealsViewModel(
                itadApi = itadApi,
                steamAppIDResolver = steamAppIDResolver,
                settingsRepository = settingsRepository,
                wishlistRepository = wishlistRepository,
            )
        }
    }

    /**
     * 游戏详情页 [GameDetailViewModel] 的工厂，导航参数 [appID]、[uuid]、[title] 原样交给它。
     * The factory for the game detail page's [GameDetailViewModel], handing it the navigation arguments [appID],
     * [uuid] and [title] as they are.
     *
     * 要收参数，所以是函数不是属性。页面每次重组都会建一个新工厂，但 `viewModel()` 只在这一页还没有 ViewModel 时用它，
     * 之后拿到的都是同一个。
     * It takes arguments, so it is a function rather than a property. The page builds a new factory on every
     * recomposition, but `viewModel()` only uses it while the page has no view model yet and returns the same one
     * after that.
     */
    fun gameDetailViewModelFactory(appID: Int, uuid: String?, title: String): ViewModelProvider.Factory {
        val factory = viewModelFactory {
            initializer {
                GameDetailViewModel(
                    appID = appID,
                    uuid = uuid,
                    initialTitle = title,
                    steamApi = steamApi,
                    itadApi = itadApi,
                    gamePricesFetcher = gamePricesFetcher,
                    settingsRepository = settingsRepository,
                    wishlistRepository = wishlistRepository,
                )
            }
        }
        return factory
    }

    /**
     * Search tab 根页面 [SearchViewModel] 的工厂。
     * The factory for the Search tab root screen's [SearchViewModel].
     */
    val searchViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            SearchViewModel(steamApi = steamApi, settingsRepository = settingsRepository)
        }
    }

    /**
     * Wishlist tab 根页面 [WishlistViewModel] 的工厂。
     * The factory for the Wishlist tab root screen's [WishlistViewModel].
     */
    val wishlistViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            WishlistViewModel(
                wishlistRepository = wishlistRepository,
                itadApi = itadApi,
                steamApi = steamApi,
                settingsRepository = settingsRepository,
            )
        }
    }

    /**
     * Sales tab 根页面 [SaleEventsViewModel] 的工厂。
     * The factory for the Sales tab root screen's [SaleEventsViewModel].
     */
    val saleEventsViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            SaleEventsViewModel(saleEventsApi = saleEventsApi)
        }
    }

    /**
     * Settings tab 根页面 [SettingsViewModel] 的工厂。
     * The factory for the Settings tab root screen's [SettingsViewModel].
     */
    val settingsViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            SettingsViewModel(
                settingsRepository = settingsRepository,
                appUpdateApi = appUpdateApi,
                appVersionName = appVersionName,
            )
        }
    }

    /**
     * 「地区与货币」单选页 [RegionSettingsViewModel] 的工厂。
     * The factory for the "Region & currency" screen's [RegionSettingsViewModel].
     */
    val regionSettingsViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            RegionSettingsViewModel(settingsRepository = settingsRepository)
        }
    }

    /**
     * 「主题与色彩」设置页 [ThemeSettingsViewModel] 的工厂。
     * The factory for the "Theme & color" settings screen's [ThemeSettingsViewModel].
     */
    val themeSettingsViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            ThemeSettingsViewModel(settingsRepository = settingsRepository)
        }
    }
}
