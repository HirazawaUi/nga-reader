package com.ngareader.ui.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ngareader.ui.common.PageJump

@Composable
internal fun ThreadPageBar(
    pageLabel: String,
    clampedNotice: String?,
    hasPrevious: Boolean,
    hasNext: Boolean,
    canJumpToLast: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onJump: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = listOfNotNull(pageLabel, clampedNotice).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(enabled = hasPrevious, onClick = onPrevious) {
                    Text("上一页")
                }
                TextButton(enabled = hasNext, onClick = onNext) {
                    Text("下一页")
                }
                if (canJumpToLast) {
                    TextButton(onClick = onLast) {
                        Text("末页")
                    }
                }
                FilledTonalButton(onClick = onJump) {
                    Text("跳页")
                }
            }
        }
    }
}

@Composable
internal fun ThreadJumpDialog(
    jumpText: String,
    jumpError: String,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转到页") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "直接请求目标页，不扫描中间页。允许 1 到 ${PageJump.MAX_PAGE}。",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = jumpText,
                    onValueChange = onTextChange,
                    singleLine = true,
                    isError = jumpError.isNotEmpty(),
                    label = { Text("页码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (jumpError.isNotEmpty()) {
                    Text(
                        text = jumpError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
            ) {
                Text("跳转")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
            ) {
                Text("取消")
            }
        },
    )
}
