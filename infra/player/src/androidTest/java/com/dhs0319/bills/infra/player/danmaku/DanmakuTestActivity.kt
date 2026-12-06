package com.dhs0319.bills.infra.player.danmaku

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.widget.FrameLayout

/** Surface host packaged only in the instrumentation APK. */
class DanmakuTestActivity : Activity() {
    lateinit var host: FrameLayout
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        host = FrameLayout(this).apply { setBackgroundColor(0xff123456.toInt()) }
        setContentView(host)
    }
}
