package com.ihwan.callconfirm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * "전화 걸까요?" 확인 팝업 화면.
 * 5초 카운트다운 동안 아무것도 하지 않으면 자동으로 전화를 취소합니다.
 */
class ConfirmCallActivity : Activity() {

    private lateinit var tvName: TextView
    private lateinit var tvNumber: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var pbCountdown: ProgressBar
    private lateinit var layoutButtons: LinearLayout
    private lateinit var layoutSlider: LinearLayout
    private lateinit var btnCancel: View
    private lateinit var btnCall: View
    private lateinit var slideToCall: SlideToCallView

    private val handler = Handler(Looper.getMainLooper())
    private var remainingMs = COUNTDOWN_MS
    private var preview = false
    private var resolved = false

    /** 서비스/안전 타이머 쪽에서 시간 초과로 취소되었을 때 */
    private val timeoutListener = object : CallRedirectionBridge.Listener {
        override fun onCallTimedOut() {
            if (preview || resolved) return
            resolved = true
            AppPrefs(this@ConfirmCallActivity).recordCancel()
            finishWithToast(getString(R.string.toast_timeout))
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            remainingMs -= TICK_MS
            if (remainingMs < 0L) remainingMs = 0L
            pbCountdown.progress = ((remainingMs * 1000L) / COUNTDOWN_MS).toInt()
            val seconds = ((remainingMs + 999L) / 1000L).toInt()
            tvCountdown.text = getString(R.string.confirm_countdown, seconds)
            if (remainingMs <= 0L) {
                onLocalTimeout()
            } else {
                handler.postDelayed(this, TICK_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_confirm)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val incoming: Intent? = getIntent()
        if (incoming == null) {
            finish()
            return
        }

        preview = incoming.getBooleanExtra(EXTRA_PREVIEW, false)
        val number = incoming.getStringExtra(EXTRA_NUMBER) ?: ""
        val formatted = incoming.getStringExtra(EXTRA_FORMATTED) ?: number
        val name = incoming.getStringExtra(EXTRA_NAME) ?: ""
        val mode = incoming.getStringExtra(EXTRA_MODE) ?: AppPrefs.MODE_BUTTONS

        // 실제 전화인데 이미 취소/처리된 상태라면 창을 닫습니다.
        if (!preview && !CallRedirectionBridge.isPending) {
            finish()
            return
        }

        tvName = findViewById(R.id.tvName)
        tvNumber = findViewById(R.id.tvNumber)
        tvCountdown = findViewById(R.id.tvCountdown)
        pbCountdown = findViewById(R.id.pbCountdown)
        layoutButtons = findViewById(R.id.layoutButtons)
        layoutSlider = findViewById(R.id.layoutSlider)
        btnCancel = findViewById(R.id.btnCancel)
        btnCall = findViewById(R.id.btnCall)
        slideToCall = findViewById(R.id.slideToCall)

        if (name.isNotBlank()) {
            tvName.text = name
            tvName.visibility = View.VISIBLE
        } else {
            tvName.visibility = View.GONE
        }
        tvNumber.text = if (formatted.isNotBlank()) formatted else number
        val cardRoot = findViewById<View>(R.id.cardRoot)
        ConfirmPopupUi.setAvatar(cardRoot, name, number)

        val useSlider = mode == AppPrefs.MODE_SLIDER
        layoutButtons.visibility = if (useSlider) View.GONE else View.VISIBLE
        layoutSlider.visibility = if (useSlider) View.VISIBLE else View.GONE

        btnCancel.setOnClickListener { resolveAndFinish(approve = false) }
        btnCall.setOnClickListener { resolveAndFinish(approve = true) }
        slideToCall.onSlideComplete = { resolveAndFinish(approve = true) }

        pbCountdown.max = 1000
        pbCountdown.progress = 1000
        tvCountdown.text = getString(R.string.confirm_countdown, 5)
        ConfirmPopupUi.animateIn(cardRoot)
    }

    override fun onStart() {
        super.onStart()
        if (!preview) {
            CallRedirectionBridge.setListener(timeoutListener)
            if (!CallRedirectionBridge.isPending) {
                finish()
                return
            }
        }
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, TICK_MS)
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (!preview) {
            CallRedirectionBridge.setListener(null)
        }
        super.onDestroy()
    }

    /** 5초 카운트다운이 0이 되었을 때 */
    private fun onLocalTimeout() {
        if (resolved) return
        if (preview) {
            finishWithToast(getString(R.string.toast_preview_timeout))
            return
        }
        resolved = true
        val cancelled = CallRedirectionBridge.cancel()
        if (cancelled) {
            AppPrefs(this).recordCancel()
        }
        finishWithToast(getString(R.string.toast_timeout))
    }

    private fun resolveAndFinish(approve: Boolean) {
        if (resolved) return
        if (preview) {
            val msg = if (approve) {
                getString(R.string.toast_preview_call)
            } else {
                getString(R.string.toast_preview_cancel)
            }
            finishWithToast(msg)
            return
        }
        resolved = true
        if (approve) {
            if (CallRedirectionBridge.approve()) {
                finishWithToast(getString(R.string.toast_call_placed))
            } else {
                finish()
            }
        } else {
            if (CallRedirectionBridge.cancel()) {
                AppPrefs(this).recordCancel()
                finishWithToast(getString(R.string.toast_cancelled))
            } else {
                finish()
            }
        }
    }

    private fun finishWithToast(message: String) {
        resolved = true
        handler.removeCallbacks(ticker)
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_PREVIEW = "extra_preview"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_FORMATTED = "extra_formatted"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_MODE = "extra_mode"

        private const val COUNTDOWN_MS = 5000L
        private const val TICK_MS = 50L

        /** 실제 전화 없이 확인창을 체험하는 미리보기용 Intent */
        fun previewIntent(context: Context, mode: String): Intent {
            return Intent(context, ConfirmCallActivity::class.java).apply {
                putExtra(EXTRA_PREVIEW, true)
                putExtra(EXTRA_NUMBER, "01012345678")
                putExtra(EXTRA_FORMATTED, "010-1234-5678")
                putExtra(EXTRA_NAME, "홍길동")
                putExtra(EXTRA_MODE, mode)
            }
        }
    }
}
