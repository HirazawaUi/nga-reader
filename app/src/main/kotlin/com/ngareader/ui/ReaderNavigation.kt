package com.ngareader.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.ui.common.ReaderIcon

internal enum class ReaderTab(val label: String, @param:DrawableRes val icon: Int) {
    Boards("版面", R.drawable.ic_reader_boards),
    Favorites("收藏", R.drawable.ic_reader_bookmark_border),
    History("历史", R.drawable.ic_reader_history),
}

@Composable
internal fun ReaderNavigation(
    selected: ReaderTab,
    onSelect: (ReaderTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BackHandler(enabled = selected != ReaderTab.Boards) { onSelect(ReaderTab.Boards) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && maxHeight >= 480.dp
        val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val systemBottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)
        Row(Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight(),
                    windowInsets = systemBottom,
                ) {
                    ReaderTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = selected == tab,
                            onClick = { onSelect(tab) },
                            icon = { ReaderIcon(tab.icon) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                val showBottomBar = !useRail && !keyboardVisible
                val body = Modifier.weight(1f)
                val safeBody = if (showBottomBar) body else body.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
                )
                ReaderContent(modifier = safeBody, maxWidth = 840.dp, content = content)
                if (showBottomBar) {
                    NavigationBar(windowInsets = systemBottom) {
                        ReaderTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selected == tab,
                                onClick = { onSelect(tab) },
                                icon = { ReaderIcon(tab.icon) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderContent(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 760.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) { content() }
    }
}
