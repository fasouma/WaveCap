package com.example.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import com.example.model.AudioFormatOption
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

interface AudioSampleWriter {
    fun writePcm(pcmBytes: ByteArray, length: Int)
    fun finish(): Long
    fun abort()
}

class WavSampleWriter(
    private val outputFile: File,
    private val sampleRate: Int,
    private val channelCount: Int = 2,
    private val bitsPerSample: Int = 16
) : AudioSampleWriter {

    private val stream = BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)
    private var totalPcmBytes: Long = 0L
    private var closed = false

    init {
        // Reserve 44 bytes for RIFF/WAVE header
        stream.write(ByteArray(44))
    }

    override fun writePcm(pcmBytes: ByteArray, length: Int) {
        if (closed || length <= 0) return
        stream.write(pcmBytes, 0, length)
        totalPcmBytes += length.toLong()
    }

    override fun finish(): Long {
        if (closed) return outputFile.length()
        closed = true
        stream.flush()
        stream.close()

        val byteRate = sampleRate.toLong() * channelCount * (bitsPerSample / 8)
        val blockAlign = (channelCount * (bitsPerSample / 8)).toShort()
        val riffChunkSize = (36L + totalPcmBytes).coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()
        val dataChunkSize = totalPcmBytes.coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffChunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1.toShort()) // PCM linear quantization
            putShort(channelCount.toShort())
            putInt(sampleRate)
            putInt(byteRate.toInt())
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataChunkSize)
        }.array()

        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.seek(0)
            raf.write(header)
        }
        return outputFile.length()
    }

    override fun abort() {
        if (closed) return
        closed = true
        runCatching { stream.close() }
        runCatching { outputFile.delete() }
    }
}

class MediaCodecAudioWriter(
    private val outputFile: File,
    private val formatOption: AudioFormatOption,
    private val sampleRate: Int,
    private val bitrateBps: Int,
    private val channelCount: Int = 2
) : AudioSampleWriter {

    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var totalSamplesWritten: Long = 0L
    private var closed = false
    private val bytesPerFrame = channelCount * 2 // 16-bit PCM

    init {
        val mime = when (formatOption) {
            AudioFormatOption.M4A -> MediaFormat.MIMETYPE_AUDIO_AAC
            AudioFormatOption.OGG -> MediaFormat.MIMETYPE_AUDIO_OPUS
            AudioFormatOption.WAV -> throw IllegalArgumentException("Use WavSampleWriter for WAV")
        }
        val muxerFormat = when (formatOption) {
            AudioFormatOption.M4A -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            AudioFormatOption.OGG -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                } else {
                    throw UnsupportedOperationException("OGG Opus requires Android 10+")
                }
            }
            AudioFormatOption.WAV -> throw IllegalArgumentException()
        }

        val effectiveRate = if (formatOption == AudioFormatOption.OGG) 48_000 else sampleRate
        val effectiveBitrate = if (formatOption == AudioFormatOption.OGG) {
            bitrateBps.coerceAtMost(192_000)
        } else {
            bitrateBps
        }

        val mediaFormat = MediaFormat.createAudioFormat(mime, effectiveRate, channelCount).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, effectiveBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            if (formatOption == AudioFormatOption.M4A) {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC
                )
            }
        }

        codec = MediaCodec.createEncoderByType(mime)
        codec.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
    }

    override fun writePcm(pcmBytes: ByteArray, length: Int) {
        if (closed || length <= 0) return
        var offset = 0
        val effectiveRate = if (formatOption == AudioFormatOption.OGG) 48_000 else sampleRate

        while (offset < length) {
            val inputIndex = codec.dequeueInputBuffer(10_000L)
            if (inputIndex >= 0) {
                val inputBuffer = codec.getInputBuffer(inputIndex) ?: break
                inputBuffer.clear()
                val chunk = minOf(length - offset, inputBuffer.remaining())
                inputBuffer.put(pcmBytes, offset, chunk)
                val ptsUs = (totalSamplesWritten * 1_000_000L) / effectiveRate
                codec.queueInputBuffer(inputIndex, 0, chunk, ptsUs, 0)
                totalSamplesWritten += (chunk / bytesPerFrame).toLong()
                offset += chunk
            }
            drainEncoder(endOfStream = false)
        }
    }

    override fun finish(): Long {
        if (closed) return outputFile.length()
        closed = true
        val effectiveRate = if (formatOption == AudioFormatOption.OGG) 48_000 else sampleRate
        val inputIndex = codec.dequeueInputBuffer(10_000L)
        if (inputIndex >= 0) {
            val ptsUs = (totalSamplesWritten * 1_000_000L) / effectiveRate
            codec.queueInputBuffer(inputIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        drainEncoder(endOfStream = true)
        releaseResources()
        return outputFile.length()
    }

    override fun abort() {
        if (closed) return
        closed = true
        releaseResources()
        runCatching { outputFile.delete() }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var eosAttempts = 0
        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++eosAttempts > 20) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outputIndex)
                    if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (bufferInfo.size > 0 && muxerStarted && trackIndex >= 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun releaseResources() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching {
            if (muxerStarted) {
                muxer.stop()
            }
        }
        runCatching { muxer.release() }
    }
}
