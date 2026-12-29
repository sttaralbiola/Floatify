package com.example.overlay

import com.example.data.ActiveFloatingSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OverlayStateHolder {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _activeSessions = MutableStateFlow<List<ActiveFloatingSession>>(emptyList())
    val activeSessions: StateFlow<List<ActiveFloatingSession>> = _activeSessions.asStateFlow()

    private val _isScreenOff = MutableStateFlow(false)
    val isScreenOff: StateFlow<Boolean> = _isScreenOff.asStateFlow()

    private val _isWakeLockHeld = MutableStateFlow(false)
    val isWakeLockHeld: StateFlow<Boolean> = _isWakeLockHeld.asStateFlow()

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            _activeSessions.value = emptyList()
            _isWakeLockHeld.value = false
        }
    }

    fun updateSessions(sessions: List<ActiveFloatingSession>) {
        _activeSessions.value = sessions
    }

    fun setScreenOff(off: Boolean) {
        _isScreenOff.value = off
    }

    fun setWakeLockHeld(held: Boolean) {
        _isWakeLockHeld.value = held
    }
}
