package com.example.model

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class AudioSourceOption(
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val requiresMediaProjection: Boolean,
    val usesMicrophone: Boolean,
    val prefersExternalMic: Boolean = false
) {
    SYSTEM_ONLY(
        displayName = "Internal System Audio Only",
        shortLabel = "System Audio",
        description = "Captures playback directly from apps & media — microphone stays off.",
        requiresMediaProjection = true,
        usesMicrophone = false
    ),
    MICROPHONE(
        displayName = "Built-in Microphone",
        shortLabel = "Built-in Mic",
        description = "Records voice & ambient audio via the device's built-in mic.",
        requiresMediaProjection = false,
        usesMicrophone = true
    ),
    EXTERNAL_MIC(
        displayName = "External Microphone",
        shortLabel = "External Mic",
        description = "Records from a connected USB-C, 3.5mm wired, or Bluetooth mic.",
        requiresMediaProjection = false,
        usesMicrophone = true,
        prefersExternalMic = true
    ),
    SYSTEM_AND_MIC(
        displayName = "System Audio + Microphone",
        shortLabel = "System + Mic",
        description = "Mixes internal app playback with your active mic (uses external mic if connected).",
        requiresMediaProjection = true,
        usesMicrophone = true,
        prefersExternalMic = true
    )
}

@Immutable
data class ExternalMicDevice(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val deviceType: Int
)

enum class AudioFormatOption(
    val displayName: String,
    val shortLabel: String,
    val extension: String,
    val mimeType: String,
    val storageHint: String,
    val description: String,
    val isLossless: Boolean
) {
    M4A(
        displayName = "M4A (AAC-LC)",
        shortLabel = "M4A",
        extension = "m4a",
        mimeType = "audio/mp4",
        storageHint = "~1.4 MB/min",
        description = "High-efficiency compressed audio (modern MP3 alternative) with rich clarity",
        isLossless = false
    ),
    OGG(
        displayName = "OGG (Opus)",
        shortLabel = "OGG",
        extension = "ogg",
        mimeType = "audio/ogg",
        storageHint = "~0.7 MB/min",
        description = "Ultra-compact modern codec for long sessions and minimal storage usage",
        isLossless = false
    ),
    WAV(
        displayName = "WAV (PCM 16-bit)",
        shortLabel = "WAV",
        extension = "wav",
        mimeType = "audio/wav",
        storageHint = "~10.6 MB/min",
        description = "Uncompressed studio lossless waveform for editing and archival",
        isLossless = true
    );

    companion object {
        fun fromExtension(ext: String): AudioFormatOption {
            return when (ext.lowercase()) {
                "wav" -> WAV
                "ogg", "opus" -> OGG
                else -> M4A
            }
        }
    }
}

enum class BitrateOption(val bps: Int, val label: String) {
    STANDARD(128_000, "128 kbps"),
    HIGH(192_000, "192 kbps"),
    STUDIO(320_000, "320 kbps")
}

enum class SampleRateOption(val hz: Int, val label: String) {
    CD_QUALITY(44_100, "44.1 kHz"),
    STUDIO(48_000, "48.0 kHz")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

@Immutable
data class RecorderSettings(
    val audioSource: AudioSourceOption = AudioSourceOption.SYSTEM_ONLY,
    val preferredExternalMicId: Int? = null,
    val format: AudioFormatOption = AudioFormatOption.M4A,
    val bitrate: BitrateOption = BitrateOption.HIGH,
    val sampleRate: SampleRateOption = SampleRateOption.STUDIO,
    val organizeByDate: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val overlayEnabled: Boolean = false,
    val keepSessionAlive: Boolean = true
) {
    fun estimatedBytesPerSecond(): Long {
        return when (format) {
            AudioFormatOption.WAV -> sampleRate.hz.toLong() * 2L * 2L
            AudioFormatOption.M4A -> bitrate.bps / 8L
            AudioFormatOption.OGG -> (bitrate.bps.coerceAtMost(192_000)) / 8L
        }
    }
}

sealed interface CaptureState {
    data object Idle : CaptureState
    @Immutable
    data class Capturing(
        val elapsedMs: Long,
        val capturedBytes: Long,
        val format: AudioFormatOption,
        val source: AudioSourceOption,
        val targetFolderDisplay: String,
        val spectrumLevels: List<Float>,
        val peakLevel: Float
    ) : CaptureState
    data object Finalizing : CaptureState
    data class Error(val message: String) : CaptureState
}

@Immutable
data class RecordingItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val format: AudioFormatOption,
    val dateGroupKey: String,
    val dateGroupLabel: String,
    val timeLabel: String,
    val subfolderName: String?,
    val relativePath: String,
    val timestampMillis: Long,
    val durationMs: Long,
    val sizeBytes: Long
)

@Immutable
data class PlaybackState(
    val activeRecordingId: Long? = null,
    val activeTitle: String = "",
    val activeFormat: AudioFormatOption = AudioFormatOption.M4A,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)
