package io.github.johnwes7.steal.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.Scene

// MARK: - 选动画 / Choosing a transition

/**
 * 前进时的动画：切 tab 淡入淡出，推入页面往左滑 [slideDistance] 像素。
 * The forward transition: a fade when switching tabs, a slide to the left by [slideDistance] pixels when pushing.
 */
fun AnimatedContentTransitionScope<Scene<NavKey>>.forwardTransition(slideDistance: Int): ContentTransform {
    val isTabSwitch = isTabSwitch(from = initialState, to = targetState)
    return if (isTabSwitch) tabTransition() else pushTransition(slideDistance)
}

/**
 * 返回时的动画：回到别的 tab 淡入淡出，弹出页面往右滑 [slideDistance] 像素。
 * The back transition: a fade when returning to another tab, a slide to the right by [slideDistance] pixels when
 * popping.
 */
fun AnimatedContentTransitionScope<Scene<NavKey>>.backTransition(slideDistance: Int): ContentTransform {
    val isTabSwitch = isTabSwitch(from = initialState, to = targetState)
    return if (isTabSwitch) tabTransition() else popTransition(slideDistance)
}

// MARK: - 判断是不是切 tab / Detecting a tab switch

/**
 * tab 根页面的标记，在它的 `NavEntry` 的 `metadata` 里设为 `true`。
 * The marker for a tab's root screen, set to `true` in the `metadata` of its `NavEntry`.
 *
 * 每个 tab 的根页面都要带：漏了的 tab 会被当成起始 tab 里的页面，切过去时变成滑动。
 * Every tab's root screen needs it: a tab without it counts as a page inside the start tab, so switching to it slides.
 */
object TabRootKey : NavMetadataKey<Boolean>

private fun isTabSwitch(from: Scene<NavKey>, to: Scene<NavKey>): Boolean {
    val fromTabRoot = tabRootOf(from)
    val toTabRoot = tabRootOf(to)
    return fromTabRoot.contentKey != toTabRoot.contentKey
}

/**
 * 返回 [scene] 所在 tab 的根页面：从栈顶往下第一个带标记的页面。
 * Returns the root screen of the tab [scene] is in: the first marked page from the top of the stack.
 */
private fun tabRootOf(scene: Scene<NavKey>): NavEntry<NavKey> {
    val stack = scene.previousEntries + scene.entries
    return stack.last { entry -> entry.metadata[TabRootKey] == true }
}

// MARK: - 动画本身 / The transitions

/**
 * 推入和弹出页面时滑动的距离。
 * How far pages slide when pushed or popped.
 */
val PageSlideDistance: Dp = 30.dp

// 旧页淡出完，新页才开始淡入，两页的文字不会叠在一起；滑动贯穿全程。
// The new page starts fading in only after the old one is gone, so their text never overlaps; slides run throughout.
private const val FADE_OUT_MILLIS = 105
private const val FADE_IN_MILLIS = 195
private const val SLIDE_MILLIS = FADE_OUT_MILLIS + FADE_IN_MILLIS

private val pageFadeOut = fadeOut(animationSpec = tween(durationMillis = FADE_OUT_MILLIS))
private val pageFadeIn = fadeIn(
    animationSpec = tween(durationMillis = FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS),
)

private fun pushTransition(slideDistance: Int): ContentTransform {
    val slideIn = slideInHorizontally(
        animationSpec = tween(durationMillis = SLIDE_MILLIS),
        initialOffsetX = { _ -> slideDistance },
    )
    val slideOut = slideOutHorizontally(
        animationSpec = tween(durationMillis = SLIDE_MILLIS),
        targetOffsetX = { _ -> -slideDistance },
    )
    val enter = slideIn + pageFadeIn
    val exit = slideOut + pageFadeOut
    return enter togetherWith exit
}

private fun popTransition(slideDistance: Int): ContentTransform {
    val slideIn = slideInHorizontally(
        animationSpec = tween(durationMillis = SLIDE_MILLIS),
        initialOffsetX = { _ -> -slideDistance },
    )
    val slideOut = slideOutHorizontally(
        animationSpec = tween(durationMillis = SLIDE_MILLIS),
        targetOffsetX = { _ -> slideDistance },
    )
    val enter = slideIn + pageFadeIn
    val exit = slideOut + pageFadeOut
    return enter togetherWith exit
}

private fun tabTransition(): ContentTransform = pageFadeIn togetherWith pageFadeOut
