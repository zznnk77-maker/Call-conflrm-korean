package com.ihwan.callconfirm

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.telecom.CallRedirectionService
import android.telecom.PhoneAccountHandle
import android.widget.Toast

/**
 * Android 공식 발신 전환 서비스(CallRedirectionService).
 * 사용자가 전화를 걸면 Telecom이 이 서비스를 부르고, 우리는 확인창을 띄운 뒤
 * placeCallUnmodified()(전화 연결) 또는 cancelCall()(취소)로 응답합니다.
 */
class CallRedirectionServiceImpl : CallRedirectionService() {

    override fun onPlaceCall(
        handle: Uri,
        initialPhoneAccount: PhoneAccountHandle,
        allowInteractiveResponse: Boolean
    ) {
        val prefs = AppPrefs(this)
        val rawNumber = PhoneUtil.extractNumber(handle)

        // 1) 발신 확인 기능이 꺼져 있으면 그대로 연결
        if (!prefs.enabled) {
            passThrough()
            return
        }

        // 2) 상호작용이 불가능한 상황(차량 모드 등)이면 그대로 연결
        if (!allowInteractiveResponse) {
            passThrough()
            return
        }

        // 3) 긴급번호는 절대 가로채지 않음
        if (PhoneUtil.isEmergency(this, rawNumber)) {
            passThrough()
            return
        }

        // 4) 자동 건너뛰기 옵션
        if (prefs.skipLocked && ConnectionState.isDeviceLocked(this)) {
            passThrough()
            return
        }
        if (prefs.skipBluetooth && ConnectionState.isBluetoothCallDeviceConnected(this)) {
            passThrough()
            return
        }
        if (prefs.skipCar && ConnectionState.isCarMode(this)) {
            passThrough()
            return
        }

        // 5) 확인창을 띄울 권한(다른 앱 위에 표시)이 없으면 확인창을 못 띄우므로
        //    전화를 막지 않고 그대로 연결한 뒤 안내합니다.
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(applicationContext, R.string.toast_overlay_needed, Toast.LENGTH_LONG).show()
            passThrough()
            return
        }

        val number = PhoneUtil.normalize(rawNumber)
        val formatted = PhoneUtil.format(this, number)
        val name = ContactLookup.displayName(this, number)

        CallRedirectionBridge.begin(this)

        val intent = Intent(this, ConfirmCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(ConfirmCallActivity.EXTRA_PREVIEW, false)
            putExtra(ConfirmCallActivity.EXTRA_NUMBER, number)
            putExtra(ConfirmCallActivity.EXTRA_FORMATTED, formatted)
            putExtra(ConfirmCallActivity.EXTRA_NAME, name ?: "")
            putExtra(ConfirmCallActivity.EXTRA_MODE, prefs.confirmMode)
        }

        try {
            startActivity(intent)
        } catch (_: Throwable) {
            // 확인창을 띄우지 못하면 안전하게 취소합니다.
            CallRedirectionBridge.cancel()
        }
    }

    /** Telecom이 5초 동안 응답이 없다고 알려오면 무조건 취소합니다. */
    override fun onRedirectionTimeout() {
        CallRedirectionBridge.handleTimeout()
    }

    override fun onDestroy() {
        // 응답 전에 서비스가 내려가는 경우에도 반드시 안전하게 취소 처리합니다.
        CallRedirectionBridge.onServiceDestroyed(this)
        super.onDestroy()
    }

    /** 전화를 수정 없이 그대로 연결합니다. */
    private fun passThrough() {
        try {
            placeCallUnmodified()
        } catch (_: Throwable) {
        }
    }
}
