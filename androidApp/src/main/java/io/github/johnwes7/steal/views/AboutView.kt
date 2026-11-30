package io.github.johnwes7.steal.views

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.views.components.settings.SettingsIcon
import io.github.johnwes7.steal.views.components.settings.SettingsSectionHeader
import io.github.johnwes7.steal.views.components.settings.settingsItemColors
import io.github.johnwes7.steal.views.components.shared.AppIconImage
import io.github.johnwes7.steal.views.components.shared.PageBackButton
import io.github.johnwes7.steal.views.components.shared.PageScaffold
import io.github.johnwes7.steal.views.components.shared.PageTopBarStyle
import io.github.johnwes7.steal.views.theme.SteaLTheme

// MARK: - 网址 / Addresses

private const val ITAD_URL = "https://isthereanydeal.com"
private const val STEAM_STORE_URL = "https://store.steampowered.com"
private const val ROBOTO_URL = "https://fonts.google.com/specimen/Roboto"
private const val NOTO_SANS_SC_URL = "https://fonts.google.com/noto/specimen/Noto+Sans+SC"
private const val MATERIAL_SYMBOLS_URL = "https://github.com/google/material-design-icons"
private const val HAZE_URL = "https://github.com/chrisbanes/haze"
private const val NAV3_RECIPES_URL = "https://github.com/android/nav3-recipes"
private const val DEVELOPER_EMAIL = "yluo0117@student.monash.edu"

// MARK: - 页面 / Screen

/**
 * 关于页：数据来源、隐私、致谢、开发者与商标声明。
 * The About screen: data sources, privacy, acknowledgements, developer and trademark notices.
 *
 * 从 Settings 根页面推入，[onBack] 回到上一页。全是静态内容；外链交给系统打开，没有 App 能打开时只记日志。
 * Pushed from the Settings root screen; [onBack] returns to it. Everything is static; links are handed to the system,
 * and when no app can open one it is only logged.
 */
@Composable
fun AboutView(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val listState = rememberLazyListState()
    PageScaffold(
        header = { Text(text = stringResource(R.string.about_title)) },
        scrollState = listState,
        modifier = modifier,
        navigationIcon = { PageBackButton(onClick = onBack) },
        topBarStyle = PageTopBarStyle.Collapsing,
    ) { contentPadding ->
        AboutContent(
            listState = listState,
            contentPadding = contentPadding,
            onOpenLink = { url -> openLink(uriHandler = uriHandler, url = url) },
        )
    }
}

/**
 * 交给系统打开 [url]（网页进浏览器，`mailto:` 进邮件 App）；没有 App 能打开时只记日志。
 * Hands [url] to the system (web pages open in the browser, `mailto:` in an email app); only logs when no app can
 * open it.
 */
private fun openLink(uriHandler: UriHandler, url: String) {
    try {
        uriHandler.openUri(url)
    } catch (error: IllegalArgumentException) {
        AppLog.settings.e(error) { "打不开链接 / Can't open the link: $url" }
    }
}

// MARK: - 内容 / Content

/**
 * 关于页的列表：头部和四组卡片，点外链行调 [onOpenLink]。
 * The About list: the header and four groups of cards; tapping a link row calls [onOpenLink].
 */
@Composable
fun AboutContent(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding + PaddingValues(top = 8.dp, bottom = 24.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item { AboutHeader() }
        item { DataSourcesSection(onOpenLink = onOpenLink) }
        item { PrivacySection() }
        item { AcknowledgementsSection(onOpenLink = onOpenLink) }
        item { DeveloperSection(onOpenLink = onOpenLink) }
    }
}

// MARK: - 头部 / Header

/**
 * App 图标、名字与一句介绍。
 * The app icon, name and a one-line description.
 */
@Composable
private fun AboutHeader() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 16.dp),
    ) {
        AppIconImage(size = 80.dp)
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// MARK: - 分组 / Sections

/**
 * 价格、游戏信息与促销日期从哪里来；页脚是 ITAD 署名和不隶属声明。
 * Where prices, game details and sale dates come from; the footer credits ITAD and disclaims any affiliation.
 *
 * ITAD 条款要求注明数据来源、且不能暗示有关联，Steam 条款同样不许暗示与 Valve 有关联。
 * ITAD's terms ask for a credit without implying affiliation, and Steam's terms forbid implying a relationship with
 * Valve.
 */
@Composable
private fun DataSourcesSection(onOpenLink: (String) -> Unit) {
    AboutSection(
        title = stringResource(R.string.about_section_data_sources),
        footer = stringResource(R.string.about_data_sources_footer),
    ) {
        AboutLinkItem(
            title = stringResource(R.string.about_itad),
            summary = stringResource(R.string.about_itad_summary),
            iconRes = R.drawable.sell_24px,
            index = 0,
            count = 3,
            onClick = { onOpenLink(ITAD_URL) },
        )
        AboutLinkItem(
            title = stringResource(R.string.about_steam),
            summary = stringResource(R.string.about_steam_summary),
            iconRes = R.drawable.sports_esports_24px,
            index = 1,
            count = 3,
            onClick = { onOpenLink(STEAM_STORE_URL) },
        )
        // 来源有四家商店，没有单一链接；每条活动在 Sales 页里能点开自己的出处
        // Four stores are behind it with no single link; each event opens its own source on the Sales page
        AboutInfoItem(
            title = stringResource(R.string.about_store_sales),
            summary = stringResource(R.string.about_store_sales_summary),
            iconRes = R.drawable.calendar_month_24px,
            index = 2,
            count = 3,
        )
    }
}

/**
 * 不做广告、统计和追踪，设置与愿望单不上传。
 * No ads, analytics or tracking, and settings and the wishlist are never uploaded.
 */
@Composable
private fun PrivacySection() {
    AboutSection(title = stringResource(R.string.about_section_privacy), footer = null) {
        AboutInfoItem(
            title = stringResource(R.string.about_no_tracking),
            summary = stringResource(R.string.about_no_tracking_summary),
            iconRes = R.drawable.back_hand_24px,
            index = 0,
            count = 1,
        )
    }
}

/**
 * 打包进 App 的第三方字体、图标和代码，每行写许可证、点开是项目主页。
 * The third-party fonts, icons and code built into the app, each row naming its license and opening the project page.
 */
@Composable
private fun AcknowledgementsSection(onOpenLink: (String) -> Unit) {
    val ofl = stringResource(R.string.about_license_ofl)
    val apache = stringResource(R.string.about_license_apache)
    AboutSection(
        title = stringResource(R.string.about_section_acknowledgements),
        footer = stringResource(R.string.about_acknowledgements_footer),
    ) {
        AboutLinkItem(
            title = stringResource(R.string.about_roboto),
            summary = ofl,
            iconRes = R.drawable.package_2_24px,
            index = 0,
            count = 5,
            onClick = { onOpenLink(ROBOTO_URL) },
        )
        AboutLinkItem(
            title = stringResource(R.string.about_noto_sans_sc),
            summary = ofl,
            iconRes = R.drawable.package_2_24px,
            index = 1,
            count = 5,
            onClick = { onOpenLink(NOTO_SANS_SC_URL) },
        )
        AboutLinkItem(
            title = stringResource(R.string.about_material_symbols),
            summary = apache,
            iconRes = R.drawable.package_2_24px,
            index = 2,
            count = 5,
            onClick = { onOpenLink(MATERIAL_SYMBOLS_URL) },
        )
        AboutLinkItem(
            title = stringResource(R.string.about_haze),
            summary = apache,
            iconRes = R.drawable.package_2_24px,
            index = 3,
            count = 5,
            onClick = { onOpenLink(HAZE_URL) },
        )
        AboutLinkItem(
            title = stringResource(R.string.about_nav3_recipes),
            summary = apache,
            iconRes = R.drawable.package_2_24px,
            index = 4,
            count = 5,
            onClick = { onOpenLink(NAV3_RECIPES_URL) },
        )
    }
}

/**
 * 开发者、课程和联系邮箱；页脚是商标声明。
 * The developer, the course and the contact email; the footer is the trademark notice.
 */
@Composable
private fun DeveloperSection(onOpenLink: (String) -> Unit) {
    AboutSection(
        title = stringResource(R.string.about_section_developer),
        footer = stringResource(R.string.about_developer_footer),
    ) {
        AboutInfoItem(
            title = stringResource(R.string.about_developer),
            summary = stringResource(R.string.about_developer_name),
            iconRes = R.drawable.person_24px,
            index = 0,
            count = 3,
        )
        AboutInfoItem(
            title = stringResource(R.string.about_course),
            summary = stringResource(R.string.about_course_name),
            iconRes = R.drawable.school_24px,
            index = 1,
            count = 3,
        )
        // 打开邮件 App 写信，离开了 App，所以也用外链行
        // Opens an email app to write a message, which leaves the app, so it uses a link row too
        AboutLinkItem(
            title = stringResource(R.string.about_contact),
            summary = DEVELOPER_EMAIL,
            iconRes = R.drawable.mail_24px,
            index = 2,
            count = 3,
            onClick = { onOpenLink("mailto:$DEVELOPER_EMAIL") },
        )
    }
}

// MARK: - 组件 / Building blocks

/**
 * 一组卡片：小标题、一列分段卡片，[footer] 不为 `null` 时卡片下面再加一段说明。
 * One group of cards: a heading, a column of segmented cards, and an explanation under them when [footer] isn't
 * `null`.
 */
@Composable
private fun AboutSection(
    title: String,
    footer: String?,
    cards: @Composable ColumnScope.() -> Unit,
) {
    SettingsSectionHeader(title = title)
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = cards,
    )
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
    }
}

/**
 * 打开外部网页或邮件的一行，右边的箭头表示会离开 App。
 * A row that opens a web page or an email app outside steaL; the arrow on the right says it leaves the app.
 */
@Composable
private fun AboutLinkItem(
    title: String,
    summary: String,
    @DrawableRes iconRes: Int,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = settingsItemColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { SettingsIcon(painter = painterResource(iconRes)) },
        trailingContent = {
            Icon(painter = painterResource(R.drawable.open_in_new_24px), contentDescription = null)
        },
        supportingContent = { Text(text = summary) },
    ) {
        Text(text = title)
    }
}

/**
 * 只显示信息、不能点的一行。
 * A row that only shows information and can't be tapped.
 */
@Composable
private fun AboutInfoItem(
    title: String,
    summary: String,
    @DrawableRes iconRes: Int,
    index: Int,
    count: Int,
) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = settingsItemColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { SettingsIcon(painter = painterResource(iconRes)) },
        supportingContent = { Text(text = summary) },
    ) {
        Text(text = title)
    }
}

@Preview(heightDp = 1600)
@Composable
private fun AboutViewPreview() {
    SteaLTheme(darkTheme = true) {
        AboutView(onBack = {})
    }
}
