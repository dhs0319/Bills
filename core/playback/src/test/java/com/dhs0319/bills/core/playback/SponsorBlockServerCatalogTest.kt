package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.SponsorBlockServer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SponsorBlockServerCatalogTest {
    @get:Rule val folder = TemporaryFolder()
    private val cache get() = File(folder.root, "servers.json")
    private val response = """{"schemaVersion":4,"servers":[
        {"role":"primary","url":"https://unknown.example.com"},
        {"role":"mirror","url":"https://bsb.prts.cc"},
        {"role":"mirror","url":"https://ONE.example.org/","region":"CN-GZ","provider":{"name":"Alice"}},
        {"role":"mirror","url":"https://one.example.org"},
        {"role":"mirror","url":"https://two.example.org","owner":"Bob","provider":{"name":""}},
        {"role":"mirror","url":"https://user@three.example.org"},
        {"role":"mirror","url":"https://three.example.org/path"},
        {"role":"mirror","url":"http://three.example.org"},
        {"role":"mirror","url":"https://127.0.0.1"},
        {"role":"mirror","url":"https://localhost"},
        {"role":"mirror","url":{}},null
    ]}"""

    @Test fun keepsOfficialNodesAndOnlyDistinctHttpsMirrors() {
        val nodes = requireNotNull(parseServerCatalog(response))
        assertEquals(listOf(SponsorBlockServer.Primary, SponsorBlockServer.Cloudflare), nodes.take(2).map { it.server })
        assertEquals(listOf("one.example.org", "two.example.org"), nodes.drop(2).map { it.label })
        assertEquals("CN-GZ · 镜像 · Alice", nodes[2].description)
        assertEquals("镜像 · Bob", nodes[3].description)
        assertNull(parseServerCatalog("""{"servers":[]}"""))
        assertNull(parseServerCatalog("<html>"))
    }

    @Test fun backupIsCachedAcrossInstancesAndManualRefreshBypassesCache() = runTest {
        val urls = mutableListOf<String>()
        val catalog = SponsorBlockServerCatalog({ cache }) { url ->
            urls += url
            if (urls.size == 1) "{}" else response
        }
        val result = catalog.load(false).toList()
        assertTrue(result.first().refreshing)
        assertEquals(4, result.last().nodes.size)
        assertTrue(urls[0].startsWith("https://nkbe.top/"))
        assertTrue(urls[1].startsWith("https://raw.githubusercontent.com/"))
        val reopened = SponsorBlockServerCatalog({ cache }) { url ->
            urls += url
            response.replace("Alice", "Carol")
        }
        assertEquals(result.last(), reopened.load(false).toList().single())
        assertEquals(2, urls.size)
        val refreshed = reopened.load(true).toList()
        assertEquals(result.last().nodes, refreshed.first().nodes)
        assertEquals("CN-GZ · 镜像 · Carol", refreshed.last().nodes[2].description)
        assertEquals(3, urls.size)
        assertEquals(refreshed.last(), reopened.load(false).toList().single())
    }

    @Test fun expiredListRemainsSelectableWhenBothSourcesFail() = runTest {
        cache.writeText(response)
        assertTrue(cache.setLastModified(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)))
        var requests = 0
        val catalog = SponsorBlockServerCatalog({ cache }) { requests++; null }
        val states = catalog.load(false).toList()
        assertEquals(2, requests)
        assertTrue(states.first().refreshing)
        assertEquals(4, states.first().nodes.size)
        assertEquals(states.first().nodes, states.last().nodes)
        assertTrue(states.last().failed)
        assertEquals(response, cache.readText())
    }

    @Test fun corruptCacheAndUnavailableSourcesStillAllowOfficialServers() = runTest {
        cache.writeText("invalid")
        val result = SponsorBlockServerCatalog({ cache }) { null }.load(false).toList().last()
        assertEquals(SponsorBlockCatalogState().nodes, result.nodes)
        assertTrue(result.failed)
        assertFalse(result.refreshing)
    }
}
