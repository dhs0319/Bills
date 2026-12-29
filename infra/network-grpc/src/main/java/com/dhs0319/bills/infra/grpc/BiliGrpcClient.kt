package com.dhs0319.bills.infra.grpc

import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.LoginCheck
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.infra.network.BiliApiException
import com.dhs0319.bills.infra.network.executeCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * B站 gRPC 客户端
 * 使用 HTTP/1.1 POST 发送 gRPC 请求（B站不使用标准 gRPC over HTTP/2）
 */
@Singleton
class BiliGrpcClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val grpcHeaderBuilder: GrpcHeaderBuilder,
    private val authProvider: AuthProvider
) {
    /**
     * 发送 gRPC 请求
     *
     * @param endpoint gRPC 服务路径，如 "bilibili.api.ticket.v1.Ticket/GetTicket"
     * @param requestBytes protobuf 序列化后的请求数据 (request.toByteArray())
     * @param parser protobuf 响应解析器 (Response.parser())
     * @param extraDeviceBin 自定义 device-bin（不传则使用默认）
     * @param cancelWithCaller 在调用协程取消时中止 HTTP 请求
     * @param checkLoginOnUnknown 仅登录相关页面需要在通用错误 2 时复核登录
     * @param clientIdentity 单次请求的客户端身份，默认跟随当前会话
     * @return 解析后的 protobuf 响应对象
     */
    suspend fun <Resp : MessageLite> call(
        endpoint: String,
        requestBytes: ByteArray,
        parser: Parser<Resp>,
        extraDeviceBin: ByteArray? = null,
        cancelWithCaller: Boolean = false,
        checkLoginOnUnknown: Boolean = false,
        clientIdentity: GrpcClientIdentity = GrpcClientIdentity.Account
    ): Resp {
        val encodeResult = GrpcFrameCodec.encode(requestBytes)

        val session = authProvider.session
        val headers = grpcHeaderBuilder.build(extraDeviceBin, encodeResult.compressed, session, clientIdentity)

        val requestBuilder = Request.Builder()
            .url("${BiliConstants.BASE_URL_APP}/$endpoint")
            .post(encodeResult.frame.toRequestBody(null))

        headers.forEach { (key, value) -> requestBuilder.addHeader(key, value) }

        return withContext(Dispatchers.IO) {
            val call = okHttpClient.newCall(requestBuilder.build())
            val payload = if (cancelWithCaller) {
                call.executeCancellable { readGrpcResponse(it, session, checkLoginOnUnknown) }
            } else {
                call.execute().use { readGrpcResponse(it, session, checkLoginOnUnknown) }
            }
            parser.parseFrom(payload)
        }
    }
}

// 登录和游客请求都必须检查状态和消息帧，避免把服务端错误当作空的成功响应。
fun readGrpcResponse(
    response: Response, session: AuthSession? = null, checkLoginOnUnknown: Boolean = false
): ByteArray {
    if (response.code != 200) {
        throw BiliApiException(response.code, "HTTP ${response.code}: ${response.message}")
    }
    val body = response.body?.bytes()
        ?: throw BiliApiException(-1, "Empty gRPC response")
    // 读取完整响应体后才能获取尾部状态。缓存响应和本地构造的响应没有网络交换。
    val rawStatus = response.header("grpc-status")
        ?: if (response.networkResponse != null) response.trailers()["grpc-status"] else null
    if (rawStatus != null && rawStatus != "0") {
        val status = rawStatus.toIntOrNull() ?: throw BiliApiException(-1, "gRPC 状态无效")
        when (status) {
            16 -> session?.requestLoginCheck(LoginCheck.REJECTED)
            2 -> if (checkLoginOnUnknown) session?.requestLoginCheck(LoginCheck.SUSPECTED)
        }
        if (status != 0) throw BiliApiException(status, "gRPC 请求失败（$status）")
    }
    return GrpcFrameCodec.decode(body, response.header("grpc-encoding"))
}
