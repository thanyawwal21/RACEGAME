package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.engine.RaceSimulation
import com.example.engine.TrackGenerator
import com.example.model.CarModel
import com.example.model.PeerStatus
import com.example.model.PlayMode
import com.example.model.TimeOfDay
import com.example.ui.theme.AbyssNavy
import com.example.ui.theme.CanyonGold
import com.example.ui.theme.CrimsonBoost
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.EmeraldGrowth
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaPurple
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfacePanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TurboCyan
import com.example.viewmodel.AppScreen
import com.example.viewmodel.GameUiState
import com.example.viewmodel.GameViewModel
import kotlin.math.ceil

@Composable
fun WillRunTillDoneRoot(viewModel: GameViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val atlas = rememberGameSpriteAtlas()

    when (uiState.screen) {
        AppScreen.LOBBY -> LobbyScreen(
            uiState = uiState,
            viewModel = viewModel
        )
        AppScreen.RACE -> {
            val sim = viewModel.activeSimulation
            if (sim != null) {
                RaceScreen(
                    uiState = uiState,
                    simulation = sim,
                    atlas = atlas,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun LobbyScreen(
    uiState: GameUiState,
    viewModel: GameViewModel
) {
    val bgRes = if (uiState.timeOfDay == TimeOfDay.DAY) {
        R.drawable.img_sky_canyon_day
    } else {
        R.drawable.img_sky_canyon_night
    }
    val clipboard = LocalClipboardManager.current

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = bgRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            AbyssNavy.copy(alpha = 0.88f),
                            AbyssNavy.copy(alpha = 0.72f),
                            AbyssNavy.copy(alpha = 0.88f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "WILL RUN TILL DONE",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = DisplayFont,
                            color = CanyonGold,
                            letterSpacing = 2.sp
                        )
                    )
                    Text(
                        text = "سباق السيارات القافزة — مسار متغير عشوائياً في كل لفة",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Day / Night Switcher
                    FilterChip(
                        selected = uiState.timeOfDay == TimeOfDay.DAY,
                        onClick = { viewModel.selectTimeOfDay(TimeOfDay.DAY) },
                        label = { Text("نهاري", fontWeight = FontWeight.Bold) },
                        leadingIcon = {
                            Icon(Icons.Default.WbSunny, contentDescription = "نهاري", modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CanyonGold,
                            selectedLabelColor = AbyssNavy,
                            selectedLeadingIconColor = AbyssNavy
                        ),
                        modifier = Modifier.testTag("chip_day_mode")
                    )
                    FilterChip(
                        selected = uiState.timeOfDay == TimeOfDay.NIGHT,
                        onClick = { viewModel.selectTimeOfDay(TimeOfDay.NIGHT) },
                        label = { Text("ليلي", fontWeight = FontWeight.Bold) },
                        leadingIcon = {
                            Icon(Icons.Default.DarkMode, contentDescription = "ليلي", modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TurboCyan,
                            selectedLabelColor = AbyssNavy,
                            selectedLeadingIconColor = AbyssNavy
                        ),
                        modifier = Modifier.testTag("chip_night_mode")
                    )
                    IconButton(
                        onClick = { viewModel.toggleMute() },
                        modifier = Modifier.testTag("btn_lobby_mute")
                    ) {
                        Icon(
                            imageVector = if (uiState.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "تبديل الصوت",
                            tint = TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Main 2-Column Landscape Cockpit
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // LEFT COLUMN: Car Garage Showcase
                Surface(
                    color = SurfacePanel.copy(alpha = 0.86f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "اختر سيارتك القافزة",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // 2x2 Car Grid
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val cars = CarModel.entries
                            for (rowIdx in 0..1) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    for (colIdx in 0..1) {
                                        val car = cars[rowIdx * 2 + colIdx]
                                        val selected = uiState.selectedCar == car
                                        Card(
                                            onClick = { viewModel.selectCar(car) },
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (selected) SurfaceElevated else AbyssNavy.copy(alpha = 0.7f)
                                            ),
                                            border = BorderStroke(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) car.accentColor else OutlineSubtle
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .testTag("car_card_${car.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Image(
                                                    painter = painterResource(id = car.weaponFrontRes),
                                                    contentDescription = car.displayName,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .size(64.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = car.displayName,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = car.accentColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = car.arabicTag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TextPrimary,
                                                        maxLines = 1
                                                    )
                                                    Text(
                                                        text = "سلاح: ${car.signatureWeapon.labelAr}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TextMuted,
                                                        maxLines = 1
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

                // RIGHT COLUMN: Player Name, Play Mode, PeerJS Pairing & Start CTA
                Surface(
                    color = SurfacePanel.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.playerName,
                            onValueChange = { viewModel.setPlayerName(it) },
                            label = { Text("اسم اللاعب (يظهر فوق السيارة عند التكرار)") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CanyonGold,
                                unfocusedBorderColor = OutlineSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_name_input")
                        )

                        Text(
                            text = "نمط اللعب (4 متسابقين)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )

                        // 2x2 Play Mode Pills
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val modes = PlayMode.entries
                            for (r in 0..1) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    for (c in 0..1) {
                                        val mode = modes[r * 2 + c]
                                        val active = uiState.playMode == mode
                                        Surface(
                                            onClick = { viewModel.selectPlayMode(mode) },
                                            color = if (active) CanyonGold.copy(alpha = 0.18f) else AbyssNavy.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.5.dp, if (active) CanyonGold else OutlineSubtle),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("mode_${mode.name}")
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(
                                                    text = mode.labelAr,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (active) CanyonGold else TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = mode.subtitleAr,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // PeerJS Real Pairing Panel (only when Duo/Trio/Quad selected)
                        if (uiState.playMode != PlayMode.SOLO_3_AI) {
                            PeerJsPairingCard(
                                uiState = uiState,
                                onHost = { viewModel.hostPeerRoom() },
                                onJoin = { viewModel.joinPeerRoom() },
                                onDisconnect = { viewModel.disconnectPeer() },
                                onHostIdChange = { viewModel.setHostRoomIdInput(it) },
                                onCopyHostId = { id -> clipboard.setText(AnnotatedString(id)) }
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f, fill = false))

                        val canStart = when (uiState.playMode) {
                            PlayMode.SOLO_3_AI -> true
                            else -> uiState.isHosting || uiState.peerStatus is PeerStatus.Idle
                        }
                        Button(
                            onClick = { viewModel.startRace() },
                            enabled = canStart,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CanyonGold,
                                contentColor = AbyssNavy
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_race_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.playMode == PlayMode.SOLO_3_AI || uiState.isHosting) {
                                    "ابدأ السباق الآن (لفتان ماراثونيتان)"
                                } else {
                                    "بانتظار بدء المضيف..."
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerJsPairingCard(
    uiState: GameUiState,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onDisconnect: () -> Unit,
    onHostIdChange: (String) -> Unit,
    onCopyHostId: (String) -> Unit
) {
    Surface(
        color = AbyssNavy.copy(alpha = 0.78f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TurboCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.WifiTethering, contentDescription = null, tint = TurboCyan, modifier = Modifier.size(18.dp))
                Text("اقتران PeerJS المباشر", style = MaterialTheme.typography.labelLarge, color = TurboCyan)
            }

            when (val st = uiState.peerStatus) {
                PeerStatus.Idle -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onHost,
                            colors = ButtonDefaults.buttonColors(containerColor = TurboCyan, contentColor = AbyssNavy),
                            modifier = Modifier.testTag("btn_host_peerjs")
                        ) {
                            Text("إنشاء غرفة", fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = uiState.hostRoomIdInput,
                            onValueChange = onHostIdChange,
                            placeholder = { Text("رمز المضيف WRTD-...", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_host_peer_id")
                        )
                        OutlinedButton(
                            onClick = onJoin,
                            modifier = Modifier.testTag("btn_join_peerjs")
                        ) {
                            Text("انضمام")
                        }
                    }
                }
                PeerStatus.ConnectingSignaling -> {
                    Text("جارٍ الاتصال بخادم PeerJS...", style = MaterialTheme.typography.bodyLarge, color = CanyonGold)
                }
                is PeerStatus.Hosting -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "رمز الغرفة: ${st.hostPeerId} (${st.connectedGuests + 1}/${uiState.playMode.humanSlots})",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldGrowth
                        )
                        Row {
                            IconButton(onClick = { onCopyHostId(st.hostPeerId) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "نسخ الرمز", tint = TextPrimary)
                            }
                            IconButton(onClick = onDisconnect) {
                                Icon(Icons.Default.Close, contentDescription = "إلغاء", tint = CrimsonBoost)
                            }
                        }
                    }
                }
                is PeerStatus.ConnectedToHost -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("متصل بالمضيف ${st.hostPeerId}", style = MaterialTheme.typography.labelLarge, color = EmeraldGrowth)
                        IconButton(onClick = onDisconnect) {
                            Icon(Icons.Default.Close, contentDescription = "فصل", tint = CrimsonBoost)
                        }
                    }
                }
                is PeerStatus.Error -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(st.message, style = MaterialTheme.typography.labelSmall, color = CrimsonBoost, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onDisconnect) { Text("إعادة") }
                    }
                }
            }

            if (uiState.lobbyParticipants.isNotEmpty()) {
                Text(
                    text = "المتصلون: " + uiState.lobbyParticipants.joinToString(" • ") { "${it.name} (${it.carModel.arabicTag})" },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun RaceScreen(
    uiState: GameUiState,
    simulation: RaceSimulation,
    atlas: GameSpriteAtlas,
    viewModel: GameViewModel
) {
    BackHandler { viewModel.exitRaceToLobby() }

    val local = simulation.localRacer()
    val lapNumber = ((local.trackZ / TrackGenerator.SEGMENTS_PER_LAP).toInt() + 1).coerceIn(1, 2)
    val totalProgress = (local.trackZ / RaceSimulation.TOTAL_TRACK_SEGMENTS).coerceIn(0f, 1f)
    val ranked = simulation.rankedRacers()
    val localRank = (ranked.indexOfFirst { it.id == local.id } + 1).coerceIn(1, 4)

    Box(modifier = Modifier.fillMaxSize()) {
        // Fullscreen 2.5D Race Viewport
        RaceCanvasView(
            simulation = simulation,
            frameTick = uiState.frameTick,
            atlas = atlas,
            modifier = Modifier.fillMaxSize()
        )

        // TOP HUD & REAR-VIEW MIRROR TOGGLE
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .align(Alignment.TopCenter)
        ) {
            // Left Stats: Rank, Lap, Progress
            Surface(
                color = AbyssNavy.copy(alpha = 0.72f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column {
                        Text("المركز", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            text = "$localRank / ${simulation.racers.size}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CanyonGold
                        )
                    }
                    Column(modifier = Modifier.width(120.dp)) {
                        Text("اللفة $lapNumber / 2", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { totalProgress },
                            color = TurboCyan,
                            trackColor = SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }

            // Center: Sleek Toggleable Rear-View Mirror Tab + Mirror PiP
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Surface(
                    onClick = { viewModel.toggleMirror() },
                    color = if (uiState.mirrorOpen) TurboCyan.copy(alpha = 0.22f) else AbyssNavy.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, if (uiState.mirrorOpen) TurboCyan else OutlineSubtle),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("btn_toggle_mirror")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.mirrorOpen) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "مرآة الرؤية الخلفية",
                            tint = if (uiState.mirrorOpen) TurboCyan else TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (uiState.mirrorOpen) "إغلاق المرآة" else "مرآة خلفية",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.mirrorOpen,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut() + scaleOut(targetScale = 0.85f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(2.dp, TurboCyan),
                        color = AbyssNavy,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .width(220.dp)
                            .height(92.dp)
                            .testTag("rear_view_mirror_pip")
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            RearViewMirrorCanvas(
                                simulation = simulation,
                                frameTick = uiState.frameTick,
                                atlas = atlas,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = "خلفك",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TurboCyan,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .background(AbyssNavy.copy(alpha = 0.65f), RoundedCornerShape(bottomEnd = 8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Right Stats: Size Gauge, Active Weapon, Mute, Exit
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Surface(
                    color = AbyssNavy.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OutlineSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("الحجم", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            val szText = when {
                                local.eliminated -> "مدمرة"
                                local.sizeLevel > 0 -> "+${local.sizeLevel}"
                                else -> "${local.sizeLevel}"
                            }
                            val szCol = when {
                                local.eliminated || local.sizeLevel <= -2 -> CrimsonBoost
                                local.sizeLevel > 0 -> EmeraldGrowth
                                else -> TextPrimary
                            }
                            Text(szText, style = MaterialTheme.typography.labelLarge, color = szCol)
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("السلاح", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            val wpn = local.activeWeapon
                            Text(
                                text = if (wpn != null && local.weaponAmmo > 0) "${wpn.labelAr} (${local.weaponAmmo})" else "لا يوجد",
                                style = MaterialTheme.typography.labelLarge,
                                color = wpn?.color ?: TextMuted
                            )
                        }
                    }
                }

                Surface(
                    color = AbyssNavy.copy(alpha = 0.72f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, OutlineSubtle)
                ) {
                    IconButton(onClick = { viewModel.toggleMute() }, modifier = Modifier.testTag("btn_race_mute")) {
                        Icon(
                            imageVector = if (uiState.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "الصوت",
                            tint = TextPrimary
                        )
                    }
                }
                Surface(
                    color = AbyssNavy.copy(alpha = 0.72f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, OutlineSubtle)
                ) {
                    IconButton(onClick = { viewModel.exitRaceToLobby() }, modifier = Modifier.testTag("btn_exit_race")) {
                        Icon(Icons.Default.Close, contentDescription = "خروج", tint = CrimsonBoost)
                    }
                }
            }
        }

        // CENTER ANNOUNCEMENTS & COUNTDOWN
        if (!simulation.raceStarted) {
            val sec = ceil(simulation.countdownTimer).toInt().coerceIn(1, 3)
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "$sec",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 86.sp, color = CanyonGold)
                )
            }
        } else if (simulation.lastAnnouncement != null && !uiState.raceFinished) {
            Surface(
                color = AbyssNavy.copy(alpha = 0.78f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, CanyonGold),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 120.dp)
            ) {
                Text(
                    text = simulation.lastAnnouncement ?: "",
                    style = MaterialTheme.typography.titleMedium,
                    color = CanyonGold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }

        // BOTTOM 5 CONTROL BUTTONS (Left, Right | Fire Back, Fire Front, Jump)
        if (!uiState.raceFinished && !local.eliminated) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                // Steering Left + Right
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    HoldControlButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "يسار",
                        accent = TurboCyan,
                        onHoldChange = { viewModel.setSteerLeft(it) },
                        modifier = Modifier.testTag("btn_steer_left")
                    )
                    HoldControlButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        label = "يمين",
                        accent = TurboCyan,
                        onHoldChange = { viewModel.setSteerRight(it) },
                        modifier = Modifier.testTag("btn_steer_right")
                    )
                }

                // Fire Backward, Fire Forward, Jump
                val hasWeapon = local.activeWeapon != null && local.weaponAmmo > 0
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    TapControlButton(
                        icon = Icons.Default.ArrowDownward,
                        label = "خلف",
                        accent = if (hasWeapon) PlasmaPurple else OutlineSubtle,
                        enabled = hasWeapon,
                        onTap = { viewModel.triggerFireBackward() },
                        modifier = Modifier.testTag("btn_fire_backward")
                    )
                    TapControlButton(
                        icon = Icons.Default.ArrowUpward,
                        label = "أمام",
                        accent = if (hasWeapon) CrimsonBoost else OutlineSubtle,
                        enabled = hasWeapon,
                        onTap = { viewModel.triggerFireForward() },
                        modifier = Modifier.testTag("btn_fire_forward")
                    )
                    TapControlButton(
                        icon = Icons.Default.KeyboardArrowUp,
                        label = "قفز",
                        accent = CanyonGold,
                        enabled = true,
                        isLarge = true,
                        onTap = { viewModel.triggerJump() },
                        modifier = Modifier.testTag("btn_jump")
                    )
                }
            }
        }

        // RACE COMPLETE / ELIMINATED PODIUM OVERLAY
        if (uiState.raceFinished) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AbyssNavy.copy(alpha = 0.80f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = SurfacePanel,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(2.dp, CanyonGold),
                    modifier = Modifier
                        .width(460.dp)
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = CanyonGold, modifier = Modifier.size(40.dp))
                        Text(
                            text = if (local.eliminated) "تم تدمير سيارتك!" else "انتهى السباق — WILL RUN TILL DONE",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (local.eliminated) CrimsonBoost else CanyonGold
                        )

                        ranked.forEachIndexed { idx, racer ->
                            val isMe = racer.id == local.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isMe) CanyonGold.copy(alpha = 0.16f) else AbyssNavy.copy(alpha = 0.6f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${idx + 1}  ${racer.name} (${racer.carModel.arabicTag})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isMe) CanyonGold else TextPrimary
                                )
                                Text(
                                    text = if (racer.eliminated) "مدمرة" else String.format("%.1f ث", racer.finishTimeMs / 1000f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (racer.eliminated) CrimsonBoost else EmeraldGrowth
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { viewModel.exitRaceToLobby() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_back_to_lobby")
                            ) {
                                Text("الجراج")
                            }
                            Button(
                                onClick = { viewModel.startRace() },
                                colors = ButtonDefaults.buttonColors(containerColor = CanyonGold, contentColor = AbyssNavy),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_play_again")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("سباق عشوائي جديد", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldControlButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    onHoldChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = AbyssNavy.copy(alpha = 0.78f),
        shape = CircleShape,
        border = BorderStroke(2.dp, accent),
        modifier = modifier
            .size(70.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onHoldChange(true)
                    waitForUpOrCancellation()
                    onHoldChange(false)
                }
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(28.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = TextPrimary)
        }
    }
}

@Composable
private fun TapControlButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    enabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    isLarge: Boolean = false
) {
    val sizeDp = if (isLarge) 76.dp else 64.dp
    Surface(
        onClick = { if (enabled) onTap() },
        enabled = enabled,
        color = if (enabled) accent.copy(alpha = 0.24f) else AbyssNavy.copy(alpha = 0.50f),
        shape = CircleShape,
        border = BorderStroke(2.dp, if (enabled) accent else OutlineSubtle),
        modifier = modifier.size(sizeDp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) accent else TextMuted,
                modifier = Modifier.size(if (isLarge) 32.dp else 24.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (enabled) TextPrimary else TextMuted
            )
        }
    }
}
