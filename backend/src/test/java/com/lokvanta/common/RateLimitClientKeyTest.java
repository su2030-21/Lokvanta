package com.lokvanta.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class RateLimitClientKeyTest {
    @Test
    void ipv4IsKeptAsIs() {
        assertEquals("203.0.113.7", RateLimitFilter.clientKey("203.0.113.7"));
    }

    @Test
    void ipv6AddressesInTheSame64ShareAKey() {
        String a = RateLimitFilter.clientKey("2001:db8:1:2:aaaa:bbbb:cccc:dddd");
        String b = RateLimitFilter.clientKey("2001:db8:1:2:1111:2222:3333:4444");
        assertEquals(a, b);
        assertNotEquals(a, RateLimitFilter.clientKey("2001:db8:1:3::1"));
    }
}
