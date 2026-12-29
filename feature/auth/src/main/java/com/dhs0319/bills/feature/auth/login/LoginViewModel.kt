package com.dhs0319.bills.feature.auth.login

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.LoginValidationException
import com.dhs0319.bills.core.auth.QrLoginSession
import com.dhs0319.bills.core.auth.QrPollResult
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class QrValidity(startMillis: Long, val durationSeconds: Long) {
    private val expiresAt = startMillis + durationSeconds * 1_000L

    fun remainingMillis(now: Long) = (expiresAt - now).coerceIn(0L, durationSeconds * 1_000L)

    fun remainingSeconds(now: Long) = (remainingMillis(now) + 999L) / 1_000L
}

internal sealed interface QrUiState {
    data object Loading : QrUiState
    data class Active(val bitmap: Bitmap, val validity: QrValidity, val scanned: Boolean = false) : QrUiState
    data object SigningIn : QrUiState
    data object Success : QrUiState
    class Error(val message: String) : QrUiState
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepo: AuthRepository
) : ViewModel() {
    private val _state = MutableStateFlow<QrUiState>(QrUiState.Loading)
    internal val state = _state.asStateFlow()

    private var session: QrLoginSession? = null
    private var request: Job? = null

    fun resume() {
        if (request?.isActive == true || _state.value is QrUiState.Error ||
            _state.value == QrUiState.SigningIn || _state.value == QrUiState.Success
        ) return
        request = viewModelScope.launch {
            try {
                val current = session ?: authRepo.getQrCode().also {
                    val validity = QrValidity(SystemClock.elapsedRealtime(), it.expiresInSeconds)
                    val bitmap = withContext(Dispatchers.Default) { generateQrCode(it.url) }
                    session = it
                    _state.value = QrUiState.Active(bitmap, validity)
                }
                val active = _state.value as QrUiState.Active
                val remaining = active.validity.remainingMillis(SystemClock.elapsedRealtime())
                val result = authRepo.waitForQrLogin(current, remaining) {
                    if (!active.scanned && _state.value === active) _state.value = active.copy(scanned = true)
                }
                currentCoroutineContext().ensureActive()
                session = null
                when (result) {
                    is QrPollResult.Confirmed -> {
                        _state.value = QrUiState.SigningIn
                        authRepo.completeQrLogin(current, result)
                        _state.value = QrUiState.Success
                    }
                    QrPollResult.Expired -> _state.value = QrUiState.Error("二维码已过期，请刷新")
                    else -> _state.value = QrUiState.Error("登录未获确认，请刷新二维码后重试")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LoginValidationException) {
                session = null
                _state.value = QrUiState.Error(e.message ?: "账号验证失败，请重试")
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                session = null
                _state.value = QrUiState.Error("扫码登录失败，请重试或使用手机号登录")
            }
        }
    }

    fun pause() {
        if (_state.value != QrUiState.SigningIn) cancelLogin()
    }

    fun cancelLogin() {
        request?.cancel()
        request = null
    }

    fun refresh() {
        if (_state.value !is QrUiState.Active && _state.value !is QrUiState.Error) return
        pause()
        session = null
        _state.value = QrUiState.Loading
        resume()
    }
}

internal fun generateQrCode(content: String): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 640, 640)
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
    // 分块写入，避免为整张二维码额外分配一份 ARGB 像素数组。
    val rows = 32
    val pixels = IntArray(matrix.width * rows)
    for (top in 0 until matrix.height step rows) {
        val height = minOf(rows, matrix.height - top)
        var index = 0
        for (y in top until top + height) {
            for (x in 0 until matrix.width) {
                pixels[index++] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        bitmap.setPixels(pixels, 0, matrix.width, 0, top, matrix.width, height)
    }
    return bitmap
}
