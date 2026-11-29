package com.ngareader.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.ui.common.ReaderIcon
import com.ngareader.ui.common.ReaderIconButton

@Composable
internal fun BoardSearch(
    query: String,
    active: Boolean,
    onActivate: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var requestFocus by remember { mutableStateOf(false) }
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    val shape = MaterialTheme.shapes.extraLarge
    val hint = "搜索版面、分组或分类"

    if (active) {
        LaunchedEffect(Unit) {
            if (requestFocus) {
                focusRequester.requestFocus()
                keyboard?.show()
                requestFocus = false
            }
        }
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = modifier.focusRequester(focusRequester).semantics { contentDescription = "搜索版面" },
            singleLine = true,
            placeholder = { Text(hint) },
            leadingIcon = { ReaderIcon(R.drawable.ic_reader_search) },
            trailingIcon = {
                if (query.isEmpty()) {
                    ReaderIconButton(R.drawable.ic_reader_close, "关闭搜索", onClose)
                } else {
                    ReaderIconButton(R.drawable.ic_reader_close, "清除搜索", { onQueryChange("") })
                }
            },
            shape = shape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        )
    } else {
        Surface(
            onClick = {
                requestFocus = true
                onActivate()
            },
            modifier = modifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Row(
                modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ReaderIcon(R.drawable.ic_reader_search)
                Text(hint, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
