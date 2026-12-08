package com.localcomms.walkietalkie.model

enum class NetworkRole {
    HOST,
    CLIENT
}

enum class RadioChannelStatus {
    RADIO_OFF,
    STANDBY_LISTENING,
    RECEIVING,
    TRANSMITTING,
    CHANNEL_BUSY
}

data class ClientInfo(
    val id: String,
    val name: String,
    val ip: String,
    val port: Int,
    val isRadioOn: Boolean,
    val lastHeartbeatTimestamp: Long
)

data class NetworkSettings(
    val displayName: String = "Unit-01",
    val hostIp: String = "192.168.43.1",
    val port: Int = 50005,
    val role: NetworkRole = NetworkRole.HOST
)

data class RadioState(
    val isRadioOn: Boolean = false,
    val isSessionActive: Boolean = false,
    val role: NetworkRole = NetworkRole.HOST,
    val localIp: String = "0.0.0.0",
    val targetHostIp: String = "192.168.43.1",
    val port: Int = 50005,
    val displayName: String = "Unit-01",
    val connectedClients: List<ClientInfo> = emptyList(),
    val networkClientCount: Int = 0,
    val maxClients: Int = 10,
    val isTransmitting: Boolean = false,
    val activeSpeaker: String? = null,
    val audioLevel: Float = 0f,
    val isBackgroundActive: Boolean = false,
    val isWakeLockHeld: Boolean = false,
    val isWifiLockHeld: Boolean = false,
    val isRoomFull: Boolean = false,
    val roomFullMessage: String? = null,
    val errorMessage: String? = null
) {
    val activeAddressLabel: String
        get() = when (role) {
            NetworkRole.HOST -> "$localIp:$port"
            NetworkRole.CLIENT -> "$targetHostIp:$port"
        }

    val channelStatus: RadioChannelStatus
        get() = when {
            !isRadioOn -> RadioChannelStatus.RADIO_OFF
            isTransmitting -> RadioChannelStatus.TRANSMITTING
            activeSpeaker != null -> RadioChannelStatus.RECEIVING
            else -> RadioChannelStatus.STANDBY_LISTENING
        }
}
