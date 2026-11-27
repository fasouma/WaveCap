package com.example

import com.example.audio.WavSampleWriter
import com.example.model.AudioSourceOption
import com.example.util.Formatters
import com.example.util.RootPrivilegeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExampleUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun wavSampleWriter_writesValidRiffWaveHeader() {
        val outFile = tempFolder.newFile("test_capture.wav")
        val writer = WavSampleWriter(
            outputFile = outFile,
            sampleRate = 48_000,
            channelCount = 2,
            bitsPerSample = 16
        )
        val pcmChunk = ByteArray(1024) { 0x2A }
        writer.writePcm(pcmChunk, pcmChunk.size)
        val totalSize = writer.finish()

        assertEquals(44L + 1024L, totalSize)
        val bytes = outFile.readBytes()
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(bytes, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(bytes, 36, 4, Charsets.US_ASCII))

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + 1024, bb.getInt(4))
        assertEquals(1.toShort(), bb.getShort(20)) // PCM format
        assertEquals(2.toShort(), bb.getShort(22)) // Stereo
        assertEquals(48_000, bb.getInt(24)) // Sample rate
        assertEquals(1024, bb.getInt(40)) // Data chunk size
    }

    @Test
    fun formatters_formatDurationPreciseTimeAndBytesCorrectly() {
        assertEquals("00:05.3", Formatters.formatStopwatch(5_340L))
        assertEquals("00:04.25", Formatters.formatPreciseTime(4_250L))
        assertEquals("01:12", Formatters.formatDuration(72_000L))
        assertEquals("1.50 MB", Formatters.formatBytes(1_572_864L))
    }

    @Test
    fun rootPrivilegeManager_buildsAdbGrantCommand() {
        assertEquals(
            "adb shell appops set com.aistudio.wavecap.krxmtv PROJECT_MEDIA allow",
            RootPrivilegeManager.buildAdbGrantCommand("com.aistudio.wavecap.krxmtv")
        )
    }

    @Test
    fun audioSourceOption_externalMicConfiguredCorrectly() {
        val ext = AudioSourceOption.EXTERNAL_MIC
        assertFalse(ext.requiresMediaProjection)
        assertTrue(ext.usesMicrophone)
        assertTrue(ext.prefersExternalMic)
        assertTrue(AudioSourceOption.SYSTEM_AND_MIC.prefersExternalMic)
        assertFalse(AudioSourceOption.MICROPHONE.prefersExternalMic)
    }
}
