package io.github.themoeman.stepmaniahealthsync

import android.content.Context
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.text.DateFormat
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

    /**
     * Reads the workout logs and writes any songs not synced yet. Returns a
     * short message for the screen. Throws only on unexpected errors.
     */
    suspend fun run(context: Context): String {
        val prefs = SyncPrefs(context)
        val message = runInner(context, prefs)
        val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        prefs.lastResult = "$stamp: $message"
        return message
    }

    private suspend fun runInner(context: Context, prefs: SyncPrefs): String {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
            return "Health Connect isn't available on this phone."
        }
        val folder = prefs.folderUri ?: return "Choose your StepMania folder first."

        val client = HealthConnectClient.getOrCreate(context)
        val needed = HealthConnectWriter.permissionsFor(prefs.includeSteps)
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.containsAll(needed)) {
            return "Health Connect access hasn't been granted yet."
        }

        val files = try {
            WorkoutLog.findLogFiles(context, folder)
        } catch (e: SecurityException) {
            return "Lost access to the folder. Choose it again."
        }
        if (files.isEmpty()) {
            return "No workout logs found yet. Play a song with a saved profile first."
        }

        val all = WorkoutLog.readEntries(context, files)
        val already = prefs.syncedIds
        val fresh = all.filter { it.id !in already }
        if (fresh.isEmpty()) {
            return "Up to date: ${all.size} songs already in Health Connect."
        }

        HealthConnectWriter.write(client, fresh, prefs.includeSteps)
        prefs.syncedIds = already + fresh.map { it.id }

        val kcal = fresh.sumOf { it.calories }
        val minutes = fresh.sumOf { it.endEpochSeconds - it.startEpochSeconds } / 60
        return "Synced ${fresh.size} songs: ${"%.1f".format(kcal)} kcal, $minutes min."
    }
}
