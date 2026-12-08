package com.localcomms.walkietalkie.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.localcomms.walkietalkie.model.NetworkRole
import com.localcomms.walkietalkie.model.RadioChannelStatus
import com.localcomms.walkietalkie.model.RadioState
import com.localcomms.walkietalkie.ui.theme.TacticalColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: RadioState,
    onToggleRadio: (Boolean) -> Unit,
    onStartPtt: () -> Boolean,
    onStopPtt: () -> Unit,
    onOpenNetworkSetup: () -> Unit,
    onDismissError: () -> Unit,
    onDismissRoomFull: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isIgnoringBatteryOpt by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    var permissionDeniedPrompt by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                isIgnoringBatteryOpt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED)
        val notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            (results[Manifest.permission.POST_NOTIFICATIONS]
                ?: (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED))
        hasAudioPermission = micGranted
        hasNotificationPermission = notifGranted
        permissionDeniedPrompt = !micGranted
        if (micGranted) {
            onToggleRadio(true)
        }
    }

    Scaffold(
        containerColor = TacticalColors.DeepSlate,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "LocalComms",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TacticalColors.TextPrimary
                    )
                },
                actions = {
                    IconButton(onClick = onOpenNetworkSetup) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Network Setup",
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
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Master Radio Power Toggle Card
                RadioPowerCard(
                    isRadioOn = state.isRadioOn,
                    onToggle = { enable ->
                        if (enable && !hasAudioPermission) {
                            permissionLauncher.launch(requiredPermissions)
                        } else {
                            onToggleRadio(enable)
                        }
                    }
                )

                // Live Status Display Card
                LiveStatusCard(state = state)

                // Background Mode & Battery Optimization Guard
                BackgroundModeCard(
                    isBackgroundActive = state.isBackgroundActive && state.isRadioOn,
                    isWakeLockHeld = state.isWakeLockHeld,
                    isWifiLockHeld = state.isWifiLockHeld,
                    isIgnoringBatteryOpt = isIgnoringBatteryOpt,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = {
                        permissionLauncher.launch(requiredPermissions)
                    },
                    onRequestBatteryExemption = {
                        @SuppressLint("BatteryLife")
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                context.startActivity(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                )
                            }
                    }
                )

                if (permissionDeniedPrompt && !hasAudioPermission) {
                    PermissionWarningCard(
                        onRequestAgain = { permissionLauncher.launch(requiredPermissions) },
                        onOpenSettings = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            )
                        }
                    )
                }

                state.errorMessage?.let { error ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF3F1518)),
                        border = BorderStroke(1.dp, TacticalColors.TransmitRed),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = error,
                                color = Color(0xFFFCA5A5),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissError) {
                                Text("Dismiss", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Center Push-to-Talk Circular Button
            PushToTalkControl(
                state = state,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = { permissionLauncher.launch(requiredPermissions) },
                onPressStart = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStartPtt()
                },
                onPressEnd = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onStopPtt()
                }
            )

            // Bottom subtle operator label
            Text(
                text = "Operator: ${state.displayName}  ·  16 kHz PCM Offline UDP",
                color = TacticalColors.TextMuted,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )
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
private fun RadioPowerCard(
    isRadioOn: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (isRadioOn) TacticalColors.RadioGreen else TacticalColors.SlateBorder,
        label = "powerBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isRadioOn) Color(0xFF0E241E) else TacticalColors.SlateSurface,
        label = "powerBg"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isRadioOn) TacticalColors.RadioGreen.copy(alpha = 0.18f)
                            else TacticalColors.SlateElevated
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (isRadioOn) TacticalColors.RadioGreen else TacticalColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = if (isRadioOn) "Radio Power ON" else "Radio Power OFF",
                        style = MaterialTheme.typography.titleMedium,
                        color = TacticalColors.TextPrimary
                    )
                    Text(
                        text = if (isRadioOn) "Active & listening on local network"
                        else "Audio muted & PTT locked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TacticalColors.TextSecondary
                    )
                }
            }

            Switch(
                checked = isRadioOn,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = TacticalColors.RadioGreen,
                    uncheckedThumbColor = TacticalColors.TextSecondary,
                    uncheckedTrackColor = TacticalColors.SlateElevated,
                    uncheckedBorderColor = TacticalColors.SlateBorder
                )
            )
        }
    }
}

@Composable
private fun LiveStatusCard(state: RadioState) {
    val statusText = when (state.channelStatus) {
        RadioChannelStatus.RADIO_OFF -> "RADIO OFF"
        RadioChannelStatus.STANDBY_LISTENING -> "STANDBY - Listening"
        RadioChannelStatus.RECEIVING -> "RECEIVING from ${state.activeSpeaker ?: "Peer"}"
        RadioChannelStatus.TRANSMITTING -> "TRANSMITTING..."
        RadioChannelStatus.CHANNEL_BUSY -> "CHANNEL BUSY (${state.activeSpeaker})"
    }

    val statusColor = when (state.channelStatus) {
        RadioChannelStatus.RADIO_OFF -> TacticalColors.TextMuted
        RadioChannelStatus.STANDBY_LISTENING -> TacticalColors.RadioGreen
        RadioChannelStatus.RECEIVING -> TacticalColors.RadioGreen
        RadioChannelStatus.TRANSMITTING -> TacticalColors.TransmitAmber
        RadioChannelStatus.CHANNEL_BUSY -> TacticalColors.TransmitRed
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = TacticalColors.SlateSurface),
        border = BorderStroke(1.dp, TacticalColors.SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when (state.channelStatus) {
                            RadioChannelStatus.TRANSMITTING -> Icons.Rounded.GraphicEq
                            RadioChannelStatus.RECEIVING -> Icons.Rounded.VolumeUp
                            else -> Icons.Rounded.Mic
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Text(
                    text = state.role.name,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = TacticalColors.TextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = if (state.role == NetworkRole.HOST) "HOST ADDRESS" else "TARGET HOST",
                        fontSize = 11.sp,
                        color = TacticalColors.TextMuted,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = state.activeAddressLabel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TacticalColors.TextPrimary
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "NETWORK CAPACITY",
                        fontSize = 11.sp,
                        color = TacticalColors.TextMuted,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "${state.networkClientCount} / ${state.maxClients} Clients Online",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            state.networkClientCount >= state.maxClients -> TacticalColors.TransmitAmber
                            state.networkClientCount > 0 -> TacticalColors.RadioGreen
                            else -> TacticalColors.TextSecondary
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PushToTalkControl(
    state: RadioState,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit
) {
    val isLockedByRemote = state.activeSpeaker != null &&
        state.activeSpeaker != state.displayName &&
        !state.isTransmitting
    val canTransmit = state.isRadioOn && state.isSessionActive && !isLockedByRemote

    val infiniteTransition = rememberInfiniteTransition(label = "pttPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val buttonColor by animateColorAsState(
        targetValue = when {
            !state.isRadioOn -> TacticalColors.SlateElevated
            state.isTransmitting -> TacticalColors.TransmitRed
            isLockedByRemote -> Color(0xFF282012)
            state.activeSpeaker == null -> TacticalColors.SlateElevated
            else -> TacticalColors.SlateElevated
        },
        label = "pttColor"
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            !state.isRadioOn -> TacticalColors.SlateBorder
            state.isTransmitting -> TacticalColors.TransmitAmber
            isLockedByRemote -> TacticalColors.RadioGreen
            else -> TacticalColors.RadioGreen
        },
        label = "pttRing"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(236.dp)
        ) {
            if (state.isTransmitting || state.channelStatus == RadioChannelStatus.RECEIVING) {
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(ringColor.copy(alpha = 0.16f))
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(192.dp)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                buttonColor.copy(alpha = 0.95f),
                                TacticalColors.SlateSurface
                            )
                        )
                    )
                    .border(
                        width = if (state.isTransmitting) 4.dp else 2.dp,
                        color = ringColor,
                        shape = CircleShape
                    )
                    .pointerInput(state.isRadioOn, state.isSessionActive, isLockedByRemote, hasAudioPermission) {
                        detectTapGestures(
                            onPress = {
                                if (!hasAudioPermission) {
                                    onRequestPermission()
                                    return@detectTapGestures
                                }
                                if (!canTransmit) return@detectTapGestures

                                val started = onPressStart()
                                if (started) {
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        onPressEnd()
                                    }
                                }
                            }
                        )
                    }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (state.isRadioOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        contentDescription = "Push to Talk",
                        tint = when {
                            !state.isRadioOn -> TacticalColors.TextMuted
                            state.isTransmitting -> Color.White
                            isLockedByRemote -> TacticalColors.RadioGreen
                            else -> TacticalColors.RadioGreen
                        },
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when {
                            !state.isRadioOn -> "RADIO OFF"
                            state.isTransmitting -> "TRANSMITTING"
                            isLockedByRemote -> "CHANNEL BUSY"
                            !state.isSessionActive -> "NOT CONNECTED"
                            else -> "HOLD TO SPEAK"
                        },
                        color = if (state.isTransmitting) Color.White else TacticalColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }

        Text(
            text = when {
                !hasAudioPermission -> "Microphone permission required to transmit"
                !state.isRadioOn -> "Switch Radio Power ON to listen and talk"
                isLockedByRemote -> "${state.activeSpeaker} holds the channel"
                state.isTransmitting -> "Release button to return to standby"
                else -> "Press and hold to broadcast voice"
            },
            color = TacticalColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BackgroundModeCard(
    isBackgroundActive: Boolean,
    isWakeLockHeld: Boolean,
    isWifiLockHeld: Boolean,
    isIgnoringBatteryOpt: Boolean,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    if (!isBackgroundActive && isIgnoringBatteryOpt && hasNotificationPermission) return

    val needsAttention = !isIgnoringBatteryOpt || !hasNotificationPermission
    val borderColor = if (needsAttention) TacticalColors.TransmitAmber else TacticalColors.RadioGreen
    val bgColor = if (needsAttention) TacticalColors.TransmitSurface else Color(0xFF0E241E)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isBackgroundActive) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = TacticalColors.RadioGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = buildString {
                            append("Background Listening Active")
                            if (isWakeLockHeld && isWifiLockHeld) {
                                append(" · WakeLock & Wi-Fi Lock")
                            }
                        },
                        color = TacticalColors.RadioGreen,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }

            if (!hasNotificationPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Allow notifications so background radio status stays visible.",
                        color = TacticalColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRequestNotificationPermission) {
                        Text("Allow", color = TacticalColors.TransmitAmber, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!isIgnoringBatteryOpt) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryAlert,
                        contentDescription = null,
                        tint = TacticalColors.TransmitAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Battery optimization may pause UDP sockets when screen is off.",
                        color = TacticalColors.TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onRequestBatteryExemption,
                        border = BorderStroke(1.dp, TacticalColors.TransmitAmber)
                    ) {
                        Text(
                            text = "Unrestrict",
                            color = TacticalColors.TransmitAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionWarningCard(
    onRequestAgain: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = TacticalColors.TransmitSurface),
        border = BorderStroke(1.dp, TacticalColors.TransmitAmber)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Microphone Access Required",
                color = TacticalColors.TransmitAmber,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "LocalComms needs RECORD_AUDIO permission to capture voice for Push-to-Talk over your local Wi-Fi network.",
                color = TacticalColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRequestAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.TransmitAmber)
                ) {
                    Text("Grant Access", color = Color.Black, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onOpenSettings) {
                    Text("App Settings", color = TacticalColors.TextPrimary)
                }
            }
        }
    }
}
