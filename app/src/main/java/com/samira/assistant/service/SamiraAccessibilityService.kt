package com.samira.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Stack

/**
 * Accessibility Service used for screen automation (tap/type) and UI observation.
 * Enabled by the user in OS Settings > Accessibility > SAMIRA.
 */
class SamiraAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SamiraAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Observe events if future automation triggers need them.
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun isRunning(): Boolean = instance != null

    /** Find the first node whose text contains [text]. */
    fun findNode(text: String): AccessibilityNodeInfo? {
        val root = instance?.rootInActiveWindow ?: return null
        val stack = Stack<AccessibilityNodeInfo>()
        stack.push(root)
        while (!stack.isEmpty()) {
            val node = stack.pop()
            if (node.text?.toString()?.contains(text, ignoreCase = true) == true) {
                return node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                stack.push(child)
            }
        }
        return null
    }

    /** Tap on the first node whose text contains [text]. */
    fun tapText(text: String): Boolean {
        val node = findNode(text) ?: return false
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty()) {
            node.recycle()
            return false
        }
        val x = rect.centerX()
        val y = rect.centerY()
        val result = performTap(x, y)
        node.recycle()
        return result
    }

    private fun performTap(x: Int, y: Int): Boolean {
        val service = instance ?: return false
        val path = android.graphics.Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, SystemClock.uptimeMillis(), 100))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    /** Type text into the currently focused node. */
    fun typeText(text: String): Boolean {
        val root = instance?.rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            ?: return false
        val ok = focused.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    text
                )
            }
        )
        focused.recycle()
        return ok
    }
}
