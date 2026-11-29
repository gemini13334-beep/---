package app.nexus.messenger

import android.app.Activity
import android.content.Context
import android.view.WindowManager

class NexusPrivacy(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nexus_privacy", Context.MODE_PRIVATE)
    var blockScreenshots: Boolean
        get() = prefs.getBoolean("secure_window", false)
        set(value) { prefs.edit().putBoolean("secure_window", value).apply() }
    var redactNotifications: Boolean
        get() = prefs.getBoolean("redact_notifications", true)
        set(value) { prefs.edit().putBoolean("redact_notifications", value).apply() }
    var autoLockSeconds: Int
        get() = prefs.getInt("auto_lock_seconds", 60)
        set(value) { require(value in listOf(0, 15, 30, 60, 300)); prefs.edit().putInt("auto_lock_seconds", value).apply() }
    fun applyWindowProtection(activity: Activity) {
        if (blockScreenshots) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
