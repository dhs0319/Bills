package com.dhs0319.bills.core.playback

import android.content.Context
import com.dhs0319.bills.core.model.SponsorBlockServer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.FileSystem
import okio.Path.Companion.toOkioPath

internal const val MAX_CATALOG_BYTES = 256 * 1024L
private val lifetimeMs = TimeUnit.HOURS.toMillis(24)
private val sources = listOf(
    "https://nkbe.top/bilisponsorblock/servers.v4.json",
    "https://raw.githubusercontent.com/BilibiliSponsorBlock/server_list/main/data/servers.json"
)

data class SponsorBlockNode(val server: SponsorBlockServer, val label: String, val description: String)

private val officialNodes = listOf(
    SponsorBlockNode(SponsorBlockServer.Primary, "主服务器（默认）", SponsorBlockServer.Primary.host),
    SponsorBlockNode(SponsorBlockServer.Cloudflare, "备用服务器 · Cloudflare", SponsorBlockServer.Cloudflare.host)
)

data class SponsorBlockCatalogState(
    val nodes: List<SponsorBlockNode> = officialNodes,
    val refreshing: Boolean = false,
    val failed: Boolean = false
)

@Singleton
class SponsorBlockServerCatalog internal constructor(
    private val cacheFile: () -> File,
    private val fetch: suspend (String) -> String?
) {
    @Inject constructor(@ApplicationContext context: Context, repository: SponsorBlockRepository) : this(
        { File(context.cacheDir, "sponsor_servers_v4.json") }, repository::fetchServerList
    )

    private val mutex = Mutex()

    fun load(force: Boolean) = flow {
        mutex.withLock {
            val file = cacheFile()
            val cached = try {
                if (file.length() in 1..MAX_CATALOG_BYTES) parseServerCatalog(file.readText()) else null
            } catch (_: IOException) {
                null
            }
            val age = System.currentTimeMillis() - file.lastModified()
            if (!force && cached != null && age in 0 until lifetimeMs) {
                emit(SponsorBlockCatalogState(cached))
                return@withLock
            }

            // 先展示上次可用的节点，网络异常时也不清空列表。
            val existing = cached ?: officialNodes
            emit(SponsorBlockCatalogState(existing, refreshing = true))
            for (source in sources) {
                val body = fetch(source) ?: continue
                val nodes = parseServerCatalog(body) ?: continue
                save(file, body)
                emit(SponsorBlockCatalogState(nodes))
                return@withLock
            }
            emit(SponsorBlockCatalogState(existing, failed = true))
        }
    }.flowOn(Dispatchers.IO)

    private fun save(file: File, body: String) {
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            temp.writeText(body)
            FileSystem.SYSTEM.atomicMove(temp.toOkioPath(), file.toOkioPath())
        } catch (_: IOException) {
            // 写入失败时仍可使用这次拉取的结果。
        } finally {
            temp.delete()
        }
    }
}

internal fun parseServerCatalog(body: String): List<SponsorBlockNode>? {
    val root = try {
        Json.parseToJsonElement(body) as? JsonObject ?: return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    val entries = root["servers"] as? JsonArray ?: return null
    val nodes = officialNodes.toMutableList()
    val seen = officialNodes.mapTo(mutableSetOf()) { it.server }
    for (entry in entries) {
        val item = entry as? JsonObject ?: continue
        if (item.text("role") != "mirror") continue
        val url = item.text("url") ?: continue
        if (!url.startsWith("https://")) continue
        val server = SponsorBlockServer.fromHost(url.removePrefix("https://").removeSuffix("/")) ?: continue
        if (!seen.add(server)) continue
        val provider = (item["provider"] as? JsonObject)?.text("name") ?: item.text("owner")
        val info = listOfNotNull(item.text("region")?.take(32), "镜像", provider?.take(48)).joinToString(" · ")
        nodes += SponsorBlockNode(server, server.host, info)
        if (nodes.size >= 128) break
    }
    return nodes.takeIf { it.size > officialNodes.size }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)
    ?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
