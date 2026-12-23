//
//  SettingEnum.swift
//  steaL
//
//  Created by yijiang on 2026/8/28.
//

import Combine
import Foundation
import SwiftUI

// MARK: - 枚举 / Enums

/// 界面外观偏好：跟随系统、浅色或深色。
/// The app's appearance preference: follow the system, light or dark.
enum AppTheme: String, Codable, CaseIterable, Identifiable {
    case system
    case light
    case dark

    /// 列表用的标识，就是 raw value。
    /// The identity for lists, which is the raw value.
    var id: String { rawValue }

    /// 设置页上显示的名字。
    /// The name shown on the settings page.
    var displayName: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }

    /// 交给 `.preferredColorScheme` 的值；`nil` 表示跟随系统。
    /// The value for `.preferredColorScheme`; `nil` follows the system.
    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

/// 购物区域，决定请求参数，从而决定返回的价格和货币。
/// The store region the user shops in, which drives the request parameters and so the prices and currency returned.
///
/// Steam 和第三方商店都按区定价。
/// Steam and third-party shops both price by region.
///
/// 只加 ITAD 有当地价格的地区：别的国家代码 ITAD 也接受，但返回的是美国等其他地区的价格。
/// Add only regions ITAD has local prices for: it accepts other country codes too, but answers with another region's
/// prices, such as the US ones.
enum AppRegion: String, Codable, CaseIterable, Identifiable {
    case australia
    case china
    case unitedStates
    case unitedKingdom
    case japan
    case korea
    case europe
    case canada
    case brazil
    case india
    case indonesia
    case newZealand
    case philippines
    case poland
    case taiwan

    /// 列表用的标识，就是 raw value。
    /// The identity for lists, which is the raw value.
    var id: String { rawValue }

    /// 设置页上显示的名字。
    /// The name shown on the settings page.
    var displayName: String {
        switch self {
        case .australia: return "Australia"
        case .china: return "China"
        case .unitedStates: return "United States"
        case .unitedKingdom: return "United Kingdom"
        case .japan: return "Japan"
        case .korea: return "Korea"
        case .europe: return "Europe"
        case .canada: return "Canada"
        case .brazil: return "Brazil"
        case .india: return "India"
        case .indonesia: return "Indonesia"
        case .newZealand: return "New Zealand"
        case .philippines: return "Philippines"
        case .poland: return "Poland"
        case .taiwan: return "Taiwan"
        }
    }

    /// 拼 Steam / ITAD 请求时用的国家或地区代码。
    /// The country code used when building Steam and ITAD requests.
    var apiRegionCode: String {
        switch self {
        case .australia: return "AU"
        case .china: return "CN"
        case .unitedStates: return "US"
        case .unitedKingdom: return "GB"
        case .japan: return "JP"
        case .korea: return "KR"
        // EU 不是国家代码（ITAD 返回 400，Steam 退回美元），用法国代表欧元区；不用德国，Steam 德国区会少一些游戏。
        // EU is not a country code (ITAD answers 400, Steam falls back to US dollars), so France stands in for the
        // eurozone; not Germany, whose Steam store lacks some games.
        case .europe: return "FR"
        case .canada: return "CA"
        case .brazil: return "BR"
        case .india: return "IN"
        case .indonesia: return "ID"
        case .newZealand: return "NZ"
        case .philippines: return "PH"
        case .poland: return "PL"
        case .taiwan: return "TW"
        }
    }
}

/// Steam 内容和 AI 回答用的语言偏好。
/// The language preference for Steam content and AI answers.
///
/// raw value 只是存进设置的名字，不是 Steam 的代码；请求 Steam 用 `apiCode`（如 `"schinese"`）。
/// The raw value is only the name stored in the settings, not Steam's code; Steam requests use `apiCode`
/// (such as `"schinese"`).
enum AppLanguage: String, Codable, CaseIterable, Identifiable {
    case english
    case simplifiedChinese

    /// 列表用的标识，就是 raw value。
    /// The identity for lists, which is the raw value.
    var id: String { rawValue }

    /// 请求里用的 Steam 语言代码。
    /// The Steam language code used in API requests.
    var apiCode: String {
        switch self {
        case .english: return "english"
        case .simplifiedChinese: return "schinese"
        }
    }

    /// 设置页上显示的名字，用这种语言自己的写法。
    /// The name shown on the settings page, written in the language itself.
    var displayName: String {
        switch self {
        case .english: return "English"
        case .simplifiedChinese: return "简体中文"
        }
    }

    /// 语言的英文名，告诉 AI 用什么语言回答。
    /// The language's English name, telling the model which language to reply in.
    var englishName: String {
        switch self {
        case .english: return "English"
        case .simplifiedChinese: return "Simplified Chinese"
        }
    }
}
