package com.dhs0319.bills.infra.grpc

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.LoginCheck
import com.dhs0319.bills.infra.network.BiliApiException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliGrpcClientTest {
    private fun response(status: String?, body: ByteArray) = Response.Builder()
        .request(Request.Builder().url("https://example.com/").build())
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .apply { if (status != null) header("grpc-status", status) }
        .body(body.toResponseBody())
        .build()

    @Test fun everyCallRejectsFailuresIncludingEmptyActionReplies() {
        for (status in listOf("2", "9", "16", "invalid")) {
            for (body in listOf(ByteArray(0), ByteArray(5))) {
                val error = assertThrows(BiliApiException::class.java) {
                    readGrpcResponse(response(status, body))
                }
                assertEquals(status.toIntOrNull() ?: -1, error.code)
            }
        }
        for (body in listOf(ByteArray(0), byteArrayOf(0, 0, 0, 0, 1), byteArrayOf(2, 0, 0, 0, 0))) {
            assertThrows(BiliApiException::class.java) { readGrpcResponse(response(null, body)) }
        }
    }

    @Test fun emptyMessageWithFrameIsAValidResult() {
        for (status in listOf(null, "0")) {
            assertTrue(readGrpcResponse(response(status, ByteArray(5))).isEmpty())
            val payload = ByteArray(255) { it.toByte() }
            assertTrue(payload.contentEquals(readGrpcResponse(response(status, GrpcFrameCodec.encode(payload).frame))))
        }
    }

    @Test fun onlySelectedUnknownErrorsAndExplicitDenialsRequestConfirmation() = runBlocking {
        for (status in listOf(2, 16)) {
            val session = AuthSession(42L, "test-only", false)
            val error = assertThrows(BiliApiException::class.java) {
                readGrpcResponse(response(status.toString(), ByteArray(0)), session, checkLoginOnUnknown = status == 2)
            }
            assertEquals(status, error.code)
            val reason = withTimeout(1000) { session.loginChecks.first() }
            assertEquals(if (status == 16) LoginCheck.REJECTED else LoginCheck.SUSPECTED, reason)
        }
        val session = AuthSession(42L, "test-only", false)
        assertThrows(BiliApiException::class.java) { readGrpcResponse(response("2", ByteArray(0)), session) }
        assertTrue(withTimeoutOrNull(50) { session.loginChecks.first() } == null)
    }
}
