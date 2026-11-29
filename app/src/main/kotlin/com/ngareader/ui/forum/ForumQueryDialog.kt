package com.ngareader.ui.forum

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.ForumSort

@Composable
internal fun ForumQueryDialog(
    initial: ForumQuery,
    onDismiss: () -> Unit,
    onApply: (ForumQuery) -> Unit,
) {
    var keyword by rememberSaveable { mutableStateOf(initial.keyword) }
    var inContent by rememberSaveable { mutableStateOf(initial.searchContent) }
    var featured by rememberSaveable { mutableStateOf(initial.featuredOnly) }
    var sort by rememberSaveable { mutableStateOf(initial.sort) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("搜索与筛选") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it.take(100) },
                    label = { Text("帖子关键词") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ForumCheck("同时搜索主楼正文", inContent, keyword.isNotBlank()) { inContent = it }
                ForumCheck("只看精华帖", featured) { featured = it }
                Text("排序", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                Column(Modifier.selectableGroup()) {
                    ForumSort.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(sort == option, role = Role.RadioButton, onClick = { sort = option }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RadioButton(selected = sort == option, onClick = null)
                            Text(option.label)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val search = keyword.trim()
                onApply(ForumQuery(search, inContent && search.isNotEmpty(), featured, sort))
            }) { Text("应用") }
        },
        dismissButton = {
            TextButton(onClick = { onApply(ForumQuery()) }) { Text("重置") }
        },
    )
}

@Composable
private fun ForumCheck(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled, Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
