package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MyApplicationTheme
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlin.math.sin

// --- Custom Theme Palette ---
val CyanPrimary = Color(0xFFD0BCFF)  // Custom Lavender Accent for "Sophisticated Dark"
val DarkBg = Color(0xFF1C1B1F)        // Rich Dark Canvas
val CardDark = Color(0xFF2B2930)     // Tactical M3 Slate
val AccentBlue = Color(0xFFBAC2FF)   // Tech Lavender-Blue
val AccentAmber = Color(0xFFFFB4AB)  // Amber Alert / Speaker Glow
val TextWhite = Color(0xFFE6E1E5)
val TextGray = Color(0xFF938F99)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = DarkBg
                ) {
                    VoxLinkScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun VoxLinkScreen() {
    val permissionState = rememberPermissionState(
        permission = android.Manifest.permission.RECORD_AUDIO
    )

    if (permissionState.status.isGranted) {
        WalkieTalkieLayout()
    } else {
        PermissionRequiredScreen(onRequestPermission = {
            permissionState.launchPermissionRequest()
        })
    }
}

@Composable
fun PermissionRequiredScreen(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .background(CardDark, shape = CircleShape)
                .border(2.dp, CyanPrimary, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Microphone",
                tint = CyanPrimary,
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Microphone Needed",
            color = TextWhite,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "VoxLink Walkie Talkie streams real-time microphone audio over your offline local Wi-Fi. We need access to capture your transmission.",
            color = TextGray,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("grant_permission_button")
        ) {
            Text(
                text = "GRANT PERMISSION",
                color = DarkBg,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp
            )
        }
    }
}

@Composable
fun WalkieTalkieLayout(viewModel: WalkieTalkieViewModel = viewModel()) {
    val peers by viewModel.peers.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val currentSpeaker by viewModel.currentSpeaker.collectAsState()
    val amplitude by viewModel.amplitude.collectAsState()
    val localIp by viewModel.localIp.collectAsState()
    val serverPort by viewModel.serverPort.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val username by viewModel.username.collectAsState()
    val channel by viewModel.channel.collectAsState()

    var showLogs by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141316))
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(CardDark, shape = RoundedCornerShape(8.dp))
                                .border(1.dp, CyanPrimary, shape = RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Wifi,
                                contentDescription = "Radio System",
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "VOXLINK",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = TextWhite,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.5.sp
                        )
                    }

                    // Refresh Button / Status Badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { viewModel.refreshNetwork() },
                            modifier = Modifier
                                .background(CardDark, CircleShape)
                                .size(36.dp)
                                .testTag("refresh_network_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Radio Network",
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .background(
                                    if (localIp != "Not Connected") Color(0x15D0BCFF) else Color(0x15FFB4AB),
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    1.dp,
                                    if (localIp != "Not Connected") CyanPrimary else Color(0x75FFB4AB),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (localIp != "Not Connected") "OFFLINE OK" else "STBY",
                                color = if (localIp != "Not Connected") CyanPrimary else Color(0xFFFFB4AB),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "IP: $localIp : Listening: $serverPort",
                    color = TextGray,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // top widget section: Call Sign Input & Channel selector
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                // Call Sign Widget
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF4A4458))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "RADIO CALL SIGN",
                                color = TextGray,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = username,
                                onValueChange = { viewModel.updateUsername(it) },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextWhite,
                                    unfocusedTextColor = TextWhite,
                                    focusedBorderColor = CyanPrimary,
                                    unfocusedBorderColor = Color(0xFF4A4458),
                                    focusedContainerColor = DarkBg,
                                    unfocusedContainerColor = DarkBg
                                ),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .border(0.dp, Color.Transparent)
                                    .testTag("call_sign_input")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Channel Selector Caption
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ACTIVE CHANNELS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "FREQ: ${462.5625 + (channel - 1) * 0.025} MHz",
                        fontSize = 11.sp,
                        color = CyanPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Horizontal Channel Scroller
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items((1..8).toList()) { ch ->
                        val isSelected = ch == channel
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) Color(0x22D0BCFF) else CardDark
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) CyanPrimary else Color(0xFF4A4458),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { viewModel.changeChannel(ch) }
                                .testTag("channel_item_$ch"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "CH",
                                    fontSize = 10.sp,
                                    color = if (isSelected) CyanPrimary else TextGray,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = ch.toString(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) Color.White else TextWhite,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            // Middle area: Massive elegant Push-to-Talk and dynamic Wave / Speaker UI
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Header Speaker banner
                AnimatedVisibility(
                    visible = currentSpeaker != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                            .background(Color(0xFFFFAB00).copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                            .border(BorderStroke(1.dp, AccentAmber), RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp, horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Active Speaker",
                                tint = AccentAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$currentSpeaker IS SPEAKING...",
                                color = AccentAmber,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isRecording,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                            .background(CyanPrimary.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                            .border(BorderStroke(1.dp, CyanPrimary), RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp, horizontal = 16.dp)
                    ) {
                        Text(
                            text = "OWN CARRIER ON - TRANSMITTING AIRTIME...",
                            color = CyanPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            letterSpacing = 1.sp
                        )
                    }
                }

                // PTT Trigger Button with pulsing Halo
                val transition = rememberInfiniteTransition(label = "halo")
                val pulseScale by transition.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.45f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "scale"
                )
                val pulseAlpha by transition.animateFloat(
                    initialValue = 0.8f,
                    targetValue = 0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "alpha"
                )

                Box(
                    modifier = Modifier.size(240.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Halo underlay when active / speaking
                    if (isRecording || currentSpeaker != null) {
                        val activeColor = if (isRecording) CyanPrimary else AccentAmber
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .scale(pulseScale)
                                .background(activeColor.copy(alpha = pulseAlpha * 0.25f), CircleShape)
                                .border(BorderStroke(1.5.dp, activeColor.copy(alpha = pulseAlpha)), CircleShape)
                        )
                    }

                    // Physical Circular Button Shadow / Base
                    Box(
                        modifier = Modifier
                            .size(175.dp)
                            .shadow(
                                elevation = 16.dp,
                                shape = CircleShape,
                                ambientColor = if (isRecording) CyanPrimary else Color.Black,
                                spotColor = if (isRecording) CyanPrimary else Color.Black
                             )
                            .background(
                                color = when {
                                    isRecording -> CyanPrimary
                                    currentSpeaker != null -> Color(0xFF381E72)
                                    else -> CardDark
                                },
                                shape = CircleShape
                            )
                            .border(
                                BorderStroke(
                                    if (isRecording) 8.dp else 2.dp,
                                    when {
                                        isRecording -> Color(0x20381E72)
                                        currentSpeaker != null -> AccentAmber
                                        else -> Color(0xFF4A4458)
                                    }
                                ),
                                shape = CircleShape
                            )
                            // Interactive Hold pointer events
                            .pointerInput(currentSpeaker) {
                                // Disable recording if someone else is currently speaking
                                if (currentSpeaker == null) {
                                    detectTapGestures(
                                        onPress = {
                                            try {
                                                viewModel.startTalking()
                                                tryAwaitRelease()
                                            } finally {
                                                viewModel.stopTalking()
                                            }
                                        }
                                    )
                                }
                            }
                            .testTag("ptt_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Push To Talk",
                                tint = if (isRecording) Color(0xFF381E72) else if (currentSpeaker != null) AccentAmber else TextWhite,
                                modifier = Modifier.size(46.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (isRecording) "TALKING" else if (currentSpeaker != null) "BLOCKED" else "HOLD TO\nTALK",
                                color = if (isRecording) Color(0xFF381E72) else if (currentSpeaker != null) AccentAmber else TextWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Real-Time Waveform visualizer
                Text(
                    text = "VOX TRANSMISSION LEVEL",
                    color = TextGray,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                WaveformVisualizer(
                    amplitude = amplitude,
                    isActive = isRecording || currentSpeaker != null,
                    color = if (isRecording) CyanPrimary else if (currentSpeaker != null) AccentAmber else TextGray.copy(alpha = 0.3f),
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(48.dp)
                )
            }

            // Bottom area: Nearby peers & collapsible Diagnostic radiolog console
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Nearby peers toggle bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RADIO FREQUENCY PEERS (${peers.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace
                    )

                    Text(
                        text = if (showLogs) "HIDE RADIO LOGS" else "SHOW RADIO LOGS",
                        fontSize = 11.sp,
                        color = CyanPrimary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clickable { showLogs = !showLogs }
                            .padding(vertical = 4.dp)
                    )
                }

                if (showLogs) {
                    // Diagnostic radiolog expanded viewport
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .padding(bottom = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF141316)),
                        border = BorderStroke(1.dp, Color(0xFF4A4458))
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            reverseLayout = false
                        ) {
                            items(logs) { log ->
                                Text(
                                    text = "> $log",
                                    color = if (log.contains("error", ignoreCase = true)) Color(0xFFFF5252) else CyanPrimary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Default: Display List of connected peers
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        border = BorderStroke(1.dp, Color(0xFF4A4458))
                    ) {
                        if (peers.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = "Search icon",
                                    tint = TextGray.copy(alpha = 0.3f),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Scanning Offline Frequencies...",
                                    color = TextGray,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "Connect all teammates to the same Wi-Fi/Hotspot!",
                                    color = TextGray.copy(alpha = 0.6f),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(peers) { peer ->
                                    val isOnSameChannel = peer.channel == channel
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                if (isOnSameChannel) Color(0xFF312E38) else Color(0xFF141316),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .border(
                                                BorderStroke(
                                                    1.dp,
                                                    if (isOnSameChannel) CyanPrimary.copy(alpha = 0.3f) else Color.Transparent
                                                ),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            // Live indicator
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .background(
                                                        if (isOnSameChannel) CyanPrimary else TextGray.copy(alpha = 0.5f),
                                                        CircleShape
                                                    )
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = peer.name,
                                                    color = if (isOnSameChannel) Color.White else TextWhite,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                                Text(
                                                    text = "IP: ${peer.ip} : CH ${peer.channel}",
                                                    color = TextGray,
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    if (isOnSameChannel) Color(0x30D0BCFF) else Color(0x1090A4AE),
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (isOnSameChannel) "LINKED" else "FREQ DIFF",
                                                color = if (isOnSameChannel) CyanPrimary else TextGray,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Draw a beautiful symmetrical live vector waveform
@Composable
fun WaveformVisualizer(
    amplitude: Float,
    isActive: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "wave")
    val phaseShift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2 * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val centerY = height / 2f
        val numBars = 35
        val barWidth = 6.dp.toPx()
        val spacing = (width - (numBars * barWidth)) / (numBars - 1)

        for (i in 0 until numBars) {
            val barX = i * (barWidth + spacing)
            val normalizedIndex = i.toFloat() / (numBars - 1)
            val envelope = sin(normalizedIndex * Math.PI.toFloat()) // bell envelope shape
            val waveFactor = if (isActive) {
                sin(normalizedIndex * 4 * Math.PI.toFloat() + phaseShift).toFloat() * 0.4f + 0.6f
            } else {
                0.05f
            }
            val ampMultiplier = if (isActive) amplitude.coerceIn(0.08f, 1f) else 0.05f
            val finalHeight = (ampMultiplier * envelope * waveFactor * height * 0.95f).toFloat().coerceAtLeast(3.dp.toPx())

            drawRoundRect(
                color = color,
                topLeft = Offset(barX, centerY - finalHeight / 2),
                size = Size(barWidth, finalHeight),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }
    }
}
