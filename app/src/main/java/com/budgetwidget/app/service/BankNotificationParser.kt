package com.budgetwidget.app.service

import java.util.Locale
import kotlin.math.roundToLong

data class ParsedBankNotification(
    val amountCents: Long,
    val merchant: String,
    val isRefund: Boolean,
    val rawText: String
)

data class NotificationFingerprint(
    val amountCents: Long,
    val normalizedText: String,
    val packageName: String,
    val timestampMillis: Long
)

/**
 * Smart cross-app duplicate guard:
 * - Suppresses if the exact same amount arrives within windowMinutes from a DIFFERENT package
 *   (e.g. Google Wallet + Barclays both alerting for the same tap-to-pay transaction).
 * - Suppresses if identical normalized text & amount arrive within windowMinutes from the SAME package.
 * - Allows two legitimate spends of the same amount from the same source when the text differs.
 */
object DuplicateGuard {
    private val recentFingerprints = ArrayDeque<NotificationFingerprint>()

    @Synchronized
    fun isDuplicateAndRecord(
        amountCents: Long,
        rawText: String,
        packageName: String,
        windowMinutes: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val windowMs = windowMinutes.coerceIn(1, 15) * 60_000L
        while (recentFingerprints.isNotEmpty() && nowMillis - recentFingerprints.first().timestampMillis > windowMs) {
            recentFingerprints.removeFirst()
        }

        val normalized = normalizeText(rawText)
        val isDuplicate = recentFingerprints.any { existing ->
            val withinWindow = (nowMillis - existing.timestampMillis) <= windowMs
            if (!withinWindow || existing.amountCents != amountCents) {
                false
            } else if (existing.packageName != packageName) {
                // Cross-app duplicate (e.g. Google Wallet + Banking app)
                true
            } else {
                // Same app: only suppress when text is identical
                existing.normalizedText == normalized
            }
        }

        if (!isDuplicate) {
            recentFingerprints.addLast(
                NotificationFingerprint(
                    amountCents = amountCents,
                    normalizedText = normalized,
                    packageName = packageName,
                    timestampMillis = nowMillis
                )
            )
            while (recentFingerprints.size > 50) {
                recentFingerprints.removeFirst()
            }
        }

        return isDuplicate
    }

    @Synchronized
    fun clear() {
        recentFingerprints.clear()
    }

    fun normalizeText(input: String): String {
        return input
            .lowercase(Locale.UK)
            .replace(Regex("\\s+"), " ")
            .replace(Regex("[^a-z0-9£$€.\\s]"), "")
            .trim()
    }
}

object BankNotificationParser {

    // Matches £4.50, $12.00, €8.99, GBP 14.20, USD 5.50, EUR 9.00
    private val currencyAmountRegex = Regex(
        """(?:[£$€]|GBP|USD|EUR)\s*(\d{1,5}(?:,\d{3})*(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    // Matches "at Tesco Express", "to Pret A Manger", "from Amazon UK"
    private val merchantAfterPrepositionRegex = Regex(
        """\b(?:at|to|from|with|merchant:?)\s+([A-Za-z0-9][A-Za-z0-9&'’.\-\s]{1,36}?)(?=\s+(?:on|using|with|card|ending|was|for|via|balance|remaining)\b|[.,!•\n]|$)""",
        RegexOption.IGNORE_CASE
    )

    // Matches Google Wallet style "Tesco Express • £4.50" or "Tesco Express: £4.50"
    private val merchantBeforeAmountRegex = Regex(
        """^([A-Za-z0-9][A-Za-z0-9&'’.\-\s]{1,32}?)\s*(?:[•·|:\-–—])\s*(?:[£$€]|GBP|USD|EUR)""",
        RegexOption.IGNORE_CASE
    )

    private val refundKeywords = listOf(
        "refund", "refunded", "credited", "cashback", "received", "returned", "deposit", "paid you"
    )

    private val ignoreKeywords = listOf(
        "declined", "failed", "verification code", "one-time passcode", "otp", "security code", "statement ready"
    )

    fun parse(title: String, body: String): ParsedBankNotification? {
        val combined = listOf(title.trim(), body.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")

        if (combined.isBlank()) return null

        val lower = combined.lowercase(Locale.UK)
        if (ignoreKeywords.any { lower.contains(it) }) return null

        val amountMatch = currencyAmountRegex.find(combined) ?: return null
        val numericStr = amountMatch.groupValues[1].replace(",", "")
        val amountValue = numericStr.toDoubleOrNull() ?: return null
        val amountCents = (amountValue * 100.0).roundToLong()
        if (amountCents <= 0L) return null

        val isRefund = refundKeywords.any { lower.contains(it) }
        val merchant = extractMerchant(title.trim(), body.trim(), combined)

        return ParsedBankNotification(
            amountCents = amountCents,
            merchant = merchant,
            isRefund = isRefund,
            rawText = combined
        )
    }

    private fun extractMerchant(title: String, body: String, combined: String): String {
        merchantAfterPrepositionRegex.find(body)?.groupValues?.getOrNull(1)?.let { m ->
            val cleaned = cleanMerchant(m)
            if (cleaned.isNotBlank()) return cleaned
        }

        merchantAfterPrepositionRegex.find(combined)?.groupValues?.getOrNull(1)?.let { m ->
            val cleaned = cleanMerchant(m)
            if (cleaned.isNotBlank()) return cleaned
        }

        merchantBeforeAmountRegex.find(combined)?.groupValues?.getOrNull(1)?.let { m ->
            val cleaned = cleanMerchant(m)
            if (cleaned.isNotBlank() && !isGenericBankTitle(cleaned)) return cleaned
        }

        if (title.isNotBlank() && !isGenericBankTitle(title) && !currencyAmountRegex.containsMatchIn(title)) {
            val cleaned = cleanMerchant(title)
            if (cleaned.isNotBlank()) return cleaned
        }

        return "Card payment"
    }

    private fun cleanMerchant(raw: String): String {
        return raw
            .replace(currencyAmountRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '•', ':', '.', ',')
            .take(32)
    }

    private fun isGenericBankTitle(text: String): Boolean {
        val l = text.lowercase(Locale.UK)
        return l in setOf(
            "google wallet", "wallet", "barclays", "chase", "amex", "american express",
            "monzo", "starling", "revolut", "hsbc", "lloyds", "natwest",
            "card payment", "payment alert", "transaction alert", "spend alert"
        )
    }
}
