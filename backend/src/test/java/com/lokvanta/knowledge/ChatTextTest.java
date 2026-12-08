package com.lokvanta.knowledge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChatTextTest {
    @Test
    void detectsEnglishKannadaAndMixed() {
        assertEquals("en", ChatText.detectLanguage("How do I file a complaint?"));
        assertEquals("kn", ChatText.detectLanguage("ದೂರು ಸಲ್ಲಿಸುವುದು ಹೇಗೆ"));
        assertEquals("kn", ChatText.detectLanguage("ನನ್ನ complaint status ಏನು"));
        assertEquals("en", ChatText.detectLanguage("12345 ???"));
    }

    @Test
    void romanisedKannadaGetsEnglishAndKannadaKeywords() {
        var k = ChatText.keywords("kasa yaavaga tegiyuttare");
        assertTrue(k.contains("garbage") && k.contains("ಕಸ"));
        assertFalse(ChatText.keywords("how do i track").contains("how"));
    }

    @Test
    void kannadaSuffixesStillMatch() {
        assertTrue(ChatText.score(List.of("ಕಸ"), "ಕಸವನ್ನು ತೆಗೆಯಿರಿ") > 0);
        assertEquals(0, ChatText.score(List.of("potholes"), "garbage collection"), 0.0001);
    }

    @Test
    void referenceIdAndStatusIntent() {
        assertEquals("LKV-2026-ELC-001000-K7F3QX", ChatText.findReference("status of lkv-2026-elc-001000-k7f3qx please"));
        assertNull(ChatText.findReference("hello"));
        assertTrue(ChatText.asksForStatus("what is the status of my complaint"));
        assertTrue(ChatText.asksForStatus("ನನ್ನ ದೂರಿನ ಸ್ಥಿತಿ ಏನು"));
        assertFalse(ChatText.asksForStatus("How do I track a complaint?"));
    }
}
