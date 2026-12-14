package com.example.accessibank.accessibility

import android.app.Activity
import android.view.View
import android.view.accessibility.AccessibilityEvent
import com.example.accessibank.R

object SkipNavigationHelper { // T2

    fun setup(activity: Activity, targetViewId: Int) {
        val skipButton = activity.findViewById<View>(R.id.btnSkipToContent) ?: return
        val targetView = activity.findViewById<View>(targetViewId)

        // Ensure button participates in focus order
        skipButton.visibility = View.VISIBLE
        skipButton.alpha = 0f

        skipButton.setOnClickListener {
            focusTarget(targetView)
            skipButton.alpha = 0f
        }

        skipButton.setOnFocusChangeListener { v, hasFocus ->
            v.animate().alpha(if (hasFocus) 1f else 0f).setDuration(150).start()
        }
    }

    private fun focusTarget(target: View?) {
        target?.let {
            it.requestFocus()
            it.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }
}

