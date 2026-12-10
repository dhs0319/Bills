package com.dhs0319.bills.core.model

/** Hardware is the default on API 26+; older devices use software. */
enum class DanmakuCanvasMode(val label: String) {
    Hardware("硬件绘制"),
    Software("软件绘制");

    fun supportedOn(sdkInt: Int): DanmakuCanvasMode =
        if (this == Hardware && sdkInt < 26) Software else this

    companion object {
        // Original was the software baseline in the previous experimental build.
        fun fromStoredValue(value: String?): DanmakuCanvasMode = when (value) {
            null, Hardware.name -> Hardware
            else -> Software
        }
    }
}
