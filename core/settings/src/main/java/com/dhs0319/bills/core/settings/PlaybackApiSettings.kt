package com.dhs0319.bills.core.settings

/** One DataStore snapshot for all preferences used by a play URL request. */
data class PlaybackApiSettings(
    val enableHdrAnd8k: Boolean,
    val needTrial: Boolean,
    val preferredCodec: Int,
    val forceHost: Int,
    val enableWebPlayback: Boolean
)
