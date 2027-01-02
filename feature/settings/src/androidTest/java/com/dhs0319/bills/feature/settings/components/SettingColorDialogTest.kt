package com.dhs0319.bills.feature.settings.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.PresetColors
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.designsystem.theme.previewThemePrimaryColor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingColorDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun previewsMatchAppliedThemeAndSurviveSelectionChanges() {
        val dark = mutableStateOf(false)
        val selected = mutableStateOf(PresetColors.first().first)
        val previews = mutableMapOf<Color, Color>()
        val calls = mutableListOf<Color>()
        var primary = Color.Unspecified
        compose.setContent {
            val isDark = dark.value
            val config = ThemeConfig(
                themeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                seedColor = selected.value,
                animationSpeed = AnimationSpeed.OFF
            )
            BiliTheme(config) {
                val applied = MaterialTheme.colorScheme.primary
                SideEffect { primary = applied }
                SettingColorDialog(
                    title = "主题色", colors = PresetColors, selected = selected.value,
                    onDismiss = {}, onSelect = {},
                    previewColor = { seed ->
                        calls += seed
                        previewThemePrimaryColor(seed, isDark).also { previews[seed] = it }
                    }
                )
            }
        }
        for (isDark in listOf(false, true)) {
            compose.runOnIdle { dark.value = isDark }
            for ((seed, label) in PresetColors) {
                compose.runOnIdle { selected.value = seed }
                compose.runOnIdle { assertEquals(label, primary, previews[seed]) }
            }
        }
        compose.runOnIdle { assertEquals(PresetColors.size * 2, calls.size) }
    }
}
