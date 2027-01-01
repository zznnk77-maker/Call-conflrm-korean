package com.ihwan.callconfirm

import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import java.util.Locale

/**
 * v1.4 iOS 스타일 확인 팝업을 오버레이(OverlayConfirmController)와
 * 폴백 액티비티(ConfirmCallActivity)가 똑같이 꾸미도록 돕는 공용 도구입니다.
 */
object ConfirmPopupUi {

    /** 아바타에 넣을 이니셜: 이름이 있으면 첫 글자, 없으면 번호 끝 2자리 */
    fun initial(name: String, number: String): String {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            return trimmed.substring(0, 1).uppercase(Locale.ROOT)
        }
        val digits = number.filter { it in '0'..'9' }
        return when {
            digits.length >= 2 -> digits.takeLast(2)
            digits.isNotEmpty() -> digits
            else -> "#"
        }
    }

    fun setAvatar(root: View, name: String, number: String) {
        val avatar = root.findViewById<TextView>(R.id.tvAvatar)
        avatar?.text = initial(name, number)
    }

    /** 살짝 아래에서 올라오며 페이드인 (200ms) */
    fun animateIn(root: View) {
        val card: View = root.findViewById<View>(R.id.cardRoot) ?: root
        val density = root.resources.displayMetrics.density
        card.alpha = 0f
        card.translationY = 28f * density
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }
}
