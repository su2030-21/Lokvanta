package com.lokvanta.knowledge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KnowledgeSyncTest {
    @Test
    void robotsRulesAreHonouredPerPathForTheStarGroup() {
        assertTrue(KnowledgeSync.disallows("User-agent: *\nDisallow: /\n", "/a"));
        assertTrue(KnowledgeSync.disallows("User-agent: *\nDisallow: /private # x\n", "/private/page"));
        assertFalse(KnowledgeSync.disallows("User-agent: *\nDisallow: /private\n", "/public"));
        assertFalse(KnowledgeSync.disallows("User-agent: *\nDisallow:\n", "/a"));
        assertFalse(KnowledgeSync.disallows("User-agent: badbot\nDisallow: /\n", "/a"));
    }

    @Test
    void privateAndLocalAddressesAreRejected() {
        assertFalse(KnowledgeSync.isPublicHost("localhost"));
        assertFalse(KnowledgeSync.isPublicHost("127.0.0.1"));
        assertFalse(KnowledgeSync.isPublicHost("169.254.169.254"));
        assertFalse(KnowledgeSync.isPublicHost("10.1.2.3"));
        assertFalse(KnowledgeSync.isPublicHost("100.64.0.1"));
        assertFalse(KnowledgeSync.isPublicHost("[::1]".replace("[", "").replace("]", "")));
        assertTrue(KnowledgeSync.isPublicHost("8.8.8.8"));
    }

    @Test
    void htmlIsReducedToText() {
        assertEquals("Hello world <ok>", KnowledgeSync.htmlToText("<html><nav>Menu</nav><script>x()</script><p>Hello</p> <b>world</b> &lt;ok&gt;</html>"));
    }
}
