package com.kooritea.fcmfix.ui

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import com.kooritea.fcmfix.ui.liquid.FloatingTabFallback
import com.kooritea.fcmfix.ui.liquid.IosLiquidGlassNavigationBar
import com.kooritea.fcmfix.ui.liquid.navigationBottomPadding
import com.kooritea.fcmfix.ui.liquid.navigationTabHeight
import com.kooritea.fcmfix.ui.liquid.navigationTabWidth
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun FloatingFcmNavigation(
    selected: Int,
    onSelect: (Int) -> Unit,
    appsIcon: ImageVector,
    settingsIcon: ImageVector,
    uiStyle: UiStyle,
    canGlass: Boolean,
    content: @Composable (Modifier) -> Unit,
) {
    if (canGlass && Build.VERSION.SDK_INT >= 33) {
        GlassNavigationApi33.Layout(selected, onSelect, appsIcon, settingsIcon, uiStyle, content)
    } else {
        Box(Modifier.fillMaxSize()) {
            content(Modifier)
            FloatingTabFallback(
                items = listOf(NavigationItem("应用", appsIcon), NavigationItem("设置", settingsIcon)),
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@RequiresApi(33)
private object GlassNavigationApi33 {
    @Composable
    fun Layout(
        selected: Int,
        onSelect: (Int) -> Unit,
        appsIcon: ImageVector,
        settingsIcon: ImageVector,
        uiStyle: UiStyle,
        content: @Composable (Modifier) -> Unit,
    ) {
        val surface = MiuixTheme.colorScheme.surface
        val backdrop = rememberLayerBackdrop(backgroundColor = surface)
        val labels = listOf("应用", "设置")
        val icons = listOf(appsIcon, settingsIcon)
        Box(Modifier.fillMaxSize()) {
            content(Modifier.layerBackdrop(backdrop))
            when (uiStyle) {
                UiStyle.HYPEROS -> {
                    val tabWidth = navigationTabWidth(labels, icons)
                    val width = (tabWidth + GlassNavigationBarDefaults.IndicatorOverhang * 2) * labels.size +
                        GlassNavigationBarDefaults.ContentPaddingHorizontal * 2
                    GlassNavigationBar(
                        items = listOf(
                            GlassNavigationItem(appsIcon, labels[0]),
                            GlassNavigationItem(settingsIcon, labels[1]),
                        ),
                        selectedIndex = selected,
                        onSelect = onSelect,
                        backdrop = backdrop,
                        style = GlassDefaults.style(surface.luminance() < 0.5f),
                        height = maxOf(GlassNavigationBarDefaults.Height, navigationTabHeight(labels)),
                        defaultWindowInsetsPadding = false,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = navigationBottomPadding())
                            .width(width),
                    )
                }

                UiStyle.IOS -> {
                    IosLiquidGlassNavigationBar(
                        items = listOf(
                            NavigationItem(labels[0], appsIcon),
                            NavigationItem(labels[1], settingsIcon),
                        ),
                        selectedIndex = selected,
                        onItemClick = onSelect,
                        backdrop = backdrop,
                        isBlurActive = true,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}
