package com.oscarvelz.lemma

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Tracks whether a real Lemma screen is in front of the user.
 *
 * The accessibility service hides its overlays when Lemma itself
 * comes forward, judging by window events carrying Lemma's own
 * package. But Lemma's overlay windows carry that same package,
 * and adding one reports a window change for it: the preview was
 * killing itself by being born, in the same second, over and
 * over (the Preview log of 2026-12-21, 22:52: shown "Wb" and
 * hidden "lemma's own window" inside one second, twice). An
 * overlay is not a screen. This flag, fed by the activity
 * lifecycle, is the difference: the service believes the window
 * event only while a real activity of Lemma's is resumed.
 */
class LemmaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var resumed = 0
            override fun onActivityResumed(activity: Activity) {
                resumed++
                EngineState.uiForeground = true
            }
            override fun onActivityPaused(activity: Activity) {
                resumed--
                if (resumed <= 0) {
                    resumed = 0
                    EngineState.uiForeground = false
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
