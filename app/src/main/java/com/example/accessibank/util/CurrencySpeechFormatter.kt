package com.example.accessibank.util

import kotlin.math.roundToInt

/**
 * TEMP-DURESS: Utility to convert rand amounts into readable speech strings for TalkBack.
 */
object CurrencySpeechFormatter {

    fun format(amount: Double): String {
        val totalCents = (amount * 100).roundToInt()
        val randPortion = totalCents / 100
        val centPortion = totalCents % 100

        val builder = StringBuilder()
        if (randPortion > 0) {
            builder.append(randPortion)
                .append(" rand")
        }

        if (centPortion > 0) {
            if (builder.isNotEmpty()) {
                builder.append(" and ")
            }
            builder.append(centPortion)
                .append(if (centPortion == 1) " cent" else " cents")
        }

        if (builder.isEmpty()) {
            builder.append("0 rand")
        }

        return builder.toString()
    }
}


