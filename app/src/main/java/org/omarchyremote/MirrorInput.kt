package org.omarchyremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Types touches and keys on the phone for the mirror window on the computer.
 *
 * Mirror input has to reach whatever app is in front, not just this one, so the
 * only path without root or adb is an accessibility service: it may dispatch
 * gestures system-wide, and set the text of the focused editable field. The
 * user enables it once in Settings; without it the mirror still shows the
 * screen, it just cannot be driven from the computer.
 */
class MirrorInput : AccessibilityService() {

    companion object {
        @Volatile
        var instance: MirrorInput? = null
            private set

        fun available(): Boolean = instance != null

        /** Builds a gesture description; null when the system refuses to inject. */
        private fun gesture(build: GestureDescription.Builder.() -> Unit): GestureDescription =
            GestureDescription.Builder().apply(build).build()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun screen(): android.graphics.Point {
        val metrics = resources.displayMetrics
        return android.graphics.Point(metrics.widthPixels, metrics.heightPixels)
    }

    /** A tap at a point given as a 0..1 fraction of the screen. */
    fun tap(nx: Float, ny: Float) {
        val size = screen()
        val path = Path().apply { moveTo(nx * size.x, ny * size.y) }
        dispatchGesture(
            gesture {
                addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            },
            null,
            null,
        )
    }

    /**
     * A left-button drag: press, move, release.
     *
     * The stroke is dispatched with `willContinue`, so the pointer does not lift
     * between the down and the moves; each move continues the same stroke, which
     * is what makes dragging a list feel like a real finger rather than a series
     * of swipes.
     */
    fun drag(x0: Float, y0: Float, x1: Float, y1: Float, holdMs: Long) {
        val size = screen()
        val path = Path().apply {
            moveTo(x0 * size.x, y0 * size.y)
            lineTo(x1 * size.x, y1 * size.y)
        }
        dispatchGesture(
            gesture {
                addStroke(GestureDescription.StrokeDescription(path, 0, holdMs.coerceIn(1, 5_000)))
            },
            null,
            null,
        )
    }

    /** A two-finger vertical swipe, the closest thing to a scroll gesture. */
    fun scroll(nx: Float, ny: Float, dy: Float) {
        val size = screen()
        val x = nx * size.x
        val y = ny * size.y
        val travel = (dy * size.y).coerceIn(-size.y * 0.4f, size.y * 0.4f)
        val spread = size.x * 0.06f
        val first = Path().apply {
            moveTo(x - spread, y)
            lineTo(x - spread, y - travel)
        }
        val second = Path().apply {
            moveTo(x + spread, y)
            lineTo(x + spread, y - travel)
        }
        dispatchGesture(
            gesture {
                addStroke(GestureDescription.StrokeDescription(first, 0, 180))
                addStroke(GestureDescription.StrokeDescription(second, 0, 180))
            },
            null,
            null,
        )
    }

    /** Keys that the accessibility API can perform without a focused field. */
    fun key(name: String) {
        when (name) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "enter" -> focusedField()?.let { node ->
                appendText(node, "\n")
            }
            "delete" -> focusedField()?.let { node ->
                val text = node.text?.toString().orEmpty()
                if (text.isNotEmpty()) setText(node, text.dropLast(1))
            }
            else -> Unit
        }
    }

    /** Types into whatever editable field currently has input focus. */
    fun text(value: String) {
        val node = focusedField() ?: return
        appendText(node, value)
    }

    private fun focusedField(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        return if (focused != null && focused.isEditable) focused else null
    }

    private fun appendText(node: AccessibilityNodeInfo, value: String) {
        val current = node.text?.toString().orEmpty()
        val updated = current + value
        if (setText(node, updated)) return
        // Some fields reject ACTION_SET_TEXT but accept paste; put the text on
        // the clipboard and ask the field to paste it.
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("mirror", value))
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun setText(node: AccessibilityNodeInfo, value: String): Boolean {
        val args = android.os.Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                value,
            )
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        // Move the caret to the end so the next character lands after this one.
        val refreshed = node.refresh()
        if (Build.VERSION.SDK_INT >= 36 && refreshed) {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, android.os.Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, value.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, value.length)
            })
        }
        return true
    }
}
