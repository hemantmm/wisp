package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OriginPolicyTest {

    @Test
    void defaultSettingsDisableCrossOriginCorsAndEnforceSameOriginWhenPresent() {
        OriginPolicy policy = OriginPolicy.fromSettings(null, null, null);
        assertFalse(policy.allowsAnyOrigin());
        assertTrue(policy.allowedOrigins().isEmpty());
        assertFalse(policy.requireOrigin());

        assertTrue(policy.isAllowedWebSocketOrigin("http://localhost:8080", "http://localhost:8080"));
        assertTrue(policy.isAllowedWebSocketOrigin("https://Example.COM:443", "https://example.com"));
        assertTrue(policy.isAllowedWebSocketOrigin(null, "http://localhost:8080"));

        assertFalse(policy.isAllowedWebSocketOrigin("", "http://localhost:8080"));
        assertFalse(policy.isAllowedWebSocketOrigin("null", "http://localhost:8080"));
        assertFalse(policy.isAllowedWebSocketOrigin("https://evil.com", "http://localhost:8080"));
        assertFalse(policy.isAllowedWebSocketOrigin("http://localhost:5173", "http://localhost:8080"));
        assertFalse(policy.isAllowedWebSocketOrigin("ftp://localhost:8080", "http://localhost:8080"));
    }

    @Test
    void productionEnvRequiresValidOriginAndSupportsAllowList() {
        OriginPolicy strictProd = OriginPolicy.fromSettings(null, "production", null);
        assertFalse(strictProd.allowsAnyOrigin());
        assertTrue(strictProd.allowedOrigins().isEmpty());
        assertTrue(strictProd.requireOrigin());
        assertFalse(strictProd.isAllowedWebSocketOrigin(null, "https://chat.example.com"));
        assertFalse(strictProd.isAllowedWebSocketOrigin("https://evil.com", "https://chat.example.com"));
        assertTrue(strictProd.isAllowedWebSocketOrigin("https://chat.example.com", "https://chat.example.com"));

        OriginPolicy listed = OriginPolicy.fromSettings(
                "https://Chat.Example.Com:443/, http://app.example.com:5173, invalid-entry",
                "production",
                null);
        assertFalse(listed.allowsAnyOrigin());
        assertEquals(java.util.List.of("https://chat.example.com", "http://app.example.com:5173"),
                listed.allowedOrigins());
        assertTrue(listed.isAllowedWebSocketOrigin("https://chat.example.com", "https://api.example.com"));
        assertTrue(listed.isAllowedWebSocketOrigin("http://app.example.com:5173", "https://api.example.com"));
        assertFalse(listed.isAllowedWebSocketOrigin("https://api.example.com", "https://api.example.com"));
        assertFalse(listed.isAllowedWebSocketOrigin(null, "https://chat.example.com"));

        OriginPolicy allowMissingOrigin = OriginPolicy.fromSettings("https://chat.example.com", "production", "false");
        assertTrue(allowMissingOrigin.isAllowedWebSocketOrigin(null, "https://api.example.com"));
    }

    @Test
    void explicitWildcardOptInAndSameOriginKeywordsWork() {
        OriginPolicy wildcard = OriginPolicy.fromSettings("*", null, null);
        assertTrue(wildcard.allowsAnyOrigin());
        assertTrue(wildcard.isAllowedWebSocketOrigin("https://anywhere.example", "http://localhost:8080"));
        assertFalse(wildcard.isAllowedWebSocketOrigin("null", "http://localhost:8080"));

        OriginPolicy sameOriginKeyword = OriginPolicy.fromSettings("same-origin", "production", null);
        assertFalse(sameOriginKeyword.allowsAnyOrigin());
        assertTrue(sameOriginKeyword.allowedOrigins().isEmpty());
        assertTrue(sameOriginKeyword.requireOrigin());
        assertTrue(sameOriginKeyword.isAllowedWebSocketOrigin("https://chat.example.com", "https://chat.example.com"));
        assertFalse(sameOriginKeyword.isAllowedWebSocketOrigin("https://other.example.com", "https://chat.example.com"));
    }

    @Test
    void effectiveRequestOriginHonorsForwardedHeadersOnlyFromTrustedProxy() throws Exception {
        TrustedProxy trustedLoopback = TrustedProxy.of("loopback", 1, null);
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        InetAddress publicClient = InetAddress.getByName("198.51.100.10");

        Map<String, String> headers = Map.of(
                "X-Forwarded-Proto", "https",
                "X-Forwarded-Host", "chat.example.com");

        assertEquals("https://chat.example.com", OriginPolicy.effectiveRequestOrigin(
                "http", "internal:8080", loopback, trustedLoopback, headers::get));

        // Untrusted client cannot spoof X-Forwarded-Proto / X-Forwarded-Host
        assertEquals("http://internal:8080", OriginPolicy.effectiveRequestOrigin(
                "http", "internal:8080", publicClient, trustedLoopback, headers::get));

        // Forwarded header fallback (RFC 7239)
        Map<String, String> rfc7239 = Map.of("Forwarded", "for=203.0.113.9;proto=https;host=\"wisp.example.com:8443\"");
        assertEquals("https://wisp.example.com:8443", OriginPolicy.effectiveRequestOrigin(
                "http", "localhost:8080", loopback, trustedLoopback, rfc7239::get));

        assertNull(OriginPolicy.normalizeOrigin("https://example.com/path"));
        assertNull(OriginPolicy.normalizeOrigin("https://user@example.com"));
    }
}
