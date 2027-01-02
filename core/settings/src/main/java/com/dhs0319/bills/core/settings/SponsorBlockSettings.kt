package com.dhs0319.bills.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class SegmentRule(val mode: SkipMode, val color: Int)

data class SponsorBlockConfig(
    val enabled: Boolean = false,
    val rules: Map<SegmentCategory, SegmentRule> = emptyMap(),
    val server: SponsorBlockServer = SponsorBlockServer.Primary
) {
    fun rule(category: SegmentCategory): SegmentRule = rules[category]
        ?: SegmentRule(category.defaultMode, category.defaultColor)
}

@Singleton
class SponsorBlockSettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.appSettingsDataStore
    private val enabledKey = booleanPreferencesKey("sponsor_block_enabled")
    private val serverKey = stringPreferencesKey("sponsor_block_server")
    private val modes = SegmentCategory.entries.associateWith { stringPreferencesKey("sponsor_mode_${it.key}") }
    private val colors = SegmentCategory.entries.associateWith { intPreferencesKey("sponsor_color_${it.key}") }

    val config = observeConfig(playbackOnly = false)
    val playbackConfig = observeConfig(playbackOnly = true)

    // 播放时关闭开关只关心再次启用，设置页仍需展示保存的规则。
    private fun observeConfig(playbackOnly: Boolean) = store.data.distinctUntilChanged { old, new ->
        when {
            old[enabledKey] != new[enabledKey] -> false
            playbackOnly && new[enabledKey] != true -> true
            old[serverKey] != new[serverKey] -> false
            else -> modes.values.all { old[it] == new[it] } && colors.values.all { old[it] == new[it] }
        }
    }.map { prefs ->
        if (playbackOnly && prefs[enabledKey] != true) return@map SponsorBlockConfig()
        SponsorBlockConfig(
            enabled = prefs[enabledKey] ?: false,
            server = SponsorBlockServer.fromHost(prefs[serverKey]) ?: SponsorBlockServer.Primary,
            rules = SegmentCategory.entries.associateWith { category ->
                val key = prefs[modes.getValue(category)]
                val mode = SkipMode.entries.find { it.key == key } ?: category.defaultMode
                SegmentRule(
                    if (category.markerOnly && mode != SkipMode.Off) SkipMode.Mark else mode,
                    prefs[colors.getValue(category)] ?: category.defaultColor
                )
            }
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[enabledKey] = enabled }
    }

    suspend fun setServer(server: SponsorBlockServer) {
        store.edit { it[serverKey] = server.host }
    }

    suspend fun setMode(category: SegmentCategory, mode: SkipMode) {
        store.edit { it[modes.getValue(category)] = mode.key }
    }

    suspend fun setColor(category: SegmentCategory, color: Int) {
        store.edit { it[colors.getValue(category)] = color }
    }
}
