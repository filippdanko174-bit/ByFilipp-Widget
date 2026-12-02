package com.byfilipp.widget

import android.app.Application
import com.google.android.material.color.DynamicColors

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Android 12+: app colors follow the wallpaper (Material You). Older versions use the M3 purple.
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
