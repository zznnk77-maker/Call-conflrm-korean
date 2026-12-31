package com.ihwan.callconfirm

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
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
        tvTodayCount = findViewById(R.id.tvTodayCount)
        tvTotalCount = findViewById(R.id.tvTotalCount)
        tvLastEvent = findViewById(R.id.tvLastEvent)

        swEnabled.setOnCheckedChangeListener { _, isChecked -> prefs.enabled = isChecked }
        swSkipBluetooth.setOnCheckedChangeListener { _, isChecked -> prefs.skipBluetooth = isChecked }
        swSkipCar.setOnCheckedChangeListener { _, isChecked -> prefs.skipCar = isChecked }
        swSkipLocked.setOnCheckedChangeListener { _, isChecked -> prefs.skipLocked = isChecked }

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
        swEnabled.isChecked = prefs.enabled
        swSkipBluetooth.isChecked = prefs.skipBluetooth
        swSkipCar.isChecked = prefs.skipCar
        swSkipLocked.isChecked = prefs.skipLocked

        if (prefs.confirmMode == AppPrefs.MODE_SLIDER) {
            rbSlider.isChecked = true
        } else {
            rbButtons.isChecked = true
        }

        updateRoleStatus()
        updateOverlayStatus()
        updateContactsStatus()
        updateBluetoothStatus()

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
