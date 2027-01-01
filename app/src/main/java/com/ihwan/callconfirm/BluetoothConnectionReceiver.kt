package com.ihwan.callconfirm

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * v1.4: 블루투스 ACL 연결/해제 브로드캐스트를 받아 "지금 연결된 블루투스 기기" 주소·이름을
 * SharedPreferences 에 캐싱합니다.
 *
 * CallRedirectionService 는 응답 제한 시간(수초)이 짧아 BluetoothProfile 프록시 바인딩처럼
 * 비동기 조회를 기다리기 어렵습니다. 그래서 미리 캐시해 둔 주소와 선택한 기기 주소를
 * 즉시 대조할 수 있게 이 수신기를 둡니다.
 */
class BluetoothConnectionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        try {
            if (!ConnectionState.hasBluetoothConnectPermission(context)) return
            val prefs = AppPrefs(context)
            when (action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                    if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                        prefs.clearConnectedBluetooth()
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = deviceFrom(intent) ?: return
                    val address = safeAddress(device)
                    if (address.isBlank()) return
                    prefs.addConnectedBluetooth(address, safeName(device))
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = deviceFrom(intent) ?: return
                    val address = safeAddress(device)
                    if (address.isBlank()) return
                    prefs.removeConnectedBluetooth(address)
                }
            }
        } catch (_: Throwable) {
            // 브로드캐스트 처리 중 오류가 나도 통화 흐름에는 영향이 없도록 조용히 무시합니다.
        }
    }

    @Suppress("DEPRECATION")
    private fun deviceFrom(intent: Intent): BluetoothDevice? {
        return try {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun safeAddress(device: BluetoothDevice): String {
        return try {
            device.address ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun safeName(device: BluetoothDevice): String {
        return try {
            device.name ?: ""
        } catch (_: Throwable) {
            ""
        }
    }
}
