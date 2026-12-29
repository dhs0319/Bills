package com.dhs0319.bills.core.common

/**
 * B站请求使用的 User-Agent 构建器
 */
object UserAgentBuilder {

    fun buildGrpcUserAgent(model: String, osVer: String, hd: Boolean = false): String {
        val version = if (hd) BiliConstants.VERSION_HD else BiliConstants.VERSION
        return "Dalvik/2.1.0 (Linux; U; Android $osVer; $model Build/PQ3A.190605.07021633) " +
                "$version ${buildBiliAppTail(model, osVer, hd)}"
    }

    fun buildRestfulUserAgent(model: String, osVer: String, hd: Boolean = false): String {
        val version = if (hd) BiliConstants.VERSION_HD else BiliConstants.VERSION
        return "Mozilla/5.0 BiliDroid/$version (bbcallen@gmail.com) " +
                buildBiliAppTail(model, osVer, hd)
    }

    fun buildPlayerUserAgent(): String {
        return "Bilibili Freedoooooom/MarkII"
    }

    fun buildWebUserAgent(): String {
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }

    private fun buildBiliAppTail(model: String, osVer: String, hd: Boolean = false): String {
        val app = if (hd) BiliConstants.MOBI_APP_HD else BiliConstants.MOBI_APP
        val build = if (hd) BiliConstants.BUILD_STR_HD else BiliConstants.BUILD_STR
        val channel = if (hd) "master" else BiliConstants.CHANNEL
        return "os/android model/$model mobi_app/$app " +
                "build/$build channel/$channel innerVer/$build osVer/$osVer network/2"
    }
}
