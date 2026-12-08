package com.localcomms.walkietalkie.network

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import com.localcomms.walkietalkie.model.ClientInfo
import com.localcomms.walkietalkie.model.NetworkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min

/**
 * Offline UDP Audio Engine supporting 1 Host + up to 10 concurrent Client devices (11 total users),
 * 16kHz 16-bit Mono PCM audio capture/playback, 3s client heartbeats, 5s host stale-client cleanup,
 * half-duplex channel lock, and ROOM_FULL rejection.
 */
class UdpAudioEngine(context: Context) {

    data class EngineSnapshot(
        val isSessionActive: Boolean = false,
        val isTransmitting: Boolean = false,
        val activeSpeaker: String? = null,
        val connectedClients: List<ClientInfo> = emptyList(),
        val networkClientCount: Int = 0,
        val audioLevel: Float = 0f,
        val isRoomFull: Boolean = false,
        val roomFullMessage: String? = null,
        val errorMessage: String? = null
    )

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val hasAudioFocus = AtomicBoolean(false)

    private val _snapshot = MutableStateFlow(EngineSnapshot())
    val snapshot: StateFlow<EngineSnapshot> = _snapshot.asStateFlow()

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var socket: DatagramSocket? = null
    private var receiveJob: Job? = null
    private var heartbeatJob: Job? = null
    private var cleanupJob: Job? = null
    private var transmitJob: Job? = null

    private var audioTrack: AudioTrack? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private val isRadioOn = AtomicBoolean(false)
    private val isTransmitting = AtomicBoolean(false)
    private val sequenceNumber = AtomicInteger(0)

    private var currentRole: NetworkRole = NetworkRole.HOST
    private var currentName: String = "Unit-01"
    private var currentHostAddress: InetAddress? = null
    private var currentPort: Int = DEFAULT_PORT

    // Thread-safe map of up to MAX_CLIENTS (10) connected clients keyed by "IP:Port"
    private val clients = ConcurrentHashMap<String, ClientInfo>()
    private val slotLock = Any()

    @Volatile
    private var activeSpeakerName: String? = null
    @Volatile
    private var lastSpeakerPacketMs: Long = 0L

    fun startSession(
        role: NetworkRole,
        displayName: String,
        hostIp: String,
        port: Int,
        radioOn: Boolean
    ) {
        stopSession()

        currentRole = role
        currentName = displayName.ifBlank { "Unit-01" }
        currentPort = port.coerceIn(1024, 65535)
        isRadioOn.set(radioOn)
        clients.clear()
        activeSpeakerName = null

        try {
            val datagramSocket = if (role == NetworkRole.HOST) {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(currentPort))
                }
            } else {
                currentHostAddress = InetAddress.getByName(hostIp)
                DatagramSocket().apply {
                    reuseAddress = true
                }
            }
            socket = datagramSocket

            if (radioOn) {
                initAudioTrack()
            }

            _snapshot.value = EngineSnapshot(
                isSessionActive = true,
                isTransmitting = false,
                activeSpeaker = null,
                connectedClients = emptyList(),
                networkClientCount = 0,
                isRoomFull = false,
                roomFullMessage = null,
                errorMessage = null
            )

            startReceiveLoop(datagramSocket)

            if (role == NetworkRole.CLIENT) {
                startClientHeartbeatLoop()
            } else {
                startHostCleanupLoop()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start UDP session", e)
            _snapshot.update {
                it.copy(
                    isSessionActive = false,
                    errorMessage = e.localizedMessage ?: "Failed to open UDP port $currentPort"
                )
            }
            stopSession()
        }
    }

    fun stopSession() {
        stopTransmitting()

        if (currentRole == NetworkRole.CLIENT && socket != null) {
            val activeSocket = socket
            val hostAddr = currentHostAddress
            val port = currentPort
            val name = currentName
            engineScope.launch {
                if (activeSocket != null && hostAddr != null && !activeSocket.isClosed) {
                    val bytes = buildControlPacket(TYPE_LEAVE, name)
                    runCatching {
                        activeSocket.send(DatagramPacket(bytes, bytes.size, hostAddr, port))
                    }
                }
            }
        }

        receiveJob?.cancel()
        heartbeatJob?.cancel()
        cleanupJob?.cancel()
        receiveJob = null
        heartbeatJob = null
        cleanupJob = null

        runCatching { socket?.close() }
        socket = null

        releaseAudioTrack()
        clients.clear()
        activeSpeakerName = null

        _snapshot.update { current ->
            EngineSnapshot(
                isSessionActive = false,
                isRoomFull = current.isRoomFull,
                roomFullMessage = current.roomFullMessage,
                errorMessage = current.errorMessage
            )
        }
    }

    fun setRadioPower(enabled: Boolean) {
        isRadioOn.set(enabled)
        if (!enabled) {
            stopTransmitting()
            releaseAudioTrack()
            abandonPlaybackAudioFocus()
            activeSpeakerName = null
            _snapshot.update {
                it.copy(
                    isTransmitting = false,
                    activeSpeaker = null,
                    audioLevel = 0f
                )
            }
        } else if (_snapshot.value.isSessionActive) {
            initAudioTrack()
        }

        if (currentRole == NetworkRole.CLIENT && _snapshot.value.isSessionActive) {
            engineScope.launch {
                sendHeartbeatPacket()
            }
        }
    }

    fun kickClient(clientId: String) {
        if (currentRole != NetworkRole.HOST) return
        val removed = clients.remove(clientId) ?: return

        if (activeSpeakerName == removed.name) {
            activeSpeakerName = null
            broadcastControl(TYPE_TALK_END, removed.name)
        }

        engineScope.launch {
            val activeSocket = socket ?: return@launch
            val kickBytes = buildControlPacket(TYPE_KICK, "Removed by Host")
            runCatching {
                val addr = InetAddress.getByName(removed.ip)
                activeSocket.send(DatagramPacket(kickBytes, kickBytes.size, addr, removed.port))
            }
            broadcastPeerCount()
        }
        publishClientList()
    }

    fun clearRoomFullAlert() {
        _snapshot.update { it.copy(isRoomFull = false, roomFullMessage = null) }
    }

    fun clearError() {
        _snapshot.update { it.copy(errorMessage = null) }
    }

    @SuppressLint("MissingPermission")
    fun startTransmitting(): Boolean {
        if (!isRadioOn.get() || !_snapshot.value.isSessionActive) return false

        val currentSpeaker = activeSpeakerName
        if (currentSpeaker != null && currentSpeaker != currentName) {
            return false
        }

        if (!isTransmitting.compareAndSet(false, true)) {
            return true
        }

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuffer, FRAME_SIZE_BYTES * 4)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord creation failed", e)
            isTransmitting.set(false)
            _snapshot.update { it.copy(errorMessage = "Microphone unavailable") }
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            isTransmitting.set(false)
            _snapshot.update { it.copy(errorMessage = "Microphone initialization failed") }
            return false
        }

        audioRecord = recorder
        attachAudioEffects(recorder.audioSessionId)

        activeSpeakerName = currentName
        lastSpeakerPacketMs = System.currentTimeMillis()
        _snapshot.update {
            it.copy(
                isTransmitting = true,
                activeSpeaker = currentName,
                errorMessage = null
            )
        }

        runCatching { audioTrack?.pause(); audioTrack?.flush() }

        transmitJob = engineScope.launch {
            broadcastControl(TYPE_TALK_START, currentName)
            val pcmBuffer = ByteArray(FRAME_SIZE_BYTES)

            try {
                recorder.startRecording()
                while (isActive && isTransmitting.get() && isRadioOn.get()) {
                    val bytesRead = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (bytesRead > 0) {
                        val level = calculateNormalizedRms(pcmBuffer, bytesRead)
                        _snapshot.update { it.copy(audioLevel = level) }
                        sendAudioFrame(pcmBuffer, bytesRead)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during audio capture", e)
            } finally {
                runCatching { recorder.stop() }
                releaseAudioCapture()
                broadcastControl(TYPE_TALK_END, currentName)

                if (activeSpeakerName == currentName) {
                    activeSpeakerName = null
                }
                if (isRadioOn.get()) {
                    runCatching { audioTrack?.play() }
                }
                _snapshot.update {
                    it.copy(
                        isTransmitting = false,
                        activeSpeaker = if (activeSpeakerName == currentName) null else activeSpeakerName,
                        audioLevel = 0f
                    )
                }
            }
        }

        return true
    }

    fun stopTransmitting() {
        if (!isTransmitting.compareAndSet(true, false)) return
        transmitJob?.cancel()
        transmitJob = null
    }

    fun shutdown() {
        stopSession()
        engineScope.cancel()
    }

    private fun startReceiveLoop(datagramSocket: DatagramSocket) {
        receiveJob = engineScope.launch {
            val buffer = ByteArray(MAX_PACKET_BYTES)
            val packet = DatagramPacket(buffer, buffer.size)

            while (isActive && !datagramSocket.isClosed) {
                try {
                    datagramSocket.receive(packet)
                    val len = packet.length
                    if (len < 1) continue

                    val senderIp = packet.address.hostAddress ?: continue
                    val senderPort = packet.port
                    val clientKey = "$senderIp:$senderPort"
                    val packetType = buffer[0]

                    when (packetType) {
                        TYPE_JOIN -> handleJoinOrHeartbeatPacket(buffer, len, clientKey, senderIp, senderPort, sendJoinAck = true)
                        TYPE_HEARTBEAT -> handleJoinOrHeartbeatPacket(buffer, len, clientKey, senderIp, senderPort, sendJoinAck = false)
                        TYPE_LEAVE -> handleLeavePacket(clientKey)
                        TYPE_TALK_START -> handleTalkStartPacket(buffer, len, clientKey)
                        TYPE_TALK_END -> handleTalkEndPacket(buffer, len, clientKey)
                        TYPE_PEER_COUNT -> handlePeerCountPacket(buffer, len)
                        TYPE_JOIN_ACK -> handleJoinAckPacket(buffer, len)
                        TYPE_ROOM_FULL -> handleRoomFullPacket()
                        TYPE_KICK -> handleKickPacket()
                        TYPE_AUDIO -> handleAudioPacket(buffer, len, clientKey, senderIp, senderPort)
                    }
                } catch (e: SocketException) {
                    if (isActive) Log.d(TAG, "Socket closed")
                    break
                } catch (e: Exception) {
                    Log.e(TAG, "UDP receive error", e)
                }
            }
        }
    }

    private fun handleJoinOrHeartbeatPacket(
        data: ByteArray,
        length: Int,
        clientKey: String,
        senderIp: String,
        senderPort: Int,
        sendJoinAck: Boolean
    ) {
        if (currentRole != NetworkRole.HOST) return

        val payload = String(data, 1, length - 1, StandardCharsets.UTF_8)
        val parts = payload.split("|", ":")
        val name = parts.getOrNull(0)?.ifBlank { senderIp } ?: senderIp
        val peerRadioOn = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: true
        val now = System.currentTimeMillis()

        var wasAdded = false
        var rejectedRoomFull = false
        var currentCount = 0

        synchronized(slotLock) {
            val existing = clients[clientKey]
            if (existing != null) {
                clients[clientKey] = existing.copy(
                    name = name,
                    isRadioOn = peerRadioOn,
                    lastHeartbeatTimestamp = now
                )
            } else if (clients.size < MAX_CLIENTS) {
                clients[clientKey] = ClientInfo(
                    id = clientKey,
                    name = name,
                    ip = senderIp,
                    port = senderPort,
                    isRadioOn = peerRadioOn,
                    lastHeartbeatTimestamp = now
                )
                wasAdded = true
            } else {
                rejectedRoomFull = true
            }
            currentCount = clients.size
        }

        if (rejectedRoomFull) {
            sendRoomFullToClient(senderIp, senderPort)
            return
        }

        publishClientList()

        if (sendJoinAck || wasAdded) {
            sendJoinAckToClient(senderIp, senderPort, currentCount)
            broadcastPeerCount()
        } else {
            // Also reply with current peer count on heartbeat so late state stays synchronized
            sendPeerCountToClient(senderIp, senderPort, currentCount)
        }
    }

    private fun handleLeavePacket(clientKey: String) {
        if (currentRole != NetworkRole.HOST) return
        val removed = clients.remove(clientKey) ?: return
        if (activeSpeakerName == removed.name) {
            activeSpeakerName = null
            broadcastControl(TYPE_TALK_END, removed.name)
        }
        publishClientList()
        broadcastPeerCount()
    }

    private fun handleTalkStartPacket(data: ByteArray, length: Int, senderKey: String) {
        val speaker = String(data, 1, length - 1, StandardCharsets.UTF_8).trim()
        if (speaker.isEmpty()) return

        activeSpeakerName = speaker
        lastSpeakerPacketMs = System.currentTimeMillis()

        if (currentRole == NetworkRole.HOST) {
            relayControlToOtherClients(TYPE_TALK_START, speaker, excludeKey = senderKey)
        }

        if (isRadioOn.get()) {
            _snapshot.update { it.copy(activeSpeaker = speaker) }
        }
    }

    private fun handleTalkEndPacket(data: ByteArray, length: Int, senderKey: String) {
        val speaker = String(data, 1, length - 1, StandardCharsets.UTF_8).trim()

        if (activeSpeakerName == speaker || speaker.isEmpty()) {
            activeSpeakerName = null
            abandonPlaybackAudioFocus()
        }

        if (currentRole == NetworkRole.HOST) {
            relayControlToOtherClients(TYPE_TALK_END, speaker, excludeKey = senderKey)
        }

        _snapshot.update {
            it.copy(
                activeSpeaker = activeSpeakerName,
                audioLevel = 0f
            )
        }
    }

    private fun handleJoinAckPacket(data: ByteArray, length: Int) {
        if (currentRole != NetworkRole.CLIENT) return
        val payload = String(data, 1, length - 1, StandardCharsets.UTF_8)
        // Format: "<CurrentCount>/10" or "JOIN_ACK:<CurrentCount>/10"
        val countPart = payload.removePrefix("JOIN_ACK:").substringBefore("/").toIntOrNull()
        if (countPart != null) {
            _snapshot.update {
                it.copy(
                    networkClientCount = countPart.coerceIn(0, MAX_CLIENTS),
                    isRoomFull = false,
                    roomFullMessage = null
                )
            }
        }
    }

    private fun handlePeerCountPacket(data: ByteArray, length: Int) {
        if (currentRole != NetworkRole.CLIENT) return
        val payload = String(data, 1, length - 1, StandardCharsets.UTF_8)
        // Format: "<CurrentCount>/10|<ActiveSpeaker>"
        val sections = payload.split("|")
        val countStr = sections.getOrNull(0)?.removePrefix("PEER_COUNT:")?.substringBefore("/")
        val count = countStr?.toIntOrNull()
        val speaker = sections.getOrNull(1)?.takeIf { it.isNotBlank() }

        _snapshot.update { current ->
            current.copy(
                networkClientCount = count?.coerceIn(0, MAX_CLIENTS) ?: current.networkClientCount,
                activeSpeaker = if (isRadioOn.get() && speaker != null && activeSpeakerName == null) {
                    activeSpeakerName = speaker
                    lastSpeakerPacketMs = System.currentTimeMillis()
                    speaker
                } else {
                    current.activeSpeaker
                }
            )
        }
    }

    private fun handleRoomFullPacket() {
        if (currentRole != NetworkRole.CLIENT) return
        _snapshot.update {
            it.copy(
                isRoomFull = true,
                roomFullMessage = ROOM_FULL_ERROR_TEXT,
                isSessionActive = false
            )
        }
        stopSession()
    }

    private fun handleKickPacket() {
        if (currentRole != NetworkRole.CLIENT) return
        _snapshot.update {
            it.copy(
                errorMessage = "Removed from channel by Host",
                isSessionActive = false
            )
        }
        stopSession()
    }

    private fun handleAudioPacket(
        data: ByteArray,
        length: Int,
        senderKey: String,
        senderIp: String,
        senderPort: Int
    ) {
        if (length < 4) return
        val nameLen = data[1].toInt() and 0xFF
        val headerSize = 2 + nameLen + 4
        if (length <= headerSize) return

        val senderName = String(data, 2, nameLen, StandardCharsets.UTF_8)
        val pcmOffset = headerSize
        val pcmLength = length - pcmOffset

        if (currentRole == NetworkRole.HOST) {
            var allowed = false
            var added = false
            synchronized(slotLock) {
                val existing = clients[senderKey]
                if (existing != null) {
                    clients[senderKey] = existing.copy(
                        name = senderName.ifBlank { existing.name },
                        lastHeartbeatTimestamp = System.currentTimeMillis()
                    )
                    allowed = true
                } else if (clients.size < MAX_CLIENTS) {
                    clients[senderKey] = ClientInfo(
                        id = senderKey,
                        name = senderName.ifBlank { senderIp },
                        ip = senderIp,
                        port = senderPort,
                        isRadioOn = true,
                        lastHeartbeatTimestamp = System.currentTimeMillis()
                    )
                    allowed = true
                    added = true
                }
            }

            if (!allowed) {
                sendRoomFullToClient(senderIp, senderPort)
                return
            }

            publishClientList()
            if (added) {
                broadcastPeerCount()
            }

            // Fast non-blocking 1-to-10 UDP relay to all active clients (excluding sender to avoid echo)
            val frameCopy = data.copyOf(length)
            relayRawPacketToClients(frameCopy, length, excludeKey = senderKey)
        }

        activeSpeakerName = senderName
        lastSpeakerPacketMs = System.currentTimeMillis()

        // Play audio ONLY if this device's Master Radio Power is ON and not currently transmitting
        if (isRadioOn.get() && !isTransmitting.get()) {
            requestPlaybackAudioFocus()
            val track = audioTrack ?: initAudioTrack()
            track?.let {
                if (it.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { it.play() }
                }
                it.write(data, pcmOffset, pcmLength)
            }
            val level = calculateNormalizedRmsOffset(data, pcmOffset, pcmLength)
            _snapshot.update {
                it.copy(
                    activeSpeaker = senderName,
                    audioLevel = level
                )
            }
        }
    }

    private fun startClientHeartbeatLoop() {
        heartbeatJob = engineScope.launch {
            sendJoinPacket()
            delay(HEARTBEAT_INTERVAL_MS)
            while (isActive) {
                sendHeartbeatPacket()
                checkSpeakerInactivityTimeout()
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    private fun startHostCleanupLoop() {
        cleanupJob = engineScope.launch {
            while (isActive) {
                delay(CLEANUP_INTERVAL_MS)
                val now = System.currentTimeMillis()
                var removedAny = false
                synchronized(slotLock) {
                    val iter = clients.entries.iterator()
                    while (iter.hasNext()) {
                        val entry = iter.next()
                        if (now - entry.value.lastHeartbeatTimestamp > PEER_TIMEOUT_MS) {
                            if (activeSpeakerName == entry.value.name) {
                                activeSpeakerName = null
                            }
                            iter.remove()
                            removedAny = true
                        }
                    }
                }
                if (removedAny) {
                    publishClientList()
                    broadcastPeerCount()
                }
                checkSpeakerInactivityTimeout()
            }
        }
    }

    private fun checkSpeakerInactivityTimeout() {
        val speaker = activeSpeakerName ?: return
        if (speaker == currentName && isTransmitting.get()) return
        if (System.currentTimeMillis() - lastSpeakerPacketMs > SPEAKER_TIMEOUT_MS) {
            activeSpeakerName = null
            abandonPlaybackAudioFocus()
            _snapshot.update { it.copy(activeSpeaker = null, audioLevel = 0f) }
        }
    }

    private fun sendJoinPacket() {
        val payload = "$currentName|${isRadioOn.get()}"
        sendControlToHost(TYPE_JOIN, payload)
    }

    private fun sendHeartbeatPacket() {
        val payload = "$currentName|${isRadioOn.get()}"
        sendControlToHost(TYPE_HEARTBEAT, payload)
    }

    private fun sendControlToHost(type: Byte, payload: String) {
        val hostAddr = currentHostAddress ?: return
        val activeSocket = socket ?: return
        val bytes = buildControlPacket(type, payload)
        runCatching {
            activeSocket.send(DatagramPacket(bytes, bytes.size, hostAddr, currentPort))
        }
    }

    private fun broadcastControl(type: Byte, payload: String) {
        if (currentRole == NetworkRole.CLIENT) {
            sendControlToHost(type, payload)
        } else {
            val bytes = buildControlPacket(type, payload)
            relayRawPacketToClients(bytes, bytes.size, excludeKey = null)
        }
    }

    private fun relayControlToOtherClients(type: Byte, payload: String, excludeKey: String) {
        val bytes = buildControlPacket(type, payload)
        relayRawPacketToClients(bytes, bytes.size, excludeKey = excludeKey)
    }

    private fun sendJoinAckToClient(ip: String, port: Int, count: Int) {
        val activeSocket = socket ?: return
        val bytes = buildControlPacket(TYPE_JOIN_ACK, "$count/$MAX_CLIENTS")
        runCatching {
            val addr = InetAddress.getByName(ip)
            activeSocket.send(DatagramPacket(bytes, bytes.size, addr, port))
        }
    }

    private fun sendRoomFullToClient(ip: String, port: Int) {
        val activeSocket = socket ?: return
        val bytes = buildControlPacket(TYPE_ROOM_FULL, ROOM_FULL_ERROR_TEXT)
        runCatching {
            val addr = InetAddress.getByName(ip)
            activeSocket.send(DatagramPacket(bytes, bytes.size, addr, port))
        }
    }

    private fun sendPeerCountToClient(ip: String, port: Int, count: Int) {
        val activeSocket = socket ?: return
        val speaker = activeSpeakerName ?: ""
        val bytes = buildControlPacket(TYPE_PEER_COUNT, "$count/$MAX_CLIENTS|$speaker")
        runCatching {
            val addr = InetAddress.getByName(ip)
            activeSocket.send(DatagramPacket(bytes, bytes.size, addr, port))
        }
    }

    private fun broadcastPeerCount() {
        val activeSocket = socket ?: return
        val speaker = activeSpeakerName ?: ""
        val bytes = buildControlPacket(TYPE_PEER_COUNT, "${clients.size}/$MAX_CLIENTS|$speaker")
        for (client in clients.values) {
            runCatching {
                val addr = InetAddress.getByName(client.ip)
                activeSocket.send(DatagramPacket(bytes, bytes.size, addr, client.port))
            }
        }
    }

    private fun sendAudioFrame(pcmData: ByteArray, pcmLength: Int) {
        val activeSocket = socket ?: return
        val nameBytes = currentName.toByteArray(StandardCharsets.UTF_8)
        val safeNameLen = min(nameBytes.size, 32)
        val seq = sequenceNumber.incrementAndGet()

        val packetSize = 2 + safeNameLen + 4 + pcmLength
        val buffer = ByteBuffer.allocate(packetSize)
        buffer.put(TYPE_AUDIO)
        buffer.put(safeNameLen.toByte())
        buffer.put(nameBytes, 0, safeNameLen)
        buffer.putInt(seq)
        buffer.put(pcmData, 0, pcmLength)

        val packetBytes = buffer.array()

        if (currentRole == NetworkRole.CLIENT) {
            val hostAddr = currentHostAddress ?: return
            runCatching {
                activeSocket.send(DatagramPacket(packetBytes, packetBytes.size, hostAddr, currentPort))
            }
        } else {
            relayRawPacketToClients(packetBytes, packetBytes.size, excludeKey = null)
        }
    }

    private fun relayRawPacketToClients(packetBytes: ByteArray, length: Int, excludeKey: String?) {
        val activeSocket = socket ?: return
        for ((key, client) in clients) {
            if (key == excludeKey || !client.isRadioOn) continue
            runCatching {
                val addr = InetAddress.getByName(client.ip)
                activeSocket.send(DatagramPacket(packetBytes, length, addr, client.port))
            }
        }
    }

    private fun buildControlPacket(type: Byte, payload: String): ByteArray {
        val payloadBytes = payload.toByteArray(StandardCharsets.UTF_8)
        val packet = ByteArray(1 + payloadBytes.size)
        packet[0] = type
        System.arraycopy(payloadBytes, 0, packet, 1, payloadBytes.size)
        return packet
    }

    private fun publishClientList() {
        val sortedClients = clients.values.sortedBy { it.name.lowercase() }
        _snapshot.update {
            it.copy(
                connectedClients = sortedClients,
                networkClientCount = sortedClients.size
            )
        }
    }

    private fun initAudioTrack(): AudioTrack? {
        audioTrack?.let { return it }

        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuffer, FRAME_SIZE_BYTES * 4)

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        return try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also {
                    it.play()
                    audioTrack = it
                }
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack init failed", e)
            null
        }
    }

    private fun requestPlaybackAudioFocus() {
        if (hasAudioFocus.get()) return
        runCatching {
            if (audioManager.mode != AudioManager.MODE_NORMAL) {
                audioManager.mode = AudioManager.MODE_NORMAL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS) {
                            hasAudioFocus.set(false)
                        }
                    }
                    .build()
                audioFocusRequest = req
                val res = audioManager.requestAudioFocus(req)
                hasAudioFocus.set(res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            } else {
                @Suppress("DEPRECATION")
                val res = audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
                hasAudioFocus.set(res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            }
        }
    }

    private fun abandonPlaybackAudioFocus() {
        if (!hasAudioFocus.compareAndSet(true, false)) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        }
    }

    private fun releaseAudioTrack() {
        abandonPlaybackAudioFocus()
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun attachAudioEffects(sessionId: Int) {
        if (AcousticEchoCanceler.isAvailable()) {
            runCatching {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        }
        if (NoiseSuppressor.isAvailable()) {
            runCatching {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        }
    }

    private fun releaseAudioCapture() {
        runCatching { echoCanceler?.release() }
        runCatching { noiseSuppressor?.release() }
        runCatching { audioRecord?.release() }
        echoCanceler = null
        noiseSuppressor = null
        audioRecord = null
    }

    private fun calculateNormalizedRms(data: ByteArray, length: Int): Float =
        calculateNormalizedRmsOffset(data, 0, length)

    private fun calculateNormalizedRmsOffset(data: ByteArray, offset: Int, length: Int): Float {
        var sum = 0L
        var sampleCount = 0
        var i = offset
        while (i + 1 < offset + length) {
            val sample = (data[i].toInt() and 0xFF) or (data[i + 1].toInt() shl 8)
            val signed = sample.toShort().toInt()
            sum += abs(signed)
            sampleCount++
            i += 2
        }
        if (sampleCount == 0) return 0f
        val avg = sum.toFloat() / sampleCount
        return (avg / 8000f).coerceIn(0f, 1f)
    }

    companion object {
        private const val TAG = "UdpAudioEngine"

        const val MAX_CLIENTS = 10
        const val DEFAULT_PORT = 50005
        const val SAMPLE_RATE = 16_000
        const val FRAME_SIZE_BYTES = 1280 // 40ms @ 16kHz 16-bit Mono (fits inside single UDP MTU)
        const val ROOM_FULL_ERROR_TEXT = "Network Full: Maximum 10 client devices connected"

        private const val MAX_PACKET_BYTES = 2048
        private const val HEARTBEAT_INTERVAL_MS = 3_000L
        private const val CLEANUP_INTERVAL_MS = 5_000L
        private const val PEER_TIMEOUT_MS = 10_000L
        private const val SPEAKER_TIMEOUT_MS = 1_500L

        private const val TYPE_JOIN: Byte = 0x01
        private const val TYPE_LEAVE: Byte = 0x02
        private const val TYPE_TALK_START: Byte = 0x03
        private const val TYPE_TALK_END: Byte = 0x04
        private const val TYPE_PEER_COUNT: Byte = 0x05
        private const val TYPE_AUDIO: Byte = 0x06
        private const val TYPE_HEARTBEAT: Byte = 0x07
        private const val TYPE_JOIN_ACK: Byte = 0x08
        private const val TYPE_ROOM_FULL: Byte = 0x09
        private const val TYPE_KICK: Byte = 0x0A
    }
}
