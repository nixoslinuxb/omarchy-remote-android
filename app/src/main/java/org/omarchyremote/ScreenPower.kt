package org.omarchyremote

import android.os.IBinder
import android.util.Log

/**
 * Turns the phone's display panel off (or back on) without putting the device
 * to sleep, so the screen keeps producing frames for the mirror window while
 * the physical display is dark. This is the same hidden call scrcpy's
 * `--turn-screen-off` uses; a normal app can reach it only after
 * HiddenApiBypass exempts android.view.SurfaceControl (see OmarchyRemoteApp).
 */
object ScreenPower {
    private const val TAG = "OmarchyMirror"
    private const val POWER_MODE_OFF = 0
    private const val POWER_MODE_NORMAL = 2

    @Volatile
    var isOff: Boolean = false
        private set

    fun set(on: Boolean): Boolean {
        val result = runCatching {
            val surfaceControl = Class.forName("android.view.SurfaceControl")
            val token = displayToken(surfaceControl)
                ?: error("no display token")
            val method = surfaceControl.getMethod(
                "setDisplayPowerMode", IBinder::class.java, Int::class.javaPrimitiveType
            )
            method.invoke(null, token, if (on) POWER_MODE_NORMAL else POWER_MODE_OFF)
            true
        }
        result.onFailure {
            Log.w(TAG, "screen power ${if (on) "on" else "off"} failed: ${it.javaClass.simpleName}: ${it.message}")
        }
        val ok = result.getOrDefault(false)
        if (ok) isOff = !on
        Log.i(TAG, "screen power ${if (on) "on" else "off"}: $ok")
        return ok
    }

    /** The built-in display's token; newer Android splits this into helpers. */
    private fun displayToken(surfaceControl: Class<*>): IBinder? {
        runCatching {
            surfaceControl.getMethod("getInternalDisplayToken").invoke(null) as? IBinder
        }.getOrNull()?.let { return it }
        return runCatching {
            val ids = surfaceControl.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
            if (ids.isEmpty()) return@runCatching null
            surfaceControl.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                .invoke(null, ids[0]) as? IBinder
        }.getOrNull()
    }
}
