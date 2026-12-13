package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrustedProxyTest {

    @Test
    void disabledProxyIgnoresForwardedHeaders() throws Exception {
        TrustedProxy proxy = TrustedProxy.disabled();
        assertFalse(proxy.isEnabled());

        InetAddress direct = InetAddress.getByName("127.0.0.1");
        Map<String, String> headers = Map.of(
                "X-Forwarded-For", "198.51.100.42",
                "X-Real-IP", "198.51.100.42");
        assertEquals("127.0.0.1", proxy.resolve(direct, headers::get));
    }

    @Test
    void rejectsForwardedHeadersFromUntrustedDirectPeers() throws Exception {
        TrustedProxy proxy = TrustedProxy.of("10.0.0.0/8,127.0.0.1", 1, null);
        assertTrue(proxy.isEnabled());

        InetAddress untrustedPeer = InetAddress.getByName("203.0.113.99");
        Map<String, String> headers = Map.of("X-Forwarded-For", "198.51.100.1");
        assertEquals("203.0.113.99", proxy.resolve(untrustedPeer, headers::get));
    }

    @Test
    void extractsRightmostUntrustedClientFromXForwardedForDefeatingSpoofing() throws Exception {
        TrustedProxy proxy = TrustedProxy.of("loopback,10.0.0.0/8", 1, null);
        InetAddress proxyPeer = InetAddress.getByName("127.0.0.1");

        // Spoofed leftmost IP is ignored; rightmost non-trusted hop is chosen
        Map<String, String> spoofed = Map.of("X-Forwarded-For", "1.1.1.1, 198.51.100.7, 10.2.3.4");
        assertEquals("198.51.100.7", proxy.resolve(proxyPeer, spoofed::get));

        // Private alias covers Docker bridge + CGNAT + IPv6 ULA
        TrustedProxy privateProxy = TrustedProxy.of("private", 1, null);
        InetAddress dockerGateway = InetAddress.getByName("172.17.0.1");
        Map<String, String> behindDocker = Map.of("X-Forwarded-For", "9.9.9.9, 203.0.113.15, 172.17.0.2");
        assertEquals("203.0.113.15", privateProxy.resolve(dockerGateway, behindDocker::get));
    }

    @Test
    void honorsTrustedProxyHopsWhenTrustingAllPeers() throws Exception {
        TrustedProxy singleHop = TrustedProxy.fromSettings(null, "true", "1", null);
        TrustedProxy twoHops = TrustedProxy.fromSettings(null, "true", "2", null);
        InetAddress renderProxy = InetAddress.getByName("100.64.0.5");

        Map<String, String> headers = Map.of("X-Forwarded-For", "8.8.8.8, 203.0.113.20, 198.51.100.2");
        assertEquals("198.51.100.2", singleHop.resolve(renderProxy, headers::get));
        assertEquals("203.0.113.20", twoHops.resolve(renderProxy, headers::get));
    }

    @Test
    void supportsPreferredHeaderFallbackAndIpv6Normalization() throws Exception {
        TrustedProxy cfProxy = TrustedProxy.fromSettings("*", null, "1", "CF-Connecting-IP");
        InetAddress proxyPeer = InetAddress.getByName("10.0.0.1");

        Map<String, String> cfHeaders = Map.of(
                "CF-Connecting-IP", "[2001:0db8::0001]:443",
                "X-Forwarded-For", "198.51.100.1");
        assertEquals("2001:db8:0:0:0:0:0:1", cfProxy.resolve(proxyPeer, cfHeaders::get));

        // Falls back to X-Real-IP when X-Forwarded-For is absent, and ignores hostnames
        TrustedProxy fallbackProxy = TrustedProxy.of("127.0.0.1", 1, null);
        Map<String, String> realIpHeaders = Map.of("X-Real-IP", "203.0.113.88:51234");
        assertEquals("203.0.113.88", fallbackProxy.resolve(InetAddress.getByName("127.0.0.1"), realIpHeaders::get));

        Map<String, String> invalidHeaders = Map.of("X-Forwarded-For", "evil.example.com");
        assertEquals("127.0.0.1", fallbackProxy.resolve(InetAddress.getByName("127.0.0.1"), invalidHeaders::get));
    }
}
