package org.runlove.oicq

import android.content.SharedPreferences
import android.os.Process
import android.os.SystemClock

internal object QqRestartSignal {
    const val GROUP = "openicq_restart"
    const val KEY = "request"
    const val WINDOW_MS = 8_000L

    // Only a fresh request sent to this exact main process can stop it.
    fun handleRequest(prefs: SharedPreferences) {
        val parts = prefs.getString(KEY, null)?.split(':', limit = 3) ?: return
        if (parts.size != 3 || parts[0].toIntOrNull() != Process.myPid()) return
        val sent = parts[1].toLongOrNull() ?: return
        val now = SystemClock.elapsedRealtime()
        if (sent < 0 || sent > now || now - sent > WINDOW_MS) return
        if (parts[2].length != 36) return
        Process.killProcess(Process.myPid())
    }

}
