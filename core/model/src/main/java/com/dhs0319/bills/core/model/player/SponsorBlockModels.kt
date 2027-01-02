package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

// 只用域名标识服务器，节点的地区和提供者变化不会触发重新取片段。
@JvmInline
value class SponsorBlockServer private constructor(val host: String) {
    companion object {
        val Primary = SponsorBlockServer("bsb.prts.cc")
        val Cloudflare = SponsorBlockServer("bsb.mugendaimewtype.com")
        private val domain = Regex("""(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}""")

        fun fromHost(value: String?): SponsorBlockServer? {
            if (value == null || value.length !in 4..253) return null
            val host = value.lowercase()
            if (!domain.matches(host) || host.endsWith(".local") || host.endsWith(".localhost")) return null
            return SponsorBlockServer(host)
        }
    }
}

enum class SkipMode(val key: String, val label: String) {
    Manual("manual", "手动跳过"),
    Once("once", "跳过一次"),
    Always("always", "自动跳过"),
    Mark("mark", "仅标记"),
    Off("off", "忽略")
}

enum class SegmentCategory(
    val key: String,
    val title: String,
    val defaultColor: Int,
    val defaultMode: SkipMode = SkipMode.Mark,
    val markerOnly: Boolean = false
) {
    Sponsor("sponsor", "广告 / 恰饭", 0xFF00D400.toInt(), SkipMode.Manual),
    SelfPromo("selfpromo", "自我推广", 0xFFFFDE00.toInt(), SkipMode.Once),
    Exclusive("exclusive_access", "独家访问 / 抢先体验", 0xFF008A5C.toInt(), markerOnly = true),
    Interaction("interaction", "互动提示", 0xFFCC00FF.toInt(), SkipMode.Once),
    Highlight("poi_highlight", "精彩片段", 0xFFFF1684.toInt(), markerOnly = true),
    Intro("intro", "开场动画", 0xFF00E5E5.toInt(), SkipMode.Once),
    Outro("outro", "片尾", 0xFF536DFE.toInt(), SkipMode.Once),
    Preview("preview", "预告 / 回顾", 0xFF0099E5.toInt()),
    MusicOfftopic("music_offtopic", "音乐间隙", 0xFFFF9900.toInt()),
    Filler("filler", "无关内容", 0xFF8844FF.toInt())
}

@Immutable
data class PlaybackMarker(val startMs: Long, val endMs: Long, val color: Int)
