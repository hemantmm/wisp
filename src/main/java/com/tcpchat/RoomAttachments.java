package com.tcpchat;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Ephemeral in-memory storage for per-room attachments (images, files, and large text/code snippets).
 */
final class RoomAttachments {
    static final int MAX_ATTACHMENT_BYTES = 2 * 1024 * 1024;
    static final int MAX_SNIPPET_BYTES = 256 * 1024;
    static final long MAX_ROOM_BYTES = 16L * 1024 * 1024;
    static final int MAX_ROOM_ATTACHMENTS = 64;
    static final int MAX_PREVIEW_CHARS = 320;
    static final int MAX_FILENAME_LENGTH = 100;

    private static final Set<String> INLINE_IMAGE_MIMES = Set.of(
            "image/png",
            "image/jpeg",
            "image/gif",
            "image/webp");

    private static final Set<String> SAFE_DOWNLOAD_MIMES = Set.of(
            "text/plain",
            "text/markdown",
            "text/csv",
            "application/json",
            "application/pdf",
            "application/zip");

    record Classification(
            String kind,
            String name,
            String mimeType,
            String language,
            Integer lineCount,
            String preview) {}

    record StoredAttachment(
            Protocol.AttachmentMeta meta,
            byte[] bytes,
            String fromId,
            String fromName,
            String toId,
            String toName) {
        boolean canAccess(String participantId, String username) {
            if (toId == null && (toName == null || toName.isBlank())) {
                return true;
            }
            return RoomHistory.matchesIdentity(fromId, fromName, participantId, username)
                    || RoomHistory.matchesIdentity(toId, toName, participantId, username);
        }

        boolean isInlineImage() {
            return "image".equals(meta.kind()) && INLINE_IMAGE_MIMES.contains(meta.mimeType());
        }
    }

    private final long maxRoomBytes;
    private final int maxRoomAttachments;
    private final Map<String, StoredAttachment> entries = new LinkedHashMap<>();
    private long totalBytes;

    RoomAttachments() {
        this(MAX_ROOM_BYTES, MAX_ROOM_ATTACHMENTS);
    }

    RoomAttachments(long maxRoomBytes, int maxRoomAttachments) {
        this.maxRoomBytes = Math.max(1L, maxRoomBytes);
        this.maxRoomAttachments = Math.max(1, maxRoomAttachments);
    }

    static String sanitizeFilename(String rawName, String fallback) {
        String safeFallback = (fallback != null && !fallback.isBlank()) ? fallback : "attachment.bin";
        if (rawName == null || rawName.isBlank()) {
            return safeFallback;
        }
        int lastSlash = Math.max(rawName.lastIndexOf('/'), rawName.lastIndexOf('\\'));
        String base = lastSlash >= 0 ? rawName.substring(lastSlash + 1) : rawName;
        StringBuilder cleaned = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); i++) {
            char ch = base.charAt(i);
            if (ch < 32 || ch == 127) {
                continue;
            }
            if ((ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '.' || ch == '_' || ch == '-' || ch == ' ') {
                cleaned.append(ch);
            } else {
                cleaned.append('_');
            }
        }
        String name = cleaned.toString().replace("..", ".").trim();
        while (name.startsWith(".")) {
            name = name.substring(1).trim();
        }
        if (name.isEmpty()) {
            return safeFallback;
        }
        if (name.length() > MAX_FILENAME_LENGTH) {
            name = name.substring(0, MAX_FILENAME_LENGTH).trim();
        }
        return name.isEmpty() ? safeFallback : name;
    }

    static Classification classify(String requestedKind, String rawFilename, String rawMime,
                                   byte[] bytes, String language) {
        if ("snippet".equalsIgnoreCase(requestedKind)) {
            String utf8 = decodeStrictText(bytes);
            if (utf8 != null) {
                String clean = utf8.replace("\r\n", "\n").replace('\r', '\n');
                int lines = countLines(clean);
                String preview = clean.length() <= MAX_PREVIEW_CHARS
                        ? clean
                        : clean.substring(0, MAX_PREVIEW_CHARS - 1) + "…";
                return new Classification(
                        "snippet",
                        sanitizeFilename(rawFilename, "snippet.txt"),
                        "text/plain; charset=utf-8",
                        sanitizeLanguage(language),
                        lines,
                        preview);
            }
        }

        String detectedImage = detectSafeImageMime(bytes);
        if (detectedImage != null) {
            return new Classification(
                    "image",
                    sanitizeFilename(rawFilename, defaultImageName(detectedImage)),
                    detectedImage,
                    null,
                    null,
                    null);
        }

        return new Classification(
                "file",
                sanitizeFilename(rawFilename, "attachment.bin"),
                safeDownloadMime(rawMime),
                null,
                null,
                null);
    }

    synchronized StoredAttachment store(String id, Classification cls, byte[] bytes,
                                        String fromId, String fromName, String toId, String toName,
                                        Predicate<String> isPinned) {
        if (id == null || id.isBlank() || cls == null || bytes == null || bytes.length == 0) {
            return null;
        }
        int maxForKind = "snippet".equals(cls.kind()) ? MAX_SNIPPET_BYTES : MAX_ATTACHMENT_BYTES;
        if (bytes.length > maxForKind || bytes.length > maxRoomBytes) {
            return null;
        }

        StoredAttachment existing = entries.remove(id);
        if (existing != null) {
            totalBytes -= existing.bytes().length;
        }

        evictUntilFitsLocked(bytes.length, isPinned);
        if (totalBytes + bytes.length > maxRoomBytes || entries.size() >= maxRoomAttachments) {
            return null;
        }

        Protocol.AttachmentMeta meta = new Protocol.AttachmentMeta(
                id,
                cls.kind(),
                cls.name(),
                cls.mimeType(),
                bytes.length,
                cls.language(),
                cls.lineCount(),
                cls.preview());
        StoredAttachment stored = new StoredAttachment(meta, bytes, fromId, fromName, toId, toName);
        entries.put(id, stored);
        totalBytes += bytes.length;
        return stored;
    }

    synchronized StoredAttachment get(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return entries.get(id);
    }

    synchronized boolean remove(String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        StoredAttachment removed = entries.remove(id);
        if (removed == null) {
            return false;
        }
        totalBytes = Math.max(0L, totalBytes - removed.bytes().length);
        return true;
    }

    synchronized int count() {
        return entries.size();
    }

    synchronized long totalBytes() {
        return totalBytes;
    }

    synchronized void clear() {
        entries.clear();
        totalBytes = 0L;
    }

    private void evictUntilFitsLocked(int incomingBytes, Predicate<String> isPinned) {
        if (isPinned != null) {
            Iterator<Map.Entry<String, StoredAttachment>> it = entries.entrySet().iterator();
            while ((totalBytes + incomingBytes > maxRoomBytes || entries.size() >= maxRoomAttachments) && it.hasNext()) {
                Map.Entry<String, StoredAttachment> entry = it.next();
                if (!isPinned.test(entry.getKey())) {
                    it.remove();
                    totalBytes = Math.max(0L, totalBytes - entry.getValue().bytes().length);
                }
            }
        }
        Iterator<Map.Entry<String, StoredAttachment>> fallback = entries.entrySet().iterator();
        while ((totalBytes + incomingBytes > maxRoomBytes || entries.size() >= maxRoomAttachments) && fallback.hasNext()) {
            Map.Entry<String, StoredAttachment> entry = fallback.next();
            fallback.remove();
            totalBytes = Math.max(0L, totalBytes - entry.getValue().bytes().length);
        }
    }

    private static String detectSafeImageMime(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        if (bytes.length >= 8
                && bytes[0] == (byte) 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 3
                && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8 && bytes[2] == (byte) 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F'
                && bytes[3] == '8' && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a') {
            return "image/gif";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static String defaultImageName(String mime) {
        return switch (mime) {
            case "image/jpeg" -> "image.jpg";
            case "image/gif" -> "image.gif";
            case "image/webp" -> "image.webp";
            default -> "image.png";
        };
    }

    private static String safeDownloadMime(String rawMime) {
        if (rawMime == null || rawMime.isBlank()) {
            return "application/octet-stream";
        }
        int semi = rawMime.indexOf(';');
        String base = (semi >= 0 ? rawMime.substring(0, semi) : rawMime).trim().toLowerCase(Locale.ROOT);
        if (SAFE_DOWNLOAD_MIMES.contains(base)) {
            return base.startsWith("text/") ? base + "; charset=utf-8" : base;
        }
        return "application/octet-stream";
    }

    private static String decodeStrictText(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_SNIPPET_BYTES) {
            return null;
        }
        for (byte b : bytes) {
            if (b == 0) {
                return null;
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static int countLines(String text) {
        if (text.isEmpty()) {
            return 1;
        }
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        return lines;
    }

    private static String sanitizeLanguage(String rawLanguage) {
        if (rawLanguage == null || rawLanguage.isBlank()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        String trimmed = rawLanguage.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < trimmed.length() && sb.length() < 24; i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')
                    || ch == '_' || ch == '+' || ch == '-' || ch == '#') {
                sb.append(ch);
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }
}
