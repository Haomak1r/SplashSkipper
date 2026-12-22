package com.example.splashskipper.engine

import java.text.Normalizer
import java.util.Locale

/**
 * Normalizes text before rule matching.
 *
 * Order: Unicode NFKC (full-width -> half-width, compatibility forms) -> strip zero-width chars ->
 * trim -> lowercase (ROOT) -> collapse whitespace runs to a single space -> truncate.
 *
 * Whitespace is collapsed, not removed, so English patterns such as "skip ad" keep their boundary.
 * Inputs are truncated (initial value, calibratable) to keep RE2 matching cost bounded.
 */
object TextNormalizer {
    const val MAX_TEXT_LENGTH = 48

    private val ZERO_WIDTH = Regex("[\\u200B-\\u200F\\u2060\\uFEFF]")
    private val WHITESPACE = Regex("\\s+")

    fun normalize(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .replace(ZERO_WIDTH, "")
            .trim()
            .lowercase(Locale.ROOT)
        val collapsed = WHITESPACE.replace(nfkc, " ")
        return if (collapsed.length > MAX_TEXT_LENGTH) collapsed.substring(0, MAX_TEXT_LENGTH) else collapsed
    }

    /** Normalizes a literal negative/exclude keyword. */
    fun normalizeKeyword(raw: String): String = normalize(raw)
}
