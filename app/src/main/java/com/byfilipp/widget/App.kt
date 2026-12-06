package com.byfilipp.widget

import android.app.Application
import com.google.android.material.color.DynamicColors

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Wallpaper colors (Material You) on Android 12+, unless the user switched them off in the settings.
        val dynamic = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("dynamic", true)
        if (dynamic) DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
