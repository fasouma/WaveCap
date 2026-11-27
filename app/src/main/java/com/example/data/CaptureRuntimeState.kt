package com.example.data

import com.example.model.CaptureState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object CaptureRuntimeState {
    private val _captureState = MutableStateFlow<CaptureState>(CaptureState.Idle)
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()

    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    private val _isProjectionArmed = MutableStateFlow(false)
    val isProjectionArmed: StateFlow<Boolean> = _isProjectionArmed.asStateFlow()

    private val _savedRefreshTrigger = MutableStateFlow(0)
    val savedRefreshTrigger: StateFlow<Int> = _savedRefreshTrigger.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun updateCaptureState(state: CaptureState) {
        _captureState.value = state
    }

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun setProjectionArmed(armed: Boolean) {
        _isProjectionArmed.value = armed
    }

    fun notifyRecordingSaved(displayPath: String) {
        _savedRefreshTrigger.value = _savedRefreshTrigger.value + 1
        _events.tryEmit("Saved to $displayPath")
    }

    fun notifyRecordingListChanged(message: String) {
        _savedRefreshTrigger.value = _savedRefreshTrigger.value + 1
        _events.tryEmit(message)
    }

    fun emitEvent(message: String) {
        _events.tryEmit(message)
    }
}
