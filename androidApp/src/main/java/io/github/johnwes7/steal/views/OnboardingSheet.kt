package io.github.johnwes7.steal.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch

/**
 * 欢迎页上 App 图标的边长。
 * The side length of the app icon on the welcome sheet.
 */
private val APP_ICON_SIZE = 80.dp

/**
 * 欢迎页左右的留白。
 * The welcome sheet's side margins.
 */
private val ONBOARDING_SIDE_MARGIN = 32.dp

/**
 * 欢迎页：App 图标、标题、几行功能介绍和一个 Continue 按钮，从底部弹出、一打开就是全高。
 * The welcome sheet: the app icon, a title, a few feature rows and a Continue button, rising from the bottom at
 * full height.
 *
 * 第一次启动和从设置再看一遍都用它。点 Continue、下拉、点遮罩、按返回都会收起 sheet，收起后调 [onDismiss]；
 * sheet 自己不记是否看过，由显示它的地方在 [onDismiss] 里决定（记下看过，或只是关掉）。
 * Used on first launch and when viewed again from settings. Continue, dragging down, tapping the scrim and Back
 * all hide the sheet and then call [onDismiss]; the sheet doesn't record whether it was seen, so whoever shows it
 * decides in [onDismiss] (record it as seen, or just close it).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingSheet(onDismiss: () -> Unit) {
    // 内容比半屏高，跳过半展开，一打开就是全高
    // The content is taller than half the screen, so it skips the half-expanded state and opens at full height
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        OnboardingSheetContent(
            onContinue = {
                // 先播完收起动画再通知：调用方收到后会把 sheet 移出组合
                // Finish the hide animation before notifying: the caller removes the sheet from composition
                val hideJob = scope.launch { sheetState.hide() }
                hideJob.invokeOnCompletion { _ -> onDismiss() }
            },
        )
    }
}

/**
 * sheet 里的内容：上面可滚动的介绍，下面固定的 Continue。
 * The sheet's content: the scrollable introduction above, and the pinned Continue button below.
 */
@Composable
private fun OnboardingSheetContent(onContinue: () -> Unit) {
    val scrollState = rememberScrollState()

    Column(modifier = Modifier.fillMaxWidth()) {
        // 介绍只占剩下的高度，大字号或横屏放不下时自己滚动，按钮不被挤走
        // The introduction takes only the remaining height and scrolls when it doesn't fit (large fonts,
        // landscape), so the button isn't pushed away
        Column(
            modifier = Modifier
                .weight(weight = 1f, fill = false)
                .verticalScroll(scrollState)
                .padding(horizontal = ONBOARDING_SIDE_MARGIN)
                .padding(top = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            OnboardingHeader()
            OnboardingFeatures()
        }
        ContinueButton(onContinue = onContinue)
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
 * 底部全宽的 Continue 按钮；系统导航栏由 sheet 自己让开。
 * The full-width Continue button at the bottom; the sheet itself keeps clear of the system navigation bar.
 */
@Composable
private fun ContinueButton(onContinue: () -> Unit) {
    val buttonHeight = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onContinue,
        contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ONBOARDING_SIDE_MARGIN, vertical = 16.dp)
            .heightIn(min = buttonHeight),
    ) {
        Text(
            text = stringResource(R.string.onboarding_continue),
            style = ButtonDefaults.textStyleFor(buttonHeight),
        )
    }
}

// MARK: - 预览 / Previews

/**
 * 只预览 sheet 里的内容：`ModalBottomSheet` 画在单独的窗口里，预览显示不出来。
 * Previews only the sheet's content: `ModalBottomSheet` draws in a separate window that previews can't show.
 */
@Preview(heightDp = 760)
@Composable
private fun OnboardingSheetContentPreview() {
    SteaLTheme(darkTheme = true) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            OnboardingSheetContent(onContinue = {})
        }
    }
}
