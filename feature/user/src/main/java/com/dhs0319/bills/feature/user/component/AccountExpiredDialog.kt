package com.dhs0319.bills.feature.user.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun AccountExpiredDialog(onDismiss: () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val wideText = window.width > window.height && LocalDensity.current.fontScale > 1.4f
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = if (wideText) 420.dp else 320.dp),
        // 正文区域可收缩，横屏或分屏高度不足时只滚动提示，保留确认按钮。
        text = {
            Text(
                text = "账号已过期，请重新登录",
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        },
        confirmButton = {
            FilledTonalButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("知道了")
            }
        }
    )
}
