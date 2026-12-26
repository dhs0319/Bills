package com.dhs0319.bills.core.model

object WebLinkParser {

    fun parse(url: String): WebLinkTarget = parse(VideoTargetTool.ParsedUri(url))

    fun parse(link: VideoTargetTool.ParsedUri): WebLinkTarget = with(link) {
        when {
            video -> parseVideo(link)
            (native && host == "bangumi") || (site && path.startsWith("/bangumi/play/")) -> parseBangumi(link)
            (native && host == "space") || (web && host == "space.bilibili.com") ->
                path.substringAfterLast('/').toLongOrNull()?.takeIf { it > 0 }
                    ?.let(WebLinkTarget::ToSpace) ?: WebLinkTarget.Stay
            (native && host == "live") || (web && host == "live.bilibili.com") ->
                path.substringAfterLast('/').toLongOrNull()?.takeIf { it > 0 }
                    ?.let(WebLinkTarget::ToLive) ?: WebLinkTarget.Stay
            else -> WebLinkTarget.Stay
        }
    }

    private fun parseVideo(link: VideoTargetTool.ParsedUri): WebLinkTarget {
        val bvid = link.bvid()
        val aid = link.aid()
        if (aid == null && bvid == null) return WebLinkTarget.Stay
        return WebLinkTarget.ToVideo(
            VideoTarget.Ugc(
                aid = aid ?: 0L,
                cid = link.cid() ?: 0L,
                bvid = bvid,
                src = VideoTargetTool.feed()
            )
        )
    }

    private fun parseBangumi(link: VideoTargetTool.ParsedUri): WebLinkTarget {
        val epId = link.epId()
        if (epId != null) {
            return WebLinkTarget.ToVideo(
                VideoTarget.Pgc(epId = epId, src = VideoTargetTool.feed())
            )
        }
        val seasonId = link.path.substringAfterLast('/')
            .removePrefix("ss").toLongOrNull()?.takeIf { it > 0L }
            ?: return WebLinkTarget.Stay
        return WebLinkTarget.ToVideo(
            VideoTarget.Pgc(
                seasonId = seasonId,
                src = VideoTargetTool.feed()
            )
        )
    }
}
