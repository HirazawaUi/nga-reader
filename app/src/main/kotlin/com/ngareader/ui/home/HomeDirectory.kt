package com.ngareader.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.core.model.Forum
import com.ngareader.ui.common.ReaderBookmarkButton
import com.ngareader.ui.common.ReaderIcon

@Composable
internal fun BoardDirectoryHeader(
    categories: List<BoardCategory>,
    category: BoardCategory,
    selectedGroup: String?,
    onSelectCategory: (String) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onSelectGroup: (String?) -> Unit,
) {
    val categoryState = rememberLazyListState()
    LaunchedEffect(category.name) {
        val index = categories.indexOfFirst { it.name == category.name }
        val layout = categoryState.layoutInfo
        if (index >= 0 && layout.visibleItemsInfo.none {
                it.index == index && it.offset >= layout.viewportStartOffset &&
                    it.offset + it.size <= layout.viewportEndOffset
            }
        ) {
            categoryState.scrollToItem(index)
        }
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LazyRow(
                    state = categoryState,
                    modifier = Modifier.weight(1f).clipToBounds(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(categories, key = { it.name }) { entry ->
                        DirectoryChip(entry.name, entry.name == category.name, primary = true) {
                            onSelectCategory(entry.name)
                        }
                    }
                }
                TextButton(onClick = onOpenCategoryPicker) { Text("全部分类", style = MaterialTheme.typography.labelMedium) }
            }
            if (category.groups.size > 1) {
                key(category.name) {
                    Row(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "分组",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            item {
                                DirectoryChip("全部", selectedGroup == null, primary = false) { onSelectGroup(null) }
                            }
                            items(category.groups, key = { it.name }) { group ->
                                DirectoryChip(group.name, selectedGroup == group.name, primary = false) {
                                    onSelectGroup(group.name)
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun DirectoryChip(label: String, selected: Boolean, primary: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = when {
        selected && primary -> colors.primary
        selected -> colors.secondaryContainer
        primary -> colors.surfaceContainer
        else -> colors.surface
    }
    val contentColor = when {
        selected && primary -> colors.onPrimary
        selected -> colors.onSecondaryContainer
        else -> colors.onSurfaceVariant
    }
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.widthIn(max = 192.dp).semantics { role = Role.Tab },
        shape = MaterialTheme.shapes.extraLarge,
        color = color,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = if (primary) 14.dp else 10.dp, vertical = if (primary) 9.dp else 7.dp),
            style = if (primary) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoardCategoryPicker(
    categories: List<BoardCategory>,
    selectedCategory: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = "全部分类",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp).semantics { heading() },
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(142.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(categories, key = { it.name }) { category ->
                val selected = category.name == selectedCategory
                Surface(
                    selected = selected,
                    onClick = { onSelect(category.name) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(category.name, style = MaterialTheme.typography.titleSmall)
                        Text("${category.boardCount} 个版面", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BoardSectionTitle(title: String, subtitle: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ContinueReadingCard(forum: Forum, page: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("继续阅读", style = MaterialTheme.typography.labelMedium)
                Text(
                    text = forum.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("第 $page 页", style = MaterialTheme.typography.labelMedium)
            ReaderIcon(R.drawable.ic_reader_forward)
        }
    }
}

@Composable
internal fun FavoriteBoardShortcuts(
    favorites: List<Forum>,
    onOpen: (Forum) -> Unit,
    onToggleFavorite: (Forum) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoardSectionTitle("收藏版面")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(favorites, key = { it.fid }) { forum ->
                Surface(
                    onClick = { onOpen(forum) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier.widthIn(max = 192.dp).padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = forum.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        BoardBookmarkButton(bookmarked = true) { onToggleFavorite(forum) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeForumTile(
    forum: Forum,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    showLocation: Boolean = false,
) {
    val location = if (showLocation) listOfNotNull(forum.category, forum.group).filter { it.isNotBlank() }.distinct()
    else emptyList()
    val detail = (location + listOfNotNull("合集".takeIf { forum.stid != null })).joinToString(" · ")

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 66.dp).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = forum.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            BoardBookmarkButton(bookmarked = isFavorite, onToggle = onToggleFavorite)
        }
    }
}

@Composable
private fun BoardBookmarkButton(bookmarked: Boolean, onToggle: () -> Unit) {
    ReaderBookmarkButton(
        bookmarked = bookmarked,
        colors = IconButtonDefaults.iconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            checkedContentColor = MaterialTheme.colorScheme.primary,
        ),
        onToggle = onToggle,
    )
}
