package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class E2eeTest {

    @Test
    void generateEncodeDecodeKeyAndRejectInvalidLengths() {
        byte[] first = E2ee.generateKey();
        byte[] second = E2ee.generateKey();
        assertEquals(E2ee.KEY_BYTES, first.length);
        assertEquals(E2ee.KEY_BYTES, second.length);
        assertFalse(Arrays.equals(first, second));

        String encoded = E2ee.encodeKey(first);
        assertEquals(43, encoded.length());
        assertArrayEquals(first, E2ee.decodeKey(encoded));

        assertThrows(IllegalArgumentException.class, () -> E2ee.decodeKey("short"));
        assertThrows(IllegalArgumentException.class, () -> E2ee.decodeKey("not!base64!"));
        assertThrows(IllegalArgumentException.class, () -> E2ee.decodeKey(null));
    }

    @Test
    void deriveKeyFromPasswordIsDeterministicAndRoomScoped() {
        byte[] kVault1 = E2ee.deriveKeyFromPassword("vault", "correct-horse-battery");
        byte[] kVault2 = E2ee.deriveKeyFromPassword("VAULT", "correct-horse-battery");
        byte[] kOps = E2ee.deriveKeyFromPassword("ops", "correct-horse-battery");

        assertEquals(E2ee.KEY_BYTES, kVault1.length);
        assertArrayEquals(kVault1, kVault2);
        assertFalse(Arrays.equals(kVault1, kOps));
    }

    @Test
    void encryptDecryptBindsRoomKindSenderAndRecipientAad() throws Exception {
        byte[] key = E2ee.generateKey();
        String plaintext = "Meet at 10am 🔐 https://example.com/secret";

        String chatEnv = E2ee.encrypt(key, "vault", "chat", "Alice", "", plaintext);
        assertTrue(E2ee.isEnvelope(chatEnv));
        assertTrue(E2ee.isValidEnvelope(chatEnv));
        assertEquals(plaintext, E2ee.decrypt(key, "vault", "chat", "alice", "", chatEnv));

        // Cross-room, cross-kind, cross-sender, and wrong-key attempts fail authentication
        assertThrows(GeneralSecurityException.class,
                () -> E2ee.decrypt(key, "other", "chat", "alice", "", chatEnv));
        assertThrows(GeneralSecurityException.class,
                () -> E2ee.decrypt(key, "vault", "pm", "alice", "", chatEnv));
        assertThrows(GeneralSecurityException.class,
                () -> E2ee.decrypt(key, "vault", "chat", "bob", "", chatEnv));
        assertThrows(GeneralSecurityException.class,
                () -> E2ee.decrypt(E2ee.generateKey(), "vault", "chat", "alice", "", chatEnv));

        // PM binds recipient as well
        String pmEnv = E2ee.encrypt(key, "vault", "pm", "Alice", "Bob", "psst");
        assertEquals("psst", E2ee.decrypt(key, "vault", "pm", "alice", "bob", pmEnv));
        assertThrows(GeneralSecurityException.class,
                () -> E2ee.decrypt(key, "vault", "pm", "alice", "mallory", pmEnv));
    }

    @Test
    void decryptReplyHandlesPublicAndPrivateQuotesAndRejectsSpoofs() throws Exception {
        byte[] key = E2ee.generateKey();
        String pubQuote = E2ee.encrypt(key, "vault", "chat", "Bob", "", "Public announcement");
        String pmQuote = E2ee.encrypt(key, "vault", "pm", "Bob", "Alice", "Private secret");

        assertEquals("Public announcement",
                E2ee.decryptReply(key, "vault", "chat", "Alice", "", "Bob", pubQuote));
        assertEquals("Public announcement",
                E2ee.decryptReply(key, "vault", "pm", "Alice", "Bob", "Bob", pubQuote));
        assertEquals("Private secret",
                E2ee.decryptReply(key, "vault", "pm", "Alice", "Bob", "Bob", pmQuote));
        assertNull(E2ee.decryptReply(key, "vault", "pm", "Alice", "Carol", "Bob", pmQuote));
        assertNull(E2ee.decryptReply(E2ee.generateKey(), "vault", "chat", "Alice", "", "Bob", pubQuote));
    }

    @Test
    void fragmentParsingAndEnvelopeValidationWorkCleanly() {
        byte[] key = E2ee.generateKey();
        String b64 = E2ee.encodeKey(key);

        E2ee.FragmentParts parts = E2ee.parseFragment("#vault&key=" + b64);
        assertEquals("vault", parts.room());
        assertEquals(b64, parts.key());
        assertEquals("vault&key=" + b64, E2ee.formatFragment("vault", b64));
        assertEquals("vault", E2ee.formatFragment("vault", null));

        assertFalse(E2ee.isValidEnvelope("hello plaintext"));
        assertFalse(E2ee.isValidEnvelope("wisp:e2ee:v1:short.short"));
    }

    @Test
    void interopsByteForByteWithBrowserWebCryptoPbkdf2AndAesGcm() throws Exception {
        byte[] derived = E2ee.deriveKeyFromPassword("vault", "vaultsecret99");
        assertEquals("pMflXGyJV5W4StRb2AXhuCs2z-I7Ypi1Zt9wiPgfI9s", E2ee.encodeKey(derived));

        String webCryptoEnvelope = "wisp:e2ee:v1:AQIDBAUGBwgJCgsM.5FsWEaqWQLLbIvOs4nQwimCs3DwgBWLMHUlncebjI3-mUBXq4dXGzxSqzpBz4oVaJQ";
        assertEquals("Browser WebCrypto -> Java JCA ✓",
                E2ee.decrypt(derived, "vault", "chat", "alice", "", webCryptoEnvelope));
    }
}
