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
 *
 * v1.1: 백그라운드 액티비티 실행 제한(BAL)을 피하기 위해 startActivity 대신
 * WindowManager 오버레이(TYPE_APPLICATION_OVERLAY)로 확인 팝업을 직접 표시합니다.
 */
class CallRedirectionServiceImpl : CallRedirectionService() {

    private var overlayController: OverlayConfirmController? = null

    override fun onPlaceCall(
        handle: Uri,
        initialPhoneAccount: PhoneAccountHandle,
        allowInteractiveResponse: Boolean
    ) {
        val prefs = AppPrefs(this)
        val rawNumber = PhoneUtil.extractNumber(handle)

        // 0) 진단: 시스템이 이 서비스를 불렀다는 사실을 가장 먼저 기록합니다.
        //    전화를 걸었는데도 이 기록조차 없으면 CallRedirectionService 자체가 불리지 않은 것
        //    → 기본 발신 전환 앱 역할 설정 문제로 판별할 수 있습니다.
        prefs.recordEvent(rawNumber, "감지됨")

        // 1) 발신 확인 기능이 꺼져 있으면 그대로 연결
        if (!prefs.enabled) {
            prefs.recordEvent(rawNumber, "기능 꺼짐 → 건너뜀")
            passThrough()
            return
        }

        // 2) 상호작용이 불가능한 상황(차량 모드 등)이면 그대로 연결
        if (!allowInteractiveResponse) {
            prefs.recordEvent(rawNumber, "상호작용 불가 → 건너뜀")
            passThrough()
            return
        }

        // 3) 긴급번호는 절대 가로채지 않음
        if (PhoneUtil.isEmergency(this, rawNumber)) {
            prefs.recordEvent(rawNumber, "긴급번호 → 건너뜀")
            passThrough()
            return
        }

        // 4) 자동 건너뛰기 옵션
        if (prefs.skipLocked && ConnectionState.isDeviceLocked(this)) {
            prefs.recordEvent(rawNumber, "화면 잠김 → 건너뜀")
            passThrough()
            return
        }
        if (prefs.skipBluetooth && ConnectionState.isBluetoothCallDeviceConnected(this)) {
            prefs.recordEvent(rawNumber, "블루투스 연결됨 → 건너뜀")
            passThrough()
            return
        }
        if (prefs.skipCar && ConnectionState.isCarMode(this)) {
            prefs.recordEvent(rawNumber, "차량모드 → 건너뜀")
            passThrough()
            return
        }

        // 5) 확인창을 띄울 권한(다른 앱 위에 표시)이 없으면 확인창을 못 띄우므로
        //    전화를 막지 않고 그대로 연결한 뒤 안내합니다.
        if (!Settings.canDrawOverlays(this)) {
            prefs.recordEvent(rawNumber, "오버레이 권한 없음 → 건너뜀")
            Toast.makeText(applicationContext, R.string.toast_overlay_needed, Toast.LENGTH_LONG).show()
            passThrough()
            return
        }

        val number = PhoneUtil.normalize(rawNumber)
        val formatted = PhoneUtil.format(this, number)
        val name = ContactLookup.displayName(this, number) ?: ""

        // 같은 서비스 인스턴스가 재사용될 때 이전 호출의 오버레이가 남아 있지 않도록 정리
        overlayController?.onDestroy()
        overlayController = null

        CallRedirectionBridge.begin(this)

        // 6) 1순위: WindowManager 시스템 오버레이로 0초 만에 표시 (BAL 제한 우회)
        val controller = OverlayConfirmController(this)
        val shown = try {
            controller.show(number, formatted, name, prefs.confirmMode)
        } catch (_: Throwable) {
            false
        }
        if (shown) {
            overlayController = controller
            return
        }

        // 7) addView 자체가 실패한 경우에만 기존 ConfirmCallActivity 로 폴백
        prefs.recordEvent(rawNumber, "화면 표시됨(폴백)")
        val intent = Intent(this, ConfirmCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(ConfirmCallActivity.EXTRA_PREVIEW, false)
            putExtra(ConfirmCallActivity.EXTRA_NUMBER, number)
            putExtra(ConfirmCallActivity.EXTRA_FORMATTED, formatted)
            putExtra(ConfirmCallActivity.EXTRA_NAME, name)
            putExtra(ConfirmCallActivity.EXTRA_MODE, prefs.confirmMode)
        }

        try {
            startActivity(intent)
        } catch (_: Throwable) {
            // 확인창을 띄우지 못하면 안전하게 취소합니다.
            CallRedirectionBridge.cancel()
            prefs.recordEvent(rawNumber, "확인창 표시 실패 → 취소")
        }
    }

    /** Telecom이 5초 동안 응답이 없다고 알려오면 무조건 취소합니다. */
    override fun onRedirectionTimeout() {
        CallRedirectionBridge.handleTimeout()
    }

    override fun onDestroy() {
        // 응답 전에 서비스가 내려가는 경우에도 오버레이를 반드시 정리합니다.
        overlayController?.onDestroy()
        overlayController = null
        OverlayConfirmController.dismissActive()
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
