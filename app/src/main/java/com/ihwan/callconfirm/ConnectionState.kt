package com.ihwan.callconfirm

import android.Manifest
import android.app.KeyguardManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import java.util.Locale

/** 블루투스 기기 정보 (주소 + 이름) */
data class BtDevice(val address: String, val name: String) {
    /** 목록에서 보여 줄 이름 (이름이 없으면 주소) */
    val label: String get() = name.ifBlank { address }
}

/** 블루투스 · 차량(안드로이드 오토) · 잠금 상태를 확인합니다. */
object ConnectionState {

    /** 브로드캐스트로 캐싱한 연결 정보의 유효 시간 (6시간) */
    private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L

    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return try {
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    /** 블루투스 통화 기기(헤드셋/A2DP/SCO 등)가 하나라도 연결되어 있는지 */
    fun isBluetoothCallDeviceConnected(context: Context): Boolean {
        // 1) 오디오 출력 장치 목록에 블루투스 기기가 있으면 연결된 것으로 판단 (권한 불필요)
        if (bluetoothAudioDevices(context).isNotEmpty()) return true
        // 2) 브로드캐스트로 캐싱해 둔 ACL 연결 기기가 있으면 연결된 것으로 판단
        if (readCachedConnected(context).isNotEmpty()) return true
        // 3) 블루투스 프로필 연결 상태로 한 번 더 확인 (Android 12+ 는 권한 필요)
        return isBluetoothProfileConnected(context)
    }

    /**
     * 블루투스 자동 건너뛰기 판정.
     * @return 건너뛸 이유(진단 기록용 문자열) 또는 null(건너뛰지 않고 확인창 표시)
     */
    fun bluetoothSkipReason(
        context: Context,
        mode: String,
        selectedDevices: Set<String>
    ): String? {
        if (mode == AppPrefs.BT_MODE_SELECTED) {
            if (selectedDevices.isEmpty()) return null
            val hit = findConnectedSelectedDevice(context, selectedDevices) ?: return null
            val label = hit.name.ifBlank { hit.address }
            return "선택한 블루투스($label) → 건너뜀"
        }
        return if (isBluetoothCallDeviceConnected(context)) "블루투스 연결됨 → 건너뜀" else null
    }

    /** 선택한 기기 중 지금 실제로 연결된 기기가 있는지 */
    fun isSelectedBluetoothConnected(context: Context, selectedDevices: Set<String>): Boolean {
        return findConnectedSelectedDevice(context, selectedDevices) != null
    }

    /** 현재 연결된 블루투스 기기 목록 (오디오 출력 장치 + 브로드캐스트 캐시 결합) */
    fun connectedBluetoothDevices(context: Context): List<BtDevice> {
        val result = ArrayList<BtDevice>()
        val seenAddresses = HashSet<String>()
        val seenNames = HashSet<String>()
        var audioHasResolvedAddress = false

        for (device in bluetoothAudioDevices(context)) {
            val addr = device.address
            val name = device.name
            if (isUsableAddress(addr)) {
                audioHasResolvedAddress = true
                val key = addr.uppercase(Locale.ROOT)
                if (seenAddresses.add(key)) {
                    result.add(BtDevice(addr, name))
                    if (name.isNotBlank()) seenNames.add(name.uppercase(Locale.ROOT))
                }
            } else if (name.isNotBlank()) {
                val key = name.uppercase(Locale.ROOT)
                if (seenNames.add(key)) {
                    result.add(BtDevice(addr, name))
                }
            }
        }

        // 오디오 장치에서 주소를 정확히 얻지 못했을 때만 브로드캐스트 캐시를 보탠다.
        if (!audioHasResolvedAddress) {
            for (cached in readCachedConnected(context)) {
                val addrKey = cached.address.uppercase(Locale.ROOT)
                val nameKey = cached.name.uppercase(Locale.ROOT)
                if (cached.address.isNotEmpty() && seenAddresses.contains(addrKey)) continue
                if (cached.name.isNotEmpty() && seenNames.contains(nameKey)) continue
                if (cached.address.isNotEmpty()) seenAddresses.add(addrKey)
                if (cached.name.isNotEmpty()) seenNames.add(nameKey)
                result.add(cached)
            }
        }
        return result
    }

    /** 폰에 페어링(저장)된 블루투스 기기 목록. 권한이 없으면 빈 목록을 돌려줍니다. */
    fun bondedDevices(context: Context): List<BtDevice> {
        if (!hasBluetoothConnectPermission(context)) return emptyList()
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return emptyList()
            val adapter: BluetoothAdapter = manager.adapter ?: return emptyList()
            val out = ArrayList<BtDevice>()
            for (device in adapter.bondedDevices ?: emptySet<BluetoothDevice>()) {
                val address = try {
                    device.address ?: ""
                } catch (_: Throwable) {
                    ""
                }
                val name = try {
                    device.name ?: ""
                } catch (_: Throwable) {
                    ""
                }
                if (address.isBlank() && name.isBlank()) continue
                out.add(BtDevice(address, name))
            }
            out.sortedBy { it.label.lowercase(Locale.ROOT) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 선택 목록에 저장하는 키: "MAC|기기이름" (이름만 직접 입력하면 MAC이 비어 "|기기이름") */
    fun deviceKey(address: String, name: String): String {
        return "${address.trim().uppercase(Locale.ROOT)}|${name.trim()}"
    }

    /** "MAC|기기이름" 또는 같은 형식의 키에서 주소·이름을 분리 */
    fun parseDeviceKey(key: String): BtDevice {
        val sep = key.indexOf('|')
        return if (sep < 0) {
            BtDevice(key, "")
        } else {
            BtDevice(key.substring(0, sep), key.substring(sep + 1))
        }
    }

    /**
     * 선택한 기기와 현재 연결된 기기를 대조해 일치하는 기기를 찾는다.
     * - MAC이 있는 항목("AA:BB:..|이름"): 주소 우선, 이름은 정확히 같을 때만 보조 매칭 (v1.4와 동일)
     * - MAC 없이 이름만 직접 입력한 항목("|PALISADE"): 대소문자 무시 부분 일치(contains),
     *   오디오 장치 productName·ACL 캐시 이름·주소로 찾은 페어링 기기 이름까지 본다 (v1.5)
     */
    private fun findConnectedSelectedDevice(
        context: Context,
        selectedDevices: Set<String>
    ): BtDevice? {
        if (selectedDevices.isEmpty()) return null
        val connected = connectedBluetoothDevices(context)
        if (connected.isEmpty()) return null

        // 연결 기기 이름이 비어 있거나 오디오 장치 이름이 다를 때를 대비해 주소로 페어링 기기 이름을 보완
        val bondedNamesByAddress: Map<String, String> by lazy {
            val map = HashMap<String, String>()
            for (bonded in bondedDevices(context)) {
                if (isUsableAddress(bonded.address) && bonded.name.isNotBlank()) {
                    map[bonded.address.trim().uppercase(Locale.ROOT)] = bonded.name.trim()
                }
            }
            map
        }
        // ACL 브로드캐스트로 캐싱해 둔 연결 기기 이름 (오디오 장치 이름이 다를 때도 부분 매칭에 쓰기 위함)
        val cachedNames: List<String> = readCachedConnected(context)
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }

        for (key in selectedDevices) {
            val target = parseDeviceKey(key)
            val targetAddr = target.address.trim()
            val targetName = target.name.trim()
            if (targetAddr.isBlank() && targetName.isBlank()) continue
            val nameOnlyTarget = !isUsableAddress(targetAddr)
            for (dev in connected) {
                if (!nameOnlyTarget && isUsableAddress(dev.address) &&
                    targetAddr.equals(dev.address, ignoreCase = true)
                ) {
                    return dev
                }
                if (targetName.isBlank()) continue
                if (nameOnlyTarget) {
                    for (candidate in deviceNameCandidates(dev, bondedNamesByAddress)) {
                        if (candidate.contains(targetName, ignoreCase = true)) {
                            return dev
                        }
                    }
                    if (cachedNames.any { it.contains(targetName, ignoreCase = true) }) {
                        return dev
                    }
                } else if (dev.name.isNotBlank() &&
                    targetName.equals(dev.name.trim(), ignoreCase = true)
                ) {
                    return dev
                }
            }
        }
        return null
    }

    /** 비교에 쓸 기기 이름 후보: 연결 기기 자체 이름 + 같은 주소의 페어링 기기 이름 */
    private fun deviceNameCandidates(dev: BtDevice, bondedNamesByAddress: Map<String, String>): List<String> {
        val out = ArrayList<String>(2)
        val name = dev.name.trim()
        if (name.isNotEmpty()) out.add(name)
        if (isUsableAddress(dev.address)) {
            val bonded = bondedNamesByAddress[dev.address.trim().uppercase(Locale.ROOT)]
            if (bonded != null && bonded.isNotBlank() && !bonded.equals(name, ignoreCase = true)) {
                out.add(bonded)
            }
        }
        return out
    }

    private fun bluetoothAudioDevices(context: Context): List<BtDevice> {
        val out = ArrayList<BtDevice>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return out
        try {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            for (device in devices) {
                if (!isBluetoothAudioType(device.type)) continue
                val address = try {
                    device.address ?: ""
                } catch (_: Throwable) {
                    ""
                }
                val name = try {
                    device.productName?.toString() ?: ""
                } catch (_: Throwable) {
                    ""
                }
                out.add(BtDevice(address, name))
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun isBluetoothAudioType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                return true
            }
        }
        return false
    }

    private fun isBluetoothProfileConnected(context: Context): Boolean {
        if (!hasBluetoothConnectPermission(context)) return false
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

    private fun readCachedConnected(context: Context): List<BtDevice> {
        val prefs = AppPrefs(context)
        val now = System.currentTimeMillis()
        val out = ArrayList<BtDevice>()
        for (entry in prefs.connectedBluetoothCache()) {
            val parts = entry.split("|", limit = 3)
            if (parts.size < 3) continue
            val address = parts[0]
            val name = parts[1]
            val time = parts[2].toLongOrNull() ?: 0L
            if (now - time > CACHE_TTL_MS) continue
            if (!isUsableAddress(address) && name.isBlank()) continue
            out.add(BtDevice(address, name))
        }
        return out
    }

    private fun isUsableAddress(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed == "00:00:00:00:00:00") return false
        return MAC_REGEX.matches(trimmed)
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
