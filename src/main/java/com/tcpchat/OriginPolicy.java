package com.tcpchat;

import java.net.InetAddress;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

final class OriginPolicy {
    private static final OriginPolicy SAME_ORIGIN_DEV = new OriginPolicy(false, List.of(), false);
    private static final OriginPolicy SAME_ORIGIN_STRICT = new OriginPolicy(false, List.of(), true);
    private static final OriginPolicy PERMISSIVE = new OriginPolicy(true, List.of(), false);

    private final boolean allowAny;
    private final List<String> allowedOrigins;
    private final boolean requireOrigin;

    private OriginPolicy(boolean allowAny, List<String> allowedOrigins, boolean requireOrigin) {
        this.allowAny = allowAny;
        this.allowedOrigins = allowedOrigins;
        this.requireOrigin = requireOrigin;
    }

    static OriginPolicy sameOrigin(boolean requireOrigin) {
        return requireOrigin ? SAME_ORIGIN_STRICT : SAME_ORIGIN_DEV;
    }

    static OriginPolicy permissive() {
        return PERMISSIVE;
    }

    static OriginPolicy allowList(List<String> origins, boolean requireOrigin) {
        if (origins == null || origins.isEmpty()) {
            return sameOrigin(requireOrigin);
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String raw : origins) {
            String clean = normalizeOrigin(raw);
            if (clean != null) {
                normalized.add(clean);
            }
        }
        if (normalized.isEmpty()) {
            return sameOrigin(requireOrigin);
        }
        return new OriginPolicy(false, List.copyOf(normalized), requireOrigin);
    }

    static OriginPolicy fromEnv() {
        String envName = firstNonBlank(
                System.getenv("WISP_ENV"),
                System.getenv("APP_ENV"),
                System.getenv("ENV"));
        return fromSettings(
                System.getenv("ALLOWED_ORIGINS"),
                envName,
                System.getenv("WS_REQUIRE_ORIGIN"));
    }

    static OriginPolicy fromSettings(String allowedOriginsEnv, String envName, String requireOriginEnv) {
        boolean production = isProductionEnv(envName);
        boolean requireOrigin = parseBoolean(requireOriginEnv, production);

        if (allowedOriginsEnv != null && !allowedOriginsEnv.isBlank()) {
            Set<String> normalized = new LinkedHashSet<>();
            boolean sameOriginRequested = false;
            for (String rawToken : allowedOriginsEnv.split(",")) {
                String token = rawToken.trim();
                if (token.isEmpty()) {
                    continue;
                }
                if ("*".equals(token) || "any".equalsIgnoreCase(token)) {
                    return new OriginPolicy(true, List.of(), parseBoolean(requireOriginEnv, false));
                }
                if ("same-origin".equalsIgnoreCase(token)
                        || "self".equalsIgnoreCase(token)
                        || "none".equalsIgnoreCase(token)) {
                    sameOriginRequested = true;
                    continue;
                }
                String clean = normalizeOrigin(token);
                if (clean != null) {
                    normalized.add(clean);
                }
            }
            if (!normalized.isEmpty()) {
                return new OriginPolicy(false, List.copyOf(normalized), requireOrigin);
            }
            if (sameOriginRequested) {
                return sameOrigin(requireOrigin);
            }
        }

        return sameOrigin(requireOrigin);
    }

    boolean allowsAnyOrigin() {
        return allowAny;
    }

    List<String> allowedOrigins() {
        return allowedOrigins;
    }

    boolean requireOrigin() {
        return requireOrigin;
    }

    boolean isAllowedWebSocketOrigin(String originHeader, String requestOrigin) {
        if (originHeader == null) {
            return !requireOrigin;
        }
        String trimmed = originHeader.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
            return false;
        }
        if (allowAny) {
            return true;
        }
        String normalizedOrigin = normalizeOrigin(trimmed);
        if (normalizedOrigin == null) {
            return false;
        }
        if (!allowedOrigins.isEmpty()) {
            return allowedOrigins.contains(normalizedOrigin);
        }
        String normalizedRequest = normalizeOrigin(requestOrigin);
        return normalizedRequest != null && normalizedRequest.equals(normalizedOrigin);
    }

    static String effectiveRequestOrigin(
            String scheme,
            String hostHeader,
            InetAddress directAddress,
            TrustedProxy trustedProxy,
            Function<String, String> headerLookup) {
        String effectiveScheme = scheme != null && !scheme.isBlank()
                ? scheme.trim().toLowerCase(Locale.ROOT)
                : "http";
        String effectiveHost = hostHeader != null ? hostHeader.trim() : "";

        if (trustedProxy != null && trustedProxy.trustsPeer(directAddress) && headerLookup != null) {
            String forwardedProto = firstToken(headerLookup.apply("X-Forwarded-Proto"));
            if (forwardedProto == null) {
                forwardedProto = extractForwardedParam(headerLookup.apply("Forwarded"), "proto");
            }
            if ("http".equalsIgnoreCase(forwardedProto) || "https".equalsIgnoreCase(forwardedProto)) {
                effectiveScheme = forwardedProto.toLowerCase(Locale.ROOT);
            }

            String forwardedHost = firstToken(headerLookup.apply("X-Forwarded-Host"));
            if (forwardedHost == null) {
                forwardedHost = extractForwardedParam(headerLookup.apply("Forwarded"), "host");
            }
            if (forwardedHost != null && !forwardedHost.isEmpty()) {
                effectiveHost = forwardedHost;
            }
        }

        if (effectiveHost.isEmpty()) {
            return null;
        }
        return normalizeOrigin(effectiveScheme + "://" + effectiveHost);
    }

    static String normalizeOrigin(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
            return null;
        }
        int schemeEnd = trimmed.indexOf("://");
        if (schemeEnd > 0 && trimmed.endsWith("/") && trimmed.indexOf('/', schemeEnd + 3) == trimmed.length() - 1) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (Exception e) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            return null;
        }
        String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
        if (uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return null;
        }
        String path = uri.getRawPath();
        if (path != null && !path.isEmpty()) {
            return null;
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return null;
        }
        int port = uri.getPort();
        if ((port == 80 && "http".equals(normalizedScheme)) || (port == 443 && "https".equals(normalizedScheme))) {
            port = -1;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        return port > 0
                ? normalizedScheme + "://" + normalizedHost + ":" + port
                : normalizedScheme + "://" + normalizedHost;
    }

    private static boolean isProductionEnv(String envName) {
        if (envName == null) {
            return false;
        }
        String clean = envName.trim().toLowerCase(Locale.ROOT);
        return "production".equals(clean) || "prod".equals(clean);
    }

    private static boolean parseBoolean(String value, boolean defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        String clean = value.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(clean) || "1".equals(clean) || "yes".equals(clean) || "on".equals(clean)) {
            return true;
        }
        if ("false".equals(clean) || "0".equals(clean) || "no".equals(clean) || "off".equals(clean)) {
            return false;
        }
        return defaultValue;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String firstToken(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        int comma = raw.indexOf(',');
        String token = (comma >= 0 ? raw.substring(0, comma) : raw).trim();
        return token.isEmpty() ? null : token;
    }

    private static String extractForwardedParam(String headerValue, String paramName) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        String entry = firstToken(headerValue);
        if (entry == null) {
            return null;
        }
        for (String part : entry.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = part.substring(0, eq).trim();
            if (!paramName.equalsIgnoreCase(key)) {
                continue;
            }
            String val = part.substring(eq + 1).trim();
            if (val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2) {
                val = val.substring(1, val.length() - 1);
            }
            return val.isEmpty() ? null : val;
        }
        return null;
    }
}
