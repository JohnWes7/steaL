package io.github.johnwes7.steal.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.views.components.onboarding.OnboardingFeatureRow
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 欢迎页上 App 图标的边长。
 * The side length of the app icon on the welcome screen.
 */
private val APP_ICON_SIZE = 80.dp

/**
 * 欢迎页左右的留白。
 * The welcome screen's side margins.
 */
private val ONBOARDING_SIDE_MARGIN = 32.dp

/**
 * 第一次打开 App 时的欢迎页：App 图标、标题、几行功能介绍和一个 Continue 按钮。
 * The welcome screen on first launch: the app icon, a title, a few feature rows and a Continue button.
 *
 * 只读不操作，唯一的操作是 [onContinue]；页面自己不记是否看过，由显示它的地方决定点了之后做什么。
 * It is read-only apart from [onContinue]; the screen doesn't record whether it was seen, so whoever shows it
 * decides what Continue does.
 */
@Composable
fun OnboardingView(onContinue: () -> Unit, modifier: Modifier = Modifier) {
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier,
        // 按钮固定在底部，大字号时内容滚动、按钮不跑
        // The button stays pinned at the bottom; at large font sizes the content scrolls instead
        bottomBar = { ContinueBar(onContinue = onContinue) },
    ) { contentPadding ->
        // 边距加在滚动外面：没有半透明的栏，内容不用滚到按钮和状态栏后面
        // Padding goes outside the scroll: with no translucent bars, content needn't scroll behind the button or
        // the status bar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = ONBOARDING_SIDE_MARGIN)
                .padding(top = 56.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            OnboardingHeader()
            OnboardingFeatures()
        }
    }
}

// MARK: - 头部 / Header

/**
 * App 图标和欢迎标题。
 * The app icon and the welcome title.
 */
@Composable
private fun OnboardingHeader() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon()
        Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 用自适应图标的背景层和前景层拼出的 App 图标，裁成圆形。
 * The app icon assembled from the adaptive icon's background and foreground layers, clipped to a circle.
 *
 * 自适应图标 108dp 的画布只有中间 72dp 会露出来，所以两层放大 1.5 倍、居中裁掉外圈，和桌面上看到的一样。
 * Only the middle 72dp of an adaptive icon's 108dp canvas is ever visible, so both layers are scaled up 1.5 times
 * and the outer ring is clipped away, matching what the launcher shows.
 */
@Composable
private fun AppIcon() {
    val layerSize = APP_ICON_SIZE * 1.5f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(APP_ICON_SIZE)
            .clip(CircleShape),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.requiredSize(layerSize),
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(layerSize),
        )
    }
}

// MARK: - 功能 / Features

/**
 * 几行功能介绍，顺序与第一次使用时碰到它们的顺序一致。
 * The feature rows, in the order people meet them on first use.
 */
@Composable
private fun OnboardingFeatures() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        OnboardingFeatureRow(
            iconRes = R.drawable.sell_24px,
            title = stringResource(R.string.onboarding_deals_title),
            message = stringResource(R.string.onboarding_deals_message),
        )
        OnboardingFeatureRow(
            iconRes = R.drawable.trending_down_24px,
            title = stringResource(R.string.onboarding_prices_title),
            message = stringResource(R.string.onboarding_prices_message),
        )
        OnboardingFeatureRow(
            iconRes = R.drawable.favorite_24px,
            title = stringResource(R.string.onboarding_wishlist_title),
            message = stringResource(R.string.onboarding_wishlist_message),
        )
    }
}

// MARK: - 按钮 / Button

/**
 * 底部的 Continue 按钮，垫开系统导航栏。
 * The Continue button at the bottom, clear of the system navigation bar.
 */
@Composable
private fun ContinueBar(onContinue: () -> Unit) {
    val buttonHeight = ButtonDefaults.MediumContainerHeight
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = ONBOARDING_SIDE_MARGIN, vertical = 16.dp),
    ) {
        Button(
            onClick = onContinue,
            contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = buttonHeight),
        ) {
            Text(
                text = stringResource(R.string.onboarding_continue),
                style = ButtonDefaults.textStyleFor(buttonHeight),
            )
        }
    }
}

// MARK: - 预览 / Previews

@Preview
@Composable
private fun OnboardingViewPreview() {
    SteaLTheme(darkTheme = true) {
        OnboardingView(onContinue = {})
    }
}
