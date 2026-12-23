package com.example.drillencoder

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.widget.AutoCompleteTextView
import android.widget.Button
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage

/**
 * The open start screen. Not opened with `startActivitySync` or Espresso: both wait until the screen stands
 * still, and its particles never do.
 */
class StartScreen : AutoCloseable {
    var activity: StartActivity = opened { app.startActivity(Intent(app, StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
        private set

    /** The camera screens that were asked for. They do not open. */
    val cameraScreens = mutableListOf<Intent>()
    private val monitor = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.component?.className != MainActivity::class.java.name) return null
            cameraScreens += intent
            return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        }
    }.also { instrumentation.addMonitor(it) }

    val model: AutoCompleteTextView get() = activity.findViewById(R.id.actvModel)
    val mode: AutoCompleteTextView get() = activity.findViewById(R.id.actvInference)
    val open: Button get() = activity.findViewById(R.id.btnOpenCamera)

    fun options(menu: AutoCompleteTextView) = onMain { List(menu.adapter.count) { menu.adapter.getItem(it).toString() } }

    /** What the menu does when a user taps an option. The device check does it with real taps. */
    fun choose(menu: AutoCompleteTextView, option: String) = onMain {
        menu.setText(option, false)
        menu.onItemClickListener.onItemClick(null, null, 0, 0)
    }

    fun tapOpen() = onMain { open.performClick() }

    /** Makes the screen anew, as Android does when the phone is turned. */
    fun recreate() {
        activity = opened { onMain { activity.recreate() } }
    }

    private fun opened(action: () -> Unit): StartActivity {
        val opening = instrumentation.addMonitor(StartActivity::class.java.name, null, false)
        action()
        val opened = instrumentation.waitForMonitorWithTimeout(opening, 10_000) as StartActivity? ?: throw AssertionError("the start screen did not open")
        waitFor(opened, Stage.RESUMED)
        return opened
    }

    fun waitFor(activity: Activity, stage: Stage) = waitUntil("$stage") {
        onMain { ActivityLifecycleMonitorRegistry.getInstance().getLifecycleStageOf(activity) } == stage
    }

    override fun close() {
        instrumentation.removeMonitor(monitor)
        onMain { activity.finish() }
    }
}
