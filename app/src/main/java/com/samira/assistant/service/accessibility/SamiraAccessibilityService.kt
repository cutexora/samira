package com.samira.assistant.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log

class SamiraAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SamiraAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d("SamiraAccessibility", "Service connected")
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        // Observe UI events if needed
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
        Log.d("SamiraAccessibility", "Service destroyed")
    }

    fun isRunning(): Boolean = instance != null

    fun findNode(text: String): AccessibilityNodeInfo? {
        val root = instance?.rootInActiveWindow ?: return null
        val stack = java.util.Stack<AccessibilityNodeInfo>()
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

    fun tapText(text: String): Boolean {
        val node = findNode(text) ?: return false
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty()) {
            node.recycle()
            return false
        }
        val result = performTap(rect.centerX(), rect.centerY())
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

    fun typeText(text: String): Boolean {
        val root = instance?.rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!focused.isFocused) {
            focused.recycle()
            return false
        }
        val ok = focused.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            android.os.Bundle().apply {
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

object ScreenAutomation {
    fun tap(text: String): Boolean {
        val svc = SamiraAccessibilityService.instance ?: return false
        return svc.tapText(text)
    }

    fun type(text: String): Boolean {
        val svc = SamiraAccessibilityService.instance ?: return false
        return svc.typeText(text)
    }

    fun available(): Boolean = SamiraAccessibilityService.instance != null
}
