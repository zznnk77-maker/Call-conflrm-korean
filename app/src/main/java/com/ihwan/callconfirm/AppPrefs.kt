package com.ihwan.callconfirm

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 앱 설정과 차단 통계를 SharedPreferences에 저장합니다.
 * 모든 데이터는 기기 안에만 저장됩니다.
 */
class AppPrefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 발신 확인 켜기/끄기 */
    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, true)
        set(value) {
            sp.edit().putBoolean(KEY_ENABLED, value).apply()
        }

    /** 확인 방식: MODE_BUTTONS 또는 MODE_SLIDER */
    var confirmMode: String
        get() = sp.getString(KEY_MODE, MODE_BUTTONS) ?: MODE_BUTTONS
        set(value) {
            sp.edit().putString(KEY_MODE, value).apply()
        }

    /** 블루투스 통화 기기 연결 시 자동 건너뛰기 */
    var skipBluetooth: Boolean
        get() = sp.getBoolean(KEY_SKIP_BLUETOOTH, true)
        set(value) {
            sp.edit().putBoolean(KEY_SKIP_BLUETOOTH, value).apply()
        }

    /** 블루투스 건너뛰기 방식: BT_MODE_ALL(모든 기기) 또는 BT_MODE_SELECTED(선택한 기기만) */
    var bluetoothSkipMode: String
        get() = sp.getString(KEY_BLUETOOTH_MODE, BT_MODE_ALL) ?: BT_MODE_ALL
        set(value) {
            sp.edit().putString(KEY_BLUETOOTH_MODE, value).apply()
        }

    /** 선택한 블루투스 기기 집합. 항목 형식은 "MAC|기기이름", 이름만 직접 입력한 항목은 "|기기이름" (v1.5) */
    var selectedBluetoothDevices: Set<String>
        get() = sp.getStringSet(KEY_SELECTED_BLUETOOTH, emptySet())?.toSet() ?: emptySet()
        set(value) {
            sp.edit().putStringSet(KEY_SELECTED_BLUETOOTH, value).apply()
        }

    /**
     * 블루투스 연결 브로드캐스트(ACL_CONNECTED/DISCONNECTED)로 캐싱한 현재 연결 기기 목록.
     * 항목 형식은 "MAC|기기이름|연결시각(ms)".
     */
    fun connectedBluetoothCache(): Set<String> =
        sp.getStringSet(KEY_BT_CONNECTED_CACHE, emptySet())?.toSet() ?: emptySet()

    fun addConnectedBluetooth(address: String, name: String) {
        val addr = address.trim().uppercase(Locale.ROOT)
        if (addr.isEmpty()) return
        val now = System.currentTimeMillis()
        val next = connectedBluetoothCache()
            .filter { !entryAddress(it).equals(addr, ignoreCase = true) }
            .toMutableSet()
        next.add("$addr|${name.trim()}|$now")
        sp.edit().putStringSet(KEY_BT_CONNECTED_CACHE, next).apply()
    }

    fun removeConnectedBluetooth(address: String) {
        val addr = address.trim().uppercase(Locale.ROOT)
        if (addr.isEmpty()) return
        val next = connectedBluetoothCache()
            .filter { !entryAddress(it).equals(addr, ignoreCase = true) }
            .toSet()
        sp.edit().putStringSet(KEY_BT_CONNECTED_CACHE, next).apply()
    }

    fun clearConnectedBluetooth() {
        sp.edit().putStringSet(KEY_BT_CONNECTED_CACHE, emptySet()).apply()
    }

    private fun entryAddress(entry: String): String = entry.substringBefore('|')

    /** 안드로이드 오토(차량 모드) 연결 시 자동 건너뛰기 */
    var skipCar: Boolean
        get() = sp.getBoolean(KEY_SKIP_CAR, true)
        set(value) {
            sp.edit().putBoolean(KEY_SKIP_CAR, value).apply()
        }

    /** 화면 잠김 시 자동 건너뛰기 */
    var skipLocked: Boolean
        get() = sp.getBoolean(KEY_SKIP_LOCKED, true)
        set(value) {
            sp.edit().putBoolean(KEY_SKIP_LOCKED, value).apply()
        }

    private var storedDate: String
        get() = sp.getString(KEY_TODAY_DATE, "") ?: ""
        set(value) {
            sp.edit().putString(KEY_TODAY_DATE, value).apply()
        }

    private var storedTodayCount: Int
        get() = sp.getInt(KEY_TODAY_COUNT, 0)
        set(value) {
            sp.edit().putInt(KEY_TODAY_COUNT, value).apply()
        }

    /** 오늘 취소(차단)한 횟수 */
    val todayCount: Int
        get() = if (storedDate == today()) storedTodayCount else 0

    /** 누적 취소(차단) 횟수 */
    val totalCount: Int
        get() = sp.getInt(KEY_TOTAL_COUNT, 0)

    /** 진단용 마지막 동작 기록 ("HH:mm:ss · 번호 일부 · 결과") — 비어 있으면 아직 기록 없음 */
    val lastEvent: String
        get() = sp.getString(KEY_LAST_EVENT, "") ?: ""

    /** 진단용으로 마지막 동작을 1줄 기록합니다. 예: "16:31:02 · 끝 5678 · 오버레이 표시됨" */
    fun recordEvent(number: String, result: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(Date())
        val line = "$time · ${briefNumber(number)} · $result"
        sp.edit().putString(KEY_LAST_EVENT, line).apply()
    }

    /** 번호 전체는 남기지 않고 끝 4자리만 진단 기록에 씁니다. */
    private fun briefNumber(number: String): String {
        val digits = number.filter { it in '0'..'9' }
        if (digits.isEmpty()) return "번호 없음"
        return if (digits.length <= 4) digits else "끝 " + digits.takeLast(4)
    }

    /** 취소 1회를 기록합니다. 날짜가 바뀌면 오늘 횟수는 새로 셉니다. */
    fun recordCancel() {
        val day = today()
        val nextToday = (if (storedDate == day) storedTodayCount else 0) + 1
        val nextTotal = totalCount + 1
        sp.edit()
            .putString(KEY_TODAY_DATE, day)
            .putInt(KEY_TODAY_COUNT, nextToday)
            .putInt(KEY_TOTAL_COUNT, nextTotal)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "call_confirm_prefs"
        const val MODE_BUTTONS = "buttons"
        const val MODE_SLIDER = "slider"
        const val BT_MODE_ALL = "all"
        const val BT_MODE_SELECTED = "selected"

        private const val KEY_ENABLED = "enabled"
        private const val KEY_MODE = "confirm_mode"
        private const val KEY_SKIP_BLUETOOTH = "skip_bluetooth"
        private const val KEY_BLUETOOTH_MODE = "bluetooth_skip_mode"
        private const val KEY_SELECTED_BLUETOOTH = "selected_bluetooth_devices"
        private const val KEY_BT_CONNECTED_CACHE = "bt_connected_cache"
        private const val KEY_SKIP_CAR = "skip_car"
        private const val KEY_SKIP_LOCKED = "skip_locked"
        private const val KEY_TODAY_DATE = "today_date"
        private const val KEY_TODAY_COUNT = "today_count"
        private const val KEY_TOTAL_COUNT = "total_count"
        private const val KEY_LAST_EVENT = "last_event"

        fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date())
    }
}
