package com.dhs0319.bills.feature.settings.other

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.playback.SponsorBlockCatalogState
import com.dhs0319.bills.core.playback.SponsorBlockRepository
import com.dhs0319.bills.core.playback.SponsorBlockServerCatalog
import com.dhs0319.bills.core.settings.SponsorBlockConfig
import com.dhs0319.bills.core.settings.SponsorBlockSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface ServerConnection {
    data object Idle : ServerConnection
    data object Checking : ServerConnection
    data class Connected(val latencyMs: Long) : ServerConnection
    data object Failed : ServerConnection
}

@HiltViewModel
class SponsorBlockViewModel @Inject constructor(
    private val settings: SponsorBlockSettings,
    private val repository: SponsorBlockRepository,
    private val catalog: SponsorBlockServerCatalog
) : ViewModel() {
    val config = settings.config.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SponsorBlockConfig())
    private val _connection = MutableStateFlow<ServerConnection>(ServerConnection.Idle)
    internal val connection = _connection.asStateFlow()
    private var checkJob: Job? = null
    private val _servers = MutableStateFlow(SponsorBlockCatalogState())
    internal val servers = _servers.asStateFlow()
    private var loadJob: Job? = null

    fun loadServers(force: Boolean) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            catalog.load(force).collect { _servers.value = it }
        }
    }

    fun setServer(server: SponsorBlockServer) {
        if (config.value.server == server) return
        viewModelScope.launch {
            settings.setServer(server)
            checkJob?.cancel()
            _connection.value = ServerConnection.Idle
        }
    }

    fun checkConnection() {
        if (_connection.value == ServerConnection.Checking) return
        val server = config.value.server
        _connection.value = ServerConnection.Checking
        checkJob = viewModelScope.launch {
            _connection.value = repository.checkConnection(server)?.let { ServerConnection.Connected(it) }
                ?: ServerConnection.Failed
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setEnabled(enabled) }
    }

    fun setMode(category: SegmentCategory, mode: SkipMode) {
        viewModelScope.launch { settings.setMode(category, mode) }
    }

    fun setColor(category: SegmentCategory, color: Int) {
        viewModelScope.launch { settings.setColor(category, color) }
    }
}
