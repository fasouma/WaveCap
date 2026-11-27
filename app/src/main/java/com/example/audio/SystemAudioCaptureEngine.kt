package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import com.example.data.CaptureRuntimeState
import com.example.model.AudioFormatOption
import com.example.model.AudioSourceOption
import com.example.model.CaptureState
import com.example.model.RecorderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

data class CaptureResult(
    val tempFile: File,
    val format: AudioFormatOption,
    val durationMs: Long,
    val startedAtMillis: Long
)

class SystemAudioCaptureEngine {

    companion object {
        private const val SPECTRUM_BARS = 32
    }

    private val stopRequested = AtomicBoolean(false)

    fun requestStop() {
        stopRequested.set(true)
    }

    fun reset() {
        stopRequested.set(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun captureAudio(
        context: Context,
        cacheDir: File,
        mediaProjection: MediaProjection?,
        settings: RecorderSettings,
        targetFolderDisplay: String
    ): CaptureResult = withContext(Dispatchers.IO) {
        stopRequested.set(false)
        val startedAtMillis = System.currentTimeMillis()
        val format = settings.format
        val source = settings.audioSource
        val effectiveSampleRate = if (format == AudioFormatOption.OGG) {
            48_000
        } else {
            settings.sampleRate.hz
        }

        val stereoMinBytes = AudioRecord.getMinBufferSize(
            effectiveSampleRate,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)

        val monoMinBytes = AudioRecord.getMinBufferSize(
            effectiveSampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        var systemRecord: AudioRecord? = null
        var micRecord: AudioRecord? = null
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var usedCommunicationDevice = false
        var startedLegacyBluetoothSco = false

        try {
            if (source.requiresMediaProjection) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    throw IllegalStateException("System audio capture requires Android 10 (API 29) or higher.")
                }
                val projection = mediaProjection
                    ?: throw IllegalStateException("MediaProjection token is required for system audio capture.")

                val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val sysFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(effectiveSampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build()

                systemRecord = AudioRecord.Builder()
                    .setAudioFormat(sysFormat)
                    .setBufferSizeInBytes(stereoMinBytes * 2)
                    .setAudioPlaybackCaptureConfig(playbackConfig)
                    .build()

                if (systemRecord.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Unable to initialize AudioRecord for system playback capture.")
                }
            }

            if (source.usesMicrophone) {
                val externalDevice = if (source.prefersExternalMic) {
                    ExternalMicManager.findAudioDeviceInfo(context, settings.preferredExternalMicId)
                } else {
                    null
                }

                if (source == AudioSourceOption.EXTERNAL_MIC && externalDevice == null) {
                    throw IllegalStateException(
                        "No external microphone detected. Connect a USB-C, 3.5mm wired, or Bluetooth mic."
                    )
                }

                val micFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(effectiveSampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()

                micRecord = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(micFormat)
                    .setBufferSizeInBytes(monoMinBytes * 2)
                    .build()

                if (micRecord.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Unable to initialize microphone AudioRecord.")
                }

                if (externalDevice != null) {
                    val isBluetoothInput = externalDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            externalDevice.type == AudioDeviceInfo.TYPE_BLE_HEADSET)

                    if (isBluetoothInput && audioManager != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                usedCommunicationDevice = audioManager.setCommunicationDevice(externalDevice)
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            runCatching {
                                audioManager.startBluetoothSco()
                                audioManager.isBluetoothScoOn = true
                                startedLegacyBluetoothSco = true
                            }
                        }
                    }

                    micRecord.setPreferredDevice(externalDevice)
                }
            }

            val tempFile = File(cacheDir, "wavecap_capture_${startedAtMillis}.${format.extension}")
            val writer: AudioSampleWriter = when (format) {
                AudioFormatOption.WAV -> WavSampleWriter(
                    outputFile = tempFile,
                    sampleRate = effectiveSampleRate,
                    channelCount = 2
                )
                AudioFormatOption.M4A, AudioFormatOption.OGG -> MediaCodecAudioWriter(
                    outputFile = tempFile,
                    formatOption = format,
                    sampleRate = effectiveSampleRate,
                    bitrateBps = settings.bitrate.bps,
                    channelCount = 2
                )
            }

            val stereoChunkBytes = 4096 // 1024 stereo frames (2048 shorts)
            val monoChunkBytes = 2048   // 1024 mono frames (1024 shorts)
            val sysBuffer = ByteArray(stereoChunkBytes)
            val micBuffer = ByteArray(monoChunkBytes)
            val outputBuffer = ByteArray(stereoChunkBytes)

            val smoothedBands = FloatArray(SPECTRUM_BARS)
            var lastUiUpdateTime = 0L
            var totalPcmBytes = 0L

            try {
                systemRecord?.startRecording()
                micRecord?.startRecording()
                val bytesPerSecondEstimate = settings.estimatedBytesPerSecond()

                while (currentCoroutineContext().isActive && !stopRequested.get()) {
                    val bytesToWrite: Int = when (source) {
                        AudioSourceOption.SYSTEM_ONLY -> {
                            val read = systemRecord!!.read(sysBuffer, 0, sysBuffer.size)
                            if (read > 0) {
                                System.arraycopy(sysBuffer, 0, outputBuffer, 0, read)
                            }
                            read
                        }
                        AudioSourceOption.MICROPHONE,
                        AudioSourceOption.EXTERNAL_MIC -> {
                            val read = micRecord!!.read(micBuffer, 0, micBuffer.size)
                            if (read > 0) {
                                monoToStereo(micBuffer, read, outputBuffer)
                                read * 2
                            } else {
                                read
                            }
                        }
                        AudioSourceOption.SYSTEM_AND_MIC -> {
                            val sysRead = systemRecord!!.read(sysBuffer, 0, sysBuffer.size)
                            if (sysRead > 0) {
                                val targetMonoBytes = (sysRead / 2).coerceAtMost(micBuffer.size)
                                val micRead = micRecord!!.read(micBuffer, 0, targetMonoBytes)
                                if (micRead > 0) {
                                    mixStereoAndMono(sysBuffer, sysRead, micBuffer, micRead, outputBuffer)
                                } else {
                                    System.arraycopy(sysBuffer, 0, outputBuffer, 0, sysRead)
                                }
                            }
                            sysRead
                        }
                    }

                    if (bytesToWrite > 0) {
                        writer.writePcm(outputBuffer, bytesToWrite)
                        totalPcmBytes += bytesToWrite.toLong()

                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdateTime >= 40L) {
                            lastUiUpdateTime = now
                            val peak = updateSpectrumBands(outputBuffer, bytesToWrite, smoothedBands)
                            val elapsedMs = now - startedAtMillis
                            val estBytes = if (format == AudioFormatOption.WAV) {
                                totalPcmBytes + 44L
                            } else {
                                (elapsedMs * bytesPerSecondEstimate) / 1000L
                            }
                            CaptureRuntimeState.updateCaptureState(
                                CaptureState.Capturing(
                                    elapsedMs = elapsedMs,
                                    capturedBytes = estBytes,
                                    format = format,
                                    source = source,
                                    targetFolderDisplay = targetFolderDisplay,
                                    spectrumLevels = smoothedBands.toList(),
                                    peakLevel = peak
                                )
                            )
                        }
                    } else if (bytesToWrite < 0) {
                        break
                    }
                }

                val elapsedMs = (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(100L)
                writer.finish()
                CaptureResult(
                    tempFile = tempFile,
                    format = format,
                    durationMs = elapsedMs,
                    startedAtMillis = startedAtMillis
                )
            } catch (t: Throwable) {
                writer.abort()
                throw t
            }
        } finally {
            runCatching {
                systemRecord?.let {
                    if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                    it.release()
                }
            }
            runCatching {
                micRecord?.let {
                    if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                    it.release()
                }
            }
            if (usedCommunicationDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager?.clearCommunicationDevice() }
            }
            if (startedLegacyBluetoothSco) {
                @Suppress("DEPRECATION")
                runCatching {
                    audioManager?.isBluetoothScoOn = false
                    audioManager?.stopBluetoothSco()
                }
            }
        }
    }

    private fun monoToStereo(monoBytes: ByteArray, monoLength: Int, stereoOut: ByteArray) {
        val sampleCount = monoLength / 2
        val inBuf = ByteBuffer.wrap(monoBytes, 0, monoLength).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.wrap(stereoOut, 0, monoLength * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val s = inBuf.getShort(i * 2)
            outBuf.putShort(s)
            outBuf.putShort(s)
        }
    }

    private fun mixStereoAndMono(
        stereoBytes: ByteArray,
        stereoLength: Int,
        monoBytes: ByteArray,
        monoLength: Int,
        stereoOut: ByteArray
    ) {
        val stereoSamples = stereoLength / 2
        val monoSamples = monoLength / 2
        val sysBuf = ByteBuffer.wrap(stereoBytes, 0, stereoLength).order(ByteOrder.LITTLE_ENDIAN)
        val micBuf = ByteBuffer.wrap(monoBytes, 0, monoLength).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.wrap(stereoOut, 0, stereoLength).order(ByteOrder.LITTLE_ENDIAN)

        var frame = 0
        var i = 0
        while (i + 1 < stereoSamples) {
            val leftSys = sysBuf.getShort(i * 2).toInt()
            val rightSys = sysBuf.getShort((i + 1) * 2).toInt()
            val mic = if (frame < monoSamples) micBuf.getShort(frame * 2).toInt() else 0

            val mixedLeft = (leftSys + mic).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            val mixedRight = (rightSys + mic).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

            outBuf.putShort(mixedLeft)
            outBuf.putShort(mixedRight)
            i += 2
            frame++
        }
    }

    private fun updateSpectrumBands(
        pcmBytes: ByteArray,
        length: Int,
        smoothedBands: FloatArray
    ): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f

        val shortBuffer = ByteBuffer.wrap(pcmBytes, 0, length)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val samplesPerBand = (sampleCount / SPECTRUM_BARS).coerceAtLeast(1)
        var overallPeak = 0f

        for (band in 0 until SPECTRUM_BARS) {
            val start = band * samplesPerBand
            val end = minOf(start + samplesPerBand, sampleCount)
            var sumSq = 0.0
            var count = 0
            for (i in start until end step 2) {
                val sample = abs(shortBuffer.get(i).toInt()) / 32768f
                sumSq += sample * sample
                count++
            }
            val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
            val normalized = (rms * 3.2f).coerceIn(0.04f, 1f)
            val prev = smoothedBands[band]
            smoothedBands[band] = if (normalized > prev) {
                prev * 0.35f + normalized * 0.65f
            } else {
                prev * 0.78f + normalized * 0.22f
            }
            if (normalized > overallPeak) overallPeak = normalized
        }
        return overallPeak
    }
}
