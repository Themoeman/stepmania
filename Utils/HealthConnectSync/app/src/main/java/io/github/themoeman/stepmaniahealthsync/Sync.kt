package io.github.themoeman.stepmaniahealthsync

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONObject
import java.text.DateFormat
import java.time.OffsetDateTime
import java.util.Date
import java.util.concurrent.TimeUnit

/** Settings and sync history, kept in SharedPreferences. */
class SyncPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)

    var folderUri: Uri?
        get() = prefs.getString("folderUri", null)?.let(Uri::parse)
        set(value) = prefs.edit().putString("folderUri", value?.toString()).apply()

    var includeSteps: Boolean
        get() = prefs.getBoolean("includeSteps", false)
        set(value) = prefs.edit().putBoolean("includeSteps", value).apply()

    var autoSync: Boolean
        get() = prefs.getBoolean("autoSync", false)
        set(value) = prefs.edit().putBoolean("autoSync", value).apply()

    /** Ids of songs already written to Health Connect. */
    var syncedIds: Set<String>
        get() = prefs.getStringSet("syncedIds", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("syncedIds", HashSet(value)).apply()

    var lastResult: String
        get() = prefs.getString("lastResult", "") ?: ""
        set(value) = prefs.edit().putString("lastResult", value).apply()
}

object Sync {
    private const val WORK_NAME = "stepmania-health-sync"

    /** Turns the 6-hourly background sync on or off. */
    fun schedule(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            wm.cancelUniqueWork(WORK_NAME)
        }
    }

    /** What one sync run did, for the screen and the status file. */
    private class Outcome(
        val result: String, // "synced", "up_to_date", "no_logs" or "error"
        val message: String,
    ) {
        var logFiles = 0
        var logEntries = 0
        var songsSynced = 0
        var caloriesSynced = 0.0
        var secondsSynced = 0L
        var healthConnect = "unknown"
        var permissionsGranted: Boolean? = null
    }

    /**
     * Reads the workout logs and writes any songs not synced yet, then
     * writes HealthSync-status.json into the chosen folder. Returns a short
     * message for the screen. [trigger] is "manual" or "background".
     */
    suspend fun run(context: Context, trigger: String = "manual"): String {
        val prefs = SyncPrefs(context)
        val outcome = try {
            runInner(context, prefs)
        } catch (e: Exception) {
            Outcome("error", "Sync failed: ${e.message ?: e.javaClass.simpleName}")
        }

        var message = outcome.message
        val folder = prefs.folderUri
        if (folder != null) {
            try {
                StatusFile.write(context, folder, statusJson(context, prefs, outcome, trigger))
            } catch (e: Exception) {
                message += " (Status file not written: ${e.message ?: e.javaClass.simpleName}." +
                    " Choosing the folder again may fix this.)"
            }
        }

        val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        prefs.lastResult = "$stamp: $message"
        return message
    }

    private fun statusJson(context: Context, prefs: SyncPrefs, o: Outcome, trigger: String): String {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (e: Exception) {
            null
        }
        return JSONObject()
            .put("app", "StepMania Health Sync")
            .put("appVersion", version ?: "unknown")
            .put("time", OffsetDateTime.now().toString())
            .put("trigger", trigger)
            .put("result", o.result)
            .put("message", o.message)
            .put("logFilesFound", o.logFiles)
            .put("logEntriesFound", o.logEntries)
            .put("songsSyncedThisRun", o.songsSynced)
            .put("caloriesSyncedThisRun", Math.round(o.caloriesSynced * 1000) / 1000.0)
            .put("secondsSyncedThisRun", o.secondsSynced)
            .put("songsInHealthConnectTotal", prefs.syncedIds.size)
            .put("includeSteps", prefs.includeSteps)
            .put("autoSync", prefs.autoSync)
            .put("healthConnect", o.healthConnect)
            .put("permissionsGranted", o.permissionsGranted ?: JSONObject.NULL)
            .put("android", Build.VERSION.SDK_INT)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .toString(2) + "\n"
    }

    private suspend fun runInner(context: Context, prefs: SyncPrefs): Outcome {
        val sdk = HealthConnectClient.getSdkStatus(context)
        val hcState = when (sdk) {
            HealthConnectClient.SDK_AVAILABLE -> "available"
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "needs install or update"
            else -> "unavailable"
        }
        if (sdk != HealthConnectClient.SDK_AVAILABLE) {
            return Outcome("error", "Health Connect isn't available on this phone.").apply { healthConnect = hcState }
        }
        val folder = prefs.folderUri
            ?: return Outcome("error", "Choose your StepMania folder first.").apply { healthConnect = hcState }

        val client = HealthConnectClient.getOrCreate(context)
        val needed = HealthConnectWriter.permissionsFor(prefs.includeSteps)
        val ok = client.permissionController.getGrantedPermissions().containsAll(needed)
        if (!ok) {
            return Outcome("error", "Health Connect access hasn't been granted yet.").apply {
                healthConnect = hcState
                permissionsGranted = false
            }
        }

        val files = try {
            WorkoutLog.findLogFiles(context, folder)
        } catch (e: SecurityException) {
            return Outcome("error", "Lost access to the folder. Choose it again.").apply {
                healthConnect = hcState
                permissionsGranted = true
            }
        }
        if (files.isEmpty()) {
            return Outcome("no_logs", "No workout logs found yet. Play a song with a saved profile first.").apply {
                healthConnect = hcState
                permissionsGranted = true
            }
        }

        val all = WorkoutLog.readEntries(context, files)
        val already = prefs.syncedIds
        val fresh = all.filter { it.id !in already }
        if (fresh.isEmpty()) {
            return Outcome("up_to_date", "Up to date: ${all.size} songs already in Health Connect.").apply {
                healthConnect = hcState
                permissionsGranted = true
                logFiles = files.size
                logEntries = all.size
            }
        }

        HealthConnectWriter.write(client, fresh, prefs.includeSteps)
        prefs.syncedIds = already + fresh.map { it.id }

        val kcal = fresh.sumOf { it.calories }
        val seconds = fresh.sumOf { it.endEpochSeconds - it.startEpochSeconds }
        return Outcome("synced", "Synced ${fresh.size} songs: ${"%.1f".format(kcal)} kcal, ${seconds / 60} min.").apply {
            healthConnect = hcState
            permissionsGranted = true
            logFiles = files.size
            logEntries = all.size
            songsSynced = fresh.size
            caloriesSynced = kcal
            secondsSynced = seconds
        }
    }
}
