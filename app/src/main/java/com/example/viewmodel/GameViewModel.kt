package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEngine
import com.example.engine.RaceSimulation
import com.example.model.CarModel
import com.example.model.LobbyParticipant
import com.example.model.PeerStatus
import com.example.model.PlayMode
import com.example.model.PlayerInputState
import com.example.model.TimeOfDay
import com.example.network.PeerJsMultiplayerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

private val Context.dataStore by preferencesDataStore(name = "wrtd_prefs")

enum class AppScreen {
    LOBBY,
    RACE
}

data class GameUiState(
    val screen: AppScreen = AppScreen.LOBBY,
    val playerName: String = "البطل 1",
    val selectedCar: CarModel = CarModel.GOLDEN_JUMPER,
    val playMode: PlayMode = PlayMode.SOLO_3_AI,
    val timeOfDay: TimeOfDay = TimeOfDay.DAY,
    val hostRoomIdInput: String = "",
    val peerStatus: PeerStatus = PeerStatus.Idle,
    val lobbyParticipants: List<LobbyParticipant> = emptyList(),
    val isHosting: Boolean = false,
    val mirrorOpen: Boolean = false,
    val muted: Boolean = false,
    val frameTick: Long = 0L,
    val raceFinished: Boolean = false
)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val playerNameKey = stringPreferencesKey("player_name")

    val soundEngine = SoundEngine()
    private val peerManager = PeerJsMultiplayerManager(application)

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState = _uiState.asStateFlow()

    var activeSimulation: RaceSimulation? = null
        private set

    @Volatile
    private var currentInput = PlayerInputState()
    private var jumpQueued = false
    private var fireForwardQueued = false
    private var fireBackwardQueued = false

    private var raceLoopJob: Job? = null

    init {
        viewModelScope.launch {
            val prefs = getApplication<Application>().dataStore.data.first()
            val savedName = prefs[playerNameKey]?.takeIf { it.isNotBlank() } ?: "البطل 1"
            _uiState.update { it.copy(playerName = savedName) }
        }

        viewModelScope.launch {
            peerManager.peerStatus.collect { status ->
                _uiState.update { it.copy(peerStatus = status) }
            }
        }

        viewModelScope.launch {
            peerManager.lobbyParticipants.collect { list ->
                _uiState.update { it.copy(lobbyParticipants = list) }
            }
        }

        viewModelScope.launch {
            peerManager.startRaceSignal.collect { signal ->
                launchSimulation(
                    participants = signal.participants,
                    localSlotIndex = signal.localSlotIndex,
                    lap1Seed = signal.lap1Seed,
                    lap2Seed = signal.lap2Seed,
                    timeOfDay = signal.timeOfDay
                )
            }
        }
    }

    fun setPlayerName(name: String) {
        val trimmed = name.take(16)
        _uiState.update { it.copy(playerName = trimmed) }
        viewModelScope.launch {
            getApplication<Application>().dataStore.edit { it[playerNameKey] = trimmed }
        }
        peerManager.updateLocalLobbySelection(trimmed.ifBlank { "لاعب" }, _uiState.value.selectedCar)
    }

    fun selectCar(car: CarModel) {
        _uiState.update { it.copy(selectedCar = car) }
        peerManager.updateLocalLobbySelection(_uiState.value.playerName.ifBlank { "لاعب" }, car)
    }

    fun selectPlayMode(mode: PlayMode) {
        if (_uiState.value.playMode != mode) {
            peerManager.disconnect()
            _uiState.update {
                it.copy(
                    playMode = mode,
                    isHosting = false,
                    lobbyParticipants = emptyList()
                )
            }
        }
    }

    fun selectTimeOfDay(tod: TimeOfDay) {
        _uiState.update { it.copy(timeOfDay = tod) }
    }

    fun setHostRoomIdInput(value: String) {
        _uiState.update { it.copy(hostRoomIdInput = value.uppercase().take(12)) }
    }

    fun hostPeerRoom() {
        val state = _uiState.value
        val cleanName = state.playerName.ifBlank { "المضيف" }
        _uiState.update { it.copy(isHosting = true) }
        peerManager.startHosting(cleanName, state.selectedCar, state.playMode.humanSlots)
    }

    fun joinPeerRoom() {
        val state = _uiState.value
        val cleanName = state.playerName.ifBlank { "ضيف" }
        _uiState.update { it.copy(isHosting = false) }
        peerManager.joinHost(state.hostRoomIdInput, cleanName, state.selectedCar)
    }

    fun disconnectPeer() {
        peerManager.disconnect()
        _uiState.update { it.copy(isHosting = false, lobbyParticipants = emptyList()) }
    }

    fun toggleMirror() {
        _uiState.update { it.copy(mirrorOpen = !it.mirrorOpen) }
    }

    fun toggleMute() {
        val next = !_uiState.value.muted
        soundEngine.muted = next
        _uiState.update { it.copy(muted = next) }
    }

    fun setSteerLeft(active: Boolean) {
        currentInput = currentInput.copy(steerLeft = active)
    }

    fun setSteerRight(active: Boolean) {
        currentInput = currentInput.copy(steerRight = active)
    }

    fun triggerJump() {
        jumpQueued = true
    }

    fun triggerFireForward() {
        fireForwardQueued = true
    }

    fun triggerFireBackward() {
        fireBackwardQueued = true
    }

    fun startRace() {
        val state = _uiState.value
        val cleanName = state.playerName.ifBlank { "اللاعب 1" }
        val roster = buildFullRoster(state, cleanName)
        val lap1Seed = Random.nextLong()
        val lap2Seed = Random.nextLong() xor 0x5EED2026L

        if (state.playMode != PlayMode.SOLO_3_AI && state.isHosting) {
            peerManager.broadcastStartRace(lap1Seed, lap2Seed, state.timeOfDay, roster)
        }

        val localSlot = if (state.playMode == PlayMode.SOLO_3_AI) 0 else peerManager.localSlotIndex
        launchSimulation(roster, localSlot, lap1Seed, lap2Seed, state.timeOfDay)
    }

    private fun buildFullRoster(state: GameUiState, localName: String): List<LobbyParticipant> {
        val humans = if (state.playMode == PlayMode.SOLO_3_AI || state.lobbyParticipants.isEmpty()) {
            listOf(LobbyParticipant(0, localName, state.selectedCar, isHuman = true))
        } else {
            state.lobbyParticipants
        }
        val result = humans.toMutableList()
        val availableCars = CarModel.entries.toMutableList()
        humans.forEach { availableCars.remove(it.carModel) }

        var aiIndex = 1
        while (result.size < 4) {
            val botCar = if (availableCars.isNotEmpty()) {
                availableCars.removeAt(0)
            } else {
                CarModel.entries[result.size % CarModel.entries.size]
            }
            result.add(
                LobbyParticipant(
                    slotIndex = result.size,
                    name = "كمبيوتر $aiIndex",
                    carModel = botCar,
                    isHuman = false
                )
            )
            aiIndex++
        }
        return result
    }

    private fun launchSimulation(
        participants: List<LobbyParticipant>,
        localSlotIndex: Int,
        lap1Seed: Long,
        lap2Seed: Long,
        timeOfDay: TimeOfDay
    ) {
        raceLoopJob?.cancel()
        val sim = RaceSimulation(
            participants = participants,
            localSlotIndex = localSlotIndex,
            lap1Seed = lap1Seed,
            lap2Seed = lap2Seed,
            timeOfDay = timeOfDay,
            soundEngine = soundEngine
        )
        activeSimulation = sim
        jumpQueued = false
        fireForwardQueued = false
        fireBackwardQueued = false
        currentInput = PlayerInputState()

        _uiState.update {
            it.copy(
                screen = AppScreen.RACE,
                raceFinished = false,
                mirrorOpen = false,
                frameTick = 0L
            )
        }

        soundEngine.startMusic()

        raceLoopJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            var netAccum = 0f
            while (isActive) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.045f)
                lastNs = nowNs

                val frameInput = currentInput.copy(
                    jumpPressed = jumpQueued,
                    fireForwardPressed = fireForwardQueued,
                    fireBackwardPressed = fireBackwardQueued
                )
                jumpQueued = false
                fireForwardQueued = false
                fireBackwardQueued = false

                if (_uiState.value.playMode != PlayMode.SOLO_3_AI) {
                    netAccum += dt
                    if (netAccum >= 0.05f) {
                        netAccum = 0f
                        peerManager.sendPlayerInput(frameInput)
                        if (_uiState.value.isHosting) {
                            peerManager.broadcastHostSnapshots(
                                sim.racers.map { r ->
                                    PeerJsMultiplayerManager.SnapshotRacer(
                                        r.slotIndex, r.trackZ, r.laneX, r.lateralVx,
                                        r.jumpY, r.sizeLevel, r.eliminated, r.boostTimer, r.slowTimer
                                    )
                                }
                            )
                        } else {
                            // Apply authoritative host snapshots softly for remote racers
                            val snaps = peerManager.remoteSnapshots.value
                            if (snaps.isNotEmpty()) {
                                snaps.forEach { s ->
                                    sim.racers.firstOrNull { it.slotIndex == s.slotIndex }?.let { r ->
                                        if (!r.isLocalPlayer) {
                                            r.trackZ = s.trackZ
                                            r.laneX = s.laneX
                                            r.lateralVx = s.lateralVx
                                            r.jumpY = s.jumpY
                                            r.sizeLevel = s.sizeLevel
                                            r.eliminated = s.eliminated
                                            r.boostTimer = s.boostTimer
                                            r.slowTimer = s.slowTimer
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                sim.step(dt, frameInput, peerManager.getRemoteInputs())

                _uiState.update {
                    it.copy(
                        frameTick = it.frameTick + 1L,
                        raceFinished = sim.raceFinished
                    )
                }
                delay(16L)
            }
        }
    }

    fun exitRaceToLobby() {
        raceLoopJob?.cancel()
        raceLoopJob = null
        soundEngine.stopMusic()
        activeSimulation = null
        _uiState.update { it.copy(screen = AppScreen.LOBBY, raceFinished = false) }
    }

    override fun onCleared() {
        super.onCleared()
        raceLoopJob?.cancel()
        soundEngine.stopMusic()
        peerManager.disconnect()
    }
}
