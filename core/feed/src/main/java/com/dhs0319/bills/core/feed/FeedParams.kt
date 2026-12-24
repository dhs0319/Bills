package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.settings.FeedRequestSettings

// 推荐请求使用从 0 开始的页码，卡片自身的 idx 仅用于标识。
internal fun feedParams(
    page: Int,
    settings: FeedRequestSettings,
    interest: FeedInterest?
): Map<String, String> = buildMap {
    put("channel", "master")
    put("column", "2")
    put("device", "phone")
    put("device_name", "android")
    put("device_type", "0")
    put("disable_rcmd", if (settings.personalizedRcmd) "0" else "1")
    put("flush", "8")
    put("fnval", "976")
    put("fnver", "0")
    put("force_host", "2")
    put("fourk", "1")
    put("guidance", "1")
    put("https_url_req", "1")
    put("idx", page.toString())
    put("network", "wifi")
    put("player_net", "1")
    put("pull", (page == 0).toString())
    put("qn", "32")
    put("recsys_mode", "0")
    put("splash_id", "")
    put("voice_balance", "0")
    if (settings.lessonsMode) put("lessons_mode", "1")
    if (settings.teenagersMode) {
        put("teenagers_age", settings.teenagersAge.toString())
        put("teenagers_mode", "1")
    }
    if (interest != null) {
        put("interest_id", interest.id.toString())
        put("interest_result", interest.result)
        put("interest_pos_ids", interest.posIds)
    }
}
