package io.github.themoeman.stepmaniahealthsync

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Shown by Health Connect when the user asks how this app uses their data. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        setContentView(ScrollView(this).apply {
            addView(TextView(this@PermissionsRationaleActivity).apply {
                setPadding(pad, pad, pad, pad)
                text = "How StepMania Health Sync uses Health Connect\n\n" +
                    "This app only writes data. It never reads anything from Health Connect.\n\n" +
                    "It writes:\n" +
                    "• An exercise session (Dancing) for each song you played in StepMania, with its start and end time and the song title.\n" +
                    "• The active calories StepMania calculated for that song.\n" +
                    "• Optionally, the number of arrows you stepped on, as steps.\n\n" +
                    "The data comes from the workout logs StepMania writes into the profile folder you choose. " +
                    "After each sync the app writes a small status file (HealthSync-status.json) to that " +
                    "same folder, with the time, how many songs were synced, and this phone's model and " +
                    "Android version, so the result can be checked from a computer. " +
                    "Nothing is sent anywhere else, and the app has no internet access of its own."
            })
        })
    }
}
