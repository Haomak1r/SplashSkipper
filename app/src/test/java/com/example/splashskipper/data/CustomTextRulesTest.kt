package com.example.splashskipper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomTextRulesTest {

    @Test
    fun trimsAndEnforcesLengthAndCharacterRules() {
        val added = CustomTextRules.add(emptyList(), "  免广告  ")
        assertTrue(added is CustomTextAddResult.Added)
        added as CustomTextAddResult.Added
        assertEquals("免广告", added.added)
        assertEquals(listOf("免广告"), added.texts)

        // 16 characters is the maximum length; 17 is rejected.
        val sixteen = "一".repeat(16)
        assertEquals(16, sixteen.length)
        assertNull(CustomTextRules.validate(sixteen, emptyList()))
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.TOO_LONG),
            CustomTextRules.add(emptyList(), "一".repeat(17))
        )
        // Trimming happens before the length check.
        assertNull(CustomTextRules.validate("  " + "a".repeat(16) + "  ", emptyList()))

        // Blank / whitespace-only input.
        assertEquals(CustomTextAddResult.Rejected(CustomTextError.BLANK), CustomTextRules.add(emptyList(), ""))
        assertEquals(CustomTextAddResult.Rejected(CustomTextError.BLANK), CustomTextRules.add(emptyList(), "   \t "))
        // Control characters inside the text are rejected (newline, NUL, DEL).
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.CONTROL_CHARS),
            CustomTextRules.add(emptyList(), "免\n广告")
        )
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.CONTROL_CHARS),
            CustomTextRules.add(emptyList(), "免\u0000广告")
        )
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.CONTROL_CHARS),
            CustomTextRules.add(emptyList(), "免\u007F广告")
        )
        // Zero-width-only text would normalize to nothing and can never match.
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.INVISIBLE),
            CustomTextRules.add(emptyList(), "\u200B\u200B")
        )
    }

    @Test
    fun rejectsDuplicatesAfterNormalization() {
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.DUPLICATE),
            CustomTextRules.add(listOf("免广告"), "免广告")
        )
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.DUPLICATE),
            CustomTextRules.add(listOf("免广告"), "  免广告 ")
        )
        // Full-width / case variants normalize to the same key.
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.DUPLICATE),
            CustomTextRules.add(listOf("VIP"), "ｖｉｐ")
        )
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.DUPLICATE),
            CustomTextRules.add(listOf("VIP"), "vip")
        )
        // Whitespace runs collapse during normalization, so these collide too.
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.DUPLICATE),
            CustomTextRules.add(listOf("免 广告"), "免　　　广告")
        )
        // Whitespace is collapsed but not removed: these remain distinct texts.
        assertNull(CustomTextRules.validate("免广告", listOf("免 广告")))
        assertNull(CustomTextRules.validate("Skip Now", listOf("SkipNow")))
    }

    @Test
    fun capsAtFiveTexts() {
        var texts = emptyList<String>()
        for (i in 1..5) {
            val result = CustomTextRules.add(texts, "文案$i")
            assertTrue("entry $i should be accepted", result is CustomTextAddResult.Added)
            texts = (result as CustomTextAddResult.Added).texts
        }
        assertEquals(5, texts.size)
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.TOO_MANY),
            CustomTextRules.add(texts, "第六条")
        )
        // Even invalid/blank input reports the cap once five texts are stored.
        assertEquals(
            CustomTextAddResult.Rejected(CustomTextError.TOO_MANY),
            CustomTextRules.add(texts, "")
        )
        assertEquals(5, CustomTextRules.sanitizeStored(texts + "第六条").size)
        assertEquals(texts, CustomTextRules.sanitizeStored(texts + "第六条"))
    }

    @Test
    fun removeAndSanitizeStoredKeepOrderAndDropInvalidEntries() {
        assertEquals(listOf("免广告", "限时"), CustomTextRules.remove(listOf("免广告", "VIP", "限时"), "VIP"))
        assertEquals(listOf("免广告"), CustomTextRules.remove(listOf("免广告"), "不存在"))
        assertTrue(CustomTextRules.remove(emptyList(), "任意").isEmpty())

        val raw = listOf(
            "  免广告  ",
            "",
            "   ",
            "a".repeat(17),
            "坏\n文案",
            "VIP",
            "ｖｉｐ",
            "免广告",
            "限时 1",
            "限时 2",
            "限时 3",
            "限时 4",
            "限时 5"
        )
        assertEquals(listOf("免广告", "VIP", "限时 1", "限时 2", "限时 3"), CustomTextRules.sanitizeStored(raw))
        assertTrue(CustomTextRules.sanitizeStored(emptyList()).isEmpty())
    }
}
