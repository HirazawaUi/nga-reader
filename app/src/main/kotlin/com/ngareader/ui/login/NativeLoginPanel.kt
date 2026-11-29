package com.ngareader.ui.login

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ngareader.data.auth.LoginCaptcha

@Composable
internal fun NativeLoginPanel(
    phone: String,
    onPhoneChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    captcha: LoginCaptcha?,
    captchaText: String,
    onCaptchaTextChange: (String) -> Unit,
    captchaLoading: Boolean,
    captchaError: String?,
    loading: Boolean,
    error: String?,
    onRefreshCaptcha: () -> Unit,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val captchaBitmap = remember(captcha?.imageBytes) {
        captcha?.imageBytes?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = phone,
            onValueChange = onPhoneChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("手机号") },
            shape = MaterialTheme.shapes.small,
            singleLine = true,
            enabled = !loading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
        )
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("密码") },
            shape = MaterialTheme.shapes.small,
            singleLine = true,
            enabled = !loading,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "图形验证码",
                style = MaterialTheme.typography.labelLarge,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                when {
                    captchaLoading -> CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                    )
                    captchaBitmap != null -> Image(
                        bitmap = captchaBitmap,
                        contentDescription = "图形验证码",
                        modifier = Modifier
                            .height(56.dp)
                            .widthIn(min = 160.dp),
                        contentScale = ContentScale.Fit,
                    )
                    captchaError != null -> Text(
                        text = captchaError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> Text(
                        text = "验证码加载中…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            OutlinedTextField(
                value = captchaText,
                onValueChange = onCaptchaTextChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("验证码") },
                shape = MaterialTheme.shapes.small,
                singleLine = true,
                enabled = !loading && captcha != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                placeholder = { Text("6 位字符") },
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onRefreshCaptcha,
                    enabled = !loading && !captchaLoading,
                ) {
                    Text("换一张")
                }
                if (captchaError != null) {
                    Text(
                        text = "请检查网络后重试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Button(
            onClick = onLogin,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !loading &&
                phone.isNotBlank() &&
                password.isNotBlank() &&
                (captcha == null || captchaText.length == 6),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(8.dp))
                Text("登录中…")
            } else {
                Text("登录")
            }
        }

        Text(
            text = "密码仅用于本次 RSA 加密登录，不会写入本地存储。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
