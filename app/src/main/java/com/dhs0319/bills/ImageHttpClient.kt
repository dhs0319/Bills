package com.dhs0319.bills

import com.dhs0319.bills.core.common.UserAgentBuilder
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.infra.crypto.DeviceIdentity
import com.dhs0319.bills.infra.network.executeCancellable
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class ImageHttpClient internal constructor(base: OkHttpClient, userAgent: () -> String) {
    @Inject constructor(base: OkHttpClient, identity: DeviceIdentity) : this(base, {
        UserAgentBuilder.buildGrpcUserAgent(identity.model, identity.osVer)
    })

    val client: OkHttpClient by lazy {
        val ua = userAgent()
        base.newBuilder()
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                chain.proceed(
                    if (host == "hdslb.com" || host.endsWith(".hdslb.com")) {
                        request.newBuilder().header("User-Agent", ua).build()
                    } else request
                )
            }
            .build()
    }

    // 继承 Coil 的图片连接池。探测失败不触发全局网络提示，也不跟随重定向。
    internal fun warmupClient(): OkHttpClient = client.newBuilder()
        .eventListener(EventListener.NONE)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(3, TimeUnit.SECONDS)
        .build()

    suspend fun warmUp() = coroutineScope {
        val probe = warmupClient()
        for (host in listOf("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com")) {
            launch {
                val request = Request.Builder().url("https://$host").head().build()
                try {
                    val code = probe.newCall(request).executeCancellable { it.code }
                    Logger.d("ImageHttpClient") { "图片预热 $host HTTP $code" }
                } catch (e: IOException) {
                    Logger.w("ImageHttpClient") { "图片预热失败 $host ${e.javaClass.simpleName}" }
                }
            }
        }
    }
}
