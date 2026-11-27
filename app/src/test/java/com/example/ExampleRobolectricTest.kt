package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.MediaStoreRecordingRepository
import com.example.model.AudioFormatOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun readAppNameFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("WaveCap", appName)
    }

    @Test
    fun recordingRepository_buildsDateOrganizedMusicPath() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MediaStoreRecordingRepository(context)
        val fixedMillis = 1_794_559_600_000L
        val expectedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(fixedMillis))

        val organized = repo.buildTargetFolderDisplay(organizeByDate = true, nowMillis = fixedMillis)
        assertEquals("Music/WaveCap/$expectedDate", organized)

        val flat = repo.buildTargetFolderDisplay(organizeByDate = false, nowMillis = fixedMillis)
        assertEquals("Music/WaveCap", flat)

        val wavName = repo.buildRecordingFilename(AudioFormatOption.WAV, nowMillis = fixedMillis)
        assertTrue(wavName.startsWith("WaveCap_${expectedDate}_"))
        assertTrue(wavName.endsWith(".wav"))
    }
}
