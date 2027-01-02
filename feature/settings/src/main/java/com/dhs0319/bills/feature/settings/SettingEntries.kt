package com.dhs0319.bills.feature.settings

import com.dhs0319.bills.feature.settings.navigation.APPEARANCE_ROUTE
import com.dhs0319.bills.feature.settings.navigation.AUDIO_VIDEO_ROUTE
import com.dhs0319.bills.feature.settings.navigation.DANMAKU_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.FEED_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.INTERACTION_ROUTE
import com.dhs0319.bills.feature.settings.navigation.OTHER_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.PERFORMANCE_ROUTE
import com.dhs0319.bills.feature.settings.navigation.PRIVACY_ROUTE
import com.dhs0319.bills.feature.settings.navigation.SPONSOR_BLOCK_ROUTE

data class SettingEntry(val title: String, val subtitle: String, val route: String)

val appearanceEntries = listOf(
    SettingEntry("主题模式", "浅色 深色 或跟随系统", APPEARANCE_ROUTE),
    SettingEntry("动态取色", "Android 12 及以上从壁纸提取颜色", APPEARANCE_ROUTE),
    SettingEntry("主题色", "选择应用主题颜色", APPEARANCE_ROUTE),
    SettingEntry("字体大小", "调整应用字体大小", APPEARANCE_ROUTE),
    SettingEntry("动画速度", "调整界面动画速度", APPEARANCE_ROUTE),
    SettingEntry("过渡动画", "调整页面切换动画样式", APPEARANCE_ROUTE),
)

val performanceEntries = listOf(
    SettingEntry("屏幕刷新率", "设置应用渲染帧率上限", PERFORMANCE_ROUTE),
    SettingEntry("固定底栏", "主页底栏不再随滚动自动收起", PERFORMANCE_ROUTE),
    SettingEntry("状态栏显示时间", "全屏播放器顶部状态栏", PERFORMANCE_ROUTE),
    SettingEntry("状态栏显示网速", "全屏播放器顶部状态栏", PERFORMANCE_ROUTE),
    SettingEntry("状态栏显示电量", "全屏播放器顶部状态栏", PERFORMANCE_ROUTE),
)

val otherEntries = listOf(
    SettingEntry("空降助手", "跳过广告、赞助和片头片尾，设置片段规则与进度条颜色", SPONSOR_BLOCK_ROUTE),
    SettingEntry("使用系统 DNS", "重启后生效，关闭后使用 HTTPDNS", OTHER_SETTINGS_ROUTE),
)

val audioVideoEntries = listOf(
    SettingEntry("默认画质", "设置默认视频和音频质量", AUDIO_VIDEO_ROUTE),
    SettingEntry("编码格式", "选择优先的编码格式", AUDIO_VIDEO_ROUTE),
    SettingEntry("强制 HTTPS", "使用 HTTPS 播放地址", AUDIO_VIDEO_ROUTE),
    SettingEntry("自动播放", "进入视频详情页时自动加载并播放视频", AUDIO_VIDEO_ROUTE),
    SettingEntry("后台视频播放", "视频和直播切到后台或锁屏后继续播放", AUDIO_VIDEO_ROUTE),
    SettingEntry("后台音频播放", "FM 等纯音频切到后台或锁屏后继续播放", AUDIO_VIDEO_ROUTE),
)

val danmakuEntries = listOf(
    SettingEntry("弹幕绘制方式", "软件绘制 硬件绘制", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕显示区域", "滚动弹幕显示范围，1/4屏 半屏 3/4屏 满屏", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕不透明度", "调整弹幕透明度", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕字体大小", "调整弹幕字号", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕字体粗细", "细体 普通 适中 半粗 粗体", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕速度", "调整弹幕移动速度", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("弹幕密度", "稀疏 标准 密集，控制同屏数量与防重叠", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("智能云屏蔽", "按等级过滤低权重弹幕", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("重复弹幕合并", "短时间内相同内容只显示一次", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("滚动弹幕", "显示或隐藏滚动弹幕", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("顶部弹幕", "显示或隐藏顶部固定弹幕", DANMAKU_SETTINGS_ROUTE),
    SettingEntry("底部弹幕", "显示或隐藏底部固定弹幕", DANMAKU_SETTINGS_ROUTE),
)

val interactionEntries = listOf(
    SettingEntry("长按倍速播放", "控制长按屏幕时的临时倍速", INTERACTION_ROUTE),
    SettingEntry("长按播放倍速", "选择长按时使用的倍速", INTERACTION_ROUTE),
    SettingEntry("亮度控制手势", "在播放器左侧上下滑动调节亮度", INTERACTION_ROUTE),
    SettingEntry("音量控制手势", "在播放器右侧上下滑动调节音量", INTERACTION_ROUTE),
    SettingEntry("双击暂停/继续", "控制播放器中央双击播放和暂停", INTERACTION_ROUTE),
    SettingEntry("双击快进/后退", "控制播放器两侧双击跳转", INTERACTION_ROUTE),
    SettingEntry("快进和后退秒数", "设置双击跳转时长，5 到 30 秒", INTERACTION_ROUTE),
)

val feedEntries = listOf(
    SettingEntry("个性化推荐", "基于历史记录推荐内容", FEED_SETTINGS_ROUTE),
    SettingEntry("课堂推荐模式", "只推荐学习相关视频", FEED_SETTINGS_ROUTE),
    SettingEntry("未成年推荐", "按指定年龄请求未成年推荐内容", FEED_SETTINGS_ROUTE),
)

val privacyEntries = listOf(
    SettingEntry("禁止 Gaia 上报", "阻止应用列表风控数据上报", PRIVACY_ROUTE),
)

val allSettingEntries =
    appearanceEntries + performanceEntries + otherEntries + audioVideoEntries +
        danmakuEntries + interactionEntries + feedEntries + privacyEntries
