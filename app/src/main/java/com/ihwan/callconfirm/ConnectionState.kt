package com.ihwan.callconfirm

import android.Manifest
import android.app.KeyguardManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** 블루투스 · 차량(안드로이드 오토) · 잠금 상태를 확인합니다. */
object ConnectionState {

    fun isBluetoothCallDeviceConnected(context: Context): Boolean {
        // 1) 오디오 출력 장치 목록에 블루투스 기기가 있으면 연결된 것으로 판단 (권한 불필요)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            try {
                val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                for (device in devices) {
                    if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    ) {
                        return true
                    }
                }
            } catch (_: Throwable) {
            }
        }
        // 2) 블루투스 프로필 연결 상태로 한 번 더 확인 (Android 12+ 는 권한 필요)
        return isBluetoothProfileConnected(context)
    }

    private fun isBluetoothProfileConnected(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
            val adapter: BluetoothAdapter = manager.adapter ?: return false
            if (!adapter.isEnabled) return false
            val headset = adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
            val a2dp = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
            headset == BluetoothProfile.STATE_CONNECTED || a2dp == BluetoothProfile.STATE_CONNECTED
        } catch (_: Throwable) {
            false
        }
    }

    /** 안드로이드 오토/차량 모드 여부 */
    fun isCarMode(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        return mode == Configuration.UI_MODE_TYPE_CAR
    }

    /** 화면이 잠겨 있는지 (잠금 설정이 켜져 있을 때만 true) */
    fun isDeviceLocked(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isDeviceLocked
    }
}
