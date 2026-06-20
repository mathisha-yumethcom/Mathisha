package com.example

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.math.abs

data class Peer(
    val id: String,
    val name: String,
    val channel: Int,
    val ip: String,
    val port: Int,
    val lastSeen: Long = System.currentTimeMillis()
)

class WalkieTalkieManager(private val context: Context) {
    private val TAG = "VoxLink_MGR"
    private val SERVICE_TYPE = "_voxlink._tcp."

    // Core Settings
    private val myId = UUID.randomUUID().toString().take(4)
    var myUsername = "Member_${myId}"
        set(value) {
            field = value.replace("_", "-").trim().ifEmpty { "Member_${myId}" }
            updateService()
        }
    var myChannel = 1
        set(value) {
            field = value
            updateService()
        }

    // State Flows
    private val _peers = MutableStateFlow<List<Peer>>(emptyList())
    val peers = _peers.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _currentSpeaker = MutableStateFlow<String?>(null)
    val currentSpeaker = _currentSpeaker.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude = _amplitude.asStateFlow()

    private val _localIp = MutableStateFlow("0.0.0.0")
    val localIp = _localIp.asStateFlow()

    private val _serverPort = MutableStateFlow(0)
    val serverPort = _serverPort.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs = _logs.asStateFlow()

    // Networking & Audio Sockets
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + Job())

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    // Tone feedback
    private val toneGenerator = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 85)
    } catch (e: Exception) {
        null
    }

    // Tracks open outgoing connections during speech
    private val outgoingConnections = mutableListOf<Socket>()
    private var recordJob: Job? = null
    private var isTalking = false

    init {
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        _localIp.value = getLocalIpAddress()
        startServer()
        addLog("VoxLink Walkie Talkie initialised")
    }

    private fun addLog(message: String) {
        val current = _logs.value.take(49)
        _logs.value = listOf(message) + current
        Log.d(TAG, message)
    }

    // --- Dynamic Background Service TCP Server ---
    private fun startServer() {
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket(0) // dynamic ephemeral port
                serverSocket = server
                val port = server.localPort
                _serverPort.value = port
                addLog("Local server started on port $port")

                // Update Local IP initially
                _localIp.value = getLocalIpAddress()

                // Start advertising on NSD
                registerNsdService(port)
                discoverNsdPeers()

                // Clean up stale peers loop
                launch {
                    while (true) {
                        delay(12000)
                        val now = System.currentTimeMillis()
                        _peers.value = _peers.value.filter { now - it.lastSeen < 18000 }
                    }
                }

                while (true) {
                    val socket = server.accept()
                    launch(Dispatchers.IO) {
                        handleIncomingAudioStream(socket)
                    }
                }
            } catch (e: Exception) {
                addLog("Server error: ${e.localizedMessage}")
            }
        }
    }

    private fun handleIncomingAudioStream(socket: Socket) {
        var inputStream: InputStream? = null
        var audioTrack: AudioTrack? = null
        try {
            inputStream = socket.getInputStream()
            val buffer = ByteArray(1024)
            var bytesRead = inputStream.read(buffer)
            if (bytesRead <= 0) return

            val firstMessage = String(buffer, 0, bytesRead).trim()
            if (!firstMessage.startsWith("VOX_START:")) {
                socket.close()
                return
            }

            val senderName = firstMessage.substringAfter("VOX_START:")
            _currentSpeaker.value = senderName
            addLog("Receiving incoming speech from $senderName")

            // Play incoming chirp on speaker slightly before playing speech
            playChirp(ToneGenerator.TONE_SUP_PIP)

            val sampleRate = 16000
            val minBufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .build()
                )
                .setBufferSizeInBytes(minBufSize * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack.play()

            val speechBuffer = ByteArray(2048)
            while (true) {
                bytesRead = inputStream.read(speechBuffer)
                if (bytesRead == -1) break

                // Play Audio
                audioTrack.write(speechBuffer, 0, bytesRead)

                // Calculate amplitude for speaker visualizer
                var sum = 0L
                for (i in 0 until bytesRead step 2) {
                    if (i + 1 < bytesRead) {
                        val sample = ((speechBuffer[i + 1].toInt() shl 8) or (speechBuffer[i].toInt() and 0xFF)).toShort()
                        sum += abs(sample.toInt())
                    }
                }
                val avg = if (bytesRead > 0) sum.toFloat() / (bytesRead / 2) else 0f
                _amplitude.value = (avg / 32768f).coerceIn(0f, 1f)
            }

            // Play Over-and-out tone
            playChirp(ToneGenerator.TONE_PROP_PROMPT)

        } catch (e: Exception) {
            addLog("Incoming audio stream interrupted: ${e.localizedMessage}")
        } finally {
            _currentSpeaker.value = null
            _amplitude.value = 0f
            try {
                audioTrack?.stop()
                audioTrack?.release()
            } catch (e: Exception) {}
            try {
                socket.close()
            } catch (e: Exception) {}
        }
    }

    // --- Audio Transmission (PTT - Push To Talk) ---
    @android.annotation.SuppressLint("MissingPermission")
    fun startTransmitting() {
        if (isTalking) return
        isTalking = true
        _isRecording.value = true
        _amplitude.value = 0f

        // Play tactical transmit beep tone
        playChirp(ToneGenerator.TONE_CDMA_CONFIRM)

        recordJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val monoIn = AudioFormat.CHANNEL_IN_MONO
            val format16 = AudioFormat.ENCODING_PCM_16BIT
            val minBufSize = AudioRecord.getMinBufferSize(sampleRate, monoIn, format16)

            val myActivePeers = _peers.value.filter { it.channel == myChannel }
            addLog("Broadcasting to ${myActivePeers.size} peers on Channel $myChannel")

            if (myActivePeers.isEmpty()) {
                addLog("No active peers found on Channel $myChannel")
            }

            // Connect TCP sockets to all peers in parallel
            synchronized(outgoingConnections) {
                outgoingConnections.clear()
                for (peer in myActivePeers) {
                    try {
                        val socket = Socket(peer.ip, peer.port)
                        socket.tcpNoDelay = true
                        outgoingConnections.add(socket)
                        addLog("Connected to peer: ${peer.name} at ${peer.ip}:${peer.port}")
                    } catch (e: Exception) {
                        addLog("Failed to connect to ${peer.name}: ${e.localizedMessage}")
                    }
                }
            }

            // Send Header "VOX_START:[MyUsername]"
            synchronized(outgoingConnections) {
                val header = "VOX_START:$myUsername"
                for (socket in outgoingConnections) {
                    try {
                        val os = socket.getOutputStream()
                        os.write(header.toByteArray())
                        os.flush()
                    } catch (e: Exception) {
                        addLog("Error transmitting header to peer: ${e.localizedMessage}")
                    }
                }
            }

            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    monoIn,
                    format16,
                    minBufSize * 2
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    addLog("AudioRecord initialisation failed - check microphone permission!")
                    _isRecording.value = false
                    isTalking = false
                    return@launch
                }

                recorder.startRecording()
                val recordingBuffer = ByteArray(1024)

                while (isTalking) {
                    val readBytes = recorder.read(recordingBuffer, 0, recordingBuffer.size)
                    if (readBytes > 0) {
                        // Forward to all sockets
                        synchronized(outgoingConnections) {
                            val failedSockets = mutableListOf<Socket>()
                            for (socket in outgoingConnections) {
                                try {
                                    val os = socket.getOutputStream()
                                    os.write(recordingBuffer, 0, readBytes)
                                    os.flush()
                                } catch (e: Exception) {
                                    failedSockets.add(socket)
                                }
                            }
                            outgoingConnections.removeAll(failedSockets)
                            for (s in failedSockets) {
                                try { s.close() } catch (e: Exception) {}
                            }
                        }

                        // Calculate Mic amplitude to feed visualizer
                        var sum = 0L
                        for (i in 0 until readBytes step 2) {
                            if (i + 1 < readBytes) {
                                val sample = ((recordingBuffer[i + 1].toInt() shl 8) or (recordingBuffer[i].toInt() and 0xFF)).toShort()
                                sum += abs(sample.toInt())
                            }
                        }
                        val avg = if (readBytes > 0) sum.toFloat() / (readBytes / 2) else 0f
                        _amplitude.value = (avg / 32768f).coerceIn(0f, 1f)
                    }
                }
            } catch (e: Exception) {
                addLog("Recording error: ${e.localizedMessage}")
            } finally {
                try {
                    recorder?.stop()
                    recorder?.release()
                } catch (e: Exception) {}

                synchronized(outgoingConnections) {
                    for (socket in outgoingConnections) {
                        try {
                            socket.close()
                        } catch (e: Exception) {}
                    }
                    outgoingConnections.clear()
                }
                _isRecording.value = false
                _amplitude.value = 0f
                addLog("Speech transmission ended")
            }
        }
    }

    fun stopTransmitting() {
        isTalking = false
        _isRecording.value = false
        recordJob?.cancel()
    }

    fun forceRefresh() {
        _localIp.value = getLocalIpAddress()
        addLog("Refreshed network status. IP: ${_localIp.value}")
        // Re-discover peers
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (e: Exception) {}
        discoverNsdPeers()
    }

    // --- Dynamic Pitch/Chirp feedback synth ---
    private fun playChirp(toneType: Int) {
        try {
            toneGenerator?.startTone(toneType, 160)
        } catch (e: Exception) {
            Log.e(TAG, "Tone generation failed", e)
        }
    }

    // --- NSD Service Registration ---
    private fun registerNsdService(port: Int) {
        val serviceName = "VL_${myChannel}_${myUsername}_$myId"
        val serviceInfo = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
            this.port = port
        }

        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(NsdServiceInfo: NsdServiceInfo) {
                addLog("NSD Service online as [${NsdServiceInfo.serviceName}]")
            }

            override fun onRegistrationFailed(NsdServiceInfo: NsdServiceInfo, errorCode: Int) {
                addLog("NSD registration failed with error: $errorCode")
            }

            override fun onServiceUnregistered(NsdServiceInfo: NsdServiceInfo) {
                addLog("NSD Service successfully unregistered")
            }

            override fun onUnregistrationFailed(NsdServiceInfo: NsdServiceInfo, errorCode: Int) {
                addLog("NSD unregistration failed with error: $errorCode")
            }
        }

        try {
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        } catch (e: Exception) {
            addLog("Error starting NSD Service: ${e.localizedMessage}")
        }
    }

    private fun updateService() {
        // Unregister and re-register to update our advertised name or channel
        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (e: Exception) {}

        val port = _serverPort.value
        if (port > 0) {
            registerNsdService(port)
        }
    }

    // --- NSD Peer Discovery ---
    private fun discoverNsdPeers() {
        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                addLog("NSD Discovery starting failed: $errorCode")
                try {
                    nsdManager?.stopServiceDiscovery(this)
                } catch (e: Exception) {}
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                addLog("NSD Discovery stopping failed: $errorCode")
            }

            override fun onDiscoveryStarted(serviceType: String) {
                addLog("Scanning for offline VoxLink Walkie Talkies...")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                addLog("Offline peer scan paused")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                addLog("Found network service: ${serviceInfo.serviceName}")
                // Skip our own service
                if (serviceInfo.serviceName.contains("_$myId")) {
                    return
                }

                // Resolve service IP & Port
                nsdManager?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(resolvedInfo: NsdServiceInfo, errorCode: Int) {
                        addLog("Failed to resolve details for ${resolvedInfo.serviceName}: error $errorCode")
                    }

                    override fun onServiceResolved(resolvedInfo: NsdServiceInfo) {
                        val host = resolvedInfo.host
                        val ip = host?.hostAddress ?: return

                        val sName = resolvedInfo.serviceName
                        val parts = sName.split("_")
                        if (parts.size >= 4 && parts[0] == "VL") {
                            val activeChannel = parts[1].toIntOrNull() ?: 1
                            val userName = parts[2]
                            val uid = parts[3]

                            val newPeer = Peer(
                                id = uid,
                                name = userName,
                                channel = activeChannel,
                                ip = ip,
                                port = resolvedInfo.port,
                                lastSeen = System.currentTimeMillis()
                            )

                            // Add or update peer
                            _peers.value = _peers.value.filter { it.id != uid } + newPeer
                            addLog("Active peer linked: $userName on Channel $activeChannel at $ip:${resolvedInfo.port}")
                        }
                    }
                })
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                addLog("Service lost: ${serviceInfo.serviceName}")
                val sName = serviceInfo.serviceName
                val parts = sName.split("_")
                if (parts.size >= 4 && parts[0] == "VL") {
                    val uid = parts[3]
                    _peers.value = _peers.value.filter { it.id != uid }
                }
            }
        }

        try {
            nsdManager?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            addLog("Error initiating discovery: ${e.localizedMessage}")
        }
    }

    // --- Clean Up Resources ---
    fun onDestroy() {
        stopTransmitting()
        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (e: Exception) {}
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (e: Exception) {}
        try {
            serverSocket?.close()
        } catch (e: Exception) {}
        serverJob?.cancel()
        try {
            toneGenerator?.release()
        } catch (e: Exception) {}
    }

    private fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address is Inet4Address) {
                        val ip = address.hostAddress ?: ""
                        if (ip.isNotEmpty()) return ip
                    }
                }
            }
        } catch (ex: Exception) {
            Log.e(TAG, "IP extraction error: ${ex.localizedMessage}")
        }
        return "Not Connected"
    }
}
