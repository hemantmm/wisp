package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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

    @Test
    void blocksAdditionalReservedIpv4AndIpv6Ranges() throws Exception {
        String[] blocked = {
                "0.1.2.3",
                "192.0.0.1",
                "192.0.2.1",
                "192.88.99.1",
                "198.18.0.1",
                "198.19.255.254",
                "198.51.100.1",
                "203.0.113.1",
                "240.0.0.1",
                "255.255.255.255",
                "64:ff9b::1",
                "64:ff9b::7f00:1",
                "64:ff9b:1::1",
                "100::1",
                "2001::1",
                "2001:2::1",
                "2001:db8::1",
                "3fff::1",
                "2002:7f00:1::1"
        };
        for (String ip : blocked) {
            InetAddress addr = InetAddress.getByName(ip);
            assertTrue(LinkPreviews.isBlockedAddress(addr), "Expected blocked IP: " + ip);
        }

        String[] allowed = {
                "93.184.216.34",
                "1.1.1.1",
                "2606:2800:220:1:248:1893:25c8:1946",
                "2002:5db8:d822::1"
        };
        for (String ip : allowed) {
            InetAddress addr = InetAddress.getByName(ip);
            assertFalse(LinkPreviews.isBlockedAddress(addr), "Expected public IP: " + ip);
        }
    }

    @Test
    void pinsSingleDnsResolutionAcrossZeroTtlRebindingAndDecodesChunkedResponse() throws Exception {
        InetAddress publicIp = InetAddress.getByAddress("rebind.example", new byte[]{93, (byte) 184, (byte) 216, 34});
        InetAddress rebindLoopback = InetAddress.getByAddress("rebind.example", new byte[]{127, 0, 0, 1});
        AtomicInteger dnsCalls = new AtomicInteger(0);
        List<InetAddress> connectedAddresses = new ArrayList<>();
        ByteArrayOutputStream writtenRequest = new ByteArrayOutputStream();
        AtomicBoolean socketClosed = new AtomicBoolean(false);

        String chunkedHttp = "HTTP/1.1 200 OK\r\n"
                + "Transfer-Encoding: chunked\r\n"
                + "Content-Type: text/html\r\n"
                + "\r\n"
                + "a\r\n"
                + "<html><tit\r\n"
                + "15\r\n"
                + "le>Pinned Ok</title>\n\r\n"
                + "7\r\n"
                + "</html>\r\n"
                + "0\r\n\r\n";

        LinkPreviews previews = new LinkPreviews(
                host -> dnsCalls.incrementAndGet() == 1
                        ? new InetAddress[]{publicIp}
                        : new InetAddress[]{rebindLoopback},
                (uri, address, port, timeoutMs) -> {
                    connectedAddresses.add(address);
                    assertEquals(80, port);
                    return new Socket() {
                        private final ByteArrayInputStream in = new ByteArrayInputStream(
                                chunkedHttp.getBytes(StandardCharsets.UTF_8));

                        @Override
                        public void setSoTimeout(int timeout) {}

                        @Override
                        public InputStream getInputStream() {
                            return in;
                        }

                        @Override
                        public OutputStream getOutputStream() {
                            return writtenRequest;
                        }

                        @Override
                        public synchronized void close() {
                            socketClosed.set(true);
                        }
                    };
                },
                Duration.ofSeconds(2));
        try {
            Protocol.LinkPreview preview = previews.forText("See http://rebind.example/hello?a=1");
            assertNotNull(preview);
            assertEquals("Pinned Ok", preview.title());
            assertEquals(1, dnsCalls.get(), "DNS must resolve once per hop without TOCTOU second lookup");
            assertEquals(List.of(publicIp), connectedAddresses);
            String rawReq = writtenRequest.toString(StandardCharsets.US_ASCII);
            assertTrue(rawReq.startsWith("GET /hello?a=1 HTTP/1.1\r\n"));
            assertTrue(rawReq.contains("Host: rebind.example\r\n"));
            assertTrue(socketClosed.get());
        } finally {
            previews.close();
        }
    }

    @Test
    void rejectsMultiRecordDnsResponseContainingBlockedAddress() throws Exception {
        InetAddress publicIp = InetAddress.getByAddress("mixed.example", new byte[]{93, (byte) 184, (byte) 216, 34});
        InetAddress metadataIp = InetAddress.getByAddress("mixed.example", new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254});
        AtomicInteger connectCalls = new AtomicInteger(0);

        LinkPreviews previews = new LinkPreviews(
                host -> new InetAddress[]{publicIp, metadataIp},
                (uri, address, port, timeoutMs) -> {
                    connectCalls.incrementAndGet();
                    throw new AssertionError("Should never connect when any resolved IP is blocked");
                },
                Duration.ofSeconds(2));
        try {
            assertNull(previews.forText("https://mixed.example/secret"));
            assertEquals(0, connectCalls.get());
        } finally {
            previews.close();
        }
    }
}
