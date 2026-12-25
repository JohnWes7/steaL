# Changelog

User-facing changes to the steaL **Android app**, published on
[GitHub Releases](https://github.com/JohnWes7/steaL/releases). The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

steaL **Android 版**面向用户的更新记录，随 [GitHub Releases](https://github.com/JohnWes7/steaL/releases) 发布。
格式参照 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

Each version lists its changes in English first, then in Chinese.
每个版本先列英文，再列中文。

## [Unreleased]

## [1.2.0] - 2026-12-25

### Added

- 8 more store regions and currencies: Canada, Brazil, India, Indonesia, New Zealand, the Philippines, Poland and Taiwan.
- Argentina and Turkey as store regions, with prices in US dollars, the currency Steam charges there. The lowest prices on their game pages only count Steam prices in US dollars.
- Traditional Chinese as an app language, also used for Steam content. If steaL follows the system language, phones set to Traditional Chinese switch to it automatically.
- Spanish, Brazilian Portuguese and Japanese as app languages, also used for Steam content. Release notes are still only in English and Chinese.

### Changed

- The Europe region now uses the French Steam store instead of the German one, so games not sold in Germany show up too. Prices are still in euros.

### Fixed

- The Language page now shows the right choice after you pick a language with a region in the system settings, such as "English (United States)". It used to show "System default".
- On the Wishlist page, the original price could be cut off on narrow screens or with large text, and look like a different price. It is now shown in full, above the current price.

### 新增

- 新增 8 个商店地区和货币：加拿大、巴西、印度、印度尼西亚、新西兰、菲律宾、波兰、中国台湾。
- 新增阿根廷和土耳其地区，价格按 Steam 实际收取的美元显示。这两个地区的游戏页里，历史最低价只统计 Steam 的美元价格。
- App 语言新增繁体中文，Steam 内容也跟着显示繁体中文。steaL 跟随系统语言时，系统是繁体中文的手机会自动切换过去。
- App 语言新增西班牙语、巴西葡萄牙语和日语，Steam 内容也跟着显示。更新说明仍然只有英文和中文。

### 改进

- 「欧洲」地区改用 Steam 法国区，不再用德国区，在德国不销售的游戏现在也能看到。价格仍是欧元。

### 修复

- 在系统设置里给 steaL 选了带地区的语言（如「English (United States)」）后，「语言」页现在会选中对应的语言，以前显示成「系统默认」。
- 愿望单页的原价在窄屏或大字号下可能被切掉一截，看起来像另一个价格。现在原价完整显示在现价上面。

## [1.1.0] - 2026-12-14

### Added

- Price-drop and release alerts for your wishlist: steaL checks about every 12 hours and notifies you when a saved game goes on sale or drops further, or when an upcoming game comes out.
- A Notifications section in Settings shows whether notifications, price drops and releases are on, and opens the system settings to change them.
- The first time you add a game to your wishlist, steaL asks for permission to send notifications (Android 13 and later).
- A "Run in background" row in Settings shows whether the system limits steaL in the background, which can delay alerts on some phones, and opens the page to set it to unrestricted (on Xiaomi phones, the app's battery saver page).

### Changed

- New, quicker page transitions: pages slide in a short distance when you open them and slide back when you return, and tabs fade.
- On Android 14 and 15, the back gesture now previews the previous page as you swipe, as it already does on Android 16.

### Fixed

- Giveaways on the Games tab no longer fail with "Unexpected response" when one of them is a game IsThereAnyDeal has few details for.

### 新增

- 愿望单降价 / 发售提醒：大约每 12 小时检查一次，收藏的游戏打折或降得更多、未发售的游戏发售时发通知。
- 设置页新增「通知」：显示通知、降价提醒、发售提醒有没有打开，点击后会跳转到系统设置修改。
- 第一次把游戏加入愿望单时，会请求发送通知的权限（Android 13 及以上）。
- 设置页新增「后台运行」：显示系统有没有限制 steaL 在后台运行（部分手机会因此推迟提醒），点击后跳转到设为「不限制」的页面（小米手机直接打开本应用的「省电策略」）。

### 改进

- 新的页面切换动画，更快：打开页面时小幅滑入，返回时反方向滑回，切换 tab 时淡入淡出。
- Android 14 和 15 上侧滑返回时，动画也会跟着手指预览上一页（Android 16 上原来就有）。

### 修复

- Games 页的「免费领取」里有 IsThereAnyDeal 资料不全的游戏时，整块显示「数据有误」、加载不出来。

## [1.0.0] - 2026-12-06

### Added

- Today's best Steam deals and free giveaways with a countdown on the Games tab.
- Hot Deals: a paged grid of deals you can filter by genre.
- Game page with screenshots and trailers, prices in every store with the best one marked, all-time / 1-year / 3-month lows, review scores and players online.
- Sale calendar of current and upcoming store-wide sales on Steam, Epic Games Store, itch.io and GOG.
- Steam store search.
- Wishlist saved on your device, no account needed, with "On sale", "Lowest" and "Upcoming" filters.
- 7 store regions and currencies.
- English and Simplified Chinese, light / dark / system theme, three color palettes or dynamic color (Android 12+), and adjustable frosted-glass bars.
- Welcome screen and About page.
- Check for updates in Settings, which shows the current version.
- Checks for updates when the app starts, with an option to skip a version.
- No ads, no analytics, no tracking.

### 新增

- Games 页显示今日 Steam 好价和限时免费领取，带倒计时。
- Hot Deals：可按类型筛选的折扣列表。
- 游戏详情页：截图和预告片、各商店价格（标出最低）、历史 / 一年 / 三个月最低价、评分和在线人数。
- Sales 页：Steam、Epic、itch.io、GOG 正在进行和即将开始的大促日历。
- Steam 商店搜索。
- 愿望单存在本机、不用注册账号，可按「打折」「史低」「未发售」筛选。
- 7 个商店地区和货币。
- 英文和简体中文界面，浅色 / 深色 / 跟随系统，三套配色或跟随壁纸取色（Android 12+），顶栏和导航栏毛玻璃可调。
- 欢迎页和关于页。
- 在设置里检查更新，并显示当前版本号。
- 启动时自动检查更新，可以忽略某个版本。
- 无广告、无统计、无追踪。
