package org.omarchyremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Path
import android.os.Build
import android.os.Bundle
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
 *
 * While enabled the service also watches the clipboard: Android 10+ only lets
 * the focused app or the keyboard read it, and an enabled accessibility
 * service is allowed to as well. That is what lets a copy on the phone reach
 * the mirror window (and vice versa).
 */
class MirrorInput : AccessibilityService() {

    companion object {
        @Volatile
        var instance: MirrorInput? = null
            private set

        fun available(): Boolean = instance != null

        /** Clip flag apps set for passwords and OTPs; never mirrored. */
        private const val SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"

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

    /** A point inside the screen; a negative or off-screen path is refused. */
    private fun point(nx: Float, ny: Float, size: android.graphics.Point): Pair<Float, Float> {
        val x = (nx * size.x).coerceIn(0f, (size.x - 1).toFloat())
        val y = (ny * size.y).coerceIn(0f, (size.y - 1).toFloat())
        return x to y
    }

    /** Dispatches a gesture; a system refusal must not kill the input stream. */
    private fun dispatch(send: () -> Boolean) {
        runCatching { send() }
    }

    /** A tap at a point given as a 0..1 fraction of the screen. */
    fun tap(nx: Float, ny: Float) {
        val size = screen()
        val (x, y) = point(nx, ny, size)
        val path = Path().apply { moveTo(x, y) }
        // A short stroke: the system only needs a press long enough to be a
        // tap, and every millisecond here is felt on the computer.
        dispatch {
            dispatchGesture(
                gesture {
                    addStroke(GestureDescription.StrokeDescription(path, 0, 40))
                },
                null,
                null,
            )
        }
    }

    /** Holding a finger still for the system's long-press timeout. */
    fun longpress(nx: Float, ny: Float) {
        val size = screen()
        val (x, y) = point(nx, ny, size)
        val path = Path().apply { moveTo(x, y) }
        dispatch {
            dispatchGesture(
                gesture {
                    addStroke(GestureDescription.StrokeDescription(path, 0, 650))
                },
                null,
                null,
            )
        }
    }

    /** Two taps close enough together for the foreground app to read a double tap. */
    fun doubletap(nx: Float, ny: Float) {
        val size = screen()
        val (x, y) = point(nx, ny, size)
        val first = Path().apply { moveTo(x, y) }
        val second = Path().apply { moveTo(x, y) }
        dispatch {
            dispatchGesture(
                gesture {
                    addStroke(GestureDescription.StrokeDescription(first, 0, 35))
                    addStroke(GestureDescription.StrokeDescription(second, 120, 35))
                },
                null,
                null,
            )
        }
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
        val (sx, sy) = point(x0, y0, size)
        val (ex, ey) = point(x1, y1, size)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        dispatch {
            dispatchGesture(
                gesture {
                    addStroke(GestureDescription.StrokeDescription(path, 0, holdMs.coerceIn(1, 5_000)))
                },
                null,
                null,
            )
        }
    }

    /** A two-finger vertical swipe, the closest thing to a scroll gesture. */
    fun scroll(nx: Float, ny: Float, dy: Float) {
        val size = screen()
        val (px, py) = point(nx, ny, size)
        val maxY = (size.y - 1).toFloat()
        val maxX = (size.x - 1).toFloat()
        val travel = (dy * size.y).coerceIn(-size.y * 0.4f, size.y * 0.4f)
        // The whole stroke has to stay inside the screen: a negative path
        // bounds makes dispatchGesture throw, which used to kill the input
        // stream on every wheel tick near an edge.
        val startY = py.coerceIn(travel.coerceAtLeast(0f), maxY - travel.coerceAtMost(0f))
        val endY = (startY - travel).coerceIn(0f, maxY)
        val spread = size.x * 0.06f
        val left = (px - spread).coerceIn(0f, maxX)
        val right = (px + spread).coerceIn(0f, maxX)
        val first = Path().apply {
            moveTo(left, startY)
            lineTo(left, endY)
        }
        val second = Path().apply {
            moveTo(right, startY)
            lineTo(right, endY)
        }
        // Shorter stroke for the same travel: a scroll that lands within
        // ~110 ms feels attached to the trackpad, 180 ms feels sluggish.
        dispatch {
            dispatchGesture(
                gesture {
                    addStroke(GestureDescription.StrokeDescription(first, 0, 110))
                    addStroke(GestureDescription.StrokeDescription(second, 0, 110))
                },
                null,
                null,
            )
        }
    }

    /** Keys and editing actions the accessibility API can perform. */
    fun key(name: String, shift: Boolean = false) {
        when (name) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "copy" -> focusedField()?.performAction(AccessibilityNodeInfo.ACTION_COPY)
            "cut" -> focusedField()?.performAction(AccessibilityNodeInfo.ACTION_CUT)
            "paste" -> focusedField()?.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            "selectall" -> focusedField()?.let { node ->
                selectRange(node, 0, editableText(node).length)
            }
            "enter" -> focusedField()?.let { insertAtCursor(it, "\n") }
            "tab" -> focusedField()?.let { insertAtCursor(it, "\t") }
            "delete" -> focusedField()?.let { deleteAround(it, before = true) }
            "forwarddelete" -> focusedField()?.let { deleteAround(it, before = false) }
            "left", "right", "up", "down", "home", "end" -> {
                val node = focusedField()
                if (node == null || !moveCursor(node, name, shift)) {
                    // Outside a text field the arrows act like a viewer scroll:
                    // up/down swipe the page instead of doing nothing.
                    if (name == "up") scroll(0.5f, 0.5f, -0.22f)
                    else if (name == "down") scroll(0.5f, 0.5f, 0.22f)
                }
            }
            "pageup" -> scroll(0.5f, 0.5f, -0.38f)
            "pagedown" -> scroll(0.5f, 0.5f, 0.38f)
        }
    }

    /** Types into whatever editable field currently has input focus. */
    fun text(value: String) {
        val node = focusedField() ?: return
        insertAtCursor(node, value)
    }

    /** Puts the computer's clipboard text on this phone's clipboard. */
    fun setClipboard(value: String): Boolean {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("mirror", value))
            true
        }.getOrDefault(false)
    }

    /**
     * The phone's current clipboard text, or null when it is empty, unreadable
     * (background access denied) or marked sensitive (passwords, OTPs).
     */
    fun clipboardText(): String? {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return null
        return runCatching {
            val clip = clipboard.primaryClip ?: return null
            if (clip.description.extras?.getBoolean(SENSITIVE_KEY) == true) return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(this)?.toString()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun focusedField(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        return if (focused != null && focused.isEditable) focused else null
    }

    private fun editableText(node: AccessibilityNodeInfo): String =
        node.text?.toString().orEmpty()

    /** Selected range, clamped to the current text; unknown positions sit at the end. */
    private fun selection(node: AccessibilityNodeInfo): Pair<Int, Int> {
        val length = editableText(node).length
        var start = node.textSelectionStart
        var end = node.textSelectionEnd
        if (start < 0 || start > length) start = length
        if (end < 0 || end > length) end = length
        if (start > end) {
            val swap = start
            start = end
            end = swap
        }
        return start to end
    }

    private fun selectRange(node: AccessibilityNodeInfo, start: Int, end: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun insertAtCursor(node: AccessibilityNodeInfo, value: String) {
        val text = editableText(node)
        val (start, end) = selection(node)
        val updated = text.substring(0, start) + value + text.substring(end)
        val caret = start + value.length
        if (setText(node, updated, caret)) return
        // Some fields reject ACTION_SET_TEXT but accept paste; put the text on
        // the clipboard and ask the field to paste it.
        setClipboard(value)
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun deleteAround(node: AccessibilityNodeInfo, before: Boolean) {
        val text = editableText(node)
        val (start, end) = selection(node)
        val updated: String
        val caret: Int
        if (start != end) {
            updated = text.removeRange(start, end)
            caret = start
        } else if (before) {
            if (start == 0) return
            updated = text.removeRange(start - 1, start)
            caret = start - 1
        } else {
            if (end >= text.length) return
            updated = text.removeRange(end, end + 1)
            caret = end
        }
        setText(node, updated, caret)
    }

    /**
     * Moves the caret (or extends a selection with Shift) inside the focused
     * text field. Returns false when the key is not a cursor movement or there
     * is no field to move in, so the caller can fall back to scrolling.
     */
    private fun moveCursor(node: AccessibilityNodeInfo, name: String, shift: Boolean): Boolean {
        val text = editableText(node)
        val length = text.length
        val (start, end) = selection(node)
        var anchor = start
        var active = end
        when (name) {
            "left" -> {
                if (!shift && start != end) {
                    anchor = start
                    active = start
                } else if (shift) {
                    active = (end - 1).coerceAtLeast(0)
                } else {
                    anchor = (start - 1).coerceAtLeast(0)
                    active = anchor
                }
            }
            "right" -> {
                if (!shift && start != end) {
                    anchor = end
                    active = end
                } else if (shift) {
                    active = (end + 1).coerceAtMost(length)
                } else {
                    anchor = (end + 1).coerceAtMost(length)
                    active = anchor
                }
            }
            "home" -> {
                if (shift) {
                    active = 0
                } else {
                    anchor = 0
                    active = 0
                }
            }
            "end" -> {
                if (shift) {
                    active = length
                } else {
                    anchor = length
                    active = length
                }
            }
            "up", "down" -> {
                val target = verticalPosition(text, if (shift) active else start,
                    if (name == "up") -1 else 1)
                if (shift) {
                    active = target
                } else {
                    anchor = target
                    active = target
                }
            }
            else -> return false
        }
        val low = minOf(anchor, active)
        val high = maxOf(anchor, active)
        selectRange(node, low, high)
        return true
    }

    /** One line up or down, keeping the column where the line is long enough. */
    private fun verticalPosition(text: String, position: Int, delta: Int): Int {
        val length = text.length
        val clamped = position.coerceIn(0, length)
        val lineStart = text.lastIndexOf('\n', (clamped - 1).coerceAtLeast(0))
            .let { if (clamped == 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', clamped).let { if (it < 0) length else it }
        val column = clamped - lineStart
        if (delta < 0) {
            if (lineStart == 0) return 0
            val previousEnd = lineStart - 1
            val previousStart = text.lastIndexOf('\n', (previousEnd - 1).coerceAtLeast(0))
                .let { if (previousEnd == 0) 0 else it + 1 }
            return (previousStart + column).coerceAtMost(previousEnd)
        }
        if (lineEnd >= length) return length
        val nextStart = lineEnd + 1
        val nextEnd = text.indexOf('\n', nextStart).let { if (it < 0) length else it }
        return (nextStart + column).coerceAtMost(nextEnd)
    }

    private fun setText(node: AccessibilityNodeInfo, value: String, caret: Int = value.length): Boolean {
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                value,
            )
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        // Move the caret where the edit expects it so the next character lands
        // in the right place.
        val refreshed = node.refresh()
        if (Build.VERSION.SDK_INT >= 36 && refreshed) {
            selectRange(node, caret, caret)
        }
        return true
    }
}
