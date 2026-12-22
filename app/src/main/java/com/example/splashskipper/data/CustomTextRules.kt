package com.example.splashskipper.data

import com.example.splashskipper.engine.TextNormalizer

/** Validation errors for per-app custom recognition texts (shown as in-dialog text, never a Toast). */
enum class CustomTextError(val message: String) {
    BLANK("请输入要添加的文案"),
    TOO_LONG("文案不能超过 16 个字符"),
    CONTROL_CHARS("文案不能包含控制字符"),
    INVISIBLE("文案不能只包含不可见字符"),
    DUPLICATE("该文案已添加"),
    TOO_MANY("最多添加 5 条自定义文案")
}

sealed interface CustomTextAddResult {
    /** [added] is the trimmed new text; [texts] is the complete sanitized list including it. */
    data class Added(val added: String, val texts: List<String>) : CustomTextAddResult
    data class Rejected(val error: CustomTextError) : CustomTextAddResult
}

/**
 * Pure validation for per-app custom recognition texts.
 *
 * Rules: trim first; length 1..16 characters; no control characters; at most 5 per app;
 * duplicates (compared after [TextNormalizer.normalize], so full-width/case/whitespace variants
 * collide) are rejected; an empty list is equivalent to "not set". These texts never enter
 * rules.json; they are stored per app in DataStore and only ever used as weak literal rules.
 */
object CustomTextRules {
    const val MAX_TEXTS = 5
    const val MAX_LENGTH = 16

    private fun hasControlChars(text: String): Boolean = text.any { Character.isISOControl(it) }

    /** Normalized key used for duplicate detection and literal compilation. */
    fun normalizeKey(text: String): String = TextNormalizer.normalize(text)

    /** Validates one raw input against the already stored texts. Returns null when it may be added. */
    fun validate(input: String, existing: List<String>): CustomTextError? {
        val current = sanitizeStored(existing)
        if (current.size >= MAX_TEXTS) return CustomTextError.TOO_MANY
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return CustomTextError.BLANK
        if (trimmed.length > MAX_LENGTH) return CustomTextError.TOO_LONG
        if (hasControlChars(trimmed)) return CustomTextError.CONTROL_CHARS
        val key = normalizeKey(trimmed)
        if (key.isEmpty()) return CustomTextError.INVISIBLE
        if (current.any { normalizeKey(it) == key }) return CustomTextError.DUPLICATE
        return null
    }

    fun add(existing: List<String>, input: String): CustomTextAddResult {
        val current = sanitizeStored(existing)
        validate(input, current)?.let { return CustomTextAddResult.Rejected(it) }
        val trimmed = input.trim()
        return CustomTextAddResult.Added(added = trimmed, texts = current + trimmed)
    }

    /** Removes one stored text; an unknown text leaves the sanitized list unchanged. */
    fun remove(existing: List<String>, text: String): List<String> {
        val current = sanitizeStored(existing)
        return current.filterNot { it == text.trim() }
    }

    /**
     * Defensive sanitization for values loaded from DataStore: trims, drops invalid entries,
     * removes normalized duplicates (keeping the first occurrence), and caps the list at
     * [MAX_TEXTS] while preserving order.
     */
    fun sanitizeStored(raw: List<String>): List<String> {
        val result = ArrayList<String>(MAX_TEXTS)
        val seen = HashSet<String>()
        for (item in raw) {
            if (result.size >= MAX_TEXTS) break
            val trimmed = item.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH || hasControlChars(trimmed)) continue
            val key = normalizeKey(trimmed)
            if (key.isEmpty() || !seen.add(key)) continue
            result += trimmed
        }
        return result
    }
}
