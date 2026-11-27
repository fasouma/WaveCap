package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AudioFormatOption
import com.example.model.AudioSourceOption
import com.example.model.BitrateOption
import com.example.model.RecorderSettings
import com.example.model.SampleRateOption
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "wavecap_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val PREFERRED_EXTERNAL_MIC_ID = intPreferencesKey("preferred_external_mic_id")
        val FORMAT = stringPreferencesKey("audio_format")
        val BITRATE = intPreferencesKey("bitrate_bps")
        val SAMPLE_RATE = intPreferencesKey("sample_rate_hz")
        val ORGANIZE_BY_DATE = booleanPreferencesKey("organize_by_date")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val KEEP_SESSION_ALIVE = booleanPreferencesKey("keep_session_alive")
    }

    val settingsFlow: Flow<RecorderSettings> = context.dataStore.data.map { prefs ->
        val audioSource = prefs[Keys.AUDIO_SOURCE]?.let { name ->
            AudioSourceOption.entries.firstOrNull { it.name == name }
        } ?: AudioSourceOption.SYSTEM_ONLY

        val preferredExternalMicId = prefs[Keys.PREFERRED_EXTERNAL_MIC_ID]

        val format = prefs[Keys.FORMAT]?.let { name ->
            AudioFormatOption.entries.firstOrNull { it.name == name }
        } ?: AudioFormatOption.M4A

        val bitrate = prefs[Keys.BITRATE]?.let { bps ->
            BitrateOption.entries.firstOrNull { it.bps == bps }
        } ?: BitrateOption.HIGH

        val sampleRate = prefs[Keys.SAMPLE_RATE]?.let { hz ->
            SampleRateOption.entries.firstOrNull { it.hz == hz }
        } ?: SampleRateOption.STUDIO

        val organizeByDate = prefs[Keys.ORGANIZE_BY_DATE] ?: true

        val themeMode = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.SYSTEM

        val overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: false
        val keepSessionAlive = prefs[Keys.KEEP_SESSION_ALIVE] ?: true

        RecorderSettings(
            audioSource = audioSource,
            preferredExternalMicId = preferredExternalMicId,
            format = format,
            bitrate = bitrate,
            sampleRate = sampleRate,
            organizeByDate = organizeByDate,
            themeMode = themeMode,
            overlayEnabled = overlayEnabled,
            keepSessionAlive = keepSessionAlive
        )
    }

    suspend fun setAudioSource(source: AudioSourceOption) {
        context.dataStore.edit { it[Keys.AUDIO_SOURCE] = source.name }
    }

    suspend fun setPreferredExternalMicId(deviceId: Int?) {
        context.dataStore.edit { prefs ->
            if (deviceId == null) {
                prefs.remove(Keys.PREFERRED_EXTERNAL_MIC_ID)
            } else {
                prefs[Keys.PREFERRED_EXTERNAL_MIC_ID] = deviceId
            }
        }
    }

    suspend fun setFormat(format: AudioFormatOption) {
        context.dataStore.edit { it[Keys.FORMAT] = format.name }
    }

    suspend fun setBitrate(bitrate: BitrateOption) {
        context.dataStore.edit { it[Keys.BITRATE] = bitrate.bps }
    }

    suspend fun setSampleRate(sampleRate: SampleRateOption) {
        context.dataStore.edit { it[Keys.SAMPLE_RATE] = sampleRate.hz }
    }

    suspend fun setOrganizeByDate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ORGANIZE_BY_DATE] = enabled }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setKeepSessionAlive(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SESSION_ALIVE] = enabled }
    }
}
