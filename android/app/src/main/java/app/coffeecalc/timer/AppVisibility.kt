package app.coffeecalc.timer

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Whether any Dial activity is started (on screen, also in multi-window); no Activity is kept. A rotation or theme
 * change (isChangingConfigurations) is not a visibility change. A screen lock stops the activity, so it counts as
 * background and the lock screen gets the background presentation. The process started by the service alone
 * (process recovery) is background until an activity starts.
 */
object AppVisibility {
    @Volatile var visible = false
        private set
    private var started = 0
    private var changing = false
    private var installed = false

    fun install(app: Application, changed: () -> Unit) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { started++; update(changed) }
            override fun onActivityStopped(a: Activity) {
                started = maxOf(0, started - 1)
                if (a.isChangingConfigurations) { changing = true; return } // the new instance starts at once
                update(changed)
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun update(changed: () -> Unit) {
        val now = started > 0
        if (changing && now) { changing = false; return }
        if (now != visible) { visible = now; changed() }
    }
}
