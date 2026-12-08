package com.localcomms.walkietalkie.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localcomms.walkietalkie.data.SettingsRepository
import com.localcomms.walkietalkie.model.NetworkRole
import com.localcomms.walkietalkie.model.NetworkSettings
import com.localcomms.walkietalkie.model.RadioState
import com.localcomms.walkietalkie.network.NetworkUtils
import com.localcomms.walkietalkie.service.WalkieTalkieService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WalkieTalkieViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)

    private val _uiState = MutableStateFlow(
        settingsRepository.loadSettings().let { saved ->
            RadioState(
                role = saved.role,
                displayName = saved.displayName,
                targetHostIp = saved.hostIp,
                port = saved.port,
                localIp = NetworkUtils.getLocalIpAddress(application)
            )
        }
    )
    val uiState: StateFlow<RadioState> = _uiState.asStateFlow()

    private val _savedSettings = MutableStateFlow(settingsRepository.loadSettings())
    val savedSettings: StateFlow<NetworkSettings> = _savedSettings.asStateFlow()

    private var service: WalkieTalkieService? = null
    private var serviceCollectJob: Job? = null
    private var isBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? WalkieTalkieService.LocalBinder ?: return
            val boundService = localBinder.getService()
            service = boundService
            isBound = true

            serviceCollectJob?.cancel()
            serviceCollectJob = viewModelScope.launch {
                boundService.radioState.collect { state ->
                    _uiState.value = state
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            serviceCollectJob?.cancel()
            service = null
            isBound = false
        }
    }

    init {
        bindRadioService()
    }

    private fun bindRadioService() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, WalkieTalkieService::class.java)
        ctx.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun toggleRadioPower(enabled: Boolean) {
        val ctx = getApplication<Application>()
        if (enabled) {
            val intent = Intent(ctx, WalkieTalkieService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
            if (!isBound) {
                ctx.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            }
        }
        service?.toggleRadioPower(enabled)
    }

    fun startHosting(port: Int, displayName: String) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, WalkieTalkieService::class.java)
        androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
        val current = _savedSettings.value
        val updated = current.copy(
            role = NetworkRole.HOST,
            port = port,
            displayName = displayName.ifBlank { current.displayName }
        )
        _savedSettings.value = updated
        settingsRepository.saveSettings(updated)
        service?.startNetworkSession(updated, turnRadioOn = true)
    }

    fun stopSession() {
        service?.stopRadioSession()
    }

    fun saveAndConnectClient(displayName: String, hostIp: String, port: Int) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, WalkieTalkieService::class.java)
        androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
        val updated = NetworkSettings(
            displayName = displayName.trim().ifBlank { "Unit-01" },
            hostIp = hostIp.trim(),
            port = port,
            role = NetworkRole.CLIENT
        )
        _savedSettings.value = updated
        settingsRepository.saveSettings(updated)
        service?.startNetworkSession(updated, turnRadioOn = true)
    }

    fun refreshLocalIp(): String {
        val ip = service?.refreshLocalIp() ?: NetworkUtils.getLocalIpAddress(getApplication())
        _uiState.update { it.copy(localIp = ip) }
        return ip
    }

    fun kickClient(clientId: String) {
        service?.kickClient(clientId)
    }

    fun clearRoomFullAlert() {
        service?.clearRoomFullAlert()
    }

    fun startPushToTalk(): Boolean {
        return service?.startPushToTalk() ?: false
    }

    fun stopPushToTalk() {
        service?.stopPushToTalk()
    }

    fun clearError() {
        service?.clearError()
    }

    override fun onCleared() {
        super.onCleared()
        serviceCollectJob?.cancel()
        if (isBound) {
            runCatching { getApplication<Application>().unbindService(serviceConnection) }
            isBound = false
        }
    }
}
