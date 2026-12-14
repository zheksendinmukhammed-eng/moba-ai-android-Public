package eng.zheksendin.chessbot.screen

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ScreenControlService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ScreenControlService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    fun tap(x: Float, y: Float, callback: ((Boolean) -> Unit)? = null) {
        val path = Path().apply { moveTo(x, y) }
        dispatch(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build(), callback)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long, callback: ((Boolean) -> Unit)? = null) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        dispatch(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build(), callback)
    }

    private fun dispatch(gesture: GestureDescription, callback: ((Boolean) -> Unit)?) {
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = callback?.invoke(true) ?: Unit
            override fun onCancelled(gestureDescription: GestureDescription?) = callback?.invoke(false) ?: Unit
        }, null)
    }

    fun typeText(text: String): Boolean {
        val focus = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) ||
            (focus.text?.let { focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args.apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "$it$text")
            }) } ?: false)
    }

    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)

    fun pressHome() = performGlobalAction(GLOBAL_ACTION_HOME)

    fun screenDescription(): String {
        val root = rootInActiveWindow ?: return "Экран недоступен"
        val sb = StringBuilder()
        walk(root, 0, sb)
        return sb.toString().ifBlank { "На экране нет текстовых элементов" }
    }

    private fun walk(node: AccessibilityNodeInfo, depth: Int, sb: StringBuilder) {
        if (depth > 12) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = node.text?.toString()?.take(120)
        val desc = node.contentDescription?.toString()?.take(80)
        val cls = node.className?.toString()?.substringAfterLast('.') ?: ""
        if (!text.isNullOrBlank() || node.isClickable || !desc.isNullOrBlank()) {
            sb.append("[")
                .append(cls)
                .append(if (!text.isNullOrBlank()) " text='$text'" else "")
                .append(if (!desc.isNullOrBlank()) " desc='$desc'" else "")
                .append(if (node.isClickable) " clickable" else "")
                .append(" @(").append(rect.centerX()).append(",").append(rect.centerY()).append(")]\n")
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { walk(it, depth + 1, sb) }
        }
    }
}
