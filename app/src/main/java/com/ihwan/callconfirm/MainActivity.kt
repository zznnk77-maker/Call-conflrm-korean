package com.ihwan.callconfirm

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** 메인 설정 화면 (100% 한글) */
class MainActivity : Activity() {

    private lateinit var prefs: AppPrefs

    private lateinit var swEnabled: Switch
    private lateinit var tvRoleStatus: TextView
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvContactsStatus: TextView
    private lateinit var tvBluetoothStatus: TextView
    private lateinit var rowRole: View
    private lateinit var rowOverlay: View
    private lateinit var rowContacts: View
    private lateinit var rowBluetooth: View
    private lateinit var rgMode: RadioGroup
    private lateinit var rbButtons: RadioButton
    private lateinit var rbSlider: RadioButton
    private lateinit var btnPreview: Button
    private lateinit var swSkipBluetooth: Switch
    private lateinit var swSkipCar: Switch
    private lateinit var swSkipLocked: Switch
    private lateinit var layoutBluetoothOptions: View
    private lateinit var rgBluetoothMode: RadioGroup
    private lateinit var rbBtAll: RadioButton
    private lateinit var rbBtSelected: RadioButton
    private lateinit var layoutBtSelected: View
    private lateinit var tvBtGuide: TextView
    private lateinit var btnBtPermission: Button
    private lateinit var tvBtEmpty: TextView
    private lateinit var layoutBtDevices: LinearLayout
    private lateinit var layoutBtCustomDevices: LinearLayout
    private lateinit var etBtNameInput: EditText
    private lateinit var btnBtAddName: Button
    private lateinit var tvBtSelectedSummary: TextView
    private var updatingBtUi = false
    private lateinit var tvTodayCount: TextView
    private lateinit var tvTotalCount: TextView
    private lateinit var tvLastEvent: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = AppPrefs(this)
        setContentView(R.layout.activity_main)

        swEnabled = findViewById(R.id.swEnabled)
        tvRoleStatus = findViewById(R.id.tvRoleStatus)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvContactsStatus = findViewById(R.id.tvContactsStatus)
        tvBluetoothStatus = findViewById(R.id.tvBluetoothStatus)
        rowRole = findViewById(R.id.rowRole)
        rowOverlay = findViewById(R.id.rowOverlay)
        rowContacts = findViewById(R.id.rowContacts)
        rowBluetooth = findViewById(R.id.rowBluetooth)
        rgMode = findViewById(R.id.rgMode)
        rbButtons = findViewById(R.id.rbButtons)
        rbSlider = findViewById(R.id.rbSlider)
        btnPreview = findViewById(R.id.btnPreview)
        swSkipBluetooth = findViewById(R.id.swSkipBluetooth)
        swSkipCar = findViewById(R.id.swSkipCar)
        swSkipLocked = findViewById(R.id.swSkipLocked)
        layoutBluetoothOptions = findViewById(R.id.layoutBluetoothOptions)
        rgBluetoothMode = findViewById(R.id.rgBluetoothMode)
        rbBtAll = findViewById(R.id.rbBtAll)
        rbBtSelected = findViewById(R.id.rbBtSelected)
        layoutBtSelected = findViewById(R.id.layoutBtSelected)
        tvBtGuide = findViewById(R.id.tvBtGuide)
        btnBtPermission = findViewById(R.id.btnBtPermission)
        tvBtEmpty = findViewById(R.id.tvBtEmpty)
        layoutBtDevices = findViewById(R.id.layoutBtDevices)
        layoutBtCustomDevices = findViewById(R.id.layoutBtCustomDevices)
        etBtNameInput = findViewById(R.id.etBtNameInput)
        btnBtAddName = findViewById(R.id.btnBtAddName)
        tvBtSelectedSummary = findViewById(R.id.tvBtSelectedSummary)
        tvTodayCount = findViewById(R.id.tvTodayCount)
        tvTotalCount = findViewById(R.id.tvTotalCount)
        tvLastEvent = findViewById(R.id.tvLastEvent)

        swEnabled.setOnCheckedChangeListener { _, isChecked -> prefs.enabled = isChecked }
        swSkipBluetooth.setOnCheckedChangeListener { _, isChecked ->
            if (updatingBtUi) return@setOnCheckedChangeListener
            prefs.skipBluetooth = isChecked
            updateBluetoothOptionsUi()
        }
        swSkipCar.setOnCheckedChangeListener { _, isChecked -> prefs.skipCar = isChecked }
        swSkipLocked.setOnCheckedChangeListener { _, isChecked -> prefs.skipLocked = isChecked }

        rgBluetoothMode.setOnCheckedChangeListener { _, checkedId ->
            if (updatingBtUi) return@setOnCheckedChangeListener
            prefs.bluetoothSkipMode = if (checkedId == R.id.rbBtSelected) {
                AppPrefs.BT_MODE_SELECTED
            } else {
                AppPrefs.BT_MODE_ALL
            }
            updateBluetoothOptionsUi()
        }

        btnBtPermission.setOnClickListener { requestBluetoothPermission() }

        // v1.5: 블루투스 기기 이름을 직접 입력해 추가 (페어링 전·권한 없음·블루투스 꺼짐 상태에서도 동작)
        btnBtAddName.setOnClickListener { addCustomBluetoothName() }
        etBtNameInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addCustomBluetoothName()
                true
            } else {
                false
            }
        }

        rgMode.setOnCheckedChangeListener { _, checkedId ->
            prefs.confirmMode = if (checkedId == R.id.rbSlider) AppPrefs.MODE_SLIDER else AppPrefs.MODE_BUTTONS
        }

        rowRole.setOnClickListener { requestRedirectionRole() }
        rowOverlay.setOnClickListener { openOverlaySettings() }
        rowContacts.setOnClickListener { requestContactsPermission() }
        rowBluetooth.setOnClickListener { requestBluetoothPermission() }

        btnPreview.setOnClickListener {
            val mode = if (rbSlider.isChecked) AppPrefs.MODE_SLIDER else AppPrefs.MODE_BUTTONS
            startActivity(ConfirmCallActivity.previewIntent(this, mode))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        updatingBtUi = true
        swEnabled.isChecked = prefs.enabled
        swSkipBluetooth.isChecked = prefs.skipBluetooth
        swSkipCar.isChecked = prefs.skipCar
        swSkipLocked.isChecked = prefs.skipLocked

        if (prefs.confirmMode == AppPrefs.MODE_SLIDER) {
            rbSlider.isChecked = true
        } else {
            rbButtons.isChecked = true
        }
        if (prefs.bluetoothSkipMode == AppPrefs.BT_MODE_SELECTED) {
            rbBtSelected.isChecked = true
        } else {
            rbBtAll.isChecked = true
        }
        updatingBtUi = false

        updateRoleStatus()
        updateOverlayStatus()
        updateContactsStatus()
        updateBluetoothStatus()
        updateBluetoothOptionsUi()

        tvTodayCount.text = getString(R.string.count_format, prefs.todayCount)
        tvTotalCount.text = getString(R.string.count_format, prefs.totalCount)

        val last = prefs.lastEvent
        val lastText = if (last.isBlank()) getString(R.string.last_event_none) else last
        tvLastEvent.text = getString(R.string.last_event_format, lastText)
    }

    private fun bindStatus(
        view: TextView,
        ok: Boolean,
        okLabel: Int = R.string.status_ok,
        needLabel: Int = R.string.status_need
    ) {
        if (ok) {
            view.text = getString(okLabel)
            view.setTextColor(getColor(R.color.success))
        } else {
            view.text = getString(needLabel)
            view.setTextColor(getColor(R.color.warning))
        }
    }

    // ---- 기본 발신 전환 앱 역할 ----

    private fun roleManagerOrNull(): RoleManager? {
        return try {
            getSystemService(RoleManager::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private fun updateRoleStatus() {
        val rm = roleManagerOrNull()
        if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)) {
            tvRoleStatus.text = getString(R.string.status_unsupported)
            tvRoleStatus.setTextColor(getColor(R.color.warning))
            return
        }
        bindStatus(tvRoleStatus, rm.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION))
    }

    private fun requestRedirectionRole() {
        val rm = roleManagerOrNull()
        if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)) {
            Toast.makeText(this, R.string.toast_role_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        if (rm.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION)) {
            Toast.makeText(this, R.string.toast_role_already, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_REDIRECTION), REQ_ROLE)
        } catch (_: Throwable) {
            Toast.makeText(this, R.string.toast_role_failed, Toast.LENGTH_LONG).show()
        }
    }

    // ---- 다른 앱 위에 표시 ----

    private fun updateOverlayStatus() {
        bindStatus(tvOverlayStatus, Settings.canDrawOverlays(this))
    }

    private fun openOverlaySettings() {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                startActivity(intent)
            } catch (_: Throwable) {
                Toast.makeText(this, R.string.toast_settings_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---- 연락처 권한 ----

    private fun updateContactsStatus() {
        val granted = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        bindStatus(tvContactsStatus, granted, okLabel = R.string.status_ok, needLabel = R.string.status_optional)
    }

    private fun requestContactsPermission() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.toast_contacts_already, Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
    }

    // ---- 블루투스 예외 기기 선택 (v1.4 → v1.5 이름 직접 입력) ----

    private fun updateBluetoothOptionsUi() {
        if (updatingBtUi) return
        val masterOn = prefs.skipBluetooth
        layoutBluetoothOptions.visibility = if (masterOn) View.VISIBLE else View.GONE
        if (!masterOn) return

        val selectedMode = prefs.bluetoothSkipMode == AppPrefs.BT_MODE_SELECTED
        updatingBtUi = true
        if (selectedMode) rbBtSelected.isChecked = true else rbBtAll.isChecked = true
        updatingBtUi = false

        layoutBtSelected.visibility = if (selectedMode) View.VISIBLE else View.GONE
        if (!selectedMode) return

        val hasPermission = ConnectionState.hasBluetoothConnectPermission(this)
        tvBtGuide.visibility = if (hasPermission) View.GONE else View.VISIBLE
        btnBtPermission.visibility = if (hasPermission) View.GONE else View.VISIBLE
        tvBtSelectedSummary.visibility = View.VISIBLE
        buildBluetoothDeviceList()
        updateBtSelectedSummary()
    }

    private fun buildBluetoothDeviceList() {
        val selected = prefs.selectedBluetoothDevices
        buildCustomBluetoothList(selected)

        layoutBtDevices.removeAllViews()
        if (!ConnectionState.hasBluetoothConnectPermission(this)) {
            tvBtEmpty.visibility = View.GONE
            layoutBtDevices.visibility = View.GONE
            return
        }
        val devices = ConnectionState.bondedDevices(this)
        if (devices.isEmpty()) {
            tvBtEmpty.visibility = View.VISIBLE
            layoutBtDevices.visibility = View.GONE
            return
        }
        tvBtEmpty.visibility = View.GONE
        layoutBtDevices.visibility = View.VISIBLE
        val connected = ConnectionState.connectedBluetoothDevices(this)
        val pad = (8 * resources.displayMetrics.density).toInt()
        for (dev in devices) {
            val key = ConnectionState.deviceKey(dev.address, dev.name)
            val isConnected = connected.any { c ->
                (dev.address.isNotBlank() && c.address.isNotBlank() &&
                    dev.address.equals(c.address, ignoreCase = true)) ||
                    (dev.name.isNotBlank() && c.name.isNotBlank() &&
                        dev.name.equals(c.name, ignoreCase = true))
            }
            val cb = CheckBox(this)
            val secondLine = if (isConnected) {
                "${dev.address}  ·  ${getString(R.string.bt_connected_now)}"
            } else {
                dev.address
            }
            cb.text = if (dev.address.isBlank()) dev.label else "${dev.label}\n$secondLine"
            cb.textSize = 15f
            cb.setTextColor(getColor(R.color.text_primary))
            cb.buttonTintList = ColorStateList.valueOf(getColor(R.color.accent))
            cb.setLineSpacing(0f, 1.15f)
            cb.setPadding(pad, pad, pad, pad)
            cb.isChecked = selected.contains(key)
            cb.setOnCheckedChangeListener { _, checked ->
                onBluetoothDeviceToggled(key, checked)
            }
            layoutBtDevices.addView(cb)
        }
    }

    /** v1.5: MAC 없이 이름만 직접 입력해 둔 항목 목록 ("|PALISADE") */
    private fun buildCustomBluetoothList(selected: Set<String>) {
        layoutBtCustomDevices.removeAllViews()
        val custom = selected
            .map { ConnectionState.parseDeviceKey(it) }
            .filter { it.address.isBlank() && it.name.isNotBlank() }
            .distinctBy { it.name.lowercase() }
            .sortedBy { it.name.lowercase() }
        if (custom.isEmpty()) {
            layoutBtCustomDevices.visibility = View.GONE
            return
        }
        layoutBtCustomDevices.visibility = View.VISIBLE
        val pad = (8 * resources.displayMetrics.density).toInt()
        for (dev in custom) {
            val name = dev.name.trim()
            val key = ConnectionState.deviceKey("", name)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val cb = CheckBox(this)
            cb.text = "$name  ·  ${getString(R.string.bt_direct_input_badge)}"
            cb.textSize = 15f
            cb.setTextColor(getColor(R.color.text_primary))
            cb.buttonTintList = ColorStateList.valueOf(getColor(R.color.accent))
            cb.setPadding(pad, pad, pad, pad)
            cb.isChecked = true
            cb.setOnCheckedChangeListener { _, checked ->
                if (!checked) removeCustomBluetoothName(name, key)
            }
            row.addView(cb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val btnRemove = TextView(this)
            btnRemove.text = "×"
            btnRemove.textSize = 22f
            btnRemove.setTextColor(getColor(R.color.text_secondary))
            btnRemove.gravity = Gravity.CENTER
            btnRemove.contentDescription = getString(R.string.bt_remove_desc, name)
            btnRemove.setPadding(pad * 2, pad, pad * 2, pad)
            btnRemove.setOnClickListener { removeCustomBluetoothName(name, key) }
            row.addView(btnRemove)

            layoutBtCustomDevices.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }
    }

    /** v1.5: 입력칸에 적은 이름을 "|이름" 키로 저장 */
    private fun addCustomBluetoothName() {
        val raw = etBtNameInput.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) {
            Toast.makeText(this, R.string.toast_bt_name_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val name = raw.replace(Regex("\\s+"), " ").take(40)
        val current = prefs.selectedBluetoothDevices
        val duplicate = current.any { key ->
            val d = ConnectionState.parseDeviceKey(key)
            d.address.isBlank() && d.name.trim().equals(name, ignoreCase = true)
        }
        if (duplicate) {
            Toast.makeText(this, R.string.toast_bt_name_duplicate, Toast.LENGTH_SHORT).show()
            return
        }
        val key = ConnectionState.deviceKey("", name)
        prefs.selectedBluetoothDevices = current + key
        etBtNameInput.setText("")
        hideKeyboard()
        Toast.makeText(this, getString(R.string.toast_bt_name_added, name), Toast.LENGTH_SHORT).show()
        buildBluetoothDeviceList()
        updateBtSelectedSummary()
    }

    /** v1.5: 직접 입력한 이름을 선택 목록에서 뺀다 */
    private fun removeCustomBluetoothName(name: String, key: String) {
        val next = prefs.selectedBluetoothDevices.toMutableSet()
        next.remove(key)
        next.removeAll { k ->
            val d = ConnectionState.parseDeviceKey(k)
            d.address.isBlank() && d.name.trim().equals(name, ignoreCase = true)
        }
        prefs.selectedBluetoothDevices = next
        Toast.makeText(this, getString(R.string.toast_bt_name_removed, name), Toast.LENGTH_SHORT).show()
        buildBluetoothDeviceList()
        updateBtSelectedSummary()
    }

    private fun hideKeyboard() {
        try {
            etBtNameInput.clearFocus()
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(etBtNameInput.windowToken, 0)
        } catch (_: Throwable) {
        }
    }

    private fun onBluetoothDeviceToggled(key: String, checked: Boolean) {
        val next = prefs.selectedBluetoothDevices.toMutableSet()
        if (checked) next.add(key) else next.remove(key)
        prefs.selectedBluetoothDevices = next
        updateBtSelectedSummary()
    }

    private fun updateBtSelectedSummary() {
        val count = prefs.selectedBluetoothDevices.size
        tvBtSelectedSummary.text = if (count > 0) {
            getString(R.string.bt_selected_summary, count)
        } else {
            getString(R.string.bt_selected_summary_none)
        }
    }

    // ---- 블루투스 권한 ----

    private fun updateBluetoothStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            bindStatus(
                tvBluetoothStatus,
                true,
                okLabel = R.string.status_bluetooth_basic,
                needLabel = R.string.status_optional
            )
            return
        }
        val granted = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        bindStatus(tvBluetoothStatus, granted, okLabel = R.string.status_ok, needLabel = R.string.status_optional)
    }

    private fun requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Toast.makeText(this, R.string.toast_bluetooth_no_need, Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.toast_bluetooth_already, Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQ_BLUETOOTH)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshUi()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        refreshUi()
    }

    companion object {
        private const val REQ_ROLE = 1001
        private const val REQ_CONTACTS = 1002
        private const val REQ_BLUETOOTH = 1003
    }
}
