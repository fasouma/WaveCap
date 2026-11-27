package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.model.ExternalMicDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ExternalMicManager {

    private val EXTERNAL_INPUT_TYPES: Set<Int> by lazy {
        buildSet {
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            add(AudioDeviceInfo.TYPE_USB_DEVICE)
            add(AudioDeviceInfo.TYPE_USB_HEADSET)
            add(AudioDeviceInfo.TYPE_USB_ACCESSORY)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            add(AudioDeviceInfo.TYPE_LINE_ANALOG)
            add(AudioDeviceInfo.TYPE_AUX_LINE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        }
    }

    fun listExternalMics(context: Context): List<ExternalMicDevice> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.isSource && it.type in EXTERNAL_INPUT_TYPES }
            .map { info ->
                val rawName = info.productName?.toString()?.trim().orEmpty()
                val typeLabel = typeToLabel(info.type)
                val friendlyName = if (rawName.isNotEmpty() && !rawName.equals(Build.MODEL, ignoreCase = true)) {
                    rawName
                } else {
                    typeLabel
                }
                ExternalMicDevice(
                    id = info.id,
                    name = friendlyName,
                    typeLabel = typeLabel,
                    deviceType = info.type
                )
            }
            .distinctBy { it.id }
    }

    fun findAudioDeviceInfo(context: Context, preferredId: Int?): AudioDeviceInfo? {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return null
        val externalInputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.isSource && it.type in EXTERNAL_INPUT_TYPES }
        if (externalInputs.isEmpty()) return null
        return preferredId?.let { id -> externalInputs.firstOrNull { it.id == id } }
            ?: externalInputs.firstOrNull()
    }

    fun observeExternalMics(context: Context): StateFlow<List<ExternalMicDevice>> {
        val flow = MutableStateFlow(listExternalMics(context))
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    flow.value = listExternalMics(context)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    flow.value = listExternalMics(context)
                }
            }
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        return flow.asStateFlow()
    }

    private fun typeToLabel(type: Int): String {
        return when (type) {
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Audio Mic"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-C Headset Mic"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "3.5mm Wired Mic"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Mic"
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_AUX_LINE -> "Line-In Audio"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                "Bluetooth LE Mic"
            } else {
                "External Mic"
            }
        }
    }
}
