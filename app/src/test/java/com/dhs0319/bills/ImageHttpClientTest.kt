package com.dhs0319.bills

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class ImageHttpClientTest {
    @Test fun coverReusesWarmConnectionOnlyWithTheImagePool() = runBlocking {
        val server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        // 本机 HTTP/1.1 长连接，允许旧连接池和图片连接池分别建立连接。
        launch(Dispatchers.IO) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (e: SocketException) {
                    if (server.isClosed) break else throw e
                }
                launch {
                    socket.use {
                        it.soTimeout = 5000
                        val output = it.getOutputStream()
                        val response = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".toByteArray()
                        it.getInputStream().bufferedReader().forEachLine { line ->
                            if (line.isEmpty()) output.write(response)
                        }
                    }
                }
            }
        }
        try {
            val request = Request.Builder().url("http://127.0.0.1:${server.localPort}/").build()
            fun connectionsForCover(warmup: (OkHttpClient, ImageHttpClient) -> OkHttpClient?): Int {
                var connects = 0
                val listener = object : EventListener() {
                    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
                        if (call.request().method == "GET") connects++
                    }
                }
                val base = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).eventListener(listener).build()
                val images = ImageHttpClient(base) { "image-test" }
                try {
                    val head = request.newBuilder().head().build()
                    warmup(base, images)?.newCall(head)?.execute()?.use { assertEquals(200, it.code) }
                    images.client.newCall(request).execute().use { assertEquals(200, it.code) }
                    return connects
                } finally {
                    images.client.connectionPool.evictAll()
                    base.connectionPool.evictAll()
                }
            }
            assertEquals(1, connectionsForCover { _, _ -> null })
            assertEquals(1, connectionsForCover { base, _ -> base })
            assertEquals(0, connectionsForCover { _, images -> images.warmupClient() })
        } finally {
            server.close()
        }
    }

    @Test fun warmupSharesOnlyTheImagePoolAndSuppressesFailureNotifications() {
        val listener = object : EventListener() {}
        val base = OkHttpClient.Builder().eventListener(listener).build()
        val images = ImageHttpClient(base) { "image-test" }
        val probe = images.warmupClient()
        assertNotSame(base.connectionPool, images.client.connectionPool)
        assertSame(images.client.connectionPool, probe.connectionPool)
        val request = Request.Builder().url("https://i0.hdslb.com").build()
        assertSame(EventListener.NONE, probe.eventListenerFactory.create(probe.newCall(request)))
        assertSame(listener, images.client.eventListenerFactory.create(images.client.newCall(request)))
        assertFalse(probe.followRedirects)
        assertTrue(images.client.followRedirects)
    }

    @Test fun failureOnOneHostDoesNotInterruptTheOtherProbes() = runTest {
        val seen = ConcurrentHashMap.newKeySet<String>()
        val base = OkHttpClient.Builder().addInterceptor {
            val request = it.request()
            assertEquals("HEAD", request.method)
            seen.add(request.url.host)
            throw IOException("offline")
        }.build()
        ImageHttpClient(base) { "image-test" }.warmUp()
        assertEquals(setOf("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com"), seen)
    }
}
