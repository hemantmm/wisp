package com.tcpchat;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.Locale;

/** Client-side AES-256-GCM encryption and PBKDF2-HMAC-SHA256 room key derivation helpers. */
final class E2ee {
    static final String ENVELOPE_PREFIX = "wisp:e2ee:v1:";
    static final String AAD_PREFIX = "wisp-e2ee:v1";
    static final String PBKDF2_SALT_PREFIX = "wisp-e2ee-v1:";
    static final int PBKDF2_ITERATIONS = 210_000;
    static final int KEY_BYTES = 32;
    static final int IV_BYTES = 12;
    static final int TAG_BITS = 128;
    static final int TAG_BYTES = TAG_BITS / Byte.SIZE;
    static final int MAX_CIPHERTEXT_LENGTH = 4096;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64U_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64U_DECODER = Base64.getUrlDecoder();

    record FragmentParts(String room, String key) {}

    private E2ee() {}

    static boolean isEnvelope(String text) {
        return text != null && text.startsWith(ENVELOPE_PREFIX);
    }

    static boolean isValidEnvelope(String text) {
        if (!isEnvelope(text) || text.length() > MAX_CIPHERTEXT_LENGTH) {
            return false;
        }
        String rest = text.substring(ENVELOPE_PREFIX.length());
        int dot = rest.indexOf('.');
        if (dot <= 0 || dot >= rest.length() - 1 || rest.indexOf('.', dot + 1) >= 0) {
            return false;
        }
        String ivPart = rest.substring(0, dot);
        String bodyPart = rest.substring(dot + 1);
        if (!isBase64UrlToken(ivPart) || !isBase64UrlToken(bodyPart)) {
            return false;
        }
        try {
            byte[] iv = B64U_DECODER.decode(ivPart);
            byte[] body = B64U_DECODER.decode(bodyPart);
            return iv.length == IV_BYTES && body.length >= TAG_BYTES;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isBase64UrlToken(String part) {
        if (part == null || part.isEmpty()) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    static byte[] generateKey() {
        byte[] key = new byte[KEY_BYTES];
        RANDOM.nextBytes(key);
        return key;
    }

    static String encodeKey(byte[] key) {
        if (key == null || key.length != KEY_BYTES) {
            throw new IllegalArgumentException("Room key must be " + KEY_BYTES + " bytes.");
        }
        return B64U_ENCODER.encodeToString(key);
    }

    static byte[] decodeKey(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalArgumentException("Missing room E2EE key.");
        }
        String clean = encoded.trim();
        while (clean.endsWith("=")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        if (!isBase64UrlToken(clean)) {
            throw new IllegalArgumentException("Invalid room E2EE key encoding.");
        }
        byte[] raw = B64U_DECODER.decode(clean);
        if (raw.length != KEY_BYTES) {
            throw new IllegalArgumentException("Room E2EE key must decode to 256 bits.");
        }
        return raw;
    }

    static boolean isValidKey(String encoded) {
        try {
            decodeKey(encoded);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static byte[] deriveKeyFromPassword(String roomName, String password) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Password is required for key derivation.");
        }
        String room = normalizeRoomValue(roomName);
        byte[] salt = (PBKDF2_SALT_PREFIX + room).getBytes(StandardCharsets.UTF_8);
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BYTES * Byte.SIZE);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return factory.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2-HMAC-SHA256 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }

    static String buildAad(String roomName, String kind, String from, String to) {
        String room = normalizeRoomValue(roomName);
        String normalizedKind = "pm".equalsIgnoreCase(kind) ? "pm" : "chat";
        String fromLower = normalizeNameValue(from);
        String toLower = "pm".equals(normalizedKind) ? normalizeNameValue(to) : "";
        return AAD_PREFIX + "|" + room + "|" + normalizedKind + "|" + fromLower + "|" + toLower;
    }

    static String encrypt(byte[] key, String roomName, String kind, String from, String to, String plaintext)
            throws GeneralSecurityException {
        if (key == null || key.length != KEY_BYTES) {
            throw new IllegalArgumentException("Invalid 256-bit AES key.");
        }
        String text = plaintext == null ? "" : plaintext;
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
        byte[] aad = buildAad(roomName, kind, from, to).getBytes(StandardCharsets.UTF_8);
        cipher.updateAAD(aad);
        byte[] cipherAndTag = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
        return ENVELOPE_PREFIX + B64U_ENCODER.encodeToString(iv) + "." + B64U_ENCODER.encodeToString(cipherAndTag);
    }

    static String decrypt(byte[] key, String roomName, String kind, String from, String to, String envelope)
            throws GeneralSecurityException {
        if (key == null || key.length != KEY_BYTES) {
            throw new IllegalArgumentException("Invalid 256-bit AES key.");
        }
        if (!isValidEnvelope(envelope)) {
            throw new IllegalArgumentException("Malformed E2EE envelope.");
        }
        String rest = envelope.substring(ENVELOPE_PREFIX.length());
        int dot = rest.indexOf('.');
        byte[] iv = B64U_DECODER.decode(rest.substring(0, dot));
        byte[] cipherAndTag = B64U_DECODER.decode(rest.substring(dot + 1));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
        byte[] aad = buildAad(roomName, kind, from, to).getBytes(StandardCharsets.UTF_8);
        cipher.updateAAD(aad);
        byte[] plaintext = cipher.doFinal(cipherAndTag);
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    static String decryptReply(byte[] key, String roomName, String outerKind, String outerFrom,
                               String outerTo, String replyFrom, String replyText) {
        if (!isEnvelope(replyText)) {
            return replyText;
        }
        if (key == null || key.length != KEY_BYTES) {
            return null;
        }
        if ("pm".equalsIgnoreCase(outerKind)) {
            String peer = null;
            if (Username.same(replyFrom, outerFrom)) {
                peer = outerTo;
            } else if (Username.same(replyFrom, outerTo)) {
                peer = outerFrom;
            }
            if (peer != null && !peer.isBlank()) {
                try {
                    return decrypt(key, roomName, "pm", replyFrom, peer, replyText);
                } catch (GeneralSecurityException | IllegalArgumentException ignored) {
                    // fall through to public quote check (a PM may quote a public message)
                }
            }
        }
        try {
            return decrypt(key, roomName, "chat", replyFrom, "", replyText);
        } catch (GeneralSecurityException | IllegalArgumentException ignored) {
            return null;
        }
    }

    static FragmentParts parseFragment(String rawFragment) {
        if (rawFragment == null) {
            return new FragmentParts(Room.DEFAULT_ROOM, null);
        }
        String clean = rawFragment.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.isEmpty()) {
            return new FragmentParts(Room.DEFAULT_ROOM, null);
        }
        String roomPart = clean;
        String queryPart = "";
        int split = clean.indexOf('&');
        int qSplit = clean.indexOf('?');
        if (split < 0 || (qSplit >= 0 && qSplit < split)) {
            split = qSplit;
        }
        if (split >= 0) {
            roomPart = clean.substring(0, split);
            queryPart = clean.substring(split + 1);
        }
        String room = roomPart.isBlank() ? Room.DEFAULT_ROOM : Room.normalize(roomPart);
        String key = null;
        if (!queryPart.isEmpty()) {
            for (String param : queryPart.split("&")) {
                String[] kv = param.split("=", 2);
                if (("key".equalsIgnoreCase(kv[0]) || "k".equalsIgnoreCase(kv[0]))
                        && kv.length > 1 && !kv[1].isBlank()) {
                    key = kv[1].trim();
                    break;
                }
            }
        }
        return new FragmentParts(room, key);
    }

    static String formatFragment(String roomName, String encodedKey) {
        String room = normalizeRoomValue(roomName);
        if (encodedKey == null || encodedKey.isBlank()) {
            return room;
        }
        return room + "&key=" + encodedKey.trim();
    }

    private static String normalizeRoomValue(String roomName) {
        String norm = Room.normalize(roomName);
        return norm != null ? norm : Room.DEFAULT_ROOM;
    }

    private static String normalizeNameValue(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }
}
