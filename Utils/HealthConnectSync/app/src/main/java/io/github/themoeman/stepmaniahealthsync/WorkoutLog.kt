package io.github.themoeman.stepmaniahealthsync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONObject

/** One song played in StepMania, as written to Workouts-<machine id>.jsonl. */
data class WorkoutEntry(
    val id: String,
    val startEpochSeconds: Long,
    val endEpochSeconds: Long,
    val zoneOffsetSeconds: Int,
    val calories: Double,
    val steps: Long,
    val title: String,
    val difficulty: String,
    val meter: Int,
    val grade: String,
)

object WorkoutLog {
    private const val PREFIX = "Workouts-"
    private const val SUFFIX = ".jsonl"

    /** Parses one log line, or returns null if it isn't a usable entry. */
    fun parseLine(line: String): WorkoutEntry? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val o = JSONObject(trimmed)
            val start = o.getLong("start")
            val end = o.getLong("end")
            if (end <= start) return null
            WorkoutEntry(
                id = o.getString("id"),
                startEpochSeconds = start,
                endEpochSeconds = end,
                zoneOffsetSeconds = o.optInt("zoneOffset", 0),
                calories = o.optDouble("calories", 0.0),
                steps = o.optLong("steps", 0L),
                title = o.optString("title", ""),
                difficulty = o.optString("difficulty", ""),
                meter = o.optInt("meter", 0),
                grade = o.optString("grade", ""),
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Finds Workouts-*.jsonl files under a folder picked with the system file
     * picker. The folder can be LocalProfiles, one profile, or anything up to
     * three levels above them.
     */
    fun findLogFiles(context: Context, treeUri: Uri): List<Uri> {
        val found = mutableListOf<Uri>()
        val resolver = context.contentResolver
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        fun walk(documentId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            resolver.query(children, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < 3) walk(id, depth + 1)
                    } else if (name.startsWith(PREFIX) && name.endsWith(SUFFIX)) {
                        found += DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    }
                }
            }
        }

        walk(DocumentsContract.getTreeDocumentId(treeUri), 0)
        return found
    }

    /** Reads every entry from the given log files, skipping lines it can't parse. */
    fun readEntries(context: Context, files: List<Uri>): List<WorkoutEntry> {
        val entries = mutableListOf<WorkoutEntry>()
        for (uri in files) {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { lines ->
                lines.mapNotNullTo(entries) { parseLine(it) }
            }
        }
        // The same song can't appear twice, but be safe if a file was copied.
        return entries.distinctBy { it.id }
    }
}
