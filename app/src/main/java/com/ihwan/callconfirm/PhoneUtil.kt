package com.ihwan.callconfirm

import android.content.Context
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

/** 전화번호 추출·정리·긴급번호 판별·하이픈 포맷을 담당합니다. */
object PhoneUtil {

    /** 통신사와 무관하게 항상 통과시킬 긴급·안내 번호 목록 */
    private val EMERGENCY_NUMBERS = setOf(
        "000", "110", "111", "112", "113", "114", "115", "116", "117", "118", "119",
        "122", "125", "128", "911", "999"
    )

    /** tel:01012345678 형태의 Uri에서 전화번호 부분만 꺼냅니다. */
    fun extractNumber(handle: Uri): String {
        val part = handle.schemeSpecificPart ?: return ""
        val decoded = Uri.decode(part)
        return decoded.substringBefore(';').trim()
    }

    /** 숫자와 맨 앞 '+'만 남깁니다. */
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.isEmpty()) return trimmed
        return if (hasPlus) "+$digits" else digits
    }

    /** 긴급번호 여부 (하드코딩 목록 + 시스템 긴급번호 목록) */
    fun isEmergency(context: Context, raw: String): Boolean {
        val digits = raw.filter { it in '0'..'9' }
        if (digits.isEmpty()) return false
        if (EMERGENCY_NUMBERS.contains(digits)) return true
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (tm != null) {
            try {
                if (tm.isEmergencyNumber(digits)) return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    /** 국가 형식에 맞게 하이픈을 넣어 보기 좋게 만듭니다. 실패하면 원본을 돌려줍니다. */
    fun format(context: Context, number: String): String {
        if (number.isEmpty()) return ""
        val iso = countryIso(context)
        val formatted = try {
            PhoneNumberUtils.formatNumber(number, iso)
        } catch (_: Throwable) {
            null
        }
        return if (formatted.isNullOrEmpty()) number else formatted
    }

    private fun countryIso(context: Context): String {
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val sim: String? = tm?.simCountryIso
            if (sim != null && sim.length == 2) {
                return sim.uppercase(Locale.ROOT)
            }
        } catch (_: Throwable) {
        }
        val localeCountry = Locale.getDefault().country
        if (localeCountry.length == 2) return localeCountry
        return "KR"
    }
}
