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
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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

    // ---- 블루투스 예외 기기 선택 (v1.4) ----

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

        if (!ConnectionState.hasBluetoothConnectPermission(this)) {
            tvBtGuide.visibility = View.VISIBLE
            btnBtPermission.visibility = View.VISIBLE
            tvBtEmpty.visibility = View.GONE
            layoutBtDevices.visibility = View.GONE
            tvBtSelectedSummary.visibility = View.GONE
            return
        }

        tvBtGuide.visibility = View.GONE
        btnBtPermission.visibility = View.GONE
        tvBtSelectedSummary.visibility = View.VISIBLE
        buildBluetoothDeviceList()
        updateBtSelectedSummary()
    }

    private fun buildBluetoothDeviceList() {
        layoutBtDevices.removeAllViews()
        val devices = ConnectionState.bondedDevices(this)
        if (devices.isEmpty()) {
            tvBtEmpty.visibility = View.VISIBLE
            layoutBtDevices.visibility = View.GONE
            return
        }
        tvBtEmpty.visibility = View.GONE
        layoutBtDevices.visibility = View.VISIBLE
        val selected = prefs.selectedBluetoothDevices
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
