package io.github.johnwes7.steal.views.components.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 用自适应图标的背景层和前景层拼出的 App 图标，裁成边长 [size] 的圆角方形（主题的 `largeIncreased` 圆角）。
 * The app icon assembled from the adaptive icon's background and foreground layers, clipped to a rounded square of
 * [size] (the theme's `largeIncreased` corners).
 *
 * 自适应图标 108dp 的画布只有中间 72dp 会露出来，所以两层放大 1.5 倍、居中裁掉外圈，和桌面上看到的一样。
 * Only the middle 72dp of an adaptive icon's 108dp canvas is ever visible, so both layers are scaled up 1.5 times
 * and the outer ring is clipped away, matching what the launcher shows.
 */
@Composable
fun AppIconImage(size: Dp, modifier: Modifier = Modifier) {
    val layerSize = size * 1.5f
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(MaterialTheme.shapes.largeIncreased),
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

@Preview
@Composable
private fun AppIconImagePreview() {
    SteaLTheme(darkTheme = true) {
        AppIconImage(size = 80.dp)
    }
}
