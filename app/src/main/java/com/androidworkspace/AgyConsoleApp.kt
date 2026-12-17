package com.androidworkspace

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.androidworkspace.service.voice.LiveVoiceRuntimeBridge

class AgyConsoleApp : Application() {

    companion object {
        private const val TAG = "AgyConsoleApp"
    }

    private var startedCount = 0
    private var isChangingConfigurations = false

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) {
                startedCount++
                if (!isChangingConfigurations) {
                    LiveVoiceRuntimeBridge.setAppInForeground(startedCount > 0)
                }
                isChangingConfigurations = false
            }

            override fun onActivityResumed(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) {
                isChangingConfigurations = activity.isChangingConfigurations
                startedCount = (startedCount - 1).coerceAtLeast(0)
                if (!isChangingConfigurations) {
                    LiveVoiceRuntimeBridge.setAppInForeground(startedCount > 0)
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        com.androidworkspace.widget.WidgetSyncManager.start(this)
        Log.i(TAG, "Agy Console application initialized.")
    }
}
