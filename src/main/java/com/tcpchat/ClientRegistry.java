package com.tcpchat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ClientRegistry {
    enum Claim {
        NEW,
        RECLAIM,
        TAKEN,
        INVALID
    }

    private static final class Identity {
        private final String participantId;
        private final String token;
        private final String displayName;
        private volatile ChatConnection connection;

        private Identity(String participantId, String token, String displayName, ChatConnection connection) {
            this.participantId = participantId;
            this.token = token;
            this.displayName = displayName;
            this.connection = connection;
        }
    }

    private final ConcurrentHashMap<String, Identity> identities = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Identity> byParticipantId = new ConcurrentHashMap<>();
    private final List<String> joinOrder = new ArrayList<>();

    synchronized Claim claim(String username, String token, ChatConnection connection) {
        if (!Username.isValid(username) || !Username.isValidToken(token)) {
            return Claim.INVALID;
        }
        String key = Username.key(username);
        Identity created = new Identity(UUID.randomUUID().toString(), token, username, connection);
        Identity existing = identities.putIfAbsent(key, created);
        if (existing == null) {
            byParticipantId.put(created.participantId, created);
            joinOrder.add(key);
            return Claim.NEW;
        }
        if (!existing.token.equals(token)) {
            return Claim.TAKEN;
        }
        existing.connection = connection;
        return Claim.RECLAIM;
    }

    String participantIdOf(String username) {
        if (!Username.isValid(username)) {
            return null;
        }
        Identity identity = identities.get(Username.key(username));
        return identity == null ? null : identity.participantId;
    }

    String displayName(String username) {
        if (!Username.isValid(username)) {
            return username;
        }
        Identity identity = identities.get(Username.key(username));
        return identity == null ? username : identity.displayName;
    }

    boolean isKnown(String username) {
        return Username.isValid(username) && identities.containsKey(Username.key(username));
    }

    String tokenOf(String username) {
        if (!Username.isValid(username)) {
            return null;
        }
        Identity identity = identities.get(Username.key(username));
        return identity == null ? null : identity.token;
    }

    boolean matchesToken(String username, String token) {
        if (!Username.isValid(username) || !Username.isValidToken(token)) {
            return false;
        }
        Identity identity = identities.get(Username.key(username));
        return identity != null && identity.token.equals(token);
    }

    boolean isOnline(String username) {
        if (!Username.isValid(username)) {
            return false;
        }
        Identity identity = identities.get(Username.key(username));
        return identity != null && identity.connection != null;
    }

    synchronized ChatConnection connectionOf(String username) {
        if (!Username.isValid(username)) {
            return null;
        }
        Identity identity = identities.get(Username.key(username));
        return identity == null ? null : identity.connection;
    }

    List<String> knownUsernames() {
        return identities.values().stream()
                .map(identity -> identity.displayName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    synchronized boolean disconnect(String username, ChatConnection connection) {
        if (!Username.isValid(username)) {
            return false;
        }
        Identity identity = identities.get(Username.key(username));
        if (identity == null || identity.connection != connection) {
            return false;
        }
        identity.connection = null;
        return true;
    }

    synchronized boolean release(String username, ChatConnection connection) {
        if (!Username.isValid(username)) {
            return false;
        }
        String key = Username.key(username);
        Identity identity = identities.get(key);
        if (identity == null || identity.connection != connection) {
            return false;
        }
        identities.remove(key, identity);
        byParticipantId.remove(identity.participantId, identity);
        joinOrder.remove(key);
        return true;
    }

    synchronized String longestStandingOnline() {
        for (String key : joinOrder) {
            Identity identity = identities.get(key);
            if (identity != null && identity.connection != null) {
                return identity.displayName;
            }
        }
        return null;
    }

    void broadcast(Object payload) {
        broadcastExcept(null, payload);
    }

    void broadcastExcept(String username, Object payload) {
        for (Identity identity : identities.values()) {
            ChatConnection connection = identity.connection;
            if (connection != null && (username == null || !Username.same(identity.displayName, username))) {
                connection.send(payload);
            }
        }
    }

    boolean sendTo(String username, Object payload) {
        if (!Username.isValid(username)) {
            return false;
        }
        Identity identity = identities.get(Username.key(username));
        if (identity == null || identity.connection == null) {
            return false;
        }
        identity.connection.send(payload);
        return true;
    }

    boolean sendToParticipant(String participantId, Object payload) {
        if (participantId == null || participantId.isBlank()) {
            return false;
        }
        Identity identity = byParticipantId.get(participantId);
        if (identity == null || identity.connection == null) {
            return false;
        }
        identity.connection.send(payload);
        return true;
    }

    List<String> usernames() {
        return identities.values().stream()
                .filter(identity -> identity.connection != null)
                .map(identity -> identity.displayName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    Protocol.UsersPayload usersPayload() {
        return new Protocol.UsersPayload("users", usernames(), null, null);
    }

    synchronized void clear() {
        identities.clear();
        byParticipantId.clear();
        joinOrder.clear();
    }
}
