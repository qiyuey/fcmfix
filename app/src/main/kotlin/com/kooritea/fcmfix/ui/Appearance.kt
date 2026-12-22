package com.kooritea.fcmfix.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.edit
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class UiStyle(val key: String, val label: String) {
    HYPEROS("hyperos", "HyperOS"),
    IOS("ios", "iOS"),
    ;

    companion object {
        val labels: List<String> = entries.map { it.label }

        fun fromKey(key: String?): UiStyle =
            entries.firstOrNull { it.key == key } ?: HYPEROS
    }
}

enum class ThemePreference(val key: String, val label: String, val mode: ColorSchemeMode) {
    SYSTEM("system", "跟随系统", ColorSchemeMode.System),
    LIGHT("light", "浅色", ColorSchemeMode.Light),
    DARK("dark", "深色", ColorSchemeMode.Dark),
    ;

    companion object {
        val labels: List<String> = entries.map { it.label }

        fun fromKey(key: String?): ThemePreference =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

class FcmFixAppearance(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    var uiStyle by mutableStateOf(UiStyle.fromKey(prefs.getString("ui_style", UiStyle.HYPEROS.key)))
        private set

    var themePreference by mutableStateOf(
        ThemePreference.fromKey(prefs.getString("theme_mode", ThemePreference.SYSTEM.key))
    )
        private set

    fun selectStyle(index: Int) {
        val next = UiStyle.entries.getOrNull(index) ?: return
        uiStyle = next
        prefs.edit { putString("ui_style", next.key) }
    }

    fun selectTheme(index: Int) {
        val next = ThemePreference.entries.getOrNull(index) ?: return
        themePreference = next
        prefs.edit { putString("theme_mode", next.key) }
    }
}

@Composable
fun rememberFcmFixAppearance(): FcmFixAppearance {
    val context = LocalContext.current
    return remember(context) { FcmFixAppearance(context) }
}

@Composable
fun supportsGlassEffects(): Boolean =
    Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated && isRenderEffectSupported()

class GlassPage(
    val capture: Modifier,
    val titleBar: @Composable (String, ScrollBehavior, @Composable RowScope.() -> Unit) -> Unit,
    val dropdown: @Composable (String, List<String>, Int, (Int) -> Unit) -> Unit,
)

@Composable
fun rememberGlassPage(): GlassPage {
    val surface = MiuixTheme.colorScheme.surface
    val backdrop = rememberLayerBackdrop(backgroundColor = surface)
    val style = GlassDefaults.style(surface.luminance() < 0.5f)
    return remember(backdrop, style) {
        GlassPage(
            capture = Modifier.layerBackdrop(backdrop),
            titleBar = { title, behavior, actions ->
                GlassTopAppBar(
                    title = title,
                    scrollBehavior = behavior,
                    progressiveBlur = true,
                    backdrop = backdrop,
                    style = style,
                    actions = actions,
                )
            },
            dropdown = { title, items, selectedIndex, onSelect ->
                GlassDropdownPreference(
                    title = title,
                    items = items,
                    selectedIndex = selectedIndex,
                    onSelectedIndexChange = onSelect,
                    backdrop = backdrop,
                    visuals = GlassPopupDefaults.visuals(style = style),
                )
            },
        )
    }
}

@Composable
fun AdaptiveDropdownPreference(
    glass: GlassPage?,
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    if (glass != null) {
        glass.dropdown(title, items, selectedIndex, onSelect)
    } else {
        WindowDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelect,
        )
    }
}
