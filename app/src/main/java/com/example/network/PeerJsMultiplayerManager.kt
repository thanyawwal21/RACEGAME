package com.example.network

import android.content.Context
import android.util.Log
import com.example.model.CarModel
import com.example.model.LobbyParticipant
import com.example.model.PeerStatus
import com.example.model.PlayerInputState
import com.example.model.TimeOfDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Real PeerJS-compatible WebSocket signaling (0.peerjs.com) + native WebRTC DataChannel
 * P2P multiplayer manager supporting 2, 3, and 4 paired players.
 */
class PeerJsMultiplayerManager(context: Context) {

    data class StartRaceSignal(
        val lap1Seed: Long,
        val lap2Seed: Long,
        val timeOfDay: TimeOfDay,
        val participants: List<LobbyParticipant>,
        val localSlotIndex: Int
    )

    data class SnapshotRacer(
        val slotIndex: Int,
        val trackZ: Float,
        val laneX: Float,
        val lateralVx: Float,
        val jumpY: Float,
        val sizeLevel: Int,
        val eliminated: Boolean,
        val boostTimer: Float,
        val slowTimer: Float
    )

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _peerStatus = MutableStateFlow<PeerStatus>(PeerStatus.Idle)
    val peerStatus = _peerStatus.asStateFlow()

    private val _lobbyParticipants = MutableStateFlow<List<LobbyParticipant>>(emptyList())
    val lobbyParticipants = _lobbyParticipants.asStateFlow()

    private val _startRaceSignal = MutableSharedFlow<StartRaceSignal>(extraBufferCapacity = 4)
    val startRaceSignal = _startRaceSignal.asSharedFlow()

    private val _remoteInputs = ConcurrentHashMap<Int, PlayerInputState>()
    private val _remoteSnapshots = MutableStateFlow<List<SnapshotRacer>>(emptyList())
    val remoteSnapshots = _remoteSnapshots.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null

    private var myPeerId: String = ""
    private var isHost: Boolean = false
    private var targetHostId: String = ""
    private var localName: String = "Player"
    private var localCar: CarModel = CarModel.GOLDEN_JUMPER
    private var maxHumanSlots: Int = 2
    var localSlotIndex: Int = 0
        private set

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val dataChannels = ConcurrentHashMap<String, DataChannel>()
    private val peerSlots = ConcurrentHashMap<String, Int>()
    private val connectionIds = ConcurrentHashMap<String, String>()

    private fun ensureFactory() {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    fun startHosting(playerName: String, carModel: CarModel, humanSlots: Int) {
        disconnect()
        ensureFactory()
        isHost = true
        localName = playerName
        localCar = carModel
        maxHumanSlots = humanSlots
        localSlotIndex = 0
        myPeerId = "WRTD-${Random.nextInt(1000, 9999)}"
        _lobbyParticipants.value = listOf(
            LobbyParticipant(0, playerName, carModel, isHuman = true, peerId = myPeerId)
        )
        connectSignaling()
    }

    fun joinHost(hostId: String, playerName: String, carModel: CarModel) {
        val cleanHost = hostId.trim().uppercase()
        if (cleanHost.isEmpty()) {
            _peerStatus.value = PeerStatus.Error("أدخل رمز غرفة المضيف أولاً")
            return
        }
        disconnect()
        ensureFactory()
        isHost = false
        targetHostId = cleanHost
        localName = playerName
        localCar = carModel
        myPeerId = "WRTD-G${Random.nextInt(1000, 9999)}"
        connectSignaling()
    }

    fun updateLocalLobbySelection(playerName: String, carModel: CarModel) {
        localName = playerName
        localCar = carModel
        if (isHost) {
            val updated = _lobbyParticipants.value.map {
                if (it.slotIndex == 0) it.copy(name = playerName, carModel = carModel) else it
            }
            _lobbyParticipants.value = updated
            broadcastLobby()
        } else {
            val json = JSONObject()
                .put("k", "update_me")
                .put("name", playerName)
                .put("car", carModel.id)
                .toString()
            sendToAllPeers(json)
        }
    }

    fun broadcastStartRace(lap1Seed: Long, lap2Seed: Long, timeOfDay: TimeOfDay, fullRoster: List<LobbyParticipant>) {
        if (!isHost) return
        val arr = JSONArray()
        fullRoster.forEach { p ->
            arr.put(
                JSONObject()
                    .put("slot", p.slotIndex)
                    .put("name", p.name)
                    .put("car", p.carModel.id)
                    .put("human", p.isHuman)
                    .put("peerId", p.peerId ?: "")
            )
        }
        val msg = JSONObject()
            .put("k", "start")
            .put("s1", lap1Seed)
            .put("s2", lap2Seed)
            .put("tod", timeOfDay.name)
            .put("roster", arr)
            .toString()
        sendToAllPeers(msg)
    }

    fun sendPlayerInput(input: PlayerInputState) {
        val msg = JSONObject()
            .put("k", "inp")
            .put("slot", localSlotIndex)
            .put("l", input.steerLeft)
            .put("r", input.steerRight)
            .put("j", input.jumpPressed)
            .put("ff", input.fireForwardPressed)
            .put("fb", input.fireBackwardPressed)
            .toString()
        sendToAllPeers(msg)
    }

    fun broadcastHostSnapshots(racers: List<SnapshotRacer>) {
        if (!isHost || dataChannels.isEmpty()) return
        val arr = JSONArray()
        racers.forEach { s ->
            arr.put(
                JSONObject()
                    .put("s", s.slotIndex)
                    .put("z", s.trackZ.toDouble())
                    .put("x", s.laneX.toDouble())
                    .put("vx", s.lateralVx.toDouble())
                    .put("jy", s.jumpY.toDouble())
                    .put("sz", s.sizeLevel)
                    .put("el", s.eliminated)
                    .put("bt", s.boostTimer.toDouble())
                    .put("st", s.slowTimer.toDouble())
            )
        }
        sendToAllPeers(JSONObject().put("k", "snap").put("r", arr).toString())
    }

    fun getRemoteInputs(): Map<Int, PlayerInputState> = _remoteInputs

    private fun connectSignaling() {
        _peerStatus.value = PeerStatus.ConnectingSignaling
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val url = "wss://0.peerjs.com/peerjs?key=peerjs&id=$myPeerId&token=$token&version=1.5.4"
        val req = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                startHeartbeat()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleSignalingMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _peerStatus.value = PeerStatus.Error("تعذر الاتصال بخادم PeerJS: ${t.localizedMessage ?: "تحقق من الإنترنت"}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
            }
        })
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(18_000)
                webSocket?.send("{\"type\":\"HEARTBEAT\"}")
            }
        }
    }

    private fun handleSignalingMessage(raw: String) {
        try {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "OPEN" -> {
                    if (isHost) {
                        _peerStatus.value = PeerStatus.Hosting(myPeerId, dataChannels.size)
                    } else {
                        initiateOfferTo(targetHostId)
                    }
                }
                "OFFER" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val connId = payload.optString("connectionId", "dc_$src")
                    connectionIds[src] = connId
                    val sdpStr = payload.optJSONObject("sdp")?.optString("sdp") ?: return
                    handleRemoteOffer(src, connId, sdpStr)
                }
                "ANSWER" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val sdpStr = payload.optJSONObject("sdp")?.optString("sdp") ?: return
                    peerConnections[src]?.setRemoteDescription(
                        SimpleSdpObserver(),
                        SessionDescription(SessionDescription.Type.ANSWER, sdpStr)
                    )
                }
                "CANDIDATE" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val cand = payload.optJSONObject("candidate") ?: return
                    val ice = IceCandidate(
                        cand.optString("sdpMid"),
                        cand.optInt("sdpMLineIndex"),
                        cand.optString("candidate")
                    )
                    peerConnections[src]?.addIceCandidate(ice)
                }
                "ID-TAKEN" -> {
                    _peerStatus.value = PeerStatus.Error("معرف الغرفة مستخدم، أعد المحاولة")
                }
                "ERROR" -> {
                    val msg = json.optJSONObject("payload")?.optString("msg") ?: "خطأ في الاتصال بالند"
                    _peerStatus.value = PeerStatus.Error(msg)
                }
            }
        } catch (e: Exception) {
            Log.e("PeerJS", "Signaling parse error", e)
        }
    }

    private fun createPeerConnection(remotePeerId: String, connId: String): PeerConnection? {
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers)
        val pc = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                val frame = JSONObject()
                    .put("type", "CANDIDATE")
                    .put("dst", remotePeerId)
                    .put("src", myPeerId)
                    .put(
                        "payload",
                        JSONObject()
                            .put("type", "data")
                            .put("connectionId", connId)
                            .put(
                                "candidate",
                                JSONObject()
                                    .put("candidate", candidate.sdp)
                                    .put("sdpMid", candidate.sdpMid)
                                    .put("sdpMLineIndex", candidate.sdpMLineIndex)
                            )
                    )
                webSocket?.send(frame.toString())
            }

            override fun onDataChannel(dc: DataChannel) {
                attachDataChannel(remotePeerId, dc)
            }

            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
        }) ?: return null
        peerConnections[remotePeerId] = pc
        return pc
    }

    private fun initiateOfferTo(remotePeerId: String) {
        val connId = "dc_${UUID.randomUUID().toString().take(8)}"
        connectionIds[remotePeerId] = connId
        val pc = createPeerConnection(remotePeerId, connId) ?: return
        val dcInit = DataChannel.Init().apply {
            ordered = true
            id = -1
        }
        val dc = pc.createDataChannel(connId, dcInit)
        attachDataChannel(remotePeerId, dc)

        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription) {
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                val frame = JSONObject()
                    .put("type", "OFFER")
                    .put("dst", remotePeerId)
                    .put("src", myPeerId)
                    .put(
                        "payload",
                        JSONObject()
                            .put("type", "data")
                            .put("connectionId", connId)
                            .put("label", connId)
                            .put("serialization", "json")
                            .put("reliable", true)
                            .put(
                                "sdp",
                                JSONObject()
                                    .put("type", "offer")
                                    .put("sdp", desc.description)
                            )
                    )
                webSocket?.send(frame.toString())
            }
        }, MediaConstraints())
    }

    private fun handleRemoteOffer(remotePeerId: String, connId: String, remoteSdp: String) {
        val pc = createPeerConnection(remotePeerId, connId) ?: return
        pc.setRemoteDescription(
            SimpleSdpObserver(),
            SessionDescription(SessionDescription.Type.OFFER, remoteSdp)
        )
        pc.createAnswer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription) {
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                val frame = JSONObject()
                    .put("type", "ANSWER")
                    .put("dst", remotePeerId)
                    .put("src", myPeerId)
                    .put(
                        "payload",
                        JSONObject()
                            .put("type", "data")
                            .put("connectionId", connId)
                            .put(
                                "sdp",
                                JSONObject()
                                    .put("type", "answer")
                                    .put("sdp", desc.description)
                            )
                    )
                webSocket?.send(frame.toString())
            }
        }, MediaConstraints())
    }

    private fun attachDataChannel(remotePeerId: String, dc: DataChannel) {
        dataChannels[remotePeerId] = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                if (dc.state() == DataChannel.State.OPEN) {
                    if (isHost) {
                        _peerStatus.value = PeerStatus.Hosting(myPeerId, dataChannels.size)
                    } else {
                        _peerStatus.value = PeerStatus.ConnectedToHost(targetHostId)
                        val joinJson = JSONObject()
                            .put("k", "join")
                            .put("name", localName)
                            .put("car", localCar.id)
                            .toString()
                        sendToPeer(remotePeerId, joinJson)
                    }
                } else if (dc.state() == DataChannel.State.CLOSED) {
                    dataChannels.remove(remotePeerId)
                    if (isHost) {
                        _peerStatus.value = PeerStatus.Hosting(myPeerId, dataChannels.size)
                    }
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                val text = String(bytes, Charsets.UTF_8)
                handleDataMessage(remotePeerId, text)
            }
        })
    }

    private fun handleDataMessage(remotePeerId: String, text: String) {
        try {
            val json = JSONObject(text)
            when (json.optString("k")) {
                "join" -> if (isHost) {
                    val name = json.optString("name", "Guest")
                    val carId = json.optString("car", "blue")
                    val car = CarModel.entries.firstOrNull { it.id == carId } ?: CarModel.HOPPER_07
                    val current = _lobbyParticipants.value.toMutableList()
                    if (current.size < maxHumanSlots && current.none { it.peerId == remotePeerId }) {
                        val slot = current.size
                        peerSlots[remotePeerId] = slot
                        current.add(LobbyParticipant(slot, name, car, isHuman = true, peerId = remotePeerId))
                        _lobbyParticipants.value = current
                        broadcastLobby()
                    }
                }
                "update_me" -> if (isHost) {
                    val slot = peerSlots[remotePeerId] ?: return
                    val name = json.optString("name", "Guest")
                    val car = CarModel.entries.firstOrNull { it.id == json.optString("car") } ?: CarModel.HOPPER_07
                    _lobbyParticipants.value = _lobbyParticipants.value.map {
                        if (it.slotIndex == slot) it.copy(name = name, carModel = car) else it
                    }
                    broadcastLobby()
                }
                "lobby" -> if (!isHost) {
                    val arr = json.optJSONArray("list") ?: return
                    val list = mutableListOf<LobbyParticipant>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val pId = o.optString("peerId")
                        val slot = o.optInt("slot")
                        if (pId == myPeerId) localSlotIndex = slot
                        val car = CarModel.entries.firstOrNull { it.id == o.optString("car") } ?: CarModel.GOLDEN_JUMPER
                        list.add(LobbyParticipant(slot, o.optString("name"), car, o.optBoolean("human"), pId))
                    }
                    _lobbyParticipants.value = list
                }
                "start" -> if (!isHost) {
                    val s1 = json.optLong("s1")
                    val s2 = json.optLong("s2")
                    val tod = TimeOfDay.valueOf(json.optString("tod", "DAY"))
                    val arr = json.optJSONArray("roster") ?: return
                    val roster = mutableListOf<LobbyParticipant>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val pId = o.optString("peerId")
                        val slot = o.optInt("slot")
                        if (pId == myPeerId) localSlotIndex = slot
                        val car = CarModel.entries.firstOrNull { it.id == o.optString("car") } ?: CarModel.GOLDEN_JUMPER
                        roster.add(LobbyParticipant(slot, o.optString("name"), car, o.optBoolean("human"), pId.ifEmpty { null }))
                    }
                    _startRaceSignal.tryEmit(StartRaceSignal(s1, s2, tod, roster, localSlotIndex))
                }
                "inp" -> {
                    val slot = json.optInt("slot")
                    _remoteInputs[slot] = PlayerInputState(
                        steerLeft = json.optBoolean("l"),
                        steerRight = json.optBoolean("r"),
                        jumpPressed = json.optBoolean("j"),
                        fireForwardPressed = json.optBoolean("ff"),
                        fireBackwardPressed = json.optBoolean("fb")
                    )
                }
                "snap" -> if (!isHost) {
                    val arr = json.optJSONArray("r") ?: return
                    val list = mutableListOf<SnapshotRacer>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        list.add(
                            SnapshotRacer(
                                slotIndex = o.optInt("s"),
                                trackZ = o.optDouble("z").toFloat(),
                                laneX = o.optDouble("x").toFloat(),
                                lateralVx = o.optDouble("vx").toFloat(),
                                jumpY = o.optDouble("jy").toFloat(),
                                sizeLevel = o.optInt("sz"),
                                eliminated = o.optBoolean("el"),
                                boostTimer = o.optDouble("bt").toFloat(),
                                slowTimer = o.optDouble("st").toFloat()
                            )
                        )
                    }
                    _remoteSnapshots.value = list
                }
            }
        } catch (e: Exception) {
            Log.e("PeerJS", "Data message parse error", e)
        }
    }

    private fun broadcastLobby() {
        val arr = JSONArray()
        _lobbyParticipants.value.forEach { p ->
            arr.put(
                JSONObject()
                    .put("slot", p.slotIndex)
                    .put("name", p.name)
                    .put("car", p.carModel.id)
                    .put("human", p.isHuman)
                    .put("peerId", p.peerId ?: "")
            )
        }
        sendToAllPeers(JSONObject().put("k", "lobby").put("list", arr).toString())
    }

    private fun sendToPeer(peerId: String, msg: String) {
        val dc = dataChannels[peerId] ?: return
        if (dc.state() == DataChannel.State.OPEN) {
            dc.send(DataChannel.Buffer(ByteBuffer.wrap(msg.toByteArray(Charsets.UTF_8)), false))
        }
    }

    private fun sendToAllPeers(msg: String) {
        dataChannels.keys.forEach { sendToPeer(it, msg) }
    }

    fun disconnect() {
        heartbeatJob?.cancel()
        webSocket?.close(1000, "closed")
        webSocket = null
        dataChannels.values.forEach { runCatching { it.close() } }
        dataChannels.clear()
        peerConnections.values.forEach { runCatching { it.close() } }
        peerConnections.clear()
        peerSlots.clear()
        connectionIds.clear()
        _remoteInputs.clear()
        _peerStatus.value = PeerStatus.Idle
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
