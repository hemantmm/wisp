package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkPreviewsTest {

    private static final LinkPreviews.HostChecker OFFLINE_PUBLIC_CHECK = uri -> {
        String host = uri.getHost();
        if (host != null && (host.equals("example.com") || host.equals("cdn.example.com"))) {
            String scheme = uri.getScheme();
            int port = uri.getPort();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && (port == -1 || port == 80 || port == 443);
        }
        return LinkPreviews.isPublicHttp(uri);
    };

    private static InputStream utf8(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void parsesOpenGraphMetadataUnescapesTruncatesAndFiltersImages() {
        String longTitle = "Title ".repeat(30); // > 120 chars
        String longDesc = "Desc &amp; &quot;quoted&quot; &#39;single&#39; &lt;tag&gt; " + "x".repeat(220);
        String html = """
                <html><head>
                <meta content="%s" property="og:title">
                <meta name="og:description" content="%s">
                <meta property="og:image" content="/assets/banner.png">
                <title>Fallback Ignored</title>
                </head></html>
                """.formatted(longTitle, longDesc);

        LinkPreviews previews = new LinkPreviews(
                req -> new LinkPreviews.Response(200, "", utf8(html)),
                OFFLINE_PUBLIC_CHECK,
                Duration.ofSeconds(2));
        try {
            Protocol.LinkPreview preview = previews.forText("Check https://example.com/post");
            assertNotNull(preview);
            assertEquals("https://example.com/post", preview.url());
            assertEquals("example.com", preview.site());
            assertEquals(120, preview.title().length());
            assertEquals(200, preview.description().length());
            assertTrue(preview.description().startsWith("Desc & \"quoted\" 'single' <tag> "));
            assertEquals("https://example.com/assets/banner.png", preview.image());
        } finally {
            previews.close();
        }
    }

    @Test
    void fallsBackToTitleTagAndDropsInsecureOrBlockedImages() {
        String httpPage = """
                <html><head>
                <title>  Plain &amp; Simple  </title>
                <meta property="og:image" content="http://cdn.example.com/insecure.png">
                </head></html>
                """;
        String blockedImgPage = """
                <html><head>
                <title>Blocked Image</title>
                <meta property="og:image" content="https://127.0.0.1/secret.png">
                </head></html>
                """;

        Map<String, String> pages = Map.of(
                "http://example.com/plain", httpPage,
                "https://example.com/blocked-img", blockedImgPage);
        LinkPreviews previews = new LinkPreviews(
                req -> new LinkPreviews.Response(200, "", utf8(pages.get(req.uri().toString()))),
                OFFLINE_PUBLIC_CHECK,
                Duration.ofSeconds(2));
        try {
            Protocol.LinkPreview plain = previews.forText("http://example.com/plain");
            assertNotNull(plain);
            assertEquals("Plain & Simple", plain.title());
            assertNull(plain.image());

            Protocol.LinkPreview blocked = previews.forText("https://example.com/blocked-img");
            assertNotNull(blocked);
            assertEquals("Blocked Image", blocked.title());
            assertNull(blocked.image());
        } finally {
            previews.close();
        }
    }

    @Test
    void followsUpToTwoRedirectsAndRejectsThirdRedirectOrBlockedTarget() {
        List<String> requested = new ArrayList<>();
        LinkPreviews previews = new LinkPreviews(req -> {
            String url = req.uri().toString();
            requested.add(url);
            return switch (url) {
                case "https://example.com/start" -> new LinkPreviews.Response(301, "/hop1", InputStream.nullInputStream());
                case "https://example.com/hop1" -> new LinkPreviews.Response(302, "https://cdn.example.com/final", InputStream.nullInputStream());
                case "https://cdn.example.com/final" -> new LinkPreviews.Response(200, "", utf8("<title>Final Destination</title>"));
                case "https://example.com/too-many" -> new LinkPreviews.Response(302, "/r1", InputStream.nullInputStream());
                case "https://example.com/r1" -> new LinkPreviews.Response(302, "/r2", InputStream.nullInputStream());
                case "https://example.com/r2" -> new LinkPreviews.Response(302, "/r3", InputStream.nullInputStream());
                case "https://example.com/r3" -> new LinkPreviews.Response(200, "", utf8("<title>Unreachable</title>"));
                case "https://example.com/ssrf" -> new LinkPreviews.Response(302, "http://127.0.0.1/metadata", InputStream.nullInputStream());
                case "https://example.com/blank-loc" -> new LinkPreviews.Response(302, "   ", InputStream.nullInputStream());
                default -> new LinkPreviews.Response(404, "", InputStream.nullInputStream());
            };
        }, OFFLINE_PUBLIC_CHECK, Duration.ofSeconds(2));
        try {
            Protocol.LinkPreview redirected = previews.forText("https://example.com/start");
            assertNotNull(redirected);
            assertEquals("https://cdn.example.com/final", redirected.url());
            assertEquals("cdn.example.com", redirected.site());
            assertEquals("Final Destination", redirected.title());

            assertNull(previews.forText("https://example.com/too-many"));
            assertFalse(requested.contains("https://example.com/r3"));

            assertNull(previews.forText("https://example.com/ssrf"));
            assertFalse(requested.contains("http://127.0.0.1/metadata"));

            assertNull(previews.forText("https://example.com/blank-loc"));
        } finally {
            previews.close();
        }
    }

    @Test
    void closesBodyAndReturnsNullOnNonSuccessStatus() {
        AtomicBoolean closed = new AtomicBoolean(false);
        InputStream tracked = new ByteArrayInputStream("error".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
        LinkPreviews previews = new LinkPreviews(
                req -> new LinkPreviews.Response(503, "", tracked),
                OFFLINE_PUBLIC_CHECK,
                Duration.ofSeconds(2));
        try {
            assertNull(previews.forText("https://example.com/down"));
            assertTrue(closed.get());
        } finally {
            previews.close();
        }
    }
}
