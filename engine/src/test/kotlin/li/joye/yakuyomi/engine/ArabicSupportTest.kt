package li.joye.yakuyomi.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Unit tests for Arabic target-language support:
 * - Arabic Unicode block & target-language detection
 * - Forced horizontal orientation for Arabic (never vertical)
 * - Automatic bundled Arabic font selection without affecting CJK/Latin
 * - Arabic prompt generation, few-shot selection, bidi-safe line parsing
 * - Bundled Noto Sans Arabic SemiBold TTF asset presence & TrueType header validity
 */
class ArabicSupportTest {

    // ── Arabic Unicode & target-language detection ──

    @Test fun detectsAllArabicUnicodeBlocks() {
        assertTrue(Renderer.containsArabic("مرحبا بالعالم"))              // U+0600..U+06FF (Arabic)
        assertTrue(Renderer.containsArabic("هل أنت بخير؟"))              // includes Arabic question mark U+061F
        assertTrue(Renderer.containsArabic("\u0750"))                    // U+0750..U+077F (Arabic Supplement)
        assertTrue(Renderer.containsArabic("\u08A0"))                    // U+08A0..U+08FF (Arabic Extended-A)
        assertTrue(Renderer.containsArabic("\uFB50"))                    // U+FB50..U+FDFF (Presentation Forms-A)
        assertTrue(Renderer.containsArabic("\uFE70"))                    // U+FE70..U+FEFF (Presentation Forms-B)
        assertTrue(Renderer.containsArabic("OK، حسناً!"))                // Mixed Latin + Arabic

        assertFalse(Renderer.containsArabic("Hello World!"))
        assertFalse(Renderer.containsArabic("好尷尬…我不想引人注目"))
        assertFalse(Renderer.containsArabic("恥ずかしい…"))
        assertFalse(Renderer.containsArabic("12345!?"))
    }

    @Test fun detectsArabicTargetLanguagePreset() {
        assertTrue(TranslatorConfig.isArabicTarget(TranslatorConfig.ARABIC_TARGET_LANG))
        assertTrue(TranslatorConfig.isArabicTarget("Arabic"))
        assertTrue(TranslatorConfig.isArabicTarget("arabic"))
        assertTrue(TranslatorConfig.isArabicTarget("العربية"))
        assertTrue(TranslatorConfig.isArabicTarget("ar"))

        assertFalse(TranslatorConfig.isArabicTarget(TranslatorConfig.DEFAULT_TARGET_LANG))
        assertFalse(TranslatorConfig.isArabicTarget("English"))
        assertFalse(TranslatorConfig.isArabicTarget("Japanese"))
        assertFalse(TranslatorConfig.isArabicTarget("Korean"))
        assertFalse(TranslatorConfig.isArabicTarget(""))
    }

    // ── Forced horizontal orientation ──

    @Test fun forcesHorizontalOrientationForArabicEvenWhenVerticalRequested() {
        val arabic = "هذا محرج… لا أريد لفت الأنظار…"
        assertFalse(Renderer.shouldUseVertical(TextOrientation.AUTO, "v", arabic, TranslatorConfig.DEFAULT_TARGET_LANG))
        assertFalse(Renderer.shouldUseVertical(TextOrientation.VERTICAL, "v", arabic, TranslatorConfig.DEFAULT_TARGET_LANG))
        assertFalse(Renderer.shouldUseVertical(TextOrientation.HORIZONTAL, "v", arabic, TranslatorConfig.DEFAULT_TARGET_LANG))
        // Even non-Arabic text (e.g. numbers/short ASCII) under Arabic target stays horizontal
        assertFalse(Renderer.shouldUseVertical(TextOrientation.AUTO, "v", "OK!", TranslatorConfig.ARABIC_TARGET_LANG))
        assertFalse(Renderer.shouldUseVertical(TextOrientation.VERTICAL, "v", "OK!", TranslatorConfig.ARABIC_TARGET_LANG))
    }

    @Test fun preservesExistingOrientationForNonArabicLanguages() {
        val cjk = "好尷尬…我不想引人注目"
        assertTrue(Renderer.shouldUseVertical(TextOrientation.AUTO, "v", cjk, TranslatorConfig.DEFAULT_TARGET_LANG))
        assertFalse(Renderer.shouldUseVertical(TextOrientation.AUTO, "h", cjk, TranslatorConfig.DEFAULT_TARGET_LANG))
        assertTrue(Renderer.shouldUseVertical(TextOrientation.VERTICAL, "h", cjk, TranslatorConfig.DEFAULT_TARGET_LANG))
        assertFalse(Renderer.shouldUseVertical(TextOrientation.HORIZONTAL, "v", cjk, TranslatorConfig.DEFAULT_TARGET_LANG))
    }

    // ── Font selection ──

    @Test fun autoSelectsArabicFontForArabicTargetOrArabicTextOnly() {
        assertEquals(
            FontSelection.BUNDLED_ARABIC,
            Renderer.selectFont("مرحبا", TranslatorConfig.DEFAULT_TARGET_LANG),
        )
        assertEquals(
            FontSelection.BUNDLED_ARABIC,
            Renderer.selectFont("100%", TranslatorConfig.ARABIC_TARGET_LANG),
        )
        assertEquals(
            FontSelection.BUNDLED_ARABIC,
            Renderer.selectFont("هل أنت بخير؟!", TranslatorConfig.ARABIC_TARGET_LANG),
        )

        // CJK & Latin untouched when target is non-Arabic
        assertEquals(
            FontSelection.DEFAULT,
            Renderer.selectFont("好尷尬…", TranslatorConfig.DEFAULT_TARGET_LANG),
        )
        assertEquals(
            FontSelection.DEFAULT,
            Renderer.selectFont("Hello!", "English"),
        )
        assertEquals(
            FontSelection.DEFAULT,
            Renderer.selectFont("恥ずかしい…", "Japanese"),
        )
    }

    // ── Prompt & few-shot generation ──

    @Test fun arabicPromptIncludesRtlPunctuationAndLogicalOrderRules() {
        val translator = LlmTranslator(
            apiKey = "test-key",
            cfg = TranslatorConfig(toLangName = TranslatorConfig.ARABIC_TARGET_LANG),
        )
        val prompt = translator.systemPrompt()
        assertTrue(prompt.contains(TranslatorConfig.ARABIC_TARGET_LANG))
        assertTrue("Should instruct proper Arabic punctuation", prompt.contains("؟") && prompt.contains("،"))
        assertTrue("Should forbid manual character reversal", prompt.contains("NEVER manually reverse"))
        assertTrue("Should keep <|number|> format rule", prompt.contains("<|number|>"))

        // Auto-resolves built-in Arabic few-shot when caller did not override default CHT few-shot
        val (src, tgt) = translator.resolveFewShot()
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_SOURCE, src)
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_TARGET_ARABIC, tgt)
        assertTrue(Renderer.containsArabic(tgt))
        assertTrue(tgt.contains("<|1|>") && tgt.contains("<|2|>") && tgt.contains("<|3|>"))
    }

    @Test fun nonArabicPromptRemainsUnchanged() {
        val chtTranslator = LlmTranslator("test-key", TranslatorConfig())
        val enTranslator = LlmTranslator("test-key", TranslatorConfig(toLangName = "English"))
        assertFalse(chtTranslator.systemPrompt().contains("NEVER manually reverse"))
        assertFalse(enTranslator.systemPrompt().contains("NEVER manually reverse"))

        val (defaultSrc, defaultTgt) = TranslatorConfig.defaultSamplesFor(TranslatorConfig.DEFAULT_TARGET_LANG)
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_SOURCE, defaultSrc)
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_TARGET_CHT, defaultTgt)

        val (arSrc, arTgt) = TranslatorConfig.defaultSamplesFor(TranslatorConfig.ARABIC_TARGET_LANG)
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_SOURCE, arSrc)
        assertEquals(TranslatorConfig.BUILTIN_SAMPLE_TARGET_ARABIC, arTgt)

        val (enSrc, enTgt) = TranslatorConfig.defaultSamplesFor("English")
        assertEquals("", enSrc)
        assertEquals("", enTgt)
    }

    @Test fun respectsExplicitEmptyFewShotForArabic() {
        val translator = LlmTranslator(
            apiKey = "test-key",
            cfg = TranslatorConfig(
                toLangName = TranslatorConfig.ARABIC_TARGET_LANG,
                sampleSource = "",
                sampleTarget = "",
            ),
        )
        assertEquals("" to "", translator.resolveFewShot())
    }

    @Test fun parsesArabicNumberedLinesWithOptionalBidiMarks() {
        val translator = LlmTranslator(
            apiKey = "test-key",
            cfg = TranslatorConfig(toLangName = TranslatorConfig.ARABIC_TARGET_LANG),
        )
        val raw = "\u200F<|1|>مرحباً، كيف حالك؟\n<|2|>أنا بخير!\n\uFEFF<|3|>لا أصدق هذا…"
        val parsed = translator.parse(raw)
        assertEquals(3, parsed.size)
        assertEquals("مرحباً، كيف حالك؟", parsed[1])
        assertEquals("أنا بخير!", parsed[2])
        assertEquals("لا أصدق هذا…", parsed[3])
    }

    // ── Bundled Arabic font asset verification ──

    @Test fun bundledArabicFontAssetExistsAndIsValidTrueType() {
        val fontFile = File("src/main/assets/${EngineFonts.ARABIC_FONT_ASSET}")
        assertTrue("Bundled Arabic font must exist at ${fontFile.path}", fontFile.isFile)
        assertTrue("Bundled Arabic font must be non-empty", fontFile.length() > 50_000L)
        val header = fontFile.inputStream().use { ins ->
            ByteArray(4).also { assertEquals(4, ins.read(it)) }
        }
        // Standard TrueType SFNT version header: 0x00 0x01 0x00 0x00
        assertEquals(0x00.toByte(), header[0])
        assertEquals(0x01.toByte(), header[1])
        assertEquals(0x00.toByte(), header[2])
        assertEquals(0x00.toByte(), header[3])
    }
}
