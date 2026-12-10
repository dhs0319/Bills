package com.dhs0319.bills.feature.settings.danmaku

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.DanmakuSettingsSection
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.feature.settings.SettingsViewModel
import com.dhs0319.bills.feature.settings.components.SettingDropdown

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DanmakuSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val canvasModes = remember {
        DanmakuCanvasMode.entries.filter {
            it != DanmakuCanvasMode.Hardware || Build.VERSION.SDK_INT >= 26
        }
    }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("弹幕设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingDropdown(
                title = "弹幕绘制方式",
                selected = playerSettings.danmakuCanvasMode,
                options = canvasModes,
                optionLabel = { it.label },
                onSelect = { mode ->
                    if (mode != playerSettings.danmakuCanvasMode) {
                        viewModel.updateDanmakuCanvasMode(mode)
                    }
                }
            )
            Text(
                text = "Android 8.0 及以上默认开启硬件绘制，出错时自动回退软件绘制。",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            DanmakuSettingsSection(
                config = playerSettings.danmaku,
                onConfigChange = viewModel::updateDanmaku,
                showTitle = false
            )
        }
    }
}
