package com.dhs0319.bills.feature.auth.login

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Check_circle
import com.composables.icons.materialsymbols.outlinedfilled.Download
import com.composables.icons.materialsymbols.outlinedfilled.Refresh
import com.dhs0319.bills.core.common.media.ImageSaver
import com.dhs0319.bills.core.designsystem.component.showAppToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun QrLoginPanel(state: QrUiState, compact: Boolean, onRefresh: () -> Unit) {
    when (state) {
        is QrUiState.Active -> QrLoginContent(state, compact, onRefresh)
        else -> Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 168.dp else 280.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            if (state is QrUiState.Error) {
                Text(state.message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                RefreshQrButton(onRefresh)
            } else {
                CircularProgressIndicator()
                Text(if (state == QrUiState.Loading) "正在获取二维码…" else "正在验证账号…")
            }
        }
    }
}

@Composable
internal fun QrLoginContent(code: QrUiState.Active, compact: Boolean = false, onRefresh: () -> Unit) {
    val details: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)
        ) {
            Text(
                if (code.scanned) "已扫码，请在手机上确认登录" else "请使用哔哩哔哩客户端扫码",
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center
            )
            QrCountdown(code.validity)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RefreshQrButton(onRefresh)
                if (!code.scanned) SaveQrButton(code)
            }
        }
    }
    if (compact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            QrImage(code, Modifier.fillMaxWidth(0.46f))
            details()
        }
    } else {
        Column(
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            QrImage(code, Modifier.widthIn(max = 248.dp).fillMaxWidth())
            details()
        }
    }
}

@Composable
private fun QrImage(code: QrUiState.Active, modifier: Modifier) {
    Surface(
        modifier = modifier.aspectRatio(1f),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (code.scanned) MaterialTheme.colorScheme.primaryContainer else Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        if (code.scanned) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    MaterialSymbols.OutlinedFilled.Check_circle,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Image(
                bitmap = remember(code.bitmap) { code.bitmap.asImageBitmap() },
                contentDescription = "哔哩哔哩登录二维码",
                modifier = Modifier.fillMaxSize().padding(6.dp)
            )
        }
    }
}

@Composable
private fun RefreshQrButton(onRefresh: () -> Unit) {
    OutlinedButton(onClick = onRefresh, contentPadding = PaddingValues(horizontal = 14.dp)) {
        Icon(MaterialSymbols.OutlinedFilled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("刷新二维码")
    }
}

@Composable
private fun QrCountdown(validity: LoginCountdown) {
    val seconds = validity.secondsLeft()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("剩余有效时间", style = MaterialTheme.typography.labelLarge)
            Text(
                "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}",
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary
            )
        }
        LinearProgressIndicator(
            progress = { seconds.toFloat() / validity.durationSeconds },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SaveQrButton(code: QrUiState.Active) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }

    fun save() {
        if (saving) return
        if (code.validity.remainingMillis(SystemClock.elapsedRealtime()) == 0L) {
            context.showAppToast("二维码已过期，请刷新")
            return
        }
        saving = true
        scope.launch(Dispatchers.Main.immediate) {
            try {
                withContext(Dispatchers.IO) {
                    ImageSaver.saveBitmap(context.applicationContext, code.bitmap, "bills_qr")
                }
                context.showAppToast("二维码已保存到相册，请勿分享")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.showAppToast("保存二维码失败，请重试")
            } finally {
                saving = false
            }
        }
    }

    val permission = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) save() else context.showAppToast("需要存储权限才能保存二维码")
        }
    } else null
    FilledTonalButton(
        enabled = !saving,
        contentPadding = PaddingValues(horizontal = 14.dp),
        onClick = {
            if (permission != null &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                save()
            }
        }
    ) {
        Icon(MaterialSymbols.OutlinedFilled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (saving) "保存中…" else "保存到相册")
    }
}
