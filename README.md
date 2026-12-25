<p align="center">
  <img src="iosApp/steaL/Assets.xcassets/AppIconImage.imageset/AppIconImage.png" width="120" alt="steaL app icon">
</p>

<h1 align="center">steaL</h1>

<p align="center">
  <b>English</b> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  An Android and iOS app for finding Steam deals, comparing prices across stores, and deciding whether to buy
  now or wait.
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

## About

steaL combines [IsThereAnyDeal](https://isthereanydeal.com) price data with the Steam Store API, so you can
see a game's current price in every store and its historical low in one place. A small backend adds a
calendar of upcoming store-wide sales.

The project started as a solo iOS app for Monash University's **FIT3178 iOS App Development** unit. After
the unit it became a long-term, cross-platform project, and **Android comes first**: it is the platform
being developed and released first.

This repository holds everything:

- **Android app** (`androidApp/`), written in Kotlin with Jetpack Compose and Material 3.
- **Shared Kotlin Multiplatform module** (`shared/`) with the API clients, data models and view models.
  The Android app uses it today; it also compiles for iOS, but the iOS app doesn't use it yet.
- **iOS app** (`iosApp/`), written in SwiftUI.
- **Backend** (`backend/`), a small Python service on AWS that serves the sale calendar.

## Features

| Feature | Android | iOS |
| --- | :---: | :---: |
| Deals, giveaways and Hot Deals | ✅ | ✅ |
| Game page with prices in every store and price history | ✅ | ✅ |
| Store sale calendar | ✅ | ✅ |
| Steam store search | ✅ | ✅ |
| Wishlist | ✅ On device, no account | ✅ Synced, needs an account |
| Price-drop and release alerts | ✅ | ✅ |
| AI purchase advice | — | ✅ |
| Optional account | — | ✅ |
| Store regions | 17 | 15 |

- **Deals and giveaways.** The Games tab shows today's best Steam deals and free giveaways with a
  countdown. Hot Deals is a paged grid that you can filter by genre.
- **Game page.** Screenshots and trailers, Steam details (description, developer, publisher, categories,
  platforms), current offers from Steam and every other store with the best one marked, the all-time /
  1-year / 3-month lows, review scores and players online from IsThereAnyDeal, and links between a demo
  and its full game.
- **Sale calendar.** The Sales tab lists current and upcoming store-wide sales on Steam, Epic Games Store,
  itch.io and GOG, grouped by month. Tap an event to open the store's own announcement.
- **Search** across the Steam store.
- **Wishlist.** Save games with the heart button and filter them by *On sale*, *Lowest* and *Upcoming*.
  - Android keeps the wishlist in a local database. No account is needed and nothing is uploaded.
    Pull down to refresh prices. steaL also checks about every 12 hours in the background and notifies
    you when a saved game drops in price or is released.
  - iOS syncs the wishlist through Firestore after you sign in, and sends local notifications when
    prices drop or games are released.
- **AI purchase advice (iOS).** Tap ✨ on a game page to get a **Buy / Wait / Skip** verdict, with reasons
  based on the current price, the historical low and the release status. Works with any OpenAI-compatible
  Chat Completions provider; your own API keys are stored in the **Keychain**.
- **Account (iOS).** Email sign-in, password reset and in-app account deletion. Browsing never requires an
  account.
- **Personalisation.**
  - Android: app language (English, Simplified Chinese, Traditional Chinese, Spanish, Brazilian Portuguese or
    Japanese, also used for Steam content), light / dark / system theme, three color palettes or dynamic color
    from your wallpaper (Android 12+), and frosted-glass top and navigation bars with adjustable blur.
  - iOS: Steam content in English or Simplified Chinese, and light / dark / system theme.
- **Onboarding and About** on both platforms. The About page lists data sources and acknowledgements.
- **Accessibility (iOS).** Dynamic Type layouts that adapt at accessibility sizes, VoiceOver labels and
  traits, plus TipKit hints.
- **Privacy.** No ads, no analytics, no tracking.

## Tech Stack

**Android and shared module**

| Area | Technology |
| --- | --- |
| UI | Jetpack Compose, Material 3 Expressive, [Haze](https://github.com/chrisbanes/haze) (frosted glass), Core Splashscreen |
| Navigation | Navigation 3, one back stack per tab |
| State | AndroidX multiplatform `ViewModel`, `StateFlow`, Kotlin coroutines |
| Local storage | Room 3 with the bundled SQLite driver (wishlist), Preferences DataStore (settings) |
| Networking | Ktor client with an HTTP cache, kotlinx.serialization |
| Media | Coil 3 (images), Media3 ExoPlayer with HLS (trailers) |
| Other | kotlinx-datetime, Kermit logging, R8 for release builds |
| Platforms | `shared` targets Android, `iosArm64` and `iosSimulatorArm64`; Android 7.0+ (minSdk 24), targetSdk 37 |

**iOS**

| Area | Technology |
| --- | --- |
| UI | SwiftUI (iOS 26, Liquid Glass), TipKit, AVKit |
| State | Observation (`@Observable`), Swift Concurrency (`async`/`await`, `async let`, task cancellation) |
| Local storage | SwiftData (settings and LLM providers), Keychain (API keys) |
| Cloud | Firebase Auth, Cloud Firestore (real-time wishlist with `snapshots` async sequence) |
| Networking | `URLSession` + `Codable`, no networking library |
| Tooling | SwiftLint, `os.Logger`, privacy manifest (`PrivacyInfo.xcprivacy`) |

**Backend**

| Area | Technology |
| --- | --- |
| Code | Python 3.12, uv, pytest |
| AWS (Hong Kong) | API Gateway HTTP API, Lambda (arm64), S3, EventBridge Scheduler, CloudWatch Logs |
| Infrastructure | Terraform |
| AI | DeepSeek reads sale dates from the stores' official announcements; code validates every result |
| Contract | OpenAPI 3.1 (`api/openapi.yaml`) |

**APIs:** [IsThereAnyDeal API](https://docs.isthereanydeal.com), Steam Store API, the steaL backend, and
(iOS) OpenAI-compatible Chat Completions.

## Architecture

Both apps use MVVM with the same layers and the same rules, so a screen on one platform can be compared
with the same screen on the other.

**Android**

```
androidApp/   Compose screens (one XxxView per screen) and components, Navigation 3 routes, theme,
              platform-only code (trailer player, app language)
shared/       Kotlin Multiplatform
  services/     Ktor API clients (ItadApi, SteamApi, SaleEventsApi), SettingsRepository (DataStore),
                WishlistRepository (Room)
  viewmodels/   One ViewModel per screen; each async section has its own sealed state
  models/       kotlinx.serialization DTOs and app models
  di/           AppContainer: a hand-written container that builds the services and ViewModel factories
```

**iOS**

```
Views       SwiftUI screens and components; read settings with @Query, own their ViewModel with @State
ViewModels  @MainActor @Observable state machines (one enum state per async section)
Services    Stateless API clients (SteamAPI, ITADAPI, LLMAPI, SaleEventsAPI) and observable services (Auth, Wishlist)
Models      Codable DTOs for ITAD / Steam / Chat Completions, SwiftData models, app view models
```

Some design decisions:

- **Independent loading sections.** Each section of a page loads independently, with its own state
  (`loading / loaded / notFound / failed`). A slow or failed price request doesn't block the rest of
  the game page.
- **"Not found" is not an error.** Services return `nil` (or an empty list) when there is no data and
  throw only when a request fails. A shared `LoadError` maps failures to four user-facing kinds.
- **Steam app ID lookup.** ITAD identifies games by its own UUIDs, which have to be mapped to Steam app
  IDs. When ITAD returns several candidate Steam app IDs, the app checks them against Steam and picks
  the one that is still for sale.
- **Single source of truth.** The wishlist lives in one place only: Room on Android, Firestore on iOS.
  ViewModels read it but don't keep a second copy.
- **Time-based display is computed, not stored (Android).** Countdowns and month sections are pure
  functions of "now" on the models, so they stay correct while a screen is open.
- **Trailers in the gallery.** Trailers play inside the paged gallery: Media3 ExoPlayer on Android, and on
  iOS a custom `AVPlayerLayer` player so the seek bar doesn't conflict with swiping between pages.
- **AI only copies dates.** In the backend, the model only extracts sale names and dates; time zones,
  IDs and validation are done in code, and a refresh that fails validation keeps the old data.

**Backend**

![Backend architecture: API Gateway, one Lambda per endpoint, S3, EventBridge Scheduler, the refresh Lambda, CloudFront for APK downloads, and the GitHub release workflow](backend/architecture/architecture.png)

The diagram, the numbered flows and the design decisions behind them are explained in
[`backend/architecture/`](backend/architecture/README.md).

## Getting Started

### Download (Android)

Download the APK from [GitHub Releases](https://github.com/JohnWes7/steaL/releases/latest). If GitHub is
slow or blocked, use the [mirror for mainland China](https://d3sc3e54fl401h.cloudfront.net/app-releases/steaL-latest.apk)
instead. Android 7.0 or later is required. Each Release page lists the APK's SHA-256 so you can check the
download. The app checks for updates when it starts and from Settings, so later versions are offered inside
the app. Google Play comes later; there is no iOS build to download.

### Build from source

You need an IsThereAnyDeal API key for deals and prices: get one at
[isthereanydeal.com/apps](https://isthereanydeal.com/apps/my/). Both apps build without it, but deals and
prices fail to load. The sale calendar uses the deployed steaL backend and needs no setup.

#### Android

**Requirements:** a recent Android Studio. Gradle downloads the JDK it needs (Temurin 25) on first build.

1. Clone the repository and open the **repository root** in Android Studio (not `androidApp/`).
2. Copy the secrets template and fill in `ITAD_API_KEY`:
   ```sh
   cp secrets.example.properties secrets.properties
   ```
3. Run the `androidApp` configuration, or build from the command line:
   ```sh
   ./gradlew :androidApp:installDebug      # build and install on a connected device or emulator
   ./gradlew :androidApp:assembleDebug     # just build the APK
   ```
   On Windows, use `.\gradlew.bat` instead of `./gradlew`.

**Release builds.** `./gradlew :androidApp:assembleRelease` builds with R8. To sign it, fill in the four
`RELEASE_*` entries in `secrets.properties` (keep the keystore outside the repository and back it up). If
any entry is missing, the release APK is left unsigned.

**Tests.**

```sh
./gradlew :shared:testAndroidHostTest           # shared unit tests on the JVM
./gradlew :shared:iosSimulatorArm64Test         # the same tests on the iOS simulator (macOS only)
./gradlew :shared:connectedAndroidDeviceTest    # Room database tests (needs a device or emulator)
```

#### iOS

**Requirements:** Xcode 26 with the iOS 26.5 SDK.

1. Open `iosApp/steaL.xcodeproj`.
2. Copy the secrets template and fill in your keys:
   ```sh
   cp iosApp/Secrets.example.xcconfig iosApp/Secrets.xcconfig
   ```
   | Key | Required | Where to get it |
   | --- | --- | --- |
   | `ITAD_API_KEY` | Yes, for deals and prices | [isthereanydeal.com/apps](https://isthereanydeal.com/apps/my/) |
   | `LLM_API_KEY`, `LLM_API_URL`, `LLM_MODEL` | Only for the built-in AI model | Any OpenAI-compatible provider (defaults to DeepSeek) |

   In an `.xcconfig` file, `//` starts a comment, so write URLs as `https:/$()/example.com`.
   You can also skip the built-in model and add your own provider in **Profile → AI** inside the app.
3. **Firebase (optional).** `iosApp/steaL/GoogleService-Info.plist` points to the author's Firebase project.
   To use your own, create a Firebase project with Email/Password Auth and Firestore, then replace the
   file. The wishlist is stored at `users/{uid}/wishlist/{appID}`.
4. Build and run on an iOS 26.5 simulator or device.

#### Backend

You don't need to run the backend to use the apps. To work on it, see [`backend/README.md`](backend/README.md)
(in Chinese): it covers running a refresh locally, the local API server, tests and deploying with
Terraform. The API contract is [`api/openapi.yaml`](api/openapi.yaml).

## Project Structure

```
androidApp/              Android app (Gradle module :androidApp)
└── src/main/java/io/github/johnwes7/steal/
    ├── config/          Build-time keys and the backend address
    ├── navigation/      Routes, tabs, per-tab back stacks
    ├── platform/        Android-only features (trailer player, app language)
    ├── previews/        Sample data for Compose previews
    └── views/           Screens, components/ grouped by the screen that uses them, theme/
shared/                  Kotlin Multiplatform module (Gradle module :shared)
├── schemas/             Exported Room database schemas (needed for migrations)
└── src/commonMain/kotlin/io/github/johnwes7/steal/shared/
    ├── config/          Logging categories
    ├── di/              AppContainer
    ├── models/          itad/, steam/, saleevents/, settings/, app/
    ├── services/        API clients, repositories, database/
    └── viewmodels/      One per screen
iosApp/                  iOS app (Xcode project, xcconfig files, SwiftLint config)
└── steaL/
    ├── Config/          Info.plist-backed configuration, Logger categories
    ├── Models/          ITAD/, Steam/, AI/, App/, Settings/, Previews/
    ├── Services/        API clients, Auth, Wishlist, Keychain, notifications
    ├── ViewModels/      One per screen
    └── Views/           Screens, plus Components/ grouped by the screen that uses them
backend/                 Sale calendar service (Python, AWS Lambda, Terraform)
└── architecture/        Backend architecture diagram and docs (edit the .drawio, then export the .png)
api/                     openapi.yaml, the backend's API contract
firebase/                Firebase password-reset email template
icon/                    App icon sources (Icon Composer for iOS, adaptive icon generator for Android)
tools/
├── material-theme/      Generates the Android color palettes (Material Theme Builder algorithm)
└── brand-font/          Subsets the Chinese brand font to the characters the app uses
gradle/, gradlew         Gradle wrapper and version catalog (the Gradle root is the repository root)
```

## Known Limitations

**Android**

- No AI advice or account yet.
- Some phones limit apps in the background, which can delay price-drop and release alerts. Settings shows
  whether steaL is limited and opens the system page to change it.
- The dark theme is the polished one; the light theme works but hasn't been fine-tuned.
- The ITAD API key ships inside the app. The key is free; if it hits its rate limit, the plan is to let
  users add their own key.

**iOS**

- Price-drop and release alerts are checked when the app returns to the foreground. There is no
  background refresh yet.
- The built-in LLM key is read from `Info.plist`, which is not secure for a shipped app. A
  production version would need a server-side proxy.
- Doesn't use the shared Kotlin module yet.

**General**

- Not published on Google Play or the App Store yet.
- Sale dates come from the stores' announcements through AI and can be wrong; see
  [`backend/README.md`](backend/README.md) for the details per store.

## Data Sources & Attribution

- Price and deal data from [IsThereAnyDeal](https://isthereanydeal.com).
- Game details, media and search from the Steam Store.
- Sale dates are gathered by AI from the official announcements of Steam, Epic Games Store, itch.io and
  GOG. They may be wrong; each event links to its source.
- AI advice (iOS) is generated by a language model. It may be wrong and is not financial advice.

steaL is not affiliated with IsThereAnyDeal, Valve, Epic Games, itch.io or GOG. Steam and the Steam logo
are trademarks of Valve Corporation.

## License

steaL is free software, licensed under the [GNU Affero General Public License v3.0 or later](LICENSE)
(`AGPL-3.0-or-later`).

As an additional permission under section 7 of the AGPL, you may distribute builds through app stores
such as the Apple App Store and Google Play, even where a store's terms would otherwise conflict with
the AGPL, as long as the complete source stays publicly available under the AGPL. See
[LICENSE-EXCEPTIONS.md](LICENSE-EXCEPTIONS.md) for the exact terms. Contributions are accepted under
the same terms.

Some files in this repository come from third parties and keep their own licenses:

| Files | Source | License |
| --- | --- | --- |
| `androidApp/src/main/res/font/roboto_bold.ttf` | [Roboto](https://fonts.google.com/specimen/Roboto) | SIL Open Font License 1.1 |
| `androidApp/src/main/res/font/noto_sans_sc_bold.otf` | [Noto Sans SC](https://fonts.google.com/noto/specimen/Noto+Sans+SC) (subset) | SIL Open Font License 1.1 |
| `androidApp/src/main/res/drawable/*_24px.xml` | [Material Symbols](https://github.com/google/material-design-icons) | Apache License 2.0 |
| `NavigationState.kt`, `Navigator.kt`, `RememberNavKey.kt` in `androidApp/.../navigation/` | Adapted from [android/nav3-recipes](https://github.com/android/nav3-recipes) | Apache License 2.0 |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/` | [Gradle](https://gradle.org) wrapper | Apache License 2.0 |

The font license texts are in `androidApp/src/main/assets/licenses/`. Libraries downloaded by Swift
Package Manager, Gradle and uv keep their own licenses.

## Author

**Yijiang Luo**, Monash University. [GitHub](https://github.com/JohnWes7)
