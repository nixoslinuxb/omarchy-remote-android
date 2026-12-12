package org.omarchyremote

import android.util.Log

/**
 * A worker thread that cannot take the process down.
 *
 * These threads are stopped with `interrupt()`, which makes blocking calls throw
 * `InterruptedException`. An uncaught exception in a thread reaches the default
 * handler and Android kills the whole process — that is why switching the mirror
 * source looked like "the app crashed, then the camera started" (the service was
 * restarted by the system). Shutdown must be quiet.
 */
internal fun mirrorThread(name: String, body: () -> Unit): Thread = Thread({
    try {
        body()
    } catch (_: InterruptedException) {
        // Expected: someone called stop().
    } catch (error: Throwable) {
        Log.w("OmarchyMirror", "$name stopped: ${error.javaClass.simpleName}: ${error.message}")
    }
}, name)
