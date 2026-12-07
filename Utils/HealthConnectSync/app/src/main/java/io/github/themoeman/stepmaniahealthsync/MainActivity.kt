package io.github.themoeman.stepmaniahealthsync

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var prefs: SyncPrefs
    private lateinit var status: TextView
    private lateinit var lastResult: TextView
    private lateinit var installButton: Button

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Write access is for HealthSync-status.json. If the provider
            // only grants read access, syncing still works without it.
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (e: SecurityException) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.lastResult = "This folder is read-only for the app, so the status file can't be written."
            }
            prefs.folderUri = uri
        }
        refresh()
    }

    private val requestPermissions =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
            refresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = SyncPrefs(this)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        column.addView(TextView(this).apply {
            text = "Adds your StepMania songs to Health Connect as dancing workouts, with the " +
                "calories StepMania calculated. It reads the Workouts-*.jsonl logs StepMania " +
                "writes into your synced profile folder."
            setPadding(0, 0, 0, pad)
        })

        status = TextView(this).apply { setPadding(0, 0, 0, pad) }
        column.addView(status)

        installButton = Button(this).apply {
            text = "Install or update Health Connect"
            setOnClickListener {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                            "market://details?id=com.google.android.apps.healthdata" +
                                "&url=healthconnect%3A%2F%2Fonboarding"
                        )
                    ).setPackage("com.android.vending")
                )
            }
        }
        column.addView(installButton)

        column.addView(Button(this).apply {
            text = "1. Choose StepMania folder"
            setOnClickListener { pickFolder.launch(null) }
        })

        column.addView(CheckBox(this).apply {
            text = "Also add step counts (these are arrow presses, not walking steps)"
            isChecked = prefs.includeSteps
            setOnCheckedChangeListener { _, checked ->
                prefs.includeSteps = checked
                refresh()
            }
        })

        column.addView(Button(this).apply {
            text = "2. Allow Health Connect access"
            setOnClickListener {
                requestPermissions.launch(HealthConnectWriter.permissionsFor(prefs.includeSteps))
            }
        })

        column.addView(Button(this).apply {
            text = "3. Sync now"
            setOnClickListener {
                isEnabled = false
                status.text = "Syncing…"
                lifecycleScope.launch {
                    try {
                        Sync.run(this@MainActivity)
                    } catch (e: Exception) {
                        prefs.lastResult = "Sync failed: ${e.message}"
                    }
                    isEnabled = true
                    refresh()
                }
            }
        })

        column.addView(CheckBox(this).apply {
            text = "Sync automatically every 6 hours"
            isChecked = prefs.autoSync
            setOnCheckedChangeListener { _, checked ->
                prefs.autoSync = checked
                Sync.schedule(this@MainActivity, checked)
            }
        })

        lastResult = TextView(this).apply { setPadding(0, pad, 0, 0) }
        column.addView(lastResult)

        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val sdk = HealthConnectClient.getSdkStatus(this)
        installButton.visibility =
            if (sdk == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) View.VISIBLE else View.GONE
        lastResult.text = prefs.lastResult.ifEmpty { "Not synced yet." }

        val folderLine = prefs.folderUri?.let { "Folder: ${it.lastPathSegment}" } ?: "Folder: not chosen"
        if (sdk != HealthConnectClient.SDK_AVAILABLE) {
            status.text = "$folderLine\nHealth Connect: not available" +
                if (sdk == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) " (install or update it below)" else ""
            return
        }
        lifecycleScope.launch {
            val granted = HealthConnectClient.getOrCreate(this@MainActivity)
                .permissionController.getGrantedPermissions()
            val ok = granted.containsAll(HealthConnectWriter.permissionsFor(prefs.includeSteps))
            status.text = "$folderLine\nHealth Connect: " + if (ok) "access granted" else "access not granted yet"
        }
    }
}
