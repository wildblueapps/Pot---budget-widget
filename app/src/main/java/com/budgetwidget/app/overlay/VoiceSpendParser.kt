package com.budgetwidget.app.overlay

import java.util.Locale
import kotlin.math.roundToLong

data class ParsedVoiceSpend(
    val amountCents: Long,
    val note: String,
    val isRefund: Boolean
)

/**
 * Local, offline UK-friendly speech-to-text parser.
 * Handles formats such as:
 * - "Lunch £6.50"
 * - "Coffee three twenty"
 * - "six pounds fifty at Greggs"
 * - "5 quid petrol"
 * - "99p drink"
 * - "tenner taxi"
 * - "refund £12.50 train ticket"
 */
object VoiceSpendParser {

    private val fillerWords = setOf(
        "spent", "spend", "bought", "buy", "paid", "pay", "cost",
        "on", "at", "for", "in", "from", "about", "around", "just",
        "a", "an", "the", "my", "some", "i", "today", "earlier"
    )

    private val refundTriggers = listOf("refund", "refunded", "received", "cashback", "income", "returned", "paid back")

    private val unitWords = mapOf(
        "zero" to 0, "oh" to 0,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
        "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18,
        "nineteen" to 19
    )

    private val tensWords = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )

    private val slangAmounts = mapOf(
        "fiver" to 500L,
        "tenner" to 1000L
    )

    fun parse(rawInput: String): ParsedVoiceSpend? {
        val cleaned = rawInput.trim()
        if (cleaned.isBlank()) return null

        val lower = cleaned.lowercase(Locale.UK)
        val isRefund = refundTriggers.any { Regex("\\b$it\\b").containsMatchIn(lower) }

        var working = lower
        var amountCents: Long? = null

        // 1. Explicit currency symbol or decimal number: £6.50, $12, €4.25
        val symbolRegex = Regex("([£$€])\\s*(\\d+(?:\\.\\d{1,2})?)")
        symbolRegex.find(working)?.let { match ->
            amountCents = ((match.groupValues[2].toDoubleOrNull() ?: 0.0) * 100.0).roundToLong()
            working = working.removeRange(match.range)
        }

        // 2. Pence suffix: "99p", "50 p", "75 pence"
        if (amountCents == null) {
            val penceRegex = Regex("\\b(\\d{1,3})\\s*(?:p|pence)\\b")
            penceRegex.find(working)?.let { match ->
                amountCents = match.groupValues[1].toLongOrNull()
                working = working.removeRange(match.range)
            }
        }

        // 3. Pounds/quid with optional pence digits: "5 quid 50", "6 pounds 20", "12 quid"
        if (amountCents == null) {
            val quidDigitRegex = Regex("\\b(\\d+(?:\\.\\d{1,2})?)\\s*(?:pounds?|quid|dollars?|euros?|bucks?)(?:\\s+(?:and\\s+)?(\\d{1,2})(?:\\s*(?:p|pence))?)?\\b")
            quidDigitRegex.find(working)?.let { match ->
                val major = match.groupValues[1].toDoubleOrNull() ?: 0.0
                val minor = match.groupValues[2].toLongOrNull() ?: 0L
                amountCents = (major * 100.0).roundToLong() + if (!match.groupValues[1].contains(".")) minor else 0L
                working = working.removeRange(match.range)
            }
        }

        // 4. Plain decimal or standalone number: "Lunch 6.50" or "Coffee 3.20"
        if (amountCents == null) {
            val decimalRegex = Regex("\\b(\\d+\\.\\d{1,2})\\b")
            decimalRegex.find(working)?.let { match ->
                amountCents = ((match.groupValues[1].toDoubleOrNull() ?: 0.0) * 100.0).roundToLong()
                working = working.removeRange(match.range)
            }
        }

        // 5. UK slang: "fiver", "tenner"
        if (amountCents == null) {
            for ((word, cents) in slangAmounts) {
                val r = Regex("\\b$word\\b")
                val m = r.find(working)
                if (m != null) {
                    amountCents = cents
                    working = working.removeRange(m.range)
                    break
                }
            }
        }

        // 6. Spoken word phrases: "six pounds fifty", "three twenty", "twenty five quid", "fifty pence"
        if (amountCents == null) {
            val spokenResult = parseSpokenWords(working)
            if (spokenResult != null) {
                amountCents = spokenResult.first
                working = spokenResult.second
            }
        }

        // 7. Standalone integer fallback: "Coffee 4"
        if (amountCents == null) {
            val intRegex = Regex("\\b(\\d{1,4})\\b")
            intRegex.find(working)?.let { match ->
                amountCents = (match.groupValues[1].toLongOrNull() ?: 0L) * 100L
                working = working.removeRange(match.range)
            }
        }

        val finalAmount = amountCents?.takeIf { it > 0L } ?: return null
        val note = cleanNote(working, isRefund)
        return ParsedVoiceSpend(
            amountCents = finalAmount,
            note = note,
            isRefund = isRefund
        )
    }

    private fun parseSpokenWords(input: String): Pair<Long, String>? {
        val tokens = input.split(Regex("\\s+")).filter { it.isNotBlank() }.toMutableList()
        if (tokens.isEmpty()) return null

        val consumed = BooleanArray(tokens.size)

        fun readNumberAt(start: Int): Pair<Int, Int>? {
            if (start >= tokens.size) return null
            val t0 = tokens[start].replace(Regex("[^a-z]"), "")
            // e.g. "twenty five"
            tensWords[t0]?.let { tens ->
                if (start + 1 < tokens.size) {
                    val t1 = tokens[start + 1].replace(Regex("[^a-z]"), "")
                    val unit = unitWords[t1]
                    if (unit != null && unit in 1..9) {
                        return (tens + unit) to (start + 2)
                    }
                }
                return tens to (start + 1)
            }
            unitWords[t0]?.let { unit ->
                return unit to (start + 1)
            }
            return null
        }

        for (i in tokens.indices) {
            val first = readNumberAt(i) ?: continue
            val (firstVal, afterFirst) = first
            var cursor = afterFirst

            // Case A: "<num> pence / p"
            if (cursor < tokens.size && tokens[cursor].replace(Regex("[^a-z]"), "") in setOf("p", "pence")) {
                for (k in i..cursor) consumed[k] = true
                val remaining = tokens.filterIndexed { idx, _ -> !consumed[idx] }.joinToString(" ")
                return firstVal.toLong() to remaining
            }

            // Case B: "<num> pounds/quid [and] [<num>]"
            if (cursor < tokens.size && tokens[cursor].replace(Regex("[^a-z]"), "") in setOf("pound", "pounds", "quid", "dollar", "dollars", "euro", "euros")) {
                cursor++
                if (cursor < tokens.size && tokens[cursor] == "and") cursor++
                var pence = 0
                val second = readNumberAt(cursor)
                if (second != null && second.first in 1..99) {
                    pence = second.first
                    cursor = second.second
                    if (cursor < tokens.size && tokens[cursor].replace(Regex("[^a-z]"), "") in setOf("p", "pence")) {
                        cursor++
                    }
                }
                for (k in i until cursor) consumed[k] = true
                val remaining = tokens.filterIndexed { idx, _ -> !consumed[idx] }.joinToString(" ")
                return (firstVal * 100L + pence) to remaining
            }

            // Case C: UK shorthand "three twenty" -> £3.20, "six fifty" -> £6.50
            if (firstVal in 1..99 && cursor < tokens.size) {
                val second = readNumberAt(cursor)
                if (second != null && second.first in 10..99) {
                    for (k in i until second.second) consumed[k] = true
                    val remaining = tokens.filterIndexed { idx, _ -> !consumed[idx] }.joinToString(" ")
                    return (firstVal * 100L + second.first) to remaining
                }
            }
        }
        return null
    }

    private fun cleanNote(rawRemaining: String, isRefund: Boolean): String {
        val tokens = rawRemaining
            .replace(Regex("[^a-zA-Z0-9'&\\s-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .filterNot { token ->
                val l = token.lowercase(Locale.UK)
                l in fillerWords || l in setOf("pound", "pounds", "quid", "pence", "p") ||
                    (isRefund && l in refundTriggers)
            }

        if (tokens.isEmpty()) {
            return if (isRefund) "Refund" else "Voice spend"
        }

        return tokens.joinToString(" ") { word ->
            word.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.UK) else ch.toString()
            }
        }.take(40)
    }
}
