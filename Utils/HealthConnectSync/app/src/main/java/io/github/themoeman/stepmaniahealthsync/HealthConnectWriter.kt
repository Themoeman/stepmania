package io.github.themoeman.stepmaniahealthsync

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import java.time.Instant
import java.time.ZoneOffset

object HealthConnectWriter {
    val SESSION_AND_CALORIES = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
    )
    val STEPS = setOf(HealthPermission.getWritePermission(StepsRecord::class))

    fun permissionsFor(includeSteps: Boolean): Set<String> =
        if (includeSteps) SESSION_AND_CALORIES + STEPS else SESSION_AND_CALORIES

    /** Health Connect accepts at most this many records per insert call. */
    private const val BATCH_SIZE = 500

    /**
     * Writes each song as a Dancing exercise session plus its active calories
     * (and step count, if asked). Every record carries a clientRecordId built
     * from the song's log id, so writing the same song again updates the
     * existing record instead of adding a duplicate.
     */
    suspend fun write(
        client: HealthConnectClient,
        entries: List<WorkoutEntry>,
        includeSteps: Boolean,
    ): Int {
        val records = mutableListOf<Record>()
        for (e in entries) {
            val start = Instant.ofEpochSecond(e.startEpochSeconds)
            val end = Instant.ofEpochSecond(e.endEpochSeconds)
            val offset = ZoneOffset.ofTotalSeconds(e.zoneOffsetSeconds)

            records += ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                metadata = Metadata.manualEntry(clientRecordId = "${e.id}-session"),
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_DANCING,
                title = if (e.title.isNotEmpty()) "StepMania: ${e.title}" else "StepMania",
                notes = listOf(e.difficulty, if (e.meter > 0) e.meter.toString() else "", e.grade)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                    .ifEmpty { null },
            )
            if (e.calories > 0.0) {
                records += ActiveCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = end,
                    endZoneOffset = offset,
                    energy = Energy.kilocalories(e.calories),
                    metadata = Metadata.manualEntry(clientRecordId = "${e.id}-calories"),
                )
            }
            if (includeSteps && e.steps > 0) {
                records += StepsRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = end,
                    endZoneOffset = offset,
                    count = e.steps,
                    metadata = Metadata.manualEntry(clientRecordId = "${e.id}-steps"),
                )
            }
        }
        for (batch in records.chunked(BATCH_SIZE)) {
            client.insertRecords(batch)
        }
        return entries.size
    }
}
