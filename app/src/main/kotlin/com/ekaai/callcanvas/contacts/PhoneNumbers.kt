package com.ekaai.callcanvas.contacts

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

/** Normalises and compares numbers with libphonenumber, falling back to plain digits for unparseable input. */
class PhoneNumbers(private val defaultRegion: String) {
    private val util = PhoneNumberUtil.getInstance()

    /** E.164 when parseable, otherwise digits with a leading + kept. Empty for blank input. */
    fun normalize(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return try {
            val parsed = util.parse(trimmed, defaultRegion.uppercase())
            if (util.isPossibleNumber(parsed)) util.format(
                parsed,
                PhoneNumberUtil.PhoneNumberFormat.E164,
            ) else digits(trimmed)
        } catch (_: NumberParseException) {
            digits(trimmed)
        }
    }

    /** True when both refer to the same subscriber, e.g. "+44 7700 900123" and "07700 900123" in the UK. */
    fun matches(a: String?, b: String?): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        return try {
            when (util.isNumberMatch(na, nb)) {
                PhoneNumberUtil.MatchType.EXACT_MATCH, PhoneNumberUtil.MatchType.NSN_MATCH -> true
                // Short matches (one side without country code) only count for reasonably long numbers.
                PhoneNumberUtil.MatchType.SHORT_NSN_MATCH -> minOf(
                    digits(na).length,
                    digits(nb).length,
                ) >= MIN_SHORT_MATCH_DIGITS
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun digits(value: String): String {
        val plus = if (value.startsWith("+")) "+" else ""
        return plus + value.filter { it.isDigit() }
    }

    companion object {
        private const val MIN_SHORT_MATCH_DIGITS = 7
    }
}
