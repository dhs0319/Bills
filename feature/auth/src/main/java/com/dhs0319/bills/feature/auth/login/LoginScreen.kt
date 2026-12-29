package com.dhs0319.bills.feature.auth.login

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Check_circle
import com.dhs0319.bills.core.common.media.ImageSaver
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: LoginViewModel = hiltViewModel(),
    onLoginSuccess: () -> Unit = {},
    onBack: () -> Unit = {},
    onSwitchToSms: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    fun leave() {
        viewModel.cancelLogin()
        onBack()
    }
    BackHandler(enabled = state == QrUiState.SigningIn) { leave() }
    LifecycleResumeEffect(viewModel) {
        viewModel.resume()
        onPauseOrDispose { viewModel.pause() }
    }
    LaunchedEffect(state) {
        if (state == QrUiState.Success) onLoginSuccess()
    }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("扫码登录") },
                navigationIcon = {
                    IconButton(onClick = { leave() }) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (val current = state) {
                QrUiState.Loading -> {
                    CircularProgressIndicator()
                    Text("正在获取二维码…")
                }
                is QrUiState.Active -> QrLoginContent(current, viewModel::refresh)
                QrUiState.SigningIn, QrUiState.Success -> {
                    CircularProgressIndicator()
                    Text("正在验证账号…")
                }
                is QrUiState.Error -> {
                    Text(current.message, color = MaterialTheme.colorScheme.error)
                    Button(onClick = viewModel::refresh) { Text("刷新二维码") }
                }
            }
            if (state != QrUiState.SigningIn && state != QrUiState.Success) {
                TextButton(onClick = onSwitchToSms) { Text("手机号登录") }
            }
        }
    }
}

@Composable
internal fun QrLoginContent(code: QrUiState.Active, onRefresh: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (code.scanned) {
            Icon(
                MaterialSymbols.OutlinedFilled.Check_circle,
                contentDescription = null,
                modifier = Modifier.size(96.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        } else {
            Card(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                Image(
                    bitmap = code.bitmap.asImageBitmap(),
                    contentDescription = "哔哩哔哩登录二维码",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        QrCountdown(code.validity)
        Text(
            if (code.scanned) "已扫码，请在手机上确认登录"
            else "请用哔哩哔哩客户端扫码，在手机上确认登录",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onRefresh) { Text("刷新二维码") }
            if (!code.scanned) SaveQrButton(code)
        }
    }
}

@Composable
private fun QrCountdown(validity: QrValidity) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seconds by produceState(
        validity.remainingSeconds(SystemClock.elapsedRealtime()), validity, lifecycle
    ) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                value = validity.remainingSeconds(now)
                val remaining = validity.remainingMillis(now)
                if (remaining == 0L) break
                // 对齐到下一个整秒，避免生成图片和切换应用造成计时偏移。
                delay((remaining - 1L) % 1_000L + 1L)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else context.showAppToast("需要存储权限才能保存二维码")
    }
    FilledTonalButton(
        enabled = !saving,
        onClick = {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                save()
            }
        }
    ) { Text(if (saving) "保存中…" else "保存到相册") }
}
