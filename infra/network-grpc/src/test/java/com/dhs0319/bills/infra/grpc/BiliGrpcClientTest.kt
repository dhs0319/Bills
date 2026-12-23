package com.dhs0319.bills.infra.grpc

import com.dhs0319.bills.infra.network.BiliApiException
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

    @Test fun failedSearchDoesNotBecomeAnEmptyPage() {
        val failure = assertThrows(BiliApiException::class.java) {
            readGrpcResponse(response("9", byteArrayOf()), checkStatus = true)
        }
        assertEquals(9, failure.code)
        assertThrows(BiliApiException::class.java) {
            readGrpcResponse(response(null, byteArrayOf()), checkStatus = true)
        }
        assertTrue(readGrpcResponse(response("9", byteArrayOf()), checkStatus = false).first.isEmpty())
    }

    @Test fun emptyMessageWithFrameIsAValidResult() {
        for (status in listOf(null, "0")) {
            val (frame, encoding) = readGrpcResponse(response(status, ByteArray(5)), checkStatus = true)
            assertTrue(GrpcFrameCodec.decode(frame, encoding).isEmpty())
        }
    }
}
