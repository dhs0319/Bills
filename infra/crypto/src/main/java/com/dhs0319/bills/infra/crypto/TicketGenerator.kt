package com.dhs0319.bills.infra.crypto

import android.content.Context
import android.util.Base64
import bilibili.api.ticket.v1.TicketOuterClass
import bilibili.metadata.MetadataOuterClass
import bilibili.metadata.device.DeviceOuterClass
import bilibili.metadata.fawkes.Fawkes
import bilibili.metadata.locale.LocaleOuterClass
import bilibili.metadata.network.NetworkOuterClass
import com.google.protobuf.ByteString
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.UserAgentBuilder
import com.dhs0319.bills.core.common.log.Logger
import datacenter.hakase.protobuf.AndroidDeviceInfoOuterClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import androidx.core.content.edit
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
class TicketGenerator(
    context: Context,
    private val deviceIdentity: DeviceIdentity,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "TicketGenerator"
        private const val REFRESH_THRESHOLD_MS = 1800_000L
        private const val MAX_RETRY = 2
        private const val TICKET_ENDPOINT = "bilibili.api.ticket.v1.Ticket/GetTicket"
    }

    private data class TicketResp(
        val ticket: String,
        val createdAt: Long,
        val ttl: Long
    )

    private val prefs = context.getSharedPreferences("ticket_prefs", Context.MODE_PRIVATE)
    private val refreshMutex = Mutex()
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deviceInfoCollector = DeviceInfoCollector(context, deviceIdentity)
    private val backgroundRefreshing = AtomicBoolean(false)

    // 同一快照读取归属、票据和有效期。旧缓存没有归属时按未命中处理。
    private class CachedTicket(val mid: Long, val value: String, val expiresAt: Long)
    @Volatile private var saved: CachedTicket? = null

    private fun snapshot(): CachedTicket = saved ?: synchronized(this) {
        saved ?: CachedTicket(
            prefs.getLong("ticket_mid", -1L),
            prefs.getString("ticket", "").orEmpty(),
            prefs.getLong("ticket_expire_at_ms", 0L)
        ).also { saved = it }
    }

    private fun currentTicket(mid: Long, minRemaining: Long = 0L): String? =
        snapshot().takeIf {
            it.mid == mid && it.value.isNotEmpty() && it.expiresAt - System.currentTimeMillis() > minRemaining
        }?.value

    suspend fun getOrRefresh(mid: Long = 0, accessKey: String = ""): String {
        return currentTicket(mid, REFRESH_THRESHOLD_MS) ?: refresh(mid, accessKey) ?: currentTicket(mid).orEmpty()
    }

    fun getTicketForHeader(mid: Long = 0, accessKey: String = ""): String {
        val ticket = snapshot().takeIf { it.mid == mid && it.value.isNotEmpty() }
        val remaining = (ticket?.expiresAt ?: 0L) - System.currentTimeMillis()
        if (remaining < REFRESH_THRESHOLD_MS) refreshInBackground(mid, accessKey)
        return if (remaining > 0) ticket?.value.orEmpty() else ""
    }

    fun getTicketInfo(): Map<String, String> {
        val ticket = snapshot()
        return mapOf("ticket" to ticket.value, "expireAt" to ticket.expiresAt.toString())
    }

    @Synchronized
    fun clearCachedTicket() {
        saved = CachedTicket(-1L, "", 0L)
        prefs.edit {
            remove("ticket_mid")
            remove("ticket")
            remove("ticket_expire_at_ms")
        }
    }

    fun buildAndroidDeviceInfo(mid: Long = 0): AndroidDeviceInfoOuterClass.AndroidDeviceInfo {
        return deviceInfoCollector.collect(mid)
    }

    private fun refreshInBackground(mid: Long, accessKey: String) {
        if (!backgroundRefreshing.compareAndSet(false, true)) return
        bgScope.launch {
            try {
                refresh(mid, accessKey)
                Logger.d(TAG) { "后台刷新 ticket 完成" }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Logger.w(TAG) { "后台刷新 ticket 失败" }
            } finally {
                backgroundRefreshing.set(false)
            }
        }
    }

    private suspend fun refresh(mid: Long, accessKey: String = ""): String? {
        return refreshMutex.withLock {
            val before = snapshot()
            currentTicket(mid, REFRESH_THRESHOLD_MS)?.let { return@withLock it }

            Logger.d(TAG) { "Refreshing ticket..." }

            for (attempt in 1..MAX_RETRY) {
                try {
                    val ticket = fetchFromServer(mid, accessKey)
                    if (!saveTicket(before, mid, ticket)) return@withLock null
                    Logger.d(TAG) { "Ticket refreshed, ttl=${ticket.ttl}s" }
                    return@withLock ticket.ticket
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (attempt == MAX_RETRY) break
                    val delayMs = minOf(attempt * 1000L, 15_000L)
                    Logger.w(TAG) { "第 $attempt 次刷新失败，稍后重试" }
                    delay(delayMs)
                }
            }

            Logger.e(TAG) { "请求票据刷新失败" }
            null
        }
    }

    private suspend fun fetchFromServer(mid: Long, accessKey: String = ""): TicketResp {
        val fingerprintBytes = buildAndroidDeviceInfo(mid).toByteArray()
        val deviceBytes = buildDeviceProtobuf()

        val hmac = Mac.getInstance("HmacSHA256")
        hmac.init(SecretKeySpec(BiliConstants.HMAC_KEY.toByteArray(), "HmacSHA256"))
        hmac.update(deviceBytes)
        hmac.update("x-exbadbasket".toByteArray())
        hmac.update(ByteArray(0))
        hmac.update("x-fingerprint".toByteArray())
        hmac.update(fingerprintBytes)
        val sign = hmac.doFinal()

        val request = TicketOuterClass.GetTicketRequest.newBuilder().apply {
            keyId = BiliConstants.TICKET_KEY_ID
            token = ""
            putContext("x-fingerprint", ByteString.copyFrom(fingerprintBytes))
            putContext("x-exbadbasket", ByteString.EMPTY)
            this.sign = ByteString.copyFrom(sign)
        }.build()

        val grpcFrame = buildGrpcFrame(request.toByteArray())
        val metadataBytes = buildMetadataProtobuf(accessKey)
        val networkBytes = buildNetworkProtobuf()
        val localeBytes = buildLocaleProtobuf()
        val fawkesBytes = buildFawkesProtobuf()
        val oldTicket = currentTicket(mid).orEmpty()

        val httpRequest = Request.Builder()
            .url("${BiliConstants.BASE_URL_APP}/$TICKET_ENDPOINT")
            .post(grpcFrame.toRequestBody(null))
            .addHeader("content-type", "application/grpc")
            .addHeader("accept-encoding", "gzip")
            .addHeader(
                "user-agent",
                UserAgentBuilder.buildGrpcUserAgent(deviceIdentity.model, deviceIdentity.osVer)
            )
            .addHeader("x-bili-metadata-bin", Base64.encodeToString(metadataBytes, Base64.NO_WRAP or Base64.NO_PADDING))
            .addHeader("x-bili-device-bin", Base64.encodeToString(deviceBytes, Base64.NO_WRAP or Base64.NO_PADDING))
            .addHeader("x-bili-network-bin", Base64.encodeToString(networkBytes, Base64.NO_WRAP or Base64.NO_PADDING))
            .addHeader("x-bili-locale-bin", Base64.encodeToString(localeBytes, Base64.NO_WRAP or Base64.NO_PADDING))
            .addHeader("x-bili-fawkes-req-bin", Base64.encodeToString(fawkesBytes, Base64.NO_WRAP or Base64.NO_PADDING))
            .addHeader("x-bili-restriction-bin", "")
            .addHeader("x-bili-exps-bin", "")
            .addHeader("x-bili-trace-id", TraceIdGenerator.generate())
            .addHeader("x-bili-aurora-eid", if (mid > 0) AuroraEidGenerator.generate(mid) else "")
            .addHeader("x-bili-mid", if (mid > 0) mid.toString() else "")
            .addHeader("x-bili-aurora-zone", "")
            .addHeader("x-bili-gaia-vtoken", "")
            .addHeader("x-bili-ticket", oldTicket)
            .addHeader("buvid", deviceIdentity.buvid)
            .addHeader("env", BiliConstants.ENV)
            .addHeader("app-key", BiliConstants.APP_KEY_NAME)
            .apply {
                if (accessKey.isNotEmpty()) {
                    addHeader("authorization", "identify_v1 $accessKey")
                }
            }
            .build()

        val response = withContext(Dispatchers.IO) {
            okHttpClient.newCall(httpRequest).execute()
        }
        response.use {
            if (it.code != 200) {
                throw Exception("HTTP ${it.code}: ${it.message}")
            }

            val responseBytes = it.body?.bytes() ?: throw Exception("Empty response")
            val grpcEncoding = it.header("grpc-encoding")
            val payload = decodeGrpcFrame(responseBytes, grpcEncoding)
            val ticketResponse = TicketOuterClass.GetTicketResponse.parseFrom(payload)

            return TicketResp(
                ticket = ticketResponse.ticket,
                createdAt = ticketResponse.createdAt,
                ttl = ticketResponse.ttl
            )
        }
    }

    private fun buildGrpcFrame(protobufBytes: ByteArray): ByteArray {
        val frame = ByteArray(5 + protobufBytes.size)
        frame[0] = 0x00
        frame[1] = ((protobufBytes.size shr 24) and 0xFF).toByte()
        frame[2] = ((protobufBytes.size shr 16) and 0xFF).toByte()
        frame[3] = ((protobufBytes.size shr 8) and 0xFF).toByte()
        frame[4] = (protobufBytes.size and 0xFF).toByte()
        System.arraycopy(protobufBytes, 0, frame, 5, protobufBytes.size)
        return frame
    }

    private fun decodeGrpcFrame(responseBytes: ByteArray, grpcEncoding: String?): ByteArray {
        if (responseBytes.size < 5) return ByteArray(0)
        val compressionFlag = responseBytes[0].toInt()
        val payload = responseBytes.copyOfRange(5, responseBytes.size)
        return if (compressionFlag != 0 && (grpcEncoding == "gzip" || compressionFlag == 1)) {
            GZIPInputStream(ByteArrayInputStream(payload)).use { it.readBytes() }
        } else {
            payload
        }
    }

    private fun buildDeviceProtobuf(): ByteArray {
        val fts = System.currentTimeMillis() / 1000 - (30 * 24 * 3600)
        return DeviceOuterClass.Device.newBuilder().apply {
            appId = BiliConstants.APP_ID
            build = BiliConstants.BUILD
            buvid = deviceIdentity.buvid
            mobiApp = BiliConstants.MOBI_APP
            platform = BiliConstants.PLATFORM
            device = ""
            channel = BiliConstants.CHANNEL
            brand = deviceIdentity.brand
            model = deviceIdentity.model
            osver = deviceIdentity.osVer
            fpLocal = deviceIdentity.fp
            fpRemote = deviceIdentity.fp
            versionName = BiliConstants.VERSION
            fp = deviceIdentity.fp
            this.fts = fts
        }.build().toByteArray()
    }

    private fun buildMetadataProtobuf(accessKey: String = ""): ByteArray {
        return MetadataOuterClass.Metadata.newBuilder().apply {
            this.accessKey = accessKey
            mobiApp = BiliConstants.MOBI_APP
            device = ""
            build = BiliConstants.BUILD
            channel = BiliConstants.CHANNEL
            buvid = deviceIdentity.buvid
            platform = BiliConstants.PLATFORM
        }.build().toByteArray()
    }

    private fun buildNetworkProtobuf(): ByteArray {
        return NetworkOuterClass.Network.newBuilder().apply {
            type = NetworkOuterClass.NetworkType.WIFI
            tf = NetworkOuterClass.TFType.TF_UNKNOWN
            oid = "46000"
        }.build().toByteArray()
    }

    private fun buildLocaleProtobuf(): ByteArray {
        val cLocale = LocaleOuterClass.LocaleIds.newBuilder()
            .setLanguage("zh")
            .setRegion("CN")
            .build()
        val sLocale = LocaleOuterClass.LocaleIds.newBuilder()
            .setLanguage("zh")
            .setRegion("CN")
            .build()

        return LocaleOuterClass.Locale.newBuilder().apply {
            this.cLocale = cLocale
            this.sLocale = sLocale
            timezone = ""
        }.build().toByteArray()
    }

    private fun buildFawkesProtobuf(): ByteArray {
        val sessionId = UUID.randomUUID().toString().replace("-", "").substring(0, 8)
        return Fawkes.FawkesReq.newBuilder().apply {
            appkey = BiliConstants.APP_KEY_NAME
            env = BiliConstants.ENV
            this.sessionId = sessionId
        }.build().toByteArray()
    }

    @Synchronized
    private fun saveTicket(before: CachedTicket, mid: Long, ticket: TicketResp): Boolean {
        if (saved !== before) return false
        val createdAtMs = if (ticket.createdAt > 0) ticket.createdAt * 1000 else System.currentTimeMillis()
        val expireAtMs = createdAtMs + ticket.ttl * 1000
        saved = CachedTicket(mid, ticket.ticket, expireAtMs)
        prefs.edit {
            putLong("ticket_mid", mid)
            putString("ticket", ticket.ticket)
            putLong("ticket_expire_at_ms", expireAtMs)
        }
        return true
    }
}
