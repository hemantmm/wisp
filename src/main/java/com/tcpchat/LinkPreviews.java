package com.tcpchat;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LinkPreviews {
    @FunctionalInterface
    interface Fetcher {
        Protocol.LinkPreview fetch(URI uri) throws Exception;
    }

    @FunctionalInterface
    interface Transport {
        Response send(HttpRequest request) throws Exception;
    }

    @FunctionalInterface
    interface HostChecker {
        boolean isAllowed(URI uri) throws Exception;
    }

    @FunctionalInterface
    interface DnsResolver {
        InetAddress[] resolve(String host) throws Exception;
    }

    @FunctionalInterface
    interface PinnedConnector {
        Socket connect(URI uri, InetAddress address, int port, int timeoutMs) throws Exception;
    }

    record Response(int statusCode, String location, InputStream body) {}

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+");
    private static final int MAX_BODY = 65_536;
    private static final int MAX_HEADER_BYTES = 16_384;
    private static final int MAX_CACHE_ENTRIES = 256;
    private static final long HIT_TTL_MS = Duration.ofMinutes(10).toMillis();
    private static final long MISS_TTL_MS = Duration.ofMinutes(2).toMillis();
    private static final Duration DEFAULT_FETCH_TIMEOUT = Duration.ofSeconds(3);

    private final ExecutorService executor = Executors.newFixedThreadPool(4, task -> {
        Thread thread = new Thread(task, "link-previews");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "link-previews-watchdog");
        thread.setDaemon(true);
        return thread;
    });
    private final Object cacheLock = new Object();
    private final Map<String, CacheEntry> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };
    private final ConcurrentHashMap<String, CompletableFuture<Protocol.LinkPreview>> inFlight = new ConcurrentHashMap<>();
    private final Fetcher fetcher;
    private final Transport transport;
    private final HostChecker hostChecker;
    private final DnsResolver dnsResolver;
    private final PinnedConnector connector;
    private final Duration fetchTimeout;

    LinkPreviews() {
        this(null, null, null, InetAddress::getAllByName, LinkPreviews::defaultConnect, DEFAULT_FETCH_TIMEOUT);
    }

    LinkPreviews(Fetcher fetcher) {
        this(fetcher, null, null, InetAddress::getAllByName, LinkPreviews::defaultConnect, DEFAULT_FETCH_TIMEOUT);
    }

    LinkPreviews(Fetcher fetcher, Duration fetchTimeout) {
        this(fetcher, null, null, InetAddress::getAllByName, LinkPreviews::defaultConnect, fetchTimeout);
    }

    LinkPreviews(Transport transport, HostChecker hostChecker, Duration fetchTimeout) {
        this(null, transport, hostChecker, InetAddress::getAllByName, LinkPreviews::defaultConnect, fetchTimeout);
    }

    LinkPreviews(DnsResolver dnsResolver, PinnedConnector connector, Duration fetchTimeout) {
        this(null, null, null, dnsResolver, connector, fetchTimeout);
    }

    private LinkPreviews(
            Fetcher fetcher,
            Transport transport,
            HostChecker hostChecker,
            DnsResolver dnsResolver,
            PinnedConnector connector,
            Duration fetchTimeout) {
        this.fetcher = fetcher;
        this.dnsResolver = dnsResolver != null ? dnsResolver : InetAddress::getAllByName;
        this.connector = connector != null ? connector : LinkPreviews::defaultConnect;
        this.transport = transport;
        this.hostChecker = hostChecker != null ? hostChecker : uri -> resolvePinnedAddress(uri, this.dnsResolver) != null;
        this.fetchTimeout = fetchTimeout != null && !fetchTimeout.isNegative() && !fetchTimeout.isZero()
                ? fetchTimeout
                : DEFAULT_FETCH_TIMEOUT;
    }

    private Response sendPinned(URI uri, InetAddress pinnedAddress, long remainingMs, long deadlineNanos) throws Exception {
        String rawHost = uri.getHost();
        if (rawHost == null || rawHost.contains("\r") || rawHost.contains("\n")) {
            throw new IOException("Invalid request host");
        }
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() != -1 ? uri.getPort() : (https ? 443 : 80);
        int timeoutMs = (int) Math.max(1L, Math.min(2_000L, remainingMs));

        String rawPath = uri.getRawPath();
        String path = (rawPath == null || rawPath.isEmpty()) ? "/" : rawPath;
        if (uri.getRawQuery() != null) {
            path = path + "?" + uri.getRawQuery();
        }
        if (path.contains("\r") || path.contains("\n")) {
            throw new IOException("Invalid request target");
        }
        String formattedHost = formatHostForHeader(rawHost);
        String hostHeader = uri.getPort() != -1 ? formattedHost + ":" + port : formattedHost;

        Socket socket = connector.connect(uri, pinnedAddress, port, timeoutMs);
        boolean handedOff = false;
        ScheduledFuture<?> connectAbort = watchdog.schedule(() -> closeQuietly(socket), remainingMs, TimeUnit.MILLISECONDS);
        try {
            if (System.nanoTime() - deadlineNanos >= 0) {
                throw new SocketTimeoutException("Link preview request timed out");
            }
            socket.setSoTimeout(timeoutMs);
            String requestText = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "User-Agent: WispLinkPreview\r\n"
                    + "Accept: text/html,application/xhtml+xml\r\n"
                    + "Accept-Encoding: identity\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(requestText.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            String statusLine = readHeaderLine(in, MAX_HEADER_BYTES);
            if (statusLine == null) {
                throw new IOException("Empty HTTP response");
            }
            int statusCode = parseStatusCode(statusLine);
            int headerBytes = statusLine.length() + 2;
            String location = "";
            boolean chunked = false;
            long contentLength = -1;

            while (true) {
                String line = readHeaderLine(in, MAX_HEADER_BYTES - headerBytes);
                if (line == null || line.isEmpty()) {
                    break;
                }
                headerBytes += line.length() + 2;
                int colon = line.indexOf(':');
                if (colon > 0) {
                    String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                    String value = line.substring(colon + 1).trim();
                    if ("location".equals(name) && location.isEmpty()) {
                        location = value;
                    } else if ("transfer-encoding".equals(name)
                            && value.toLowerCase(Locale.ROOT).contains("chunked")) {
                        chunked = true;
                    } else if ("content-length".equals(name) && contentLength < 0) {
                        try {
                            long parsed = Long.parseLong(value);
                            if (parsed >= 0) {
                                contentLength = parsed;
                            }
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }

            InputStream bodyStream = in;
            if (chunked) {
                bodyStream = new ChunkedInputStream(in);
            } else if (contentLength >= 0) {
                bodyStream = new BoundedInputStream(in, contentLength);
            }
            InputStream socketBoundStream = new FilterInputStream(bodyStream) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        closeQuietly(socket);
                    }
                }
            };
            handedOff = true;
            return new Response(statusCode, location, socketBoundStream);
        } finally {
            connectAbort.cancel(false);
            if (!handedOff) {
                closeQuietly(socket);
            }
        }
    }

    void close() {
        executor.shutdownNow();
        watchdog.shutdownNow();
    }

    private record CacheEntry(Protocol.LinkPreview preview, long expiresAtMs) {}

    static String extractUrl(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        Matcher matcher = URL.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        return trimTrailing(matcher.group());
    }

    Protocol.LinkPreview cachedForText(String text) {
        String raw = extractUrl(text);
        if (raw == null) {
            return null;
        }
        CacheEntry entry = cachedEntry(raw);
        return entry == null ? null : entry.preview();
    }

    CompletableFuture<Protocol.LinkPreview> forTextAsync(String text) {
        String raw = extractUrl(text);
        if (raw == null) {
            return CompletableFuture.completedFuture(null);
        }
        CacheEntry entry = cachedEntry(raw);
        if (entry != null) {
            return CompletableFuture.completedFuture(entry.preview());
        }
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (Exception e) {
            cacheResult(raw, null);
            return CompletableFuture.completedFuture(null);
        }

        CompletableFuture<Protocol.LinkPreview> created = new CompletableFuture<>();
        CompletableFuture<Protocol.LinkPreview> existing = inFlight.putIfAbsent(raw, created);
        if (existing != null) {
            return existing;
        }

        AtomicBoolean settled = new AtomicBoolean(false);
        AtomicReference<Future<?>> workerFuture = new AtomicReference<>();
        long timeoutMs = Math.max(1L, fetchTimeout.toMillis());
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);

        ScheduledFuture<?> timeoutTask = watchdog.schedule(() -> {
            if (settled.compareAndSet(false, true)) {
                cacheResult(raw, null);
                inFlight.remove(raw, created);
                created.complete(null);
                Future<?> running = workerFuture.get();
                if (running != null) {
                    running.cancel(true);
                }
            }
        }, timeoutMs, TimeUnit.MILLISECONDS);

        Future<?> submitted = executor.submit(() -> {
            Protocol.LinkPreview result = null;
            try {
                result = fetcher != null ? fetcher.fetch(uri) : fetch(uri, 0, deadlineNanos);
            } catch (Exception ignored) {
                result = null;
            } finally {
                timeoutTask.cancel(false);
                if (settled.compareAndSet(false, true)) {
                    Protocol.LinkPreview stored = cacheResult(raw, result);
                    inFlight.remove(raw, created);
                    created.complete(stored);
                } else {
                    inFlight.remove(raw, created);
                }
            }
        });
        workerFuture.set(submitted);

        return created;
    }

    Protocol.LinkPreview forText(String text) {
        try {
            return forTextAsync(text).join();
        } catch (Exception e) {
            return null;
        }
    }

    private CacheEntry cachedEntry(String url) {
        long now = System.currentTimeMillis();
        synchronized (cacheLock) {
            CacheEntry entry = cache.get(url);
            if (entry == null) {
                return null;
            }
            if (entry.expiresAtMs() <= now) {
                cache.remove(url);
                return null;
            }
            return entry;
        }
    }

    private Protocol.LinkPreview cacheResult(String url, Protocol.LinkPreview preview) {
        long ttl = preview == null ? MISS_TTL_MS : HIT_TTL_MS;
        synchronized (cacheLock) {
            cache.put(url, new CacheEntry(preview, System.currentTimeMillis() + ttl));
        }
        return preview;
    }

    private Protocol.LinkPreview fetch(URI uri, int redirects, long deadlineNanos) throws Exception {
        long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
        if (remainingMs <= 0) {
            return null;
        }
        Response response;
        if (transport != null) {
            if (!hostChecker.isAllowed(uri)) {
                return null;
            }
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(Math.min(2_000L, remainingMs)))
                    .header("User-Agent", "WispLinkPreview")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .GET()
                    .build();
            response = transport.send(request);
        } else {
            InetAddress pinnedAddress = resolvePinnedAddress(uri, dnsResolver);
            if (pinnedAddress == null) {
                return null;
            }
            response = sendPinned(uri, pinnedAddress, remainingMs, deadlineNanos);
        }
        int status = response.statusCode();
        if (status >= 300 && status < 400 && redirects < 2) {
            String location = response.location() != null ? response.location() : "";
            closeQuietly(response.body());
            if (location.isBlank()) {
                return null;
            }
            return fetch(uri.resolve(location), redirects + 1, deadlineNanos);
        }
        if (status < 200 || status >= 300) {
            closeQuietly(response.body());
            return null;
        }
        String body = readBody(response.body(), deadlineNanos);
        String title = meta(body, "og:title");
        if (title.isBlank()) {
            title = tag(body, "title");
        }
        String cleanTitle = !title.isBlank() ? cut(unescape(title), 120) : null;
        String description = meta(body, "og:description");
        String cleanDescription = !description.isBlank() ? cut(unescape(description), 200) : null;
        String image = meta(body, "og:image");
        String cleanImage = null;
        if (!image.isBlank()) {
            URI imageUri = uri.resolve(unescape(image));
            if (hostChecker.isAllowed(imageUri) && "https".equalsIgnoreCase(imageUri.getScheme())) {
                cleanImage = imageUri.toString();
            }
        }
        return new Protocol.LinkPreview(uri.toString(), uri.getHost(), cleanTitle, cleanDescription, cleanImage);
    }

    String readBody(InputStream stream, long deadlineNanos) throws IOException {
        if (stream == null) {
            return "";
        }
        long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
        if (remainingMs <= 0) {
            closeQuietly(stream);
            throw new SocketTimeoutException("Link preview body read timed out");
        }
        ScheduledFuture<?> abort = watchdog.schedule(() -> closeQuietly(stream), remainingMs, TimeUnit.MILLISECONDS);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int remaining = MAX_BODY;
            while (remaining > 0) {
                if (System.nanoTime() - deadlineNanos >= 0) {
                    throw new SocketTimeoutException("Link preview body read timed out");
                }
                int read = stream.read(buffer, 0, Math.min(buffer.length, remaining));
                if (read == -1) {
                    break;
                }
                out.write(buffer, 0, read);
                remaining -= read;
            }
            return out.toString(StandardCharsets.UTF_8);
        } finally {
            abort.cancel(false);
            closeQuietly(stream);
        }
    }

    private static void closeQuietly(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    static boolean isPublicHttp(URI uri) throws Exception {
        return resolvePinnedAddress(uri, InetAddress::getAllByName) != null;
    }

    static InetAddress resolvePinnedAddress(URI uri, DnsResolver resolver) throws Exception {
        if (uri == null || resolver == null) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return null;
        }
        if (uri.getUserInfo() != null || uri.getHost() == null) {
            return null;
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            return null;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isEmpty() || host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) {
            return null;
        }
        InetAddress[] addresses = resolver.resolve(host);
        if (addresses == null || addresses.length == 0) {
            return null;
        }
        for (InetAddress address : addresses) {
            if (address == null || isBlockedAddress(address)) {
                return null;
            }
        }
        return addresses[0];
    }

    private static Socket defaultConnect(URI uri, InetAddress address, int port, int timeoutMs) throws IOException {
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(address, port), timeoutMs);
            plain.setSoTimeout(timeoutMs);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return plain;
            }
            String host = unbracketHost(uri.getHost());
            SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket ssl = (SSLSocket) sslFactory.createSocket(plain, host, port, true);
            SSLParameters params = ssl.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            if (!isIpLiteral(host)) {
                params.setServerNames(List.of(new SNIHostName(host)));
            }
            ssl.setSSLParameters(params);
            ssl.startHandshake();
            return ssl;
        } catch (IOException | RuntimeException e) {
            closeQuietly(plain);
            throw e;
        }
    }

    static boolean isBlockedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return isBlockedIpv4Bytes(bytes, 0);
        }
        if (address instanceof Inet6Address inet6) {
            if (inet6.getScopeId() != 0 || inet6.getScopedInterface() != null) {
                return true;
            }
            return isBlockedIpv6Bytes(bytes);
        }
        return true;
    }

    private static boolean isBlockedIpv4Bytes(byte[] b, int off) {
        int b0 = b[off] & 0xFF;
        int b1 = b[off + 1] & 0xFF;
        int b2 = b[off + 2] & 0xFF;
        if (b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 224) {
            return true;
        }
        if (b0 == 100 && b1 >= 64 && b1 <= 127) {
            return true; // CGNAT 100.64.0.0/10
        }
        if (b0 == 169 && b1 == 254) {
            return true; // Link-local / metadata 169.254.0.0/16
        }
        if (b0 == 172 && b1 >= 16 && b1 <= 31) {
            return true; // RFC 1918 172.16.0.0/12
        }
        if (b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2)) {
            return true; // 192.0.0.0/24 and TEST-NET-1 192.0.2.0/24
        }
        if (b0 == 192 && b1 == 88 && b2 == 99) {
            return true; // 6to4 Relay Anycast 192.88.99.0/24
        }
        if (b0 == 192 && b1 == 168) {
            return true; // RFC 1918 192.168.0.0/16
        }
        if (b0 == 198 && (b1 == 18 || b1 == 19)) {
            return true; // Benchmarking 198.18.0.0/15
        }
        if (b0 == 198 && b1 == 51 && b2 == 100) {
            return true; // TEST-NET-2 198.51.100.0/24
        }
        if (b0 == 203 && b1 == 0 && b2 == 113) {
            return true; // TEST-NET-3 203.0.113.0/24
        }
        return false;
    }

    private static boolean isBlockedIpv6Bytes(byte[] b) {
        if (b.length != 16) {
            return true;
        }
        int b0 = b[0] & 0xFF;
        int b1 = b[1] & 0xFF;
        int b2 = b[2] & 0xFF;
        int b3 = b[3] & 0xFF;
        if ((b0 & 0xFE) == 0xFC) {
            return true; // ULA fc00::/7
        }
        if (b0 == 0xFE && (b1 & 0xC0) == 0x80) {
            return true; // Link-local fe80::/10
        }
        if (b0 == 0xFE && (b1 & 0xC0) == 0xC0) {
            return true; // Deprecated site-local fec0::/10
        }
        if (b0 == 0xFF) {
            return true; // Multicast ff00::/8
        }
        if (b0 == 0x01 && b1 == 0x00 && hasZeroRange(b, 2, 8)) {
            return true; // Discard-only 100::/64
        }
        if (b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B
                && ((hasZeroRange(b, 4, 12)) || (b[4] == 0x00 && b[5] == 0x01))) {
            return true; // NAT64 64:ff9b::/96 and 64:ff9b:1::/48
        }
        if (b0 == 0x20 && b1 == 0x01) {
            if (b2 == 0x00 && b3 == 0x00) {
                return true; // Teredo 2001::/32
            }
            if (b2 == 0x00 && b3 == 0x02 && b[4] == 0x00 && b[5] == 0x00) {
                return true; // Benchmarking 2001:2::/48
            }
            if (b2 == 0x0D && b3 == 0xB8) {
                return true; // Documentation 2001:db8::/32
            }
        }
        if (b0 == 0x3F && b1 == 0xFF && (b2 & 0xF0) == 0x00) {
            return true; // Documentation 3fff::/20
        }
        if (b0 == 0x20 && b1 == 0x02) {
            return isBlockedIpv4Bytes(b, 2); // 6to4 2002::/16 embedded IPv4
        }
        if (hasZeroRange(b, 0, 10)
                && ((b[10] == 0 && b[11] == 0) || (b[10] == (byte) 0xFF && b[11] == (byte) 0xFF))) {
            return isBlockedIpv4Bytes(b, 12); // ::/96 or ::ffff:0:0/96
        }
        if (hasZeroRange(b, 0, 8)
                && b[8] == (byte) 0xFF && b[9] == (byte) 0xFF && b[10] == 0 && b[11] == 0) {
            return isBlockedIpv4Bytes(b, 12); // ::ffff:0:0:0/96 IPv4-translated
        }
        return false;
    }

    private static boolean hasZeroRange(byte[] b, int fromInclusive, int toExclusive) {
        for (int i = fromInclusive; i < toExclusive; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static String unbracketHost(String host) {
        if (host != null && host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static String formatHostForHeader(String host) {
        if (host.contains(":") && !host.startsWith("[")) {
            return "[" + host + "]";
        }
        return host;
    }

    private static boolean isIpLiteral(String host) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        if (host.indexOf(':') >= 0) {
            return true;
        }
        try {
            String[] parts = host.split("\\.", -1);
            if (parts.length != 4) {
                return false;
            }
            for (String part : parts) {
                if (part.isEmpty() || part.length() > 3) {
                    return false;
                }
                for (int i = 0; i < part.length(); i++) {
                    if (!Character.isDigit(part.charAt(i))) {
                        return false;
                    }
                }
                if (Integer.parseInt(part) > 255) {
                    return false;
                }
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static int parseStatusCode(String statusLine) throws IOException {
        int sp1 = statusLine.indexOf(' ');
        if (!statusLine.startsWith("HTTP/") || sp1 < 0 || sp1 + 4 > statusLine.length()) {
            throw new IOException("Invalid HTTP status line: " + statusLine);
        }
        int sp2 = statusLine.indexOf(' ', sp1 + 1);
        String codeStr = sp2 > 0 ? statusLine.substring(sp1 + 1, sp2) : statusLine.substring(sp1 + 1);
        try {
            return Integer.parseInt(codeStr);
        } catch (NumberFormatException e) {
            throw new IOException("Invalid HTTP status code: " + statusLine, e);
        }
    }

    private static String readHeaderLine(InputStream in, int maxBytes) throws IOException {
        if (maxBytes <= 0) {
            throw new IOException("HTTP response headers too large");
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        boolean sawAny = false;
        while ((b = in.read()) != -1) {
            sawAny = true;
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                if (buf.size() >= maxBytes) {
                    throw new IOException("HTTP response header line too large");
                }
                buf.write(b);
            }
        }
        if (!sawAny) {
            return null;
        }
        return buf.toString(StandardCharsets.US_ASCII);
    }

    private static void consumeCrlf(InputStream in) throws IOException {
        int b = in.read();
        if (b == '\r') {
            in.read();
        }
    }

    private static final class BoundedInputStream extends InputStream {
        private final InputStream in;
        private long remaining;

        BoundedInputStream(InputStream in, long remaining) {
            this.in = in;
            this.remaining = remaining;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int b = in.read();
            if (b != -1) {
                remaining--;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int n = in.read(b, off, (int) Math.min(len, remaining));
            if (n > 0) {
                remaining -= n;
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    private static final class ChunkedInputStream extends InputStream {
        private final InputStream in;
        private int chunkRemaining;
        private boolean eof;

        ChunkedInputStream(InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int n = read(single, 0, 1);
            return n == -1 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (eof) {
                return -1;
            }
            if (len == 0) {
                return 0;
            }
            while (chunkRemaining == 0) {
                String sizeLine = readHeaderLine(in, 256);
                if (sizeLine == null) {
                    eof = true;
                    return -1;
                }
                int semi = sizeLine.indexOf(';');
                String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
                if (hex.isEmpty()) {
                    eof = true;
                    return -1;
                }
                int size;
                try {
                    size = Integer.parseInt(hex, 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Invalid HTTP chunk size: " + hex, e);
                }
                if (size < 0) {
                    throw new IOException("Negative HTTP chunk size");
                }
                if (size == 0) {
                    eof = true;
                    return -1;
                }
                chunkRemaining = size;
            }
            int n = in.read(b, off, Math.min(len, chunkRemaining));
            if (n == -1) {
                eof = true;
                return -1;
            }
            chunkRemaining -= n;
            if (chunkRemaining == 0) {
                consumeCrlf(in);
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    private static String meta(String html, String property) {
        Pattern pattern = Pattern.compile(
                "<meta[^>]*(?:property|name)=[\"']" + Pattern.quote(property)
                        + "[\"'][^>]*content=[\"']([^\"']*)[\"']"
                        + "|<meta[^>]*content=[\"']([^\"']*)[\"'][^>]*(?:property|name)=[\"']"
                        + Pattern.quote(property) + "[\"']",
                Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(html);
        if (!matcher.find()) {
            return "";
        }
        return matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
    }

    private static String tag(String html, String name) {
        Matcher matcher = Pattern.compile("<" + name + "[^>]*>([^<]*)</" + name + ">", Pattern.CASE_INSENSITIVE)
                .matcher(html);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String unescape(String value) {
        return value.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .trim();
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    static String trimTrailing(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        int end = url.length();
        int openParens = 0;
        int closeParens = 0;
        for (int i = 0; i < end; i++) {
            char c = url.charAt(i);
            if (c == '(') {
                openParens++;
            } else if (c == ')') {
                closeParens++;
            }
        }
        while (end > 0) {
            char last = url.charAt(end - 1);
            if (last == ')' && closeParens > openParens) {
                closeParens--;
                end--;
            } else if (last == '.' || last == ',' || last == '!' || last == '?' || last == ';' || last == ':') {
                end--;
            } else {
                break;
            }
        }
        return url.substring(0, end);
    }
}
