package io.github.johnwes7.steal.views.components.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.johnwes7.steal.R
import io.github.johnwes7.steal.views.theme.SteaLTheme

/**
 * 欢迎页里的一行功能介绍：左边图标，右边标题和一句说明。
 * One feature row on the welcome screen: an icon on the left, a title and one sentence of description on the right.
 *
 * 图标只是装饰，不朗读；整行合成一个朗读单元，标题和说明一起读。
 * The icon is decorative and not announced; the whole row is one accessibility node, reading the title and
 * description together.
 */
@Composable
fun OnboardingFeatureRow(
    @DrawableRes iconRes: Int,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 图标和标题第一行对齐：说明换几行都不影响
        // The icon lines up with the title's first line however many lines the description wraps to
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(32.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview
@Composable
private fun OnboardingFeatureRowPreview() {
    SteaLTheme(darkTheme = true) {
        OnboardingFeatureRow(
            iconRes = R.drawable.sell_24px,
            title = "Find deals",
            message = "Browse today's best Steam deals and free giveaways on the Games tab.",
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        )
    }
}
