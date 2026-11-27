package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.example.model.PlaybackState
import com.example.model.RecordingItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AudioPlayerManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun togglePlay(item: RecordingItem) {
        val current = _playbackState.value
        if (current.activeRecordingId == item.id) {
            val player = mediaPlayer ?: return
            if (player.isPlaying) {
                player.pause()
                _playbackState.value = current.copy(isPlaying = false)
                progressJob?.cancel()
            } else {
                player.start()
                _playbackState.value = current.copy(isPlaying = true)
                startProgressLoop()
            }
            return
        }
        startNewPlayback(item)
    }

    private fun startNewPlayback(item: RecordingItem) {
        stop()
        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, item.uri)
                prepare()
                setOnCompletionListener {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        positionMs = 0L
                    )
                    progressJob?.cancel()
                }
                start()
            }
            mediaPlayer = player
            _playbackState.value = PlaybackState(
                activeRecordingId = item.id,
                activeTitle = item.displayName,
                activeFormat = item.format,
                isPlaying = true,
                positionMs = 0L,
                durationMs = player.duration.toLong().coerceAtLeast(item.durationMs)
            )
            startProgressLoop()
        }.onFailure {
            stop()
        }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _playbackState.value.durationMs.coerceAtLeast(0L))
        runCatching {
            player.seekTo(clamped.toInt())
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _playbackState.value = PlaybackState()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer
                if (player != null && player.isPlaying) {
                    _playbackState.value = _playbackState.value.copy(
                        positionMs = player.currentPosition.toLong(),
                        durationMs = player.duration.toLong().coerceAtLeast(_playbackState.value.durationMs)
                    )
                }
                delay(100L)
            }
        }
    }
}
