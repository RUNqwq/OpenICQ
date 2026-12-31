package org.runlove.oicq

import android.app.Activity
import android.content.SharedPreferences
import android.os.Process
import android.os.SystemClock
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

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

internal object QqRestart {
    enum class Result { Started, NeedsAccess, Failed, MissingQq }

    suspend fun request(activity: Activity, service: XposedService?): Result {
        val launch = activity.packageManager.getLaunchIntentForPackage(OpenIcqSpec.QQ) ?: return Result.MissingQq
        val stopped = withContext(Dispatchers.IO) {
            val target = runCatching {
                service?.runningTargets?.singleOrNull { it.processName == OpenIcqSpec.QQ &&
                    it.uid / 100_000 == Process.myUid() / 100_000 && it.pid > 0 }
            }.getOrNull()
            if (target == null) {
                if (stopWithRoot()) Result.Started else Result.NeedsAccess
            } else {
                val posted = runCatching {
                    val payload = "${target.pid}:${SystemClock.elapsedRealtime()}:${UUID.randomUUID()}"
                    service!!.getRemotePreferences(QqRestartSignal.GROUP).edit().putString(QqRestartSignal.KEY, payload).commit()
                }.getOrDefault(false)
                if (!posted) return@withContext Result.Failed
                val deadline = SystemClock.elapsedRealtime() + QqRestartSignal.WINDOW_MS
                while (SystemClock.elapsedRealtime() < deadline) {
                    delay(180)
                    val running = runCatching { service!!.runningTargets }.getOrNull() ?: continue
                    if (running.none { it.pid == target.pid && it.processName == OpenIcqSpec.QQ }) return@withContext Result.Started
                }
                Result.Failed
            }
        }
        if (stopped != Result.Started) return stopped
        return if (runCatching { activity.startActivity(launch) }.isSuccess) Result.Started else Result.Failed
    }

    private fun stopWithRoot(): Boolean {
        val user = Process.myUid() / 100_000
        val child = try {
            ProcessBuilder("su", "-c", "am force-stop --user $user ${OpenIcqSpec.QQ}")
                .redirectErrorStream(true).start()
        } catch (_: Exception) { return false }
        return try {
            child.waitFor(12, TimeUnit.SECONDS) && child.exitValue() == 0
        } catch (_: Exception) { false } finally {
            if (child.isAlive) child.destroyForcibly()
            runCatching { child.inputStream.close() }
            runCatching { child.outputStream.close() }
        }
    }
}
