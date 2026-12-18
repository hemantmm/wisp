package com.tcpchat;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

final class TrustedProxy {
    private static final TrustedProxy DISABLED = new TrustedProxy(false, false, List.of(), 1, null);

    private final boolean enabled;
    private final boolean trustAllPeers;
    private final List<Cidr> trustedCidrs;
    private final int hops;
    private final String preferredHeader;

    private TrustedProxy(
            boolean enabled,
            boolean trustAllPeers,
            List<Cidr> trustedCidrs,
            int hops,
            String preferredHeader) {
        this.enabled = enabled;
        this.trustAllPeers = trustAllPeers;
        this.trustedCidrs = trustedCidrs;
        this.hops = Math.max(1, hops);
        this.preferredHeader = preferredHeader != null && !preferredHeader.isBlank()
                ? preferredHeader.trim()
                : null;
    }

    static TrustedProxy disabled() {
        return DISABLED;
    }

    static TrustedProxy fromEnv() {
        return fromSettings(
                System.getenv("TRUSTED_PROXIES"),
                System.getenv("TRUST_PROXY"),
                System.getenv("TRUSTED_PROXY_HOPS"),
                System.getenv("TRUSTED_PROXY_HEADER"));
    }

    static TrustedProxy fromSettings(
            String trustedProxiesEnv,
            String trustProxyEnv,
            String hopsEnv,
            String preferredHeader) {
        int hops = parsePositiveInt(hopsEnv, 1);
        if (trustedProxiesEnv != null && !trustedProxiesEnv.isBlank()) {
            return of(trustedProxiesEnv, hops, preferredHeader);
        }
        if (isTruthy(trustProxyEnv)) {
            return new TrustedProxy(true, true, List.of(), hops, preferredHeader);
        }
        return DISABLED;
    }

    static TrustedProxy of(String proxiesSpec, int hops, String preferredHeader) {
        if (proxiesSpec == null || proxiesSpec.isBlank()) {
            return DISABLED;
        }
        boolean trustAll = false;
        List<Cidr> cidrs = new ArrayList<>();
        for (String rawToken : proxiesSpec.split(",")) {
            String token = rawToken.trim();
            if (token.isEmpty()) {
                continue;
            }
            String lower = token.toLowerCase(Locale.ROOT);
            if ("*".equals(lower) || "any".equals(lower)) {
                trustAll = true;
            } else if ("loopback".equals(lower)) {
                cidrs.add(Cidr.parse("127.0.0.0/8"));
                cidrs.add(Cidr.parse("::1/128"));
            } else if ("private".equals(lower)) {
                cidrs.add(Cidr.parse("10.0.0.0/8"));
                cidrs.add(Cidr.parse("172.16.0.0/12"));
                cidrs.add(Cidr.parse("192.168.0.0/16"));
                cidrs.add(Cidr.parse("100.64.0.0/10"));
                cidrs.add(Cidr.parse("169.254.0.0/16"));
                cidrs.add(Cidr.parse("fc00::/7"));
                cidrs.add(Cidr.parse("fe80::/10"));
            } else {
                Cidr parsed = Cidr.parse(token);
                if (parsed != null) {
                    cidrs.add(parsed);
                }
            }
        }
        if (!trustAll && cidrs.isEmpty()) {
            return DISABLED;
        }
        return new TrustedProxy(true, trustAll, List.copyOf(cidrs), hops, preferredHeader);
    }

    boolean isEnabled() {
        return enabled;
    }

    boolean trustsPeer(InetAddress address) {
        return enabled && address != null && isTrustedPeer(address);
    }

    String resolve(InetAddress directAddress, Function<String, String> headerLookup) {
        String directIp = directAddress != null ? directAddress.getHostAddress() : null;
        if (!enabled || directAddress == null || !isTrustedPeer(directAddress) || headerLookup == null) {
            return directIp != null ? directIp : "unknown";
        }
        if (preferredHeader != null) {
            String headerValue = headerLookup.apply(preferredHeader);
            String resolved = "x-forwarded-for".equalsIgnoreCase(preferredHeader)
                    ? extractFromForwardedFor(headerValue)
                    : extractSingleOrLast(headerValue);
            if (resolved != null) {
                return resolved;
            }
        }
        String xff = extractFromForwardedFor(headerLookup.apply("X-Forwarded-For"));
        if (xff != null) {
            return xff;
        }
        InetAddress realIp = parseIpLiteral(headerLookup.apply("X-Real-IP"));
        if (realIp != null) {
            return realIp.getHostAddress();
        }
        return directIp;
    }

    private String extractSingleOrLast(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        InetAddress direct = parseIpLiteral(headerValue);
        if (direct != null) {
            return direct.getHostAddress();
        }
        return extractFromForwardedFor(headerValue);
    }

    private String extractFromForwardedFor(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        String[] parts = headerValue.split(",");
        if (trustAllPeers) {
            int toSkip = hops - 1;
            for (int i = parts.length - 1; i >= 0; i--) {
                InetAddress ip = parseIpLiteral(parts[i]);
                if (ip == null) {
                    return null;
                }
                if (toSkip > 0) {
                    toSkip--;
                    continue;
                }
                return ip.getHostAddress();
            }
            return null;
        }
        for (int i = parts.length - 1; i >= 0; i--) {
            InetAddress ip = parseIpLiteral(parts[i]);
            if (ip == null) {
                return null;
            }
            if (!matchesAnyCidr(ip)) {
                return ip.getHostAddress();
            }
        }
        return null;
    }

    private boolean isTrustedPeer(InetAddress address) {
        return trustAllPeers || matchesAnyCidr(address);
    }

    private boolean matchesAnyCidr(InetAddress address) {
        for (Cidr cidr : trustedCidrs) {
            if (cidr.matches(address)) {
                return true;
            }
        }
        return false;
    }

    static InetAddress parseIpLiteral(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty() || value.indexOf('%') >= 0) {
            return null;
        }
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close <= 1) {
                return null;
            }
            String after = value.substring(close + 1);
            if (!after.isEmpty() && (!after.startsWith(":") || !isDigits(after.substring(1)))) {
                return null;
            }
            value = value.substring(1, close);
        } else {
            int firstColon = value.indexOf(':');
            if (firstColon > 0 && firstColon == value.lastIndexOf(':') && value.indexOf('.') > 0) {
                String portPart = value.substring(firstColon + 1);
                if (!isDigits(portPart)) {
                    return null;
                }
                value = value.substring(0, firstColon);
            }
        }
        if (!isIpv4Literal(value) && !isIpv6LiteralSyntax(value)) {
            return null;
        }
        try {
            return InetAddress.getByName(value);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static boolean isIpv4Literal(String s) {
        String[] octets = s.split("\\.", -1);
        if (octets.length != 4) {
            return false;
        }
        for (String octet : octets) {
            if (octet.isEmpty() || octet.length() > 3 || !isDigits(octet)) {
                return false;
            }
            if (Integer.parseInt(octet) > 255) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIpv6LiteralSyntax(String s) {
        if (s.indexOf(':') < 0) {
            return false;
        }
        int doubleColon = s.indexOf("::");
        if (doubleColon >= 0 && s.indexOf("::", doubleColon + 2) >= 0) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex && c != ':' && c != '.') {
                return false;
            }
        }
        return true;
    }

    private static boolean isDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static int parsePositiveInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed >= 1 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean isTruthy(String raw) {
        if (raw == null) {
            return false;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return "true".equals(normalized) || "1".equals(normalized) || "yes".equals(normalized);
    }

    private record Cidr(byte[] network, int prefixBits) {
        static Cidr parse(String raw) {
            String trimmed = raw.trim();
            int slash = trimmed.indexOf('/');
            String ipPart = slash >= 0 ? trimmed.substring(0, slash) : trimmed;
            InetAddress address = parseIpLiteral(ipPart);
            if (address == null) {
                return null;
            }
            byte[] bytes = address.getAddress();
            int maxBits = bytes.length * 8;
            int prefixBits = maxBits;
            if (slash >= 0) {
                String prefixPart = trimmed.substring(slash + 1).trim();
                if (!isDigits(prefixPart)) {
                    return null;
                }
                prefixBits = Integer.parseInt(prefixPart);
                if (prefixBits < 0 || prefixBits > maxBits) {
                    return null;
                }
            }
            return new Cidr(bytes, prefixBits);
        }

        boolean matches(InetAddress candidate) {
            if (candidate == null) {
                return false;
            }
            if ((network.length == 4 && !(candidate instanceof Inet4Address))
                    || (network.length == 16 && !(candidate instanceof Inet6Address))) {
                return false;
            }
            byte[] target = candidate.getAddress();
            int fullBytes = prefixBits / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (network[i] != target[i]) {
                    return false;
                }
            }
            int remainingBits = prefixBits % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (network[fullBytes] & mask) == (target[fullBytes] & mask);
        }
    }
}
