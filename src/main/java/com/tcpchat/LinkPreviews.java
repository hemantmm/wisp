package com.tcpchat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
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

    record Response(int statusCode, String location, InputStream body) {}

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+");
    private static final int MAX_BODY = 65_536;
    private static final int MAX_CACHE_ENTRIES = 256;
    private static final long HIT_TTL_MS = Duration.ofMinutes(10).toMillis();
    private static final long MISS_TTL_MS = Duration.ofMinutes(2).toMillis();
    private static final Duration DEFAULT_FETCH_TIMEOUT = Duration.ofSeconds(3);

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(2))
            .build();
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
    private final Duration fetchTimeout;

    LinkPreviews() {
        this(null, null, null, DEFAULT_FETCH_TIMEOUT);
    }

    LinkPreviews(Fetcher fetcher) {
        this(fetcher, null, null, DEFAULT_FETCH_TIMEOUT);
    }

    LinkPreviews(Fetcher fetcher, Duration fetchTimeout) {
        this(fetcher, null, null, fetchTimeout);
    }

    LinkPreviews(Transport transport, HostChecker hostChecker, Duration fetchTimeout) {
        this(null, transport, hostChecker, fetchTimeout);
    }

    private LinkPreviews(Fetcher fetcher, Transport transport, HostChecker hostChecker, Duration fetchTimeout) {
        this.fetcher = fetcher;
        this.transport = transport != null ? transport : this::defaultSend;
        this.hostChecker = hostChecker != null ? hostChecker : LinkPreviews::isPublicHttp;
        this.fetchTimeout = fetchTimeout != null && !fetchTimeout.isNegative() && !fetchTimeout.isZero()
                ? fetchTimeout
                : DEFAULT_FETCH_TIMEOUT;
    }

    private Response defaultSend(HttpRequest request) throws Exception {
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        return new Response(
                response.statusCode(),
                response.headers().firstValue("location").orElse(""),
                response.body());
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
        if (remainingMs <= 0 || !hostChecker.isAllowed(uri)) {
            return null;
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(Math.min(2_000L, remainingMs)))
                .header("User-Agent", "WispLinkPreview")
                .header("Accept", "text/html,application/xhtml+xml")
                .GET()
                .build();
        Response response = transport.send(request);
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

    static boolean isPublicHttp(URI uri) throws Exception {
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return false;
        }
        if (uri.getUserInfo() != null || uri.getHost() == null) {
            return false;
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) {
            return false;
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (isBlockedAddress(address)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBlockedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            return first == 0 || (first == 100 && second >= 64 && second <= 127);
        }
        if (address instanceof Inet6Address) {
            return (bytes[0] & 0xFE) == 0xFC;
        }
        return false;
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
