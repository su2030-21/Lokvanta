package com.lokvanta.knowledge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KnowledgeSyncTest {
    @Test
    void robotsBlanketDisallowIsHonoured() {
        assertTrue(KnowledgeSync.disallowsAll("User-agent: *\nDisallow: /\n"));
        assertFalse(KnowledgeSync.disallowsAll("User-agent: *\nDisallow:\n"));
        assertFalse(KnowledgeSync.disallowsAll("User-agent: badbot\nDisallow: /\n"));
    }

    @Test
    void htmlIsReducedToText() {
        assertEquals("Hello world", KnowledgeSync.htmlToText("<html><script>x()</script><p>Hello</p> <b>world</b></html>"));
    }
}
