package com.example.accessibank.accessibility

import android.app.Activity
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

object StatusAnnouncer { // T3

    fun announce(activity: Activity, message: String) {
        announce(activity as Context, message)
    }

    fun announce(context: Context, message: String) {
        val accessibilityManager =
            context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

        if (accessibilityManager?.isEnabled != true) return

        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT).apply {
            text.add(message)
            className = StatusAnnouncer::class.java.name
            packageName = context.packageName
        }
        accessibilityManager.sendAccessibilityEvent(event)
    }
}

