package com.ihwan.callconfirm

import android.os.Handler
import android.os.Looper
import android.telecom.CallRedirectionService

/**
 * CallRedirectionService(전화 가로채기)와 ConfirmCallActivity(확인창)를 잇는 다리.
 * 모든 호출은 메인 스레드에서만 일어납니다.
 */
object CallRedirectionBridge {

    interface Listener {
        /** 시스템 시간 초과 또는 안전 타이머로 통화가 취소되었을 때 호출됩니다. */
        fun onCallTimedOut()
    }

    /** 텔레콤 5초 제한보다 약간 뒤에 동작하는 안전장치 (확인창이 안 뜬 경우에도 반드시 정리) */
    private const val SAFETY_TIMEOUT_MS = 5300L

    private val mainHandler = Handler(Looper.getMainLooper())

    private var service: CallRedirectionService? = null
    private var pending: Boolean = false
    private var listener: Listener? = null
    private var safetyRunnable: Runnable? = null

    /** 지금 확인 대기 중인 전화가 있는지 */
    val isPending: Boolean
        get() = pending

    fun setListener(l: Listener?) {
        listener = l
    }

    /** 새로운 전화가 들어왔을 때 서비스가 호출합니다. */
    fun begin(s: CallRedirectionService) {
        if (pending) {
            // 이전 호출이 정리되지 않은 채 새로 들어온 경우: 이전 것은 취소합니다.
            resolve(false)
        }
        service = s
        pending = true
        val runnable = Runnable { handleTimeout() }
        safetyRunnable = runnable
        mainHandler.postDelayed(runnable, SAFETY_TIMEOUT_MS)
    }

    /** 사용자가 "전화 걸기"를 눌렀을 때: 원래대로 전화를 연결합니다. */
    fun approve(): Boolean = resolve(true)

    /** 사용자가 "취소"를 눌렀을 때: 전화를 취소합니다. */
    fun cancel(): Boolean = resolve(false)

    private fun resolve(approve: Boolean): Boolean {
        if (!pending) return false
        pending = false
        val s = service
        service = null
        clearSafetyTimer()
        if (s != null) {
            try {
                if (approve) {
                    s.placeCallUnmodified()
                } else {
                    s.cancelCall()
                }
            } catch (_: Throwable) {
                // 시스템이 이미 처리했거나 바인딩이 끝난 경우: 무시합니다.
            }
        }
        return true
    }

    /** onRedirectionTimeout() 또는 안전 타이머에서 호출: 무조건 취소합니다. */
    fun handleTimeout() {
        if (!pending) return
        pending = false
        val s = service
        service = null
        clearSafetyTimer()
        if (s != null) {
            try {
                s.cancelCall()
            } catch (_: Throwable) {
            }
        }
        val l = listener
        listener = null
        l?.onCallTimedOut()
    }

    /** 서비스가 파괴될 때 호출: 아직 응답하지 않았다면 안전하게 취소합니다. */
    fun onServiceDestroyed(s: CallRedirectionService) {
        if (service !== s) return
        service = null
        if (!pending) return
        pending = false
        clearSafetyTimer()
        try {
            s.cancelCall()
        } catch (_: Throwable) {
        }
        val l = listener
        listener = null
        l?.onCallTimedOut()
    }

    private fun clearSafetyTimer() {
        val r = safetyRunnable
        if (r != null) {
            mainHandler.removeCallbacks(r)
        }
        safetyRunnable = null
    }
}
