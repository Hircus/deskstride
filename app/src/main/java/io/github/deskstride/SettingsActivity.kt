package io.github.deskstride

import android.Manifest
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** Profile, treadmill choice and Health Connect (formerly in the side drawer). */
class SettingsActivity : AppCompatActivity() {

    private val health by lazy { HealthWriter(this) }
    private var hcGranted = false

    private lateinit var profile: View
    private lateinit var scan: View
    private lateinit var hc: View

    private val scanPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Walk.hasBlePermissions) showScanner()
        else Toast.makeText(this, R.string.error_bt_denied, Toast.LENGTH_LONG).show()
    }
    private val hcPerms = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        refreshHealth()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        Walk.init(this)
        findViewById<View>(R.id.btnBack).onTap { finish() }
        profile = row(R.id.rowProfile, R.drawable.ic_person, R.string.profile_title) { askProfile() }
        scan = row(R.id.rowScan, R.drawable.ic_scan, R.string.btn_scan) {
            scanPerms.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT))
        }
        hc = row(R.id.rowHealth, R.drawable.ic_heart, R.string.settings_hc) {
            when {
                !HealthWriter.available(this) ->
                    Toast.makeText(this, R.string.error_hc_missing, Toast.LENGTH_LONG).show()
                hcGranted -> HealthWriter.openAppPage(this)
                else -> hcPerms.launch(HealthWriter.PERMISSIONS)
            }
        }
        notif = row(R.id.rowNotif, R.drawable.ic_notifications, R.string.settings_notif) { askNotif() }
    }

    private lateinit var notif: View
    private val notifModes = intArrayOf(R.string.notif_mode_connected, R.string.notif_mode_walking, R.string.notif_mode_never)
    private fun refreshNotif() = notif.sub(getString(notifModes[Walk.notifMode]))

    private fun askNotif() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_notif)
            .setSingleChoiceItems(notifModes.map(::getString).toTypedArray(), Walk.notifMode) { d, which ->
                Walk.notifMode = which
                refreshNotif()
                d.dismiss()
            }
            .setNeutralButton(R.string.notif_system) { _, _ ->
                startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        refreshProfile(); refreshDevice(); refreshHealth(); refreshNotif()
    }

    private fun row(id: Int, @DrawableRes icon: Int, title: Int, action: () -> Unit): View =
        findViewById<View>(id).apply {
            findViewById<ImageView>(R.id.icon).setImageResource(icon)
            findViewById<TextView>(R.id.title).setText(title)
            onTap(action)
        }

    private fun View.sub(text: String) { findViewById<TextView>(R.id.subtitle).text = text }

    private fun refreshProfile() = profile.sub(getString(R.string.settings_profile_sub, Walk.heightCm, Walk.weightKg))
    private fun refreshDevice() = scan.sub(Walk.deviceName ?: getString(R.string.settings_device_any))

    private fun refreshHealth() {
        if (!HealthWriter.available(this)) { hc.sub(getString(R.string.hc_unavailable)); return }
        lifecycleScope.launch {
            hcGranted = runCatching { health.hasPermissions() }.getOrDefault(false)
            hc.sub(getString(if (hcGranted) R.string.settings_hc_ok else R.string.settings_hc_missing))
        }
    }

    private fun askProfile() {
        fun field(hint: String, value: Int) = com.google.android.material.textfield.TextInputLayout(this).apply {
            this.hint = hint
            addView(com.google.android.material.textfield.TextInputEditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(value.toString())
            })
        }
        val h = field(getString(R.string.profile_height), Walk.heightCm)
        val w = field(getString(R.string.profile_weight), Walk.weightKg)
        val stepsBox = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            setText(R.string.profile_send_steps)
            isChecked = Walk.sendSteps(context)
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(h); addView(w); addView(stepsBox)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.profile_title)
            .setMessage(R.string.profile_message)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                h.editText?.text.toString().toIntOrNull()?.takeIf { it in 100..230 }?.let { Walk.heightCm = it }
                w.editText?.text.toString().toIntOrNull()?.takeIf { it in 30..200 }?.let { Walk.weightKg = it }
                Walk.setSendSteps(stepsBox.isChecked)
                refreshProfile()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // --- scanner: nearby treadmills ----------------------------------------------------

    @android.annotation.SuppressLint("MissingPermission") // requested by scanPerms
    private fun showScanner() {
        // a connected treadmill stops advertising: disconnect so it shows up in the list
        if (Walk.ble.active) Walk.disconnect()
        val found = linkedMapOf<String, android.bluetooth.le.ScanResult>()
        val adapter = android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1)
        fun label(r: android.bluetooth.le.ScanResult): String {
            val name = r.scanRecord?.deviceName ?: r.device.name ?: getString(R.string.scan_unnamed)
            val saved = if (r.device.address == Walk.deviceAddress) getString(R.string.scan_saved) else ""
            return "$name$saved\n" + getString(R.string.scan_signal, r.device.address, r.rssi)
        }
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.scan_searching)
            .setAdapter(adapter) { _, which ->
                val r = found.values.elementAt(which)
                Walk.saveDevice(r.device.address, r.scanRecord?.deviceName ?: r.device.name)
                // BLE connection only (no belt command); back home to watch it connect
                Walk.connect()
                finish()
            }
            .setNeutralButton(R.string.scan_any) { _, _ ->
                Walk.saveDevice(null, null)
                refreshDevice()
            }
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener { Walk.ble.stopDiscover() }
            .show()
        Walk.ble.discover { r ->
            found[r.device.address] = r
            adapter.clear(); adapter.addAll(found.values.map(::label))
            dlg.setTitle(getString(R.string.scan_found, found.size))
        }
    }
}
