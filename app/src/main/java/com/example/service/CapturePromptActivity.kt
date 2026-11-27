package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.data.CaptureRuntimeState
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class CapturePromptActivity : ComponentActivity() {

    companion object {
        fun launch(context: Context) {
            val intent = Intent(context, CapturePromptActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            AudioCaptureService.startCapture(this, result.resultCode, data)
        } else {
            CaptureRuntimeState.emitEvent("Capture permission cancelled")
        }
        finish()
        overridePendingTransition(0, 0)
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            proceedForConfiguredSource()
        } else {
            CaptureRuntimeState.emitEvent("Audio permission is required for recording")
            finish()
            overridePendingTransition(0, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasAudioPerm) {
            proceedForConfiguredSource()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun proceedForConfiguredSource() {
        CoroutineScope(Dispatchers.Main.immediate).launch {
            val settings = SettingsRepository(applicationContext).settingsFlow.first()
            when {
                !settings.audioSource.requiresMediaProjection -> {
                    AudioCaptureService.startMicCapture(applicationContext)
                    finish()
                    overridePendingTransition(0, 0)
                }
                CaptureRuntimeState.isProjectionArmed.value -> {
                    AudioCaptureService.startArmedCapture(applicationContext)
                    finish()
                    overridePendingTransition(0, 0)
                }
                else -> {
                    val manager = getSystemService(MediaProjectionManager::class.java)
                    projectionLauncher.launch(manager.createScreenCaptureIntent())
                }
            }
        }
    }
}
