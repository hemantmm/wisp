package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientRegistryTest {

    @Test
    void claimValidatesReclaimsAndProtectsTakenUsernames() {
        ClientRegistry registry = new ClientRegistry();
        ChatConnection conn1 = payload -> {};
        ChatConnection conn2 = payload -> {};

        assertEquals(ClientRegistry.Claim.INVALID, registry.claim("bad name", "token-12345", conn1));
        assertEquals(ClientRegistry.Claim.INVALID, registry.claim("alice", "short", conn1));

        assertEquals(ClientRegistry.Claim.NEW, registry.claim("Alice", "token-alice-123", conn1));
        assertEquals("Alice", registry.displayName("alice"));
        assertTrue(registry.matchesToken("ALICE", "token-alice-123"));
        assertFalse(registry.matchesToken("alice", "wrong-token-123"));

        // Different device token cannot steal same username case-insensitively
        assertEquals(ClientRegistry.Claim.TAKEN, registry.claim("alice", "token-other-123", conn2));

        // Same device token reclaims and preserves original display name
        assertEquals(ClientRegistry.Claim.RECLAIM, registry.claim("alice", "token-alice-123", conn2));
        assertEquals("Alice", registry.displayName("alice"));
        assertTrue(registry.isOnline("alice"));
    }

    @Test
    void disconnectAndReleaseIgnoreStaleConnections() {
        ClientRegistry registry = new ClientRegistry();
        ChatConnection first = payload -> {};
        ChatConnection replacement = payload -> {};

        assertEquals(ClientRegistry.Claim.NEW, registry.claim("alice", "token-alice-123", first));
        assertSame(first, registry.connectionOf("ALICE"));
        assertEquals(ClientRegistry.Claim.RECLAIM, registry.claim("alice", "token-alice-123", replacement));
        assertSame(replacement, registry.connectionOf("alice"));

        // Null or invalid usernames are safely ignored
        assertFalse(registry.disconnect(null, replacement));
        assertFalse(registry.disconnect("bad name", replacement));
        assertFalse(registry.release(null, replacement));
        assertFalse(registry.release("bad name", replacement));

        // Stale connection from replaced tab must not disconnect or release the active connection
        assertFalse(registry.disconnect("alice", first));
        assertFalse(registry.release("alice", first));
        assertTrue(registry.isOnline("alice"));
        assertSame(replacement, registry.connectionOf("alice"));

        // Disconnect marks user offline while keeping identity known for reclaim
        assertTrue(registry.disconnect("alice", replacement));
        assertNull(registry.connectionOf("alice"));
        assertFalse(registry.isOnline("alice"));
        assertTrue(registry.isKnown("alice"));
        assertTrue(registry.usernames().isEmpty());
        assertEquals(List.of("alice"), registry.knownUsernames());

        // Release removes identity completely so another device can claim the name
        assertEquals(ClientRegistry.Claim.RECLAIM, registry.claim("alice", "token-alice-123", replacement));
        assertTrue(registry.release("alice", replacement));
        assertNull(registry.connectionOf("alice"));
        assertNull(registry.connectionOf("bad name"));
        assertFalse(registry.isKnown("alice"));
        assertEquals(ClientRegistry.Claim.NEW, registry.claim("alice", "token-new-9999", first));
    }

    @Test
    void broadcastAndDirectDeliveryRespectOnlineStatus() {
        ClientRegistry registry = new ClientRegistry();
        List<Object> aliceInbox = new ArrayList<>();
        List<Object> bobInbox = new ArrayList<>();

        registry.claim("alice", "token-alice-123", aliceInbox::add);
        registry.claim("bob", "token-bob-12345", bobInbox::add);

        Protocol.MessagePayload msg = Protocol.MessagePayload.chat(
                "general", "m1", "alice", "member", "hi", null, null, null);
        registry.broadcastExcept("ALICE", msg);
        assertTrue(aliceInbox.isEmpty());
        assertEquals(1, bobInbox.size());

        assertTrue(registry.sendTo("ALICE", Protocol.MessagePayload.pm(
                "general", "m2", "bob", "member", "alice", "secret", null, null, null)));
        assertEquals(1, aliceInbox.size());

        assertFalse(registry.sendTo("missing", msg));
        assertFalse(registry.sendTo("bad name", msg));

        Protocol.UsersPayload users = registry.usersPayload();
        assertEquals("users", users.type());
        assertEquals(List.of("alice", "bob"), users.users());
    }

    @Test
    void longestStandingOnlineRespectsJoinOrderAndConnectionState() {
        ClientRegistry registry = new ClientRegistry();
        ChatConnection connA = payload -> {};
        ChatConnection connB = payload -> {};
        ChatConnection connC = payload -> {};

        registry.claim("zara", "token-zara-1234", connA);
        registry.claim("bob", "token-bob-12345", connB);
        registry.claim("amy", "token-amy-12345", connC);
        assertEquals("zara", registry.longestStandingOnline());

        registry.disconnect("zara", connA);
        assertEquals("bob", registry.longestStandingOnline());

        registry.release("bob", connB);
        assertEquals("amy", registry.longestStandingOnline());
    }

    @Test
    void participantIdSurvivesReconnectButChangesAfterRelease() {
        ClientRegistry registry = new ClientRegistry();
        List<Object> oldInbox = new ArrayList<>();
        List<Object> newInbox = new ArrayList<>();
        ChatConnection conn1 = oldInbox::add;
        ChatConnection conn2 = oldInbox::add;
        ChatConnection conn3 = newInbox::add;

        assertEquals(ClientRegistry.Claim.NEW, registry.claim("alice", "token-alice-123", conn1));
        String originalId = registry.participantIdOf("alice");
        assertNotNull(originalId);

        assertTrue(registry.disconnect("alice", conn1));
        assertEquals(originalId, registry.participantIdOf("ALICE"));

        // Legitimate reclaim keeps the exact same participant ID
        assertEquals(ClientRegistry.Claim.RECLAIM, registry.claim("alice", "token-alice-123", conn2));
        assertEquals(originalId, registry.participantIdOf("alice"));
        assertTrue(registry.sendToParticipant(originalId, "ok"));
        assertEquals(List.of("ok"), oldInbox);

        // After release, a new user claiming the same name gets a new participant ID
        assertTrue(registry.release("alice", conn2));
        assertNull(registry.participantIdOf("alice"));
        assertFalse(registry.sendToParticipant(originalId, "stale"));

        assertEquals(ClientRegistry.Claim.NEW, registry.claim("alice", "token-other-999", conn3));
        String newId = registry.participantIdOf("alice");
        assertNotNull(newId);
        assertNotEquals(originalId, newId);
        assertFalse(registry.sendToParticipant(originalId, "must-not-deliver"));
        assertTrue(newInbox.isEmpty());
        assertTrue(registry.sendToParticipant(newId, "new-ok"));
        assertEquals(List.of("new-ok"), newInbox);
    }
}
