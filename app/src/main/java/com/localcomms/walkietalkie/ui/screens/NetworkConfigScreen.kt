package com.localcomms.walkietalkie.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localcomms.walkietalkie.model.ClientInfo
import com.localcomms.walkietalkie.model.NetworkRole
import com.localcomms.walkietalkie.model.NetworkSettings
import com.localcomms.walkietalkie.model.RadioState
import com.localcomms.walkietalkie.ui.theme.TacticalColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkConfigScreen(
    state: RadioState,
    savedSettings: NetworkSettings,
    onBack: () -> Unit,
    onRefreshIp: () -> String,
    onStartHosting: (port: Int, displayName: String) -> Unit,
    onStopSession: () -> Unit,
    onSaveAndConnect: (displayName: String, hostIp: String, port: Int) -> Unit,
    onKickClient: (clientId: String) -> Unit,
    onDismissRoomFull: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember(savedSettings.role) {
        mutableIntStateOf(if (savedSettings.role == NetworkRole.HOST) 0 else 1)
    }

    var hostNameInput by remember(savedSettings.displayName) { mutableStateOf(savedSettings.displayName) }
    var hostPortInput by remember(savedSettings.port) { mutableStateOf(savedSettings.port.toString()) }

    var clientNameInput by remember(savedSettings.displayName) { mutableStateOf(savedSettings.displayName) }
    var clientHostIpInput by remember(savedSettings.hostIp) { mutableStateOf(savedSettings.hostIp) }
    var clientPortInput by remember(savedSettings.port) { mutableStateOf(savedSettings.port.toString()) }

    Scaffold(
        containerColor = TacticalColors.DeepSlate,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Network Setup",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TacticalColors.TextPrimary
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = TacticalColors.TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TacticalColors.DeepSlate
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = TacticalColors.SlateSurface,
                contentColor = TacticalColors.RadioGreen,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = TacticalColors.RadioGreen
                    )
                }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            text = "Host Network (Admin)",
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectedTab == 0) TacticalColors.RadioGreen else TacticalColors.TextSecondary
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            text = "Join Network",
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectedTab == 1) TacticalColors.RadioGreen else TacticalColors.TextSecondary
                        )
                    }
                )
            }

            if (selectedTab == 0) {
                HostNetworkTab(
                    state = state,
                    hostName = hostNameInput,
                    portText = hostPortInput,
                    onHostNameChange = { hostNameInput = it },
                    onPortChange = { hostPortInput = it.filter(Char::isDigit).take(5) },
                    onCopyIp = {
                        clipboard.setText(AnnotatedString(state.localIp))
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Copied IP ${state.localIp}")
                        }
                    },
                    onRefreshIp = {
                        val ip = onRefreshIp()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Detected IP: $ip")
                        }
                    },
                    onStartHosting = {
                        val port = hostPortInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 50005
                        hostPortInput = port.toString()
                        onStartHosting(port, hostNameInput)
                        onBack()
                    },
                    onStopHosting = onStopSession,
                    onKickClient = { clientId ->
                        onKickClient(clientId)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Removed client from channel")
                        }
                    }
                )
            } else {
                JoinNetworkTab(
                    state = state,
                    userName = clientNameInput,
                    hostIp = clientHostIpInput,
                    portText = clientPortInput,
                    onUserNameChange = { clientNameInput = it },
                    onHostIpChange = { clientHostIpInput = it },
                    onPortChange = { clientPortInput = it.filter(Char::isDigit).take(5) },
                    onSaveAndConnect = {
                        val port = clientPortInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 50005
                        clientPortInput = port.toString()
                        onSaveAndConnect(clientNameInput, clientHostIpInput, port)
                        onBack()
                    },
                    onDisconnect = onStopSession
                )
            }
        }
    }

    if (state.isRoomFull) {
        AlertDialog(
            onDismissRequest = onDismissRoomFull,
            containerColor = TacticalColors.SlateElevated,
            title = {
                Text(
                    text = "Network Full",
                    color = TacticalColors.TransmitRed,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = state.roomFullMessage
                        ?: "Network Full: Maximum 10 client devices connected",
                    color = TacticalColors.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissRoomFull,
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.TransmitAmber)
                ) {
                    Text("OK", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun HostNetworkTab(
    state: RadioState,
    hostName: String,
    portText: String,
    onHostNameChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onCopyIp: () -> Unit,
    onRefreshIp: () -> Unit,
    onStartHosting: () -> Unit,
    onStopHosting: () -> Unit,
    onKickClient: (String) -> Unit
) {
    val isHosting = state.isSessionActive && state.role == NetworkRole.HOST

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = TacticalColors.SlateSurface),
                border = BorderStroke(1.dp, TacticalColors.SlateBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "LOCAL WI-FI / HOTSPOT IP",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TacticalColors.TextMuted
                    )
                    Text(
                        text = state.localIp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        color = TacticalColors.RadioGreen
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onCopyIp,
                            border = BorderStroke(1.dp, TacticalColors.SlateBorder)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = TacticalColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy IP", color = TacticalColors.TextPrimary)
                        }
                        OutlinedButton(
                            onClick = onRefreshIp,
                            border = BorderStroke(1.dp, TacticalColors.SlateBorder)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = TacticalColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Detect IP", color = TacticalColors.TextPrimary)
                        }
                    }
                }
            }
        }

        item {
            TacticalTextField(
                value = hostName,
                onValueChange = onHostNameChange,
                label = "Host Callsign"
            )
        }

        item {
            TacticalTextField(
                value = portText,
                onValueChange = onPortChange,
                label = "UDP Port (Default 50005)",
                keyboardType = KeyboardType.Number
            )
        }

        item {
            if (isHosting) {
                Button(
                    onClick = onStopHosting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.TransmitRed)
                ) {
                    Text("Stop Hosting", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else {
                Button(
                    onClick = onStartHosting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.RadioGreen)
                ) {
                    Text("Start Hosting", color = Color(0xFF032318), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Connected Devices",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TacticalColors.TextSecondary
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (state.networkClientCount >= state.maxClients)
                        TacticalColors.TransmitSurface else Color(0xFF0E241E),
                    border = BorderStroke(
                        1.dp,
                        if (state.networkClientCount >= state.maxClients)
                            TacticalColors.TransmitAmber else TacticalColors.RadioGreen
                    )
                ) {
                    Text(
                        text = "Connected Devices: ${state.networkClientCount} / ${state.maxClients}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (state.networkClientCount >= state.maxClients)
                            TacticalColors.TransmitAmber else TacticalColors.RadioGreen,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        if (state.connectedClients.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = TacticalColors.SlateSurface),
                    border = BorderStroke(1.dp, TacticalColors.SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isHosting) {
                            "Waiting for clients (0 / ${state.maxClients}) to send JOIN packet to ${state.localIp}:${state.port}..."
                        } else {
                            "Start Hosting to accept up to ${state.maxClients} simultaneous Wi-Fi/Hotspot clients."
                        },
                        color = TacticalColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.connectedClients, key = { it.id }) { client ->
                ConnectedClientRow(
                    client = client,
                    isSpeaking = state.activeSpeaker == client.name,
                    onKick = { onKickClient(client.id) }
                )
            }
        }
    }
}

@Composable
private fun ConnectedClientRow(
    client: ClientInfo,
    isSpeaking: Boolean,
    onKick: () -> Unit
) {
    val statusLabel = when {
        isSpeaking -> "Speaking"
        client.isRadioOn -> "Listening"
        else -> "Radio OFF"
    }
    val statusColor = when {
        isSpeaking -> TacticalColors.TransmitAmber
        client.isRadioOn -> TacticalColors.RadioGreen
        else -> TacticalColors.TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TacticalColors.SlateSurface, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = client.name,
                color = TacticalColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${client.ip}:${client.port}",
                    color = TacticalColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                Text(
                    text = "·",
                    color = TacticalColors.TextMuted,
                    fontSize = 12.sp
                )
                Text(
                    text = statusLabel,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }

        OutlinedButton(
            onClick = onKick,
            border = BorderStroke(1.dp, TacticalColors.TransmitRed.copy(alpha = 0.7f)),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = "Kick",
                color = TacticalColors.TransmitRed,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
    HorizontalDivider(color = Color.Transparent, modifier = Modifier.height(6.dp))
}

@Composable
private fun JoinNetworkTab(
    state: RadioState,
    userName: String,
    hostIp: String,
    portText: String,
    onUserNameChange: (String) -> Unit,
    onHostIpChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onSaveAndConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isConnectedClient = state.isSessionActive && state.role == NetworkRole.CLIENT

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isConnectedClient) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E241E)),
                border = BorderStroke(1.dp, TacticalColors.RadioGreen),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Connected to Host",
                        color = TacticalColors.RadioGreen,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "${state.networkClientCount} / ${state.maxClients} Clients Online",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = TacticalColors.TextPrimary
                    )
                }
            }
        }

        TacticalTextField(
            value = userName,
            onValueChange = onUserNameChange,
            label = "User Name / Callsign"
        )

        TacticalTextField(
            value = hostIp,
            onValueChange = onHostIpChange,
            label = "Host IP Address (e.g. 192.168.43.1)"
        )

        TacticalTextField(
            value = portText,
            onValueChange = onPortChange,
            label = "Port Number",
            keyboardType = KeyboardType.Number
        )

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onSaveAndConnect,
            enabled = hostIp.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.RadioGreen)
        ) {
            Text(
                text = "Save & Connect",
                color = Color(0xFF032318),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        if (isConnectedClient) {
            OutlinedButton(
                onClick = onDisconnect,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TacticalColors.TransmitRed)
            ) {
                Text("Disconnect", color = TacticalColors.TransmitRed, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun TacticalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = TacticalColors.RadioGreen,
            unfocusedBorderColor = TacticalColors.SlateBorder,
            focusedLabelColor = TacticalColors.RadioGreen,
            unfocusedLabelColor = TacticalColors.TextSecondary,
            focusedTextColor = TacticalColors.TextPrimary,
            unfocusedTextColor = TacticalColors.TextPrimary,
            focusedContainerColor = TacticalColors.SlateSurface,
            unfocusedContainerColor = TacticalColors.SlateSurface
        )
    )
}
