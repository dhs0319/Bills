package com.dhs0319.bills.infra.player

import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/** The selected URL stays first until it fails. Alternatives are tried sequentially, never raced. */
internal class PlaybackUrls(primary: String, backups: List<String>, private val nowMs: () -> Long) {
    val primaryUrl = primary
    val all = (listOf(primary) + backups).filter(String::isNotBlank).distinct().take(3)
    private var preferred = primary
    private val failedAtMs = mutableMapOf<String, Long>()

    @Synchronized
    fun candidates(): List<String> {
        val available = all.filter { url -> failedAtMs[url]?.let { nowMs() - it < 30_000L } != true }
        return (available.ifEmpty { all }).sortedBy { if (it == preferred) 0 else 1 }
    }

    @Synchronized
    fun onSuccess(url: String): Boolean {
        val changed = preferred != url
        preferred = url
        failedAtMs.remove(url)
        return changed
    }

    @Synchronized
    fun onFailure(url: String) { failedAtMs[url] = nowMs() }
}

internal fun IOException.canFallback(): Boolean {
    var error: Throwable? = this
    while (error != null) {
        when (error) {
            is PlaybackHttpException -> return error.statusCode in FALLBACK_HTTP_CODES || error.statusCode in 500..599
            is FileNotFoundException -> return false
            is InterruptedIOException -> if (error !is SocketTimeoutException) return false
        }
        error = error.cause
    }
    return true
}

private val FALLBACK_HTTP_CODES = setOf(403, 404, 410, 429)
