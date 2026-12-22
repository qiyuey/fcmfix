package com.kooritea.fcmfix.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Same layout tokens on platforms without the Liquid Glass shader. */
@Composable
internal fun FloatingTabFallback(items: List<NavigationItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val width = navigationTabWidth(items.map { it.label }, items.map { it.icon })
    val height = navigationTabHeight(items.map { it.label })
    val colors = MiuixTheme.colorScheme
    Box(modifier.padding(horizontal = NavigationLayout.horizontalMargin).padding(bottom = navigationBottomPadding())) {
        Row(Modifier.width(width * items.size + NavigationLayout.panelPadding * 2)
            .height(height + NavigationLayout.panelPadding * 2).background(colors.surfaceContainer, CircleShape)
            .padding(NavigationLayout.panelPadding).selectableGroup()) {
            items.forEachIndexed { index, item ->
                val tint = if (index == selected) colors.primary else colors.onSurface
                Column(Modifier.width(width).fillMaxHeight()
                    .background(if (index == selected) colors.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                    .selectable(selected == index, role = Role.Tab, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(NavigationLayout.labelSpacing, Alignment.CenterVertically)) {
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(NavigationLayout.iconSize))
                    Text(item.label, color = tint, style = MiuixTheme.textStyles.footnote2,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
