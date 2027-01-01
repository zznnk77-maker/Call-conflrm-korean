package com.ihwan.callconfirm

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * "전화 걸까요?" 확인 팝업을 WindowManager 오버레이(TYPE_APPLICATION_OVERLAY)로 직접 표시합니다.
 *
 * Android 14/15+ 및 One UI 의 백그라운드 액티비티 실행 제한(BAL) 때문에 서비스에서
 * startActivity 로 확인창을 띄우면 늦게 뜨거나 아예 뜨지 않을 수 있습니다.
 * SYSTEM_ALERT_WINDOW 권한이 있으면 서비스에서 곧바로 오버레이 창을 붙일 수 있으므로
 * 확인 팝업을 0초 만에 화면에 표시합니다.
 *
 * 기존 v1 레이아웃(activity_confirm)과 뷰 ID(tvName, tvNumber, tvCountdown, pbCountdown,
 * layoutButtons, layoutSlider, btnCancel, btnCall, slideToCall)를 그대로 재사용하며,
 * 버튼/슬라이더/카운트다운 동작도 ConfirmCallActivity 와 동일하게 연결합니다.
 *
 * 모든 WindowManager 조작과 카운트다운은 메인 스레드에서 실행됩니다.
 * (CallRedirectionService 콜백은 시스템이 메인 스레드로 호출합니다.)
 */
class OverlayConfirmController(private val context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs = AppPrefs(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager? =
        appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var rootView: View? = null
    private var tvAvatar: TextView? = null
    private var tvName: TextView? = null
    private var tvNumber: TextView? = null
    private var tvCountdown: TextView? = null
    private var pbCountdown: ProgressBar? = null
    private var layoutButtons: LinearLayout? = null
    private var layoutSlider: LinearLayout? = null
    private var btnCancel: View? = null
    private var btnCall: View? = null
    private var slideToCall: SlideToCallView? = null

    private var attached = false
    private var resolved = false
    private var remainingMs = COUNTDOWN_MS
    private var phoneNumber = ""

    /** 서비스/안전 타이머 쪽에서 시간 초과로 취소되었을 때 */
    private val timeoutListener = object : CallRedirectionBridge.Listener {
        override fun onCallTimedOut() {
            onTimeout()
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (resolved) return
            remainingMs -= TICK_MS
            if (remainingMs < 0L) remainingMs = 0L
            pbCountdown?.progress = ((remainingMs * 1000L) / COUNTDOWN_MS).toInt()
            val seconds = ((remainingMs + 999L) / 1000L).toInt()
            tvCountdown?.text = appContext.getString(R.string.confirm_countdown, seconds)
            if (remainingMs <= 0L) {
                onLocalTimeout()
            } else {
                mainHandler.postDelayed(this, TICK_MS)
            }
        }
    }

    /**
     * 확인 팝업을 오버레이 창으로 직접 붙입니다. (메인 스레드에서 호출)
     * @return true = 오버레이 표시 성공, false = 권한 없음/addView 실패 → 호출자가 액티비티로 폴백
     */
    fun show(number: String, formatted: String, name: String, mode: String): Boolean {
        if (!Settings.canDrawOverlays(appContext)) return false
        val wm = windowManager ?: return false

        // 혹시 남아 있는 이전 오버레이가 있으면 먼저 정리합니다.
        dismissActive()

        // 테마를 입힌 Context 로 인플레이트해야 버튼/색상/스타일이 정상 적용됩니다.
        val themedCtx = ContextThemeWrapper(appContext, R.style.Theme_CallConfirm)
        val view = try {
            LayoutInflater.from(themedCtx).inflate(R.layout.activity_confirm, null)
        } catch (_: Throwable) {
            return false
        }

        rootView = view
        tvAvatar = view.findViewById<TextView>(R.id.tvAvatar)
        tvName = view.findViewById<TextView>(R.id.tvName)
        tvNumber = view.findViewById<TextView>(R.id.tvNumber)
        tvCountdown = view.findViewById<TextView>(R.id.tvCountdown)
        pbCountdown = view.findViewById<ProgressBar>(R.id.pbCountdown)
        layoutButtons = view.findViewById<LinearLayout>(R.id.layoutButtons)
        layoutSlider = view.findViewById<LinearLayout>(R.id.layoutSlider)
        btnCancel = view.findViewById<View>(R.id.btnCancel)
        btnCall = view.findViewById<View>(R.id.btnCall)
        slideToCall = view.findViewById<SlideToCallView>(R.id.slideToCall)

        phoneNumber = number
        remainingMs = COUNTDOWN_MS

        if (name.isNotBlank()) {
            tvName?.text = name
            tvName?.visibility = View.VISIBLE
        } else {
            tvName?.visibility = View.GONE
        }
        tvNumber?.text = if (formatted.isNotBlank()) formatted else number
        ConfirmPopupUi.setAvatar(view, name, number)

        val useSlider = mode == AppPrefs.MODE_SLIDER
        layoutButtons?.visibility = if (useSlider) View.GONE else View.VISIBLE
        layoutSlider?.visibility = if (useSlider) View.VISIBLE else View.GONE

        btnCancel?.setOnClickListener { cancel() }
        btnCall?.setOnClickListener { confirm() }
        slideToCall?.onSlideComplete = { confirm() }

        pbCountdown?.max = 1000
        pbCountdown?.progress = 1000
        tvCountdown?.text = appContext.getString(R.string.confirm_countdown, 5)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        return try {
            wm.addView(view, params)
            attached = true
            resolved = false
            active = this
            CallRedirectionBridge.setListener(timeoutListener)
            mainHandler.postDelayed(ticker, TICK_MS)
            ConfirmPopupUi.animateIn(view)
            prefs.recordEvent(phoneNumber, "오버레이 표시됨")
            true
        } catch (_: Throwable) {
            // addView 실패: 붙지 않은 상태로 정리하고 호출자가 액티비티로 폴백합니다.
            attached = false
            rootView = null
            clearViewRefs()
            false
        }
    }

    /** "전화 걸기" 버튼 / 밀어서 걸기 완료 */
    fun confirm() {
        if (resolved) return
        resolved = true
        stopTicker()
        CallRedirectionBridge.setListener(null)
        dismiss()
        if (CallRedirectionBridge.approve()) {
            prefs.recordEvent(phoneNumber, "연결됨(버튼)")
            Toast.makeText(appContext, R.string.toast_call_placed, Toast.LENGTH_SHORT).show()
        }
    }

    /** "취소" 버튼 */
    fun cancel() {
        if (resolved) return
        resolved = true
        stopTicker()
        CallRedirectionBridge.setListener(null)
        dismiss()
        if (CallRedirectionBridge.cancel()) {
            prefs.recordCancel()
            prefs.recordEvent(phoneNumber, "취소됨(버튼)")
            Toast.makeText(appContext, R.string.toast_cancelled, Toast.LENGTH_SHORT).show()
        }
    }

    /** 브리지(onRedirectionTimeout / 안전 타이머)가 시간 초과로 취소했을 때 */
    fun onTimeout() {
        if (resolved) return
        resolved = true
        stopTicker()
        CallRedirectionBridge.setListener(null)
        dismiss()
        prefs.recordCancel()
        prefs.recordEvent(phoneNumber, "취소됨(시간초과)")
        Toast.makeText(appContext, R.string.toast_timeout, Toast.LENGTH_SHORT).show()
    }

    /** 5초 로컬 카운트다운이 0이 되었을 때 */
    private fun onLocalTimeout() {
        if (resolved) return
        resolved = true
        stopTicker()
        CallRedirectionBridge.setListener(null)
        dismiss()
        if (CallRedirectionBridge.cancel()) {
            prefs.recordCancel()
            prefs.recordEvent(phoneNumber, "취소됨(시간초과)")
        }
        Toast.makeText(appContext, R.string.toast_timeout, Toast.LENGTH_SHORT).show()
    }

    /** 서비스가 파괴될 때 안전하게 오버레이를 제거합니다. */
    fun onDestroy() {
        if (!resolved && CallRedirectionBridge.isPending) {
            resolved = true
            stopTicker()
            CallRedirectionBridge.setListener(null)
            dismiss()
            prefs.recordCancel()
            prefs.recordEvent(phoneNumber, "취소됨(시간초과)")
            Toast.makeText(appContext, R.string.toast_timeout, Toast.LENGTH_SHORT).show()
            return
        }
        resolved = true
        stopTicker()
        CallRedirectionBridge.setListener(null)
        dismiss()
    }

    /** 오버레이 창을 메인 스레드에서 안전하게 제거합니다. */
    fun dismiss() {
        val view = rootView ?: return
        rootView = null
        clearViewRefs()
        if (active === this) active = null
        if (!attached) return
        attached = false
        val wm = windowManager
        if (wm != null) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Throwable) {
                try {
                    wm.removeView(view)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun stopTicker() {
        mainHandler.removeCallbacks(ticker)
    }

    private fun clearViewRefs() {
        tvAvatar = null
        tvName = null
        tvNumber = null
        tvCountdown = null
        pbCountdown = null
        layoutButtons = null
        layoutSlider = null
        btnCancel = null
        btnCall = null
        slideToCall = null
    }

    companion object {
        private const val COUNTDOWN_MS = 5000L
        private const val TICK_MS = 50L

        private var active: OverlayConfirmController? = null

        /** 남아 있는 오버레이가 있으면 제거합니다. */
        fun dismissActive() {
            active?.dismiss()
            active = null
        }
    }
}
