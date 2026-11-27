package com.example.ui

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioTrimmer
import com.example.audio.ExternalMicManager
import com.example.data.CaptureRuntimeState
import com.example.data.MediaStoreRecordingRepository
import com.example.data.SettingsRepository
import com.example.model.AudioFormatOption
import com.example.model.AudioSourceOption
import com.example.model.BitrateOption
import com.example.model.CaptureState
import com.example.model.ExternalMicDevice
import com.example.model.PlaybackState
import com.example.model.RecorderSettings
import com.example.model.RecordingItem
import com.example.model.SampleRateOption
import com.example.model.ThemeMode
import com.example.player.AudioPlayerManager
import com.example.service.AudioCaptureService
import com.example.service.OverlayControlService
import com.example.util.RootPrivilegeManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class DateRecordingGroup(
    val dateKey: String,
    val dateLabel: String,
    val items: List<RecordingItem>
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val recordingRepository = MediaStoreRecordingRepository(application)
    private val playerManager = AudioPlayerManager(application)

    val settings: StateFlow<RecorderSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RecorderSettings()
    )

    val captureState: StateFlow<CaptureState> = CaptureRuntimeState.captureState
    val isOverlayRunning: StateFlow<Boolean> = CaptureRuntimeState.isOverlayRunning
    val isProjectionArmed: StateFlow<Boolean> = CaptureRuntimeState.isProjectionArmed
    val connectedExternalMics: StateFlow<List<ExternalMicDevice>> =
        ExternalMicManager.observeExternalMics(application)
    val playbackState: StateFlow<PlaybackState> = playerManager.playbackState
    val events = CaptureRuntimeState.events

    private val _isProjectMediaAllowedBySystem = MutableStateFlow(
        RootPrivilegeManager.isProjectMediaAppOpAllowed(application)
    )
    val isProjectMediaAllowedBySystem: StateFlow<Boolean> = _isProjectMediaAllowedBySystem.asStateFlow()

    private val _isGrantingRoot = MutableStateFlow(false)
    val isGrantingRoot: StateFlow<Boolean> = _isGrantingRoot.asStateFlow()

    private val _isSavingTrim = MutableStateFlow(false)
    val isSavingTrim: StateFlow<Boolean> = _isSavingTrim.asStateFlow()

    private val _recordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    private val _isLoadingRecordings = MutableStateFlow(true)
    val isLoadingRecordings: StateFlow<Boolean> = _isLoadingRecordings.asStateFlow()

    private val _selectedFormatFilter = MutableStateFlow<AudioFormatOption?>(null)
    val selectedFormatFilter: StateFlow<AudioFormatOption?> = _selectedFormatFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val groupedRecordings: StateFlow<List<DateRecordingGroup>> = combine(
        _recordings,
        _selectedFormatFilter,
        _searchQuery
    ) { items, formatFilter, query ->
        val filtered = items.filter { item ->
            val matchesFormat = formatFilter == null || item.format == formatFilter
            val matchesQuery = query.isBlank() ||
                item.displayName.contains(query.trim(), ignoreCase = true) ||
                item.dateGroupLabel.contains(query.trim(), ignoreCase = true)
            matchesFormat && matchesQuery
        }
        filtered.groupBy { it.dateGroupKey }
            .map { (key, groupItems) ->
                DateRecordingGroup(
                    dateKey = key,
                    dateLabel = groupItems.first().dateGroupLabel,
                    items = groupItems
                )
            }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val totalCount: StateFlow<Int> = _recordings.combine(_selectedFormatFilter) { items, _ ->
        items.size
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    val totalSizeBytes: StateFlow<Long> = _recordings.combine(_selectedFormatFilter) { items, _ ->
        items.sumOf { it.sizeBytes }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0L)

    val latestRecording: StateFlow<RecordingItem?> = _recordings.combine(_selectedFormatFilter) { items, _ ->
        items.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    init {
        refreshRecordings()
        refreshPrivilegeStatus()
        viewModelScope.launch {
            CaptureRuntimeState.savedRefreshTrigger.collect {
                refreshRecordings()
            }
        }
    }

    fun refreshPrivilegeStatus() {
        _isProjectMediaAllowedBySystem.value =
            RootPrivilegeManager.isProjectMediaAppOpAllowed(getApplication())
    }

    fun grantRootPermanentAccess() {
        if (_isGrantingRoot.value) return
        viewModelScope.launch {
            _isGrantingRoot.value = true
            val result = RootPrivilegeManager.grantPermanentCaptureViaRoot(getApplication())
            _isProjectMediaAllowedBySystem.value = result.projectMediaAllowed
            _isGrantingRoot.value = false
            CaptureRuntimeState.emitEvent(result.message)
        }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            _isLoadingRecordings.value = true
            _recordings.value = recordingRepository.loadRecordings()
            _isLoadingRecordings.value = false
        }
    }

    fun buildPreviewPath(organizeByDate: Boolean): String {
        return recordingRepository.buildTargetFolderDisplay(organizeByDate)
    }

    fun setAudioSource(source: AudioSourceOption) {
        viewModelScope.launch { settingsRepository.setAudioSource(source) }
    }

    fun setPreferredExternalMic(deviceId: Int?) {
        viewModelScope.launch { settingsRepository.setPreferredExternalMicId(deviceId) }
    }

    fun setFormat(format: AudioFormatOption) {
        viewModelScope.launch { settingsRepository.setFormat(format) }
    }

    fun setBitrate(bitrate: BitrateOption) {
        viewModelScope.launch { settingsRepository.setBitrate(bitrate) }
    }

    fun setSampleRate(sampleRate: SampleRateOption) {
        viewModelScope.launch { settingsRepository.setSampleRate(sampleRate) }
    }

    fun setOrganizeByDate(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setOrganizeByDate(enabled) }
    }

    fun setKeepSessionAlive(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepSessionAlive(enabled)
            if (!enabled && isProjectionArmed.value && captureState.value !is CaptureState.Capturing) {
                AudioCaptureService.releaseSession(getApplication())
            }
        }
    }

    fun releaseArmedSession() {
        AudioCaptureService.releaseSession(getApplication())
        CaptureRuntimeState.emitEvent("Instant capture session disconnected")
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun cycleThemeMode() {
        val next = when (settings.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    fun setOverlayEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            if (enabled && !Settings.canDrawOverlays(app)) {
                settingsRepository.setOverlayEnabled(false)
                return@launch
            }
            settingsRepository.setOverlayEnabled(enabled)
            if (enabled) {
                OverlayControlService.start(app)
            } else {
                OverlayControlService.stop(app)
            }
        }
    }

    fun syncOverlayIfPermitted() {
        val app = getApplication<Application>()
        if (settings.value.overlayEnabled && Settings.canDrawOverlays(app) && !isOverlayRunning.value) {
            OverlayControlService.start(app)
        }
    }

    fun stopCapture() {
        AudioCaptureService.stopCapture(getApplication())
    }

    fun clearError() {
        if (captureState.value is CaptureState.Error) {
            CaptureRuntimeState.updateCaptureState(CaptureState.Idle)
        }
    }

    fun setFormatFilter(format: AudioFormatOption?) {
        _selectedFormatFilter.value = format
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun togglePlay(item: RecordingItem) {
        playerManager.togglePlay(item)
    }

    fun seekPlayback(positionMs: Long) {
        playerManager.seekTo(positionMs)
    }

    fun stopPlayback() {
        playerManager.stop()
    }

    fun trimRecording(
        item: RecordingItem,
        startMs: Long,
        endMs: Long,
        overwriteOriginal: Boolean,
        onComplete: () -> Unit
    ) {
        if (_isSavingTrim.value) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _isSavingTrim.value = true
            if (playbackState.value.activeRecordingId == item.id) {
                playerManager.stop()
            }
            val newDurationMs = (endMs - startMs).coerceAtLeast(100L)
            val trimResult = AudioTrimmer.trimAudioToTempFile(
                context = app,
                sourceUri = item.uri,
                format = item.format,
                startMs = startMs,
                endMs = endMs,
                cacheDir = app.cacheDir
            )
            trimResult.onSuccess { tempFile ->
                val saveRes = recordingRepository.saveTrimmedRecording(
                    original = item,
                    trimmedTempFile = tempFile,
                    newDurationMs = newDurationMs,
                    overwriteOriginal = overwriteOriginal,
                    organizeByDate = settings.value.organizeByDate
                )
                runCatching { tempFile.delete() }
                saveRes.onSuccess { savedPath ->
                    CaptureRuntimeState.notifyRecordingListChanged("Trimmed audio saved to $savedPath")
                }.onFailure { err ->
                    CaptureRuntimeState.emitEvent(err.message ?: "Failed to save trimmed file")
                }
            }.onFailure { err ->
                CaptureRuntimeState.emitEvent(err.message ?: "Failed to trim audio file")
            }
            _isSavingTrim.value = false
            onComplete()
        }
    }

    fun renameRecording(item: RecordingItem, newBaseName: String) {
        viewModelScope.launch {
            val ok = recordingRepository.renameRecording(item, newBaseName)
            if (ok) {
                CaptureRuntimeState.emitEvent("Recording renamed")
                refreshRecordings()
            } else {
                CaptureRuntimeState.emitEvent("Could not rename recording")
            }
        }
    }

    fun deleteRecording(item: RecordingItem) {
        viewModelScope.launch {
            if (playbackState.value.activeRecordingId == item.id) {
                playerManager.stop()
            }
            val ok = recordingRepository.deleteRecording(item)
            if (ok) {
                CaptureRuntimeState.emitEvent("Recording deleted")
                refreshRecordings()
            } else {
                CaptureRuntimeState.emitEvent("Could not delete recording")
            }
        }
    }

    override fun onCleared() {
        playerManager.stop()
        super.onCleared()
    }
}
