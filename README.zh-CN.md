<p align="center">
  <img src="iosApp/steaL/Assets.xcassets/AppIconImage.imageset/AppIconImage.png" width="120" alt="steaL 图标">
</p>

<h1 align="center">steaL</h1>

<p align="center">
  <a href="README.md">English</a> | <b>简体中文</b>
</p>

<p align="center">
  一个 Android 和 iOS App：找 Steam 折扣、跨商店比价，并帮你判断现在买还是再等等。
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin Multiplatform">
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/iOS-26.5%2B-black?logo=apple" alt="iOS 26.5+">
  <img src="https://img.shields.io/badge/UI-SwiftUI-0A84FF?logo=swift&logoColor=white" alt="SwiftUI">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0--or--later-blue" alt="License: AGPL-3.0-or-later"></a>
</p>

<p align="center">
  <b>Android</b> · Jetpack Compose<br>
  <img src="screenshots/android/games.png" width="200" alt="Games tab">
  <img src="screenshots/android/detail.png" width="200" alt="Game detail">
  <img src="screenshots/android/offers.png" width="200" alt="Store offers">
  <img src="screenshots/android/wishlist.png" width="200" alt="Wishlist">
  <img src="screenshots/android/sales.png" width="200" alt="Sales">
  <img src="screenshots/android/search.png" width="200" alt="Search">
  <img src="screenshots/android/theme.png" width="200" alt="Theme settings">
</p>

<p align="center">
  <b>iOS</b> · SwiftUI<br>
  <img src="screenshots/games.png" width="200" alt="Games tab">
  <img src="screenshots/detail.png" width="200" alt="Game detail">
  <img src="screenshots/ai-advice.png" width="200" alt="AI advice">
  <img src="screenshots/wishlist.png" width="200" alt="Wishlist">
  <img src="screenshots/sales.png" width="200" alt="Sales">
  <img src="screenshots/profile.png" width="200" alt="Profile">
</p>

## 简介

steaL 把 [IsThereAnyDeal](https://isthereanydeal.com) 的价格数据和 Steam 商店 API 结合起来：一个游戏在各商店的现价和史低价，
在同一页就能看到。另有一个小后端，提供各商店全站促销的日历。

项目最初是 Monash University **FIT3178 iOS App Development** 课程的个人 iOS 项目。课程结束后转为长期开发的跨平台项目，
**Android 优先**：先开发、先发布 Android。

这个仓库包含全部代码：

- **Android App**（`androidApp/`）：Kotlin + Jetpack Compose + Material 3。
- **Kotlin Multiplatform 共享模块**（`shared/`）：API 客户端、数据模型和 ViewModel。Android 已在用；它也能编译到 iOS，但 iOS App 还没接入。
- **iOS App**（`iosApp/`）：SwiftUI。
- **后端**（`backend/`）：部署在 AWS 上的小型 Python 服务，提供促销日历。

## 功能

| 功能 | Android | iOS |
| --- | :---: | :---: |
| 折扣、免费领取、Hot Deals | ✅ | ✅ |
| 游戏页：各商店价格与历史价格 | ✅ | ✅ |
| 商店促销日历 | ✅ | ✅ |
| 搜索 Steam 商店 | ✅ | ✅ |
| 愿望单 | ✅ 存在本机，不用账号 | ✅ 云端同步，需要登录 |
| 降价与发售提醒 | ✅ | ✅ |
| AI 购买建议 | — | ✅ |
| 可选账号 | — | ✅ |
| 商店地区 | 17 个 | 15 个 |

- **折扣与免费领取**：Games 页展示当天的 Steam 热门折扣和带倒计时的限时免费游戏；Hot Deals 是可分页、可按游戏类型筛选的网格。
- **游戏页**：截图与预告片；Steam 详情（简介、开发商、发行商、分类、平台）；Steam 和其他各商店的当前报价，并标出最便宜的一家；
  史低、一年内最低、三个月内最低；IsThereAnyDeal 的评分与在线人数；Demo 与本体互相跳转。
- **促销日历**：Sales 页按月列出 Steam、Epic Games Store、itch.io、GOG 正在进行和即将开始的全站促销，点开可看商店的原始公告。
- **搜索**：搜索 Steam 商店。
- **愿望单**：点心形收藏，可按 *On sale* / *Lowest* / *Upcoming* 筛选。
  - Android 存在本地数据库，不用账号、不上传；下拉刷新价格。后台大约每 12 小时检查一次，收藏的游戏降价或发售时发通知。
  - iOS 登录后经 Firestore 同步，降价和发售时发本地通知。
- **AI 购买建议（iOS）**：在游戏页点 ✨，根据现价、史低和发售状态给出 **Buy / Wait / Skip** 结论和理由。
  支持任何兼容 OpenAI Chat Completions 的服务商；自己的 API key 存在 **Keychain**。
- **账号（iOS）**：邮箱登录、找回密码、App 内删除账号；浏览不需要登录。
- **个性化**：
  - Android：App 语言（英文、简体中文、繁体中文、西班牙语、巴西葡萄牙语或日语，Steam 内容也跟着它）、浅色 / 深色 / 跟随系统、三套配色或取壁纸颜色的动态配色（Android 12+）、
    可调模糊程度的毛玻璃顶栏和导航栏。
  - iOS：Steam 内容可选英文或简体中文，浅色 / 深色 / 跟随系统主题。
- **欢迎页和关于页**：两端都有，关于页列出数据来源和致谢。
- **无障碍（iOS）**：Dynamic Type 在辅助功能字号下自动换布局，VoiceOver 标签与 trait 完整，另有 TipKit 提示。
- **隐私**：没有广告、没有统计、不追踪。

## 技术栈

**Android 与共享模块**

| 方面 | 技术 |
| --- | --- |
| 界面 | Jetpack Compose、Material 3 Expressive、[Haze](https://github.com/chrisbanes/haze)（毛玻璃）、Core Splashscreen |
| 导航 | Navigation 3，每个 tab 一个返回栈 |
| 状态 | AndroidX 多平台 `ViewModel`、`StateFlow`、Kotlin 协程 |
| 本地存储 | Room 3 + 自带的 SQLite 驱动（愿望单）、Preferences DataStore（设置） |
| 网络 | Ktor 客户端（带 HTTP 缓存）、kotlinx.serialization |
| 媒体 | Coil 3（图片）、Media3 ExoPlayer + HLS（预告片） |
| 其他 | kotlinx-datetime、Kermit 日志、release 包用 R8 |
| 平台 | `shared` 的 target 是 Android、`iosArm64`、`iosSimulatorArm64`；Android 7.0+（minSdk 24），targetSdk 37 |

**iOS**

| 方面 | 技术 |
| --- | --- |
| 界面 | SwiftUI（iOS 26、Liquid Glass）、TipKit、AVKit |
| 状态 | Observation（`@Observable`）、Swift Concurrency（`async`/`await`、`async let`、任务取消） |
| 本地存储 | SwiftData（设置、LLM 服务商）、Keychain（API key） |
| 云端 | Firebase Auth、Cloud Firestore（愿望单用 `snapshots` 异步序列实时监听） |
| 网络 | `URLSession` + `Codable`，不用网络库 |
| 工具 | SwiftLint、`os.Logger`、隐私清单（`PrivacyInfo.xcprivacy`） |

**后端**

| 方面 | 技术 |
| --- | --- |
| 代码 | Python 3.12、uv、pytest |
| AWS（香港） | API Gateway HTTP API、Lambda（arm64）、S3、EventBridge Scheduler、CloudWatch Logs |
| 基础设施 | Terraform |
| AI | DeepSeek 从商店官方公告里读出促销日期，每条结果都由代码校验 |
| 接口契约 | OpenAPI 3.1（`api/openapi.yaml`） |

**API**：[IsThereAnyDeal API](https://docs.isthereanydeal.com)、Steam Store API、steaL 自己的后端，以及（iOS）OpenAI 兼容的 Chat Completions。

## 架构

两端都是 MVVM，分层和规则相同，同一个页面可以两端对照着看。

**Android**

```
androidApp/   Compose 页面（每页一个 XxxView）与组件、Navigation 3 路由、主题、
              平台专属代码（预告片播放器、App 语言）
shared/       Kotlin Multiplatform
  services/     Ktor API 客户端（ItadApi、SteamApi、SaleEventsApi）、SettingsRepository（DataStore）、
                WishlistRepository（Room）
  viewmodels/   每个页面一个 ViewModel；每个异步区块一个 sealed 状态
  models/       kotlinx.serialization 的 DTO 与 App 内的模型
  di/           AppContainer：手写的依赖容器，建好所有 Service 和 ViewModel 工厂
```

**iOS**

```
Views       SwiftUI 页面与组件；用 @Query 读设置，用 @State 持有 ViewModel
ViewModels  @MainActor @Observable 状态机（每个异步区块一个 enum 状态）
Services    无状态的 API 客户端（SteamAPI、ITADAPI、LLMAPI、SaleEventsAPI）与可观察的服务（Auth、Wishlist）
Models      ITAD / Steam / Chat Completions 的 Codable DTO、SwiftData 模型、App 内的视图模型
```

几个设计决定：

- **区块独立加载**：页面的每个区块各有自己的状态（`loading / loaded / notFound / failed`），比价请求慢或失败不会拖垮整个游戏页。
- **「没找到」不是错误**：Service 查不到时返回 `nil`（或空列表），只有请求失败才抛错；共用的 `LoadError` 把失败归成四种给用户看的类型。
- **查找 Steam appID**：ITAD 用自己的 UUID 标识游戏，需要转换成 Steam appID。ITAD 给出多个候选 appID 时，App 会向 Steam 逐个核对，选还在售的那个。
- **唯一数据源**：愿望单只存一处，Android 是 Room，iOS 是 Firestore；ViewModel 只读取，不另存一份。
- **按时间变化的显示现算、不存（Android）**：倒计时、按月分段都是模型上以「现在」为参数的纯函数，页面开着也不会过时。
- **画廊里的预告片**：预告片在分页画廊里直接播放。Android 用 Media3 ExoPlayer；iOS 用自制的 `AVPlayerLayer` 播放器，拖进度条不会和左右翻页冲突。
- **AI 只抄日期**：后端里模型只负责读出促销名字和日期，时区、id、校验都由代码完成；校验不通过的刷新保留旧数据。

**后端**

![后端架构：API Gateway、每个接口一个 Lambda、S3、EventBridge Scheduler、刷新 Lambda、下载 APK 的 CloudFront、GitHub 发版 workflow](backend/architecture/architecture.png)

图、编号流程和背后的设计决定见 [`backend/architecture/`](backend/architecture/README.zh-CN.md)。

## 运行

### 下载（Android）

从 [GitHub Releases](https://github.com/JohnWes7/steaL/releases/latest) 下载 APK；GitHub 慢或打不开时用
[国内镜像](https://d3sc3e54fl401h.cloudfront.net/app-releases/steaL-latest.apk)。需要 Android 7.0 及以上。
每个 Release 页上有 APK 的 SHA-256，可以核对下载的文件。App 启动时和在设置里都会检查更新，以后的版本会在 App 里提示。
Google Play 之后再上；iOS 没有可下载的安装包。

### 从源码编译

折扣和价格要用 IsThereAnyDeal 的 API key，在 [isthereanydeal.com/apps](https://isthereanydeal.com/apps/my/) 申请。
没有 key 两端也能编译，但折扣和价格会加载失败。促销日历用已部署的 steaL 后端，不用配置。

#### Android

**环境要求**：较新的 Android Studio。第一次构建时 Gradle 会自动下载它要的 JDK（Temurin 25）。

1. 克隆仓库，用 Android Studio 打开**仓库根目录**（不是 `androidApp/`）。
2. 复制密钥模板并填入 `ITAD_API_KEY`：
   ```sh
   cp secrets.example.properties secrets.properties
   ```
3. 运行 `androidApp` 配置，或在命令行构建：
   ```sh
   ./gradlew :androidApp:installDebug      # 编译并安装到连接的手机或模拟器
   ./gradlew :androidApp:assembleDebug     # 只编译 APK
   ```
   Windows 上把 `./gradlew` 换成 `.\gradlew.bat`。

**Release 包**：`./gradlew :androidApp:assembleRelease` 会用 R8 优化。要签名就在 `secrets.properties` 填好四项 `RELEASE_*`
（keystore 放在仓库外并备份）；缺任何一项，release APK 就不签名。

**测试**：

```sh
./gradlew :shared:testAndroidHostTest           # shared 的单元测试（JVM）
./gradlew :shared:iosSimulatorArm64Test         # 同一批测试在 iOS 模拟器上跑（只能在 macOS）
./gradlew :shared:connectedAndroidDeviceTest    # Room 数据库测试（要手机或模拟器）
```

#### iOS

**环境要求**：Xcode 26，带 iOS 26.5 SDK。

1. 打开 `iosApp/steaL.xcodeproj`。
2. 复制密钥模板并填入你的 key：
   ```sh
   cp iosApp/Secrets.example.xcconfig iosApp/Secrets.xcconfig
   ```
   | Key | 是否必需 | 获取方式 |
   | --- | --- | --- |
   | `ITAD_API_KEY` | 必需（折扣和价格要用） | [isthereanydeal.com/apps](https://isthereanydeal.com/apps/my/) |
   | `LLM_API_KEY`、`LLM_API_URL`、`LLM_MODEL` | 只有内置 AI 模型要用 | 任何兼容 OpenAI 的服务商（默认 DeepSeek） |

   `.xcconfig` 里 `//` 是注释，网址要写成 `https:/$()/example.com`。
   也可以不配内置模型，在 App 里的 **Profile → AI** 添加自己的服务商。
3. **Firebase（可选）**：`iosApp/steaL/GoogleService-Info.plist` 指向作者的 Firebase 项目。想用自己的，就新建一个 Firebase 项目，开启 Email/Password 登录和 Firestore，再替换这个文件。愿望单存在 `users/{uid}/wishlist/{appID}`。
4. 在 iOS 26.5 模拟器或真机上运行。

#### 后端

用 App 不需要自己跑后端。要改后端请看 [`backend/README.md`](backend/README.md)：本地刷新、本地接口、测试、用 Terraform 部署都在里面。
接口契约是 [`api/openapi.yaml`](api/openapi.yaml)。

## 目录结构

```
androidApp/              Android App（Gradle 模块 :androidApp）
└── src/main/java/io/github/johnwes7/steal/
    ├── config/          构建时注入的 key、后端地址
    ├── navigation/      路由、tab、每个 tab 的返回栈
    ├── platform/        Android 专属功能（预告片播放器、App 语言）
    ├── previews/        Compose 预览用的样例数据
    └── views/           页面、按使用页面分组的 components/、theme/
shared/                  Kotlin Multiplatform 模块（Gradle 模块 :shared）
├── schemas/             导出的 Room 表结构（写迁移要用）
└── src/commonMain/kotlin/io/github/johnwes7/steal/shared/
    ├── config/          日志分类
    ├── di/              AppContainer
    ├── models/          itad/、steam/、saleevents/、settings/、app/
    ├── services/        API 客户端、Repository、database/
    └── viewmodels/      每个页面一个
iosApp/                  iOS App（Xcode 工程、xcconfig、SwiftLint 配置）
└── steaL/
    ├── Config/          读取 Info.plist 的配置、Logger 分类
    ├── Models/          ITAD/、Steam/、AI/、App/、Settings/、Previews/
    ├── Services/        API 客户端、登录、愿望单、Keychain、通知
    ├── ViewModels/      每个页面一个
    └── Views/           页面，以及按使用页面分组的 Components/
backend/                 促销日历服务（Python、AWS Lambda、Terraform）
└── architecture/        后端架构图和说明（改 .drawio，再导出 .png）
api/                     openapi.yaml：后端的接口契约
firebase/                Firebase 重设密码邮件模板
icon/                    App 图标源文件（iOS 的 Icon Composer 文件、Android 自适应图标的生成脚本）
tools/
├── material-theme/      生成 Android 配色（复现 Material Theme Builder 的算法）
└── brand-font/          从中文字体里截出 App 用到的字
gradle/、gradlew         Gradle wrapper 与版本目录（Gradle 根就是仓库根）
```

## 已知限制

**Android**

- 还没有 AI 建议和账号。
- 部分手机会限制 App 在后台运行，降价和发售提醒可能推迟；设置页会显示有没有被限制，并能跳转到系统页面修改。
- 深色主题是调好的；浅色主题能用，但还没细调。
- ITAD API key 打包在 App 里。这个 key 免费；如果达到调用上限，计划让用户填自己的 key。

**iOS**

- 降价和发售提醒在 App 回到前台时检查，还没有后台刷新。
- 内置 LLM key 是从 `Info.plist` 读的，正式上架不安全，需要改成服务端代理。
- 还没用上共享的 Kotlin 模块。

**通用**

- 还没有上架 Google Play 和 App Store。
- 促销日期由 AI 从商店公告整理，可能有误；各商店的细节见 [`backend/README.md`](backend/README.md)。

## 数据来源与声明

- 价格和折扣数据来自 [IsThereAnyDeal](https://isthereanydeal.com)。
- 游戏详情、媒体和搜索来自 Steam 商店。
- 促销日期由 AI 从 Steam、Epic Games Store、itch.io、GOG 的官方公告里整理，可能有误；每个活动都附有来源链接。
- AI 建议（iOS）由语言模型生成，可能有误，不构成消费建议。

steaL 与 IsThereAnyDeal、Valve、Epic Games、itch.io、GOG 均无隶属关系。Steam 及其标志是 Valve Corporation 的商标。

## 许可证

steaL 是自由软件，按 [GNU Affero 通用公共许可证 3.0 或更新版本](LICENSE)（`AGPL-3.0-or-later`）发布。

另外，按 AGPL 第 7 条给了一项附加许可：只要完整源码仍按 AGPL 公开，就可以经 Apple App Store、Google Play
等应用商店分发构建，即使商店条款与 AGPL 冲突。具体条款见 [LICENSE-EXCEPTIONS.md](LICENSE-EXCEPTIONS.md)。
贡献的代码按同样的条款接受。以上中文说明仅供参考，以英文许可证原文为准。

仓库里有些文件来自第三方，保留它们自己的许可证：

| 文件 | 来源 | 许可证 |
| --- | --- | --- |
| `androidApp/src/main/res/font/roboto_bold.ttf` | [Roboto](https://fonts.google.com/specimen/Roboto) | SIL Open Font License 1.1 |
| `androidApp/src/main/res/font/noto_sans_sc_bold.otf` | [Noto Sans SC](https://fonts.google.com/noto/specimen/Noto+Sans+SC)（子集） | SIL Open Font License 1.1 |
| `androidApp/src/main/res/drawable/*_24px.xml` | [Material Symbols](https://github.com/google/material-design-icons) | Apache License 2.0 |
| `androidApp/.../navigation/` 下的 `NavigationState.kt`、`Navigator.kt`、`RememberNavKey.kt` | 改写自 [android/nav3-recipes](https://github.com/android/nav3-recipes) | Apache License 2.0 |
| `gradlew`、`gradlew.bat`、`gradle/wrapper/` | [Gradle](https://gradle.org) wrapper | Apache License 2.0 |

字体的许可证原文在 `androidApp/src/main/assets/licenses/`。Swift Package Manager、Gradle 和 uv 下载的库保留各自的许可证。

## 作者

**Yijiang Luo**，Monash University。[GitHub](https://github.com/JohnWes7)
