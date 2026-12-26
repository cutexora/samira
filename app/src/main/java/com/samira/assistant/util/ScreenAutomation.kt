package com.samira.assistant.util

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import com.samira.assistant.service.SamiraAccessibilityService

/** Helper to run screen automation through the bound accessibility service. */
object ScreenAutomation {
    fun service(): AccessibilityService? = SamiraAccessibilityService.instance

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
