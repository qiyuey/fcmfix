package com.kooritea.fcmfix.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.utils.springAnimateToPage

internal object PageDesign {
    val horizontalMargin = 12.dp
    val maximumContentWidth = 800.dp
    val sectionGap = 12.dp
    val cardPadding = 16.dp
    val relatedGap = 8.dp
    val minimumTouchHeight = 48.dp
}

@Composable
internal fun pageHorizontalMargin(): Dp {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val safe = maxOf(insets.calculateLeftPadding(direction), insets.calculateRightPadding(direction))
    return maxOf(PageDesign.horizontalMargin, (width - PageDesign.maximumContentWidth) / 2, safe)
}

@Composable
internal fun PageSectionTitle(text: String, modifier: Modifier = Modifier, insidePage: Boolean = false) {
    SmallTitle(
        text = text,
        modifier = modifier,
        insideMargin = PaddingValues(
            horizontal = PageDesign.cardPadding + if (insidePage) 0.dp else pageHorizontalMargin(),
            vertical = PageDesign.relatedGap,
        ),
    )
}

internal class LiquidPagerNavigation(
    private val currentPage: () -> Int,
    private val pageCount: () -> Int,
    private val animatePage: suspend (Int) -> Unit,
    private val scope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(currentPage())
        private set
    var isNavigating by mutableStateOf(false)
        private set
    private var navigationJob: Job? = null

    fun animateToPage(target: Int) {
        if (target !in 0 until pageCount() || target == selectedPage) return
        val previous = navigationJob
        selectedPage = target
        isNavigating = true
        val next = scope.launch(start = CoroutineStart.LAZY) {
            val ownJob = coroutineContext.job
            try {
                animatePage(target)
            } finally {
                if (navigationJob == ownJob) {
                    isNavigating = false
                    selectedPage = currentPage()
                }
            }
        }
        navigationJob = next
        previous?.cancel()
        next.start()
    }

    fun syncPage() {
        if (!isNavigating) selectedPage = currentPage()
    }
}

@Composable
internal fun rememberLiquidPagerNavigation(pager: PagerState): LiquidPagerNavigation {
    val scope = rememberCoroutineScope()
    val navigation = remember(pager, scope) {
        LiquidPagerNavigation(
            currentPage = { pager.currentPage },
            pageCount = { pager.pageCount },
            animatePage = { pager.springAnimateToPage(it) },
            scope = scope,
        )
    }
    LaunchedEffect(pager.currentPage, navigation.isNavigating) { navigation.syncPage() }
    return navigation
}
