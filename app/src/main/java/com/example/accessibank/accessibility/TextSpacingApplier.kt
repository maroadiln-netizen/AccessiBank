package com.example.accessibank.accessibility

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import com.example.accessibank.AccessibilityActivity
import com.example.accessibank.R

object TextSpacingApplier { // T1

    private data class OriginalSpacing(
        val lineSpacingExtra: Float,
        val lineSpacingMultiplier: Float,
        val letterSpacing: Float
    )

    private data class TextSpacingPreferences(
        val enabled: Boolean,
        val lineSpacingMultiplier: Float,
        val paragraphSpacingMultiplier: Float,
        val letterSpacing: Float,
        val reduceMotion: Boolean
    )

    fun apply(root: View?, context: Context) {
        if (root == null) return
        val prefs = TextSpacingPreferences(
            enabled = AccessibilityActivity.isTextSpacingEnabled(context),
            lineSpacingMultiplier = AccessibilityActivity.getLineSpacingMultiplier(context),
            paragraphSpacingMultiplier = AccessibilityActivity.getParagraphSpacingMultiplier(context),
            letterSpacing = AccessibilityActivity.getLetterSpacing(context),
            reduceMotion = AccessibilityActivity.isReduceMotionEnabled(context)
        )
        traverse(root, prefs)
    }

    private fun traverse(view: View, prefs: TextSpacingPreferences) {
        when (view) {
            is ViewGroup -> view.children.forEach { traverse(it, prefs) }
            is TextView -> applyToTextView(view, prefs)
        }
    }

    private fun applyToTextView(textView: TextView, prefs: TextSpacingPreferences) {
        val original = getOrStoreOriginalSpacing(textView)

        val lineSpacingMultiplier = if (prefs.enabled) {
            prefs.lineSpacingMultiplier
        } else {
            original.lineSpacingMultiplier
        }

        val letterSpacing = if (prefs.enabled) {
            prefs.letterSpacing
        } else {
            original.letterSpacing
        }

        val paragraphExtra = if (prefs.enabled) {
            original.lineSpacingExtra + ((prefs.paragraphSpacingMultiplier - 1f) * textView.textSize)
        } else {
            original.lineSpacingExtra
        }

        textView.setLineSpacing(paragraphExtra, lineSpacingMultiplier)
        textView.letterSpacing = letterSpacing

        if (prefs.reduceMotion) {
            textView.isElegantTextHeight = false
        }
    }

    private fun getOrStoreOriginalSpacing(textView: TextView): OriginalSpacing {
        val existing = textView.getTag(R.id.tag_original_text_spacing) as? OriginalSpacing
        if (existing != null) return existing

        val original = OriginalSpacing(
            lineSpacingExtra = textView.lineSpacingExtra,
            lineSpacingMultiplier = textView.lineSpacingMultiplier,
            letterSpacing = textView.letterSpacing
        )
        textView.setTag(R.id.tag_original_text_spacing, original)
        return original
    }
}

