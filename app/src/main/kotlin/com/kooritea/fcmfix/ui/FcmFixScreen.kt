package com.kooritea.fcmfix.ui

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.kooritea.fcmfix.BuildConfig
import com.kooritea.fcmfix.ui.liquid.navigationBarOccupiedHeight
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog

data class FcmFixUiState(
    val loadingApps: Boolean = true,
    val apps: List<AppEntry> = emptyList(),
    val config: FcmConfigState = FcmConfigState(),
    val configLoaded: Boolean = false,
    val xposedStatus: XposedStatus = XposedStatus(),
    val errorMessage: String? = null,
)

@Composable
fun FcmFixScreen(
    state: FcmFixUiState,
    onToggleApp: (String, Boolean) -> Unit,
    onSelectAllFcmApps: () -> Unit,
    onToggleDisableAutoClean: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshApps: () -> Unit,
    onRetryLoadConfig: () -> Unit,
    onDismissError: () -> Unit,
) {
    val appearance = rememberFcmFixAppearance()
    val themeController = remember(appearance.themePreference) { ThemeController(appearance.themePreference.mode) }
    val canGlass = supportsGlassEffects()
    val useHyperOsGlass = canGlass && appearance.uiStyle == UiStyle.HYPEROS
    val canMutateConfig = state.xposedStatus.connected && state.configLoaded

    val pager = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val navigation = rememberLiquidPagerNavigation(pager)

    val searchState = rememberTextFieldState()
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    val filterMode = AppFilterMode.entries.getOrElse(filterIndex) { AppFilterMode.ALL }

    val fcmCount = remember(state.apps) { state.apps.count { it.includeFcm } }
    val searchQuery = searchState.text.toString()
    val filteredApps = remember(state.apps, state.config.allowList, searchQuery, filterMode) {
        FcmAppFilter.filterAndSort(state.apps, state.config.allowList, searchQuery, filterMode)
    }

    MiuixTheme(controller = themeController) {
        val view = LocalView.current
        val isLightSurface = MiuixTheme.colorScheme.surface.luminance() >= 0.5f
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = isLightSurface
            insetsController.isAppearanceLightNavigationBars = isLightSurface
        }

        val appsIcon = remember { MiuixIcons.Symbol.Notifications.toImageVector(weight = SymbolWeights.Regular) }
        val settingsIcon = remember { MiuixIcons.Symbol.Settings.toImageVector(weight = SymbolWeights.Regular) }
        val selectAllIcon = remember { MiuixIcons.Symbol.SelectAll.toImageVector(weight = SymbolWeights.Regular) }

        FloatingFcmNavigation(
            selected = navigation.selectedPage,
            onSelect = navigation::animateToPage,
            appsIcon = appsIcon,
            settingsIcon = settingsIcon,
            uiStyle = appearance.uiStyle,
            canGlass = canGlass,
        ) { backdropModifier ->
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().then(backdropModifier),
                beyondViewportPageCount = 1,
                overscrollEffect = null,
            ) { page ->
                val pageMargin = pageHorizontalMargin()
                val scrollBehavior = MiuixScrollBehavior()
                val glass = if (useHyperOsGlass) rememberGlassPage() else null
                val title = if (page == 0) "fcmfix" else "设置"
                val topBarActions: @Composable RowScope.() -> Unit = {
                    if (page == 0 && fcmCount > 0) {
                        IconButton(
                            onClick = onSelectAllFcmApps,
                            enabled = canMutateConfig,
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Icon(
                                imageVector = selectAllIcon,
                                contentDescription = "全选含 FCM 应用",
                                tint = if (canMutateConfig) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                                },
                            )
                        }
                    }
                }

                Scaffold(
                    containerColor = MiuixTheme.colorScheme.surface,
                    topBar = {
                        if (glass != null) {
                            glass.titleBar(title, scrollBehavior, topBarActions)
                        } else {
                            TopAppBar(
                                title = title,
                                color = MiuixTheme.colorScheme.surface,
                                scrollBehavior = scrollBehavior,
                                actions = topBarActions,
                            )
                        }
                    },
                ) { padding ->
                    val contentPadding = PaddingValues(
                        start = pageMargin,
                        end = pageMargin,
                        top = padding.calculateTopPadding() + PageDesign.sectionGap,
                        bottom = maxOf(
                            padding.calculateBottomPadding(),
                            navigationBarOccupiedHeight(listOf("应用", "设置")),
                        ) + PageDesign.sectionGap,
                    )
                    val listModifier = Modifier
                        .fillMaxSize()
                        .then(glass?.capture ?: Modifier)
                        .consumeWindowInsets(padding)
                        .imePadding()
                        .scrollEndHaptic()
                        .overScrollVertical()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)

                    if (page == 0) {
                        AppsTab(
                            modifier = listModifier,
                            contentPadding = contentPadding,
                            state = state,
                            canMutateConfig = canMutateConfig,
                            fcmCount = fcmCount,
                            filteredApps = filteredApps,
                            searchState = searchState,
                            filterIndex = filterIndex,
                            onFilterIndexChange = { filterIndex = it },
                            onToggleApp = onToggleApp,
                            onRefreshApps = onRefreshApps,
                            onRetryLoadConfig = onRetryLoadConfig,
                        )
                    } else {
                        SettingsTab(
                            modifier = listModifier,
                            contentPadding = contentPadding,
                            state = state,
                            canMutateConfig = canMutateConfig,
                            appearance = appearance,
                            glass = glass,
                            onToggleDisableAutoClean = onToggleDisableAutoClean,
                            onOpenDiagnostics = onOpenDiagnostics,
                        )
                    }
                }
            }
        }

        val err = state.errorMessage
        if (err != null) {
            WindowDialog(
                show = true,
                title = "操作失败",
                summary = err,
                onDismissRequest = onDismissError,
            ) {
                TextButton(
                    text = "确定",
                    onClick = onDismissError,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AppsTab(
    modifier: Modifier,
    contentPadding: PaddingValues,
    state: FcmFixUiState,
    canMutateConfig: Boolean,
    fcmCount: Int,
    filteredApps: List<AppEntry>,
    searchState: TextFieldState,
    filterIndex: Int,
    onFilterIndexChange: (Int) -> Unit,
    onToggleApp: (String, Boolean) -> Unit,
    onRefreshApps: () -> Unit,
    onRetryLoadConfig: () -> Unit,
) {
    val searchIcon = remember { MiuixIcons.Symbol.Search.toImageVector(weight = SymbolWeights.Regular) }
    val clearIcon = remember { MiuixIcons.Symbol.SearchBoxClear.toImageVector(weight = SymbolWeights.Regular) }
    val enabledCount = remember(state.apps, state.config.allowList) {
        state.apps.count { it.packageName in state.config.allowList }
    }
    val filterTabs = remember(state.apps.size, fcmCount, enabledCount) {
        listOf("全部 ${state.apps.size}", "含 FCM $fcmCount", "已启用 $enabledCount")
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        if (!state.xposedStatus.connected) {
            item(key = "xposed_warning") {
                Card(modifier = Modifier.fillMaxWidth().padding(bottom = PageDesign.sectionGap)) {
                    Column(
                        modifier = Modifier.padding(PageDesign.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(PageDesign.relatedGap),
                    ) {
                        Text(
                            text = "Xposed 服务未连接",
                            style = MiuixTheme.textStyles.title3,
                            color = MiuixTheme.colorScheme.error,
                        )
                        Text(
                            text = "请在 LSPosed 中启用 fcmfix 并重启设备。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        } else if (!state.configLoaded) {
            item(key = "config_retry") {
                Card(modifier = Modifier.fillMaxWidth().padding(bottom = PageDesign.sectionGap)) {
                    Column(
                        modifier = Modifier.padding(PageDesign.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(PageDesign.relatedGap),
                    ) {
                        Text(
                            text = "正在加载远程配置",
                            style = MiuixTheme.textStyles.title3,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "配置加载完成前已暂时锁定修改，避免覆盖已有白名单。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = "重试加载",
                            onClick = onRetryLoadConfig,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        item(key = "search_bar") {
            TextField(
                state = searchState,
                label = "搜索应用名或包名",
                useLabelAsPlaceholder = true,
                cornerRadius = 24.dp,
                lineLimits = TextFieldLineLimits.SingleLine,
                leadingIcon = {
                    Icon(
                        imageVector = searchIcon,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp).size(20.dp),
                    )
                },
                trailingIcon = if (searchState.text.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchState.clearText() },
                            modifier = Modifier.padding(end = 4.dp).size(32.dp),
                        ) {
                            Icon(
                                imageVector = clearIcon,
                                contentDescription = "清除搜索",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = PageDesign.sectionGap),
            )
        }

        item(key = "filter_tabs") {
            TabRowWithContour(
                tabs = filterTabs,
                selectedTabIndex = filterIndex,
                onTabSelected = onFilterIndexChange,
                modifier = Modifier.fillMaxWidth().padding(bottom = PageDesign.sectionGap),
            )
        }

        if (state.loadingApps) {
            item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator()
                }
            }
        } else if (state.apps.isEmpty()) {
            item(key = "empty_permission") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(PageDesign.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(PageDesign.relatedGap),
                    ) {
                        Text(
                            text = "未读取到应用列表",
                            style = MiuixTheme.textStyles.title3,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "请在系统设置中授予 fcmfix「读取应用列表」权限后重试。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = "重新加载",
                            onClick = onRefreshApps,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else if (filteredApps.isEmpty()) {
            item(key = "empty_filtered") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "没有匹配的应用",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(filteredApps, key = { _, app -> app.packageName }) { index, app ->
                val checked = app.packageName in state.config.allowList
                val isFirst = index == 0
                val isLast = index == filteredApps.lastIndex
                GroupedAppRow(
                    app = app,
                    checked = checked,
                    enabled = canMutateConfig,
                    isFirst = isFirst,
                    isLast = isLast,
                    onToggle = { onToggleApp(app.packageName, !checked) },
                )
            }
        }
    }
}

@Composable
private fun GroupedAppRow(
    app: AppEntry,
    checked: Boolean,
    enabled: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 16.dp else 0.dp,
        topEnd = if (isFirst) 16.dp else 0.dp,
        bottomStart = if (isLast) 16.dp else 0.dp,
        bottomEnd = if (isLast) 16.dp else 0.dp,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onToggle)
                .padding(horizontal = PageDesign.cardPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon,
                    contentDescription = app.name,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surfaceVariant),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = app.name,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (app.includeFcm) {
                        Text(
                            text = "FCM",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                enabled = enabled,
            )
        }
        if (!isLast) {
            HorizontalDivider(
                modifier = Modifier.padding(start = PageDesign.cardPadding + 52.dp, end = PageDesign.cardPadding),
            )
        }
    }
}

@Composable
private fun SettingsTab(
    modifier: Modifier,
    contentPadding: PaddingValues,
    state: FcmFixUiState,
    canMutateConfig: Boolean,
    appearance: FcmFixAppearance,
    glass: GlassPage?,
    onToggleDisableAutoClean: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(PageDesign.sectionGap),
    ) {
        item(key = "status_title") {
            PageSectionTitle("模块状态", insidePage = true)
        }
        item(key = "status_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(PageDesign.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val statusText = when {
                        !state.xposedStatus.connected -> "未连接"
                        !state.configLoaded -> "已连接（加载配置中）"
                        else -> "已激活"
                    }
                    Text(
                        text = statusText,
                        style = MiuixTheme.textStyles.title3,
                        color = if (state.xposedStatus.connected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.error
                        },
                    )
                    val detail = if (state.xposedStatus.connected) {
                        "${state.xposedStatus.frameworkName} ${state.xposedStatus.frameworkVersion} · API ${state.xposedStatus.apiVersion}"
                    } else {
                        "等待 XposedService 连接"
                    }
                    Text(
                        text = detail,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        item(key = "appearance_title") {
            PageSectionTitle("外观", insidePage = true)
        }
        item(key = "appearance_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    AdaptiveDropdownPreference(
                        glass = glass,
                        title = "界面风格",
                        items = UiStyle.labels,
                        selectedIndex = appearance.uiStyle.ordinal,
                        onSelect = appearance::selectStyle,
                    )
                    HorizontalDivider()
                    AdaptiveDropdownPreference(
                        glass = glass,
                        title = "色彩模式",
                        items = ThemePreference.labels,
                        selectedIndex = appearance.themePreference.ordinal,
                        onSelect = appearance::selectTheme,
                    )
                }
            }
        }

        item(key = "behavior_title") {
            PageSectionTitle("FCM 行为", insidePage = true)
        }
        item(key = "behavior_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "阻止应用停止时自动清除通知",
                    summary = "保持已收到通知在应用被强杀后不被系统清空",
                    checked = state.config.disableAutoCleanNotification,
                    enabled = canMutateConfig,
                    onCheckedChange = onToggleDisableAutoClean,
                )
            }
        }

        item(key = "tools_title") {
            PageSectionTitle("诊断与关于", insidePage = true)
        }
        item(key = "tools_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    BasicComponent(
                        title = "打开 FCM Diagnostics",
                        summary = "查看 Google Play Services 实时长连接状态",
                        onClick = onOpenDiagnostics,
                    )
                    HorizontalDivider()
                    BasicComponent(
                        title = "版本信息",
                        summary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · libxposed API 102 · SDK 37",
                    )
                }
            }
        }
    }
}
