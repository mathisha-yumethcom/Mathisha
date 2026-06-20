package com.example

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class WalkieTalkieViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        WalkieTalkieManager(application.createAttributionContext("microphone"))
    } else {
        WalkieTalkieManager(application)
    }

    val peers = manager.peers
    val isRecording = manager.isRecording
    val currentSpeaker = manager.currentSpeaker
    val amplitude = manager.amplitude
    val localIp = manager.localIp
    val serverPort = manager.serverPort
    val logs = manager.logs

    private val _username = MutableStateFlow(manager.myUsername)
    val username: StateFlow<String> = _username.asStateFlow()

    private val _channel = MutableStateFlow(manager.myChannel)
    val channel: StateFlow<Int> = _channel.asStateFlow()

    fun updateUsername(newName: String) {
        val cleaned = newName.replace("_", "-").take(15)
        _username.value = cleaned
        manager.myUsername = cleaned
    }

    fun changeChannel(newChannel: Int) {
        if (newChannel in 1..8) {
            _channel.value = newChannel
            manager.myChannel = newChannel
        }
    }

    fun startTalking() {
        manager.startTransmitting()
    }

    fun stopTalking() {
        manager.stopTransmitting()
    }

    fun refreshNetwork() {
        manager.forceRefresh()
    }

    override fun onCleared() {
        super.onCleared()
        manager.onDestroy()
    }
}
