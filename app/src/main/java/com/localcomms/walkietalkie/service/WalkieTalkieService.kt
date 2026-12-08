package com.localcomms.walkietalkie.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.localcomms.walkietalkie.MainActivity
import com.localcomms.walkietalkie.data.SettingsRepository
import com.localcomms.walkietalkie.model.NetworkRole
import com.localcomms.walkietalkie.model.NetworkSettings
import com.localcomms.walkietalkie.model.RadioChannelStatus
import com.localcomms.walkietalkie.model.RadioState
import com.localcomms.walkietalkie.network.NetworkUtils
import com.localcomms.walkietalkie.network.UdpAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WalkieTalkieService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): WalkieTalkieService = this@WalkieTalkieService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var audioEngine: UdpAudioEngine

    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val _radioState = MutableStateFlow(RadioState())
    val radioState: StateFlow<RadioState> = _radioState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        audioEngine = UdpAudioEngine(applicationContext)
        createNotificationChannel()

        val saved = settingsRepository.loadSettings()
        val localIp = NetworkUtils.getLocalIpAddress(applicationContext)
        _radioState.update {
            it.copy(
                role = saved.role,
                displayName = saved.displayName,
                targetHostIp = saved.hostIp,
                port = saved.port,
                localIp = localIp
            )
        }

        serviceScope.launch {
            audioEngine.snapshot.collect { snap ->
                _radioState.update { current ->
                    current.copy(
                        isSessionActive = snap.isSessionActive,
                        isTransmitting = snap.isTransmitting,
                        activeSpeaker = snap.activeSpeaker,
                        connectedClients = snap.connectedClients,
                        networkClientCount = snap.networkClientCount,
                        audioLevel = snap.audioLevel,
                        isRoomFull = snap.isRoomFull,
                        roomFullMessage = snap.roomFullMessage,
                        errorMessage = snap.errorMessage
                    )
                }
                if (_radioState.value.isRadioOn) {
                    updateForegroundNotification()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TURN_RADIO_OFF -> {
                stopRadioSession()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ENSURE_FOREGROUND -> {
                if (_radioState.value.isRadioOn) {
                    promoteToForeground()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        audioEngine.shutdown()
        releasePowerAndWifiLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    fun refreshLocalIp(): String {
        val ip = NetworkUtils.getLocalIpAddress(applicationContext)
        _radioState.update { it.copy(localIp = ip) }
        return ip
    }

    fun toggleRadioPower(enabled: Boolean) {
        if (!enabled) {
            // Stop foreground service and audio listening cleanly when Master Radio Toggle is turned OFF
            stopRadioSession()
            stopSelf()
            return
        }

        val current = _radioState.value
        if (!current.isSessionActive) {
            startNetworkSession(
                NetworkSettings(
                    displayName = current.displayName,
                    hostIp = current.targetHostIp,
                    port = current.port,
                    role = current.role
                ),
                turnRadioOn = true
            )
        } else {
            _radioState.update { it.copy(isRadioOn = true) }
            audioEngine.setRadioPower(true)
            acquirePowerAndWifiLocks()
            promoteToForeground()
            updateForegroundNotification()
        }
    }

    fun startNetworkSession(settings: NetworkSettings, turnRadioOn: Boolean = true) {
        settingsRepository.saveSettings(settings)
        val localIp = refreshLocalIp()

        _radioState.update {
            it.copy(
                role = settings.role,
                displayName = settings.displayName,
                targetHostIp = settings.hostIp,
                port = settings.port,
                localIp = localIp,
                isRadioOn = turnRadioOn,
                errorMessage = null
            )
        }

        if (turnRadioOn) {
            acquirePowerAndWifiLocks()
            promoteToForeground()
        }

        audioEngine.startSession(
            role = settings.role,
            displayName = settings.displayName,
            hostIp = settings.hostIp,
            port = settings.port,
            radioOn = turnRadioOn
        )

        if (turnRadioOn) {
            updateForegroundNotification()
        }
    }

    fun stopRadioSession() {
        audioEngine.stopSession()
        releasePowerAndWifiLocks()
        _radioState.update {
            it.copy(
                isRadioOn = false,
                isSessionActive = false,
                isTransmitting = false,
                activeSpeaker = null,
                connectedClients = emptyList(),
                networkClientCount = 0,
                audioLevel = 0f,
                isBackgroundActive = false
            )
        }
        stopForegroundCompat()
    }

    fun kickClient(clientId: String) {
        audioEngine.kickClient(clientId)
    }

    fun clearRoomFullAlert() {
        audioEngine.clearRoomFullAlert()
    }

    fun startPushToTalk(): Boolean {
        return audioEngine.startTransmitting()
    }

    fun stopPushToTalk() {
        audioEngine.stopTransmitting()
    }

    fun clearError() {
        audioEngine.clearError()
        _radioState.update { it.copy(errorMessage = null) }
    }

    private fun promoteToForeground() {
        // Ensure service is explicitly started so it survives Activity unbind/backgrounding
        ContextCompat.startForegroundService(
            applicationContext,
            Intent(applicationContext, WalkieTalkieService::class.java)
        )
        val notification = buildNotification()
        val serviceTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceTypes)
        _radioState.update { it.copy(isBackgroundActive = true) }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        _radioState.update { it.copy(isBackgroundActive = false) }
    }

    private fun updateForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val state = _radioState.value
        val openDashboardIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val turnOffIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WalkieTalkieService::class.java).apply {
                action = ACTION_TURN_RADIO_OFF
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusText = when (state.channelStatus) {
            RadioChannelStatus.RADIO_OFF -> "Radio OFF"
            RadioChannelStatus.TRANSMITTING -> "Transmitting on ${state.activeAddressLabel}"
            RadioChannelStatus.RECEIVING -> "Receiving voice from ${state.activeSpeaker ?: "Peer"}"
            RadioChannelStatus.CHANNEL_BUSY -> "Receiving voice from ${state.activeSpeaker ?: "Peer"}"
            RadioChannelStatus.STANDBY_LISTENING -> {
                if (state.role == NetworkRole.HOST) {
                    "Radio ON • Listening on ${state.activeAddressLabel} (${state.networkClientCount}/${state.maxClients} clients)"
                } else {
                    "Radio ON • Listening on ${state.activeAddressLabel} (${state.networkClientCount}/${state.maxClients} online)"
                }
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LocalComms · ${state.role.name}")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openDashboardIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Turn Radio OFF", turnOffIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LocalComms Background Radio",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps offline Wi-Fi walkie-talkie audio active when minimized or screen off"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    @Suppress("DEPRECATION")
    private fun acquirePowerAndWifiLocks() {
        if (wifiLock?.isHeld != true) {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiLock = wifiManager?.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "LocalComms::RadioWifiLock"
            )?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        if (wakeLock?.isHeld != true) {
            val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "LocalComms::RadioWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        _radioState.update {
            it.copy(
                isWifiLockHeld = wifiLock?.isHeld == true,
                isWakeLockHeld = wakeLock?.isHeld == true
            )
        }
    }

    private fun releasePowerAndWifiLocks() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wifiLock = null
        wakeLock = null

        _radioState.update {
            it.copy(
                isWifiLockHeld = false,
                isWakeLockHeld = false
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "localcomms_radio_channel"
        private const val NOTIFICATION_ID = 5005
        private const val ACTION_TURN_RADIO_OFF = "com.localcomms.walkietalkie.ACTION_TURN_RADIO_OFF"
        private const val ACTION_ENSURE_FOREGROUND = "com.localcomms.walkietalkie.ACTION_ENSURE_FOREGROUND"
    }
}
