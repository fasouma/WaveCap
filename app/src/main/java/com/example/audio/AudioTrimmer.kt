package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.example.model.AudioFormatOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

object AudioTrimmer {

    /**
     * Extracts normalized waveform amplitude peaks [0.05f..1.0f] across the audio file
     * for rendering inside the interactive precision trimmer UI.
     */
    suspend fun extractWaveformPeaks(
        context: Context,
        uri: Uri,
        format: AudioFormatOption,
        barCount: Int = 72
    ): List<Float> = withContext(Dispatchers.IO) {
        runCatching {
            when (format) {
                AudioFormatOption.WAV -> extractWavPeaks(context, uri, barCount)
                AudioFormatOption.M4A, AudioFormatOption.OGG -> extractCompressedPeaks(context, uri, barCount)
            }
        }.getOrElse {
            generateFallbackPeaks(barCount)
        }
    }

    private fun extractWavPeaks(context: Context, uri: Uri, barCount: Int): List<Float> {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return generateFallbackPeaks(barCount)
        if (bytes.size <= 44) return generateFallbackPeaks(barCount)

        val pcmLength = bytes.size - 44
        val totalSamples = pcmLength / 2
        if (totalSamples < barCount) return generateFallbackPeaks(barCount)

        val shortBuf = ByteBuffer.wrap(bytes, 44, pcmLength)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val samplesPerBar = (totalSamples / barCount).coerceAtLeast(1)
        val rawPeaks = FloatArray(barCount)
        var maxPeak = 0.01f

        for (bar in 0 until barCount) {
            val start = bar * samplesPerBar
            val end = minOf(start + samplesPerBar, totalSamples)
            val step = ((end - start) / 64).coerceAtLeast(1)
            var sumSq = 0.0
            var count = 0
            var i = start
            while (i < end) {
                val sample = abs(shortBuf.get(i).toInt()) / 32768f
                sumSq += sample * sample
                count++
                i += step
            }
            val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0.05f
            rawPeaks[bar] = rms
            if (rms > maxPeak) maxPeak = rms
        }

        return rawPeaks.map { (it / maxPeak).coerceIn(0.08f, 1f) }
    }

    private fun extractCompressedPeaks(context: Context, uri: Uri, barCount: Int): List<Float> {
        val extractor = MediaExtractor()
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
            } ?: return generateFallbackPeaks(barCount)

            if (extractor.trackCount <= 0) return generateFallbackPeaks(barCount)
            extractor.selectTrack(0)
            val format = extractor.getTrackFormat(0)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1_000L)
            } else {
                10_000_000L
            }

            val packetBuf = ByteBuffer.allocate(64 * 1024)
            val buckets = FloatArray(barCount)
            val counts = IntArray(barCount)

            while (true) {
                val size = extractor.readSampleData(packetBuf, 0)
                if (size < 0) break
                val timeUs = extractor.sampleTime.coerceAtLeast(0L)
                val bucket = ((timeUs.toDouble() / durationUs.toDouble()) * (barCount - 1))
                    .toInt()
                    .coerceIn(0, barCount - 1)

                // Estimate packet energy from byte variance & packet size
                var energyAcc = 0L
                val sampleStride = (size / 32).coerceAtLeast(1)
                var idx = 0
                while (idx < size) {
                    val b = packetBuf.get(idx).toInt()
                    energyAcc += abs(b)
                    idx += sampleStride
                }
                val avgEnergy = energyAcc.toFloat() / (size / sampleStride).coerceAtLeast(1)
                buckets[bucket] += avgEnergy * sqrt(size.toFloat())
                counts[bucket] += 1
                extractor.advance()
            }

            var maxVal = 0.01f
            val normalized = FloatArray(barCount)
            for (i in 0 until barCount) {
                val v = if (counts[i] > 0) buckets[i] / counts[i] else 0f
                normalized[i] = v
                if (v > maxVal) maxVal = v
            }

            // Fill any empty buckets by interpolating neighbors
            for (i in 0 until barCount) {
                if (normalized[i] <= 0.001f) {
                    val prev = if (i > 0) normalized[i - 1] else maxVal * 0.25f
                    val next = if (i + 1 < barCount && normalized[i + 1] > 0f) normalized[i + 1] else prev
                    normalized[i] = (prev + next) * 0.5f
                }
            }

            return normalized.map { (it / maxVal).coerceIn(0.10f, 1f) }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun generateFallbackPeaks(barCount: Int): List<Float> {
        return List(barCount) { i ->
            val wave = 0.35f + 0.45f * abs(sin(i * 0.28f)) * abs(sin(i * 0.11f + 0.7f))
            wave.coerceIn(0.12f, 0.95f)
        }
    }

    /**
     * Trims the source audio Uri between [startMs] and [endMs] and writes the trimmed output
     * to a temporary file in [cacheDir].
     */
    suspend fun trimAudioToTempFile(
        context: Context,
        sourceUri: Uri,
        format: AudioFormatOption,
        startMs: Long,
        endMs: Long,
        cacheDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(endMs > startMs + 50L) { "Trim selection must be at least 50 ms long." }
            val outFile = File(cacheDir, "wavecap_trimmed_${System.currentTimeMillis()}.${format.extension}")
            when (format) {
                AudioFormatOption.WAV -> trimWavFile(context, sourceUri, startMs, endMs, outFile)
                AudioFormatOption.M4A, AudioFormatOption.OGG ->
                    trimMuxedFile(context, sourceUri, format, startMs, endMs, outFile)
            }
            require(outFile.exists() && outFile.length() > 0L) {
                "Trimmed output file was empty."
            }
            outFile
        }
    }

    private fun trimWavFile(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        outFile: File
    ) {
        FileInputStream(
            context.contentResolver.openFileDescriptor(sourceUri, "r")?.fileDescriptor
                ?: error("Cannot open WAV file descriptor")
        ).use { fis ->
            val header = ByteArray(44)
            val headerRead = fis.read(header)
            require(headerRead == 44) { "Invalid WAV header" }

            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bb.getShort(22).toInt().coerceAtLeast(1)
            val sampleRate = bb.getInt(24).coerceAtLeast(8000)
            val bitsPerSample = bb.getShort(34).toInt().coerceAtLeast(16)
            val bytesPerFrame = channels * (bitsPerSample / 8)
            val byteRate = sampleRate.toLong() * bytesPerFrame

            val startByteOffset = ((startMs * byteRate) / 1000L).let { it - (it % bytesPerFrame) }
            val endByteOffset = ((endMs * byteRate) / 1000L).let { it - (it % bytesPerFrame) }
            val bytesToCopy = (endByteOffset - startByteOffset).coerceAtLeast(bytesPerFrame.toLong())

            var skipped = 0L
            while (skipped < startByteOffset) {
                val s = fis.skip(startByteOffset - skipped)
                if (s <= 0) break
                skipped += s
            }

            val writer = WavSampleWriter(
                outputFile = outFile,
                sampleRate = sampleRate,
                channelCount = channels,
                bitsPerSample = bitsPerSample
            )
            try {
                val buf = ByteArray(16 * 1024)
                var remaining = bytesToCopy
                while (remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val r = fis.read(buf, 0, toRead)
                    if (r <= 0) break
                    writer.writePcm(buf, r)
                    remaining -= r.toLong()
                }
                writer.finish()
            } catch (t: Throwable) {
                writer.abort()
                throw t
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun trimMuxedFile(
        context: Context,
        sourceUri: Uri,
        format: AudioFormatOption,
        startMs: Long,
        endMs: Long,
        outFile: File
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            context.contentResolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
            } ?: error("Cannot open audio source")

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = f
                    break
                }
            }
            require(audioTrackIndex >= 0 && trackFormat != null) { "No audio track found in file" }
            extractor.selectTrack(audioTrackIndex)

            val muxerOutputFormat = when (format) {
                AudioFormatOption.M4A -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                AudioFormatOption.OGG -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                    } else {
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                    }
                }
                AudioFormatOption.WAV -> throw IllegalArgumentException()
            }

            muxer = MediaMuxer(outFile.absolutePath, muxerOutputFormat)
            val dstTrack = muxer.addTrack(trackFormat)
            muxer.start()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val maxBufferSize = if (trackFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                trackFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
            } else {
                64 * 1024
            }
            val buffer = ByteBuffer.allocate(maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var firstSampleUs = -1L

            while (true) {
                bufferInfo.offset = 0
                bufferInfo.size = extractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break

                if (sampleTimeUs >= startUs) {
                    if (firstSampleUs < 0L) {
                        firstSampleUs = sampleTimeUs
                    }
                    bufferInfo.presentationTimeUs = (sampleTimeUs - firstSampleUs).coerceAtLeast(0L)
                    bufferInfo.flags = extractor.sampleFlags
                    muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                }
                extractor.advance()
            }

            muxer.stop()
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }
}
