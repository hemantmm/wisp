package com.tcpchat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomTest {

    @Test
    void normalizeAndValidation() {
        assertEquals("general", Room.normalize(null));
        assertEquals("general", Room.normalize(""));
        assertEquals("general", Room.normalize("   "));
        assertEquals("general", Room.normalize("#"));
        assertEquals("engineering", Room.normalize("#engineering"));
        assertEquals("engineering", Room.normalize("engineering"));
        assertEquals("team-alpha_1", Room.normalize("#team-alpha_1"));
        assertNull(Room.normalize("invalid with spaces"));
        assertNull(Room.normalize("name$#special!"));
        assertNull(Room.normalize("a".repeat(35)));
    }

    @Test
    void roomOpenAndLifetime() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("test", scheduler, null);
            assertFalse(room.isOpen());

            assertTrue(room.open("alice", "1h"));
            assertTrue(room.isOpen());
            assertEquals("1h", room.roomFields().lifetime());
            assertEquals("alice", room.roomFields().creator());
            assertNotNull(room.roomFields().expiresAt());

            assertTrue(room.open("bob", "24h"));
            assertEquals("1h", room.roomFields().lifetime());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomHistoryIsolation() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("standup", scheduler, null);
            Protocol.MessagePayload msg = Protocol.MessagePayload.chat(
                    "standup", "msg-1", "alice", "member", "Morning team!", null, null, null);

            assertFalse(room.remember(msg));
            room.open("alice", "last");
            assertTrue(room.remember(msg));

            List<Protocol.MessagePayload> history = room.history().forUser("alice");
            assertEquals(1, history.size());
            assertEquals("Morning team!", history.get(0).text());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomModeration() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("moderated", scheduler, null);
            ChatConnection connection = payload -> {};
            room.registry().claim("owner", "token-owner-123", connection);
            room.registry().claim("mod", "token-mod-12345", connection);
            room.registry().claim("othermod", "token-other-123", connection);
            room.registry().claim("member", "token-member-123", connection);
            room.open("owner", "1h");

            assertEquals("owner", room.roleOf("owner"));
            assertFalse(room.promote("member", "mod"));
            assertFalse(room.canModerateUser("member", "mod"));
            assertTrue(room.promote("owner", "mod"));
            assertTrue(room.promote("owner", "othermod"));
            assertEquals("moderator", room.roleOf("mod"));
            assertTrue(room.canModerateUser("mod", "member"));
            assertFalse(room.canModerateUser("mod", "othermod"));
            assertFalse(room.canModerateUser("mod", "owner"));
            assertFalse(room.canModerateUser("mod", "mod"));

            assertTrue(room.setMuted("mod", "member", true));
            assertTrue(room.isMuted("member"));
            assertFalse(room.setMuted("mod", "othermod", true));
            assertTrue(room.setMuted("owner", "mod", true));
            assertTrue(room.setMuted("owner", "member", false));
            assertFalse(room.isMuted("member"));
            assertTrue(room.demote("owner", "mod"));
            assertEquals("member", room.roleOf("mod"));

            room.remember(Protocol.MessagePayload.chat("moderated", "public-1", "member", "member", "Public", null, null, null));
            room.remember(Protocol.MessagePayload.pm("moderated", "private-1", "member", "member", "owner", "Private", null, null, null));
            assertNotNull(room.history().deleteByModerator("public-1"));
            assertNull(room.history().deleteByModerator("private-1"));

            room.endRoom(false);
            assertFalse(room.isMuted("mod"));
            assertEquals("member", room.roleOf("othermod"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void privateRoomAccess() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room invalidPasswordRoom = new Room("invalid-password", scheduler, null);
            assertFalse(invalidPasswordRoom.open("owner", "1h", true, "short"));
            assertFalse(invalidPasswordRoom.isOpen());

            Room room = new Room("private-room", scheduler, null);
            ChatConnection ownerConnection = payload -> {};
            ChatConnection memberConnection = payload -> {};
            room.registry().claim("owner", "token-owner-123", ownerConnection);
            room.registry().claim("member", "token-member-123", memberConnection);
            assertTrue(room.open("owner", "1h"));
            assertTrue(room.configurePrivacy("owner", true, "correct horse battery"));
            assertTrue(room.isPrivate());
            assertTrue(room.hasPassword());
            assertNotNull(room.roomFields().creator());
            assertNotNull(room.roomFields().expiresAt());
            assertNotNull(room.roomFields().messageSeq());

            Protocol.RoomStatus publicStatus = room.roomStatus();
            assertEquals("private-room", publicStatus.room());
            assertTrue(publicStatus.open());
            assertEquals(Boolean.TRUE, publicStatus.isPrivate());
            assertEquals(Boolean.TRUE, publicStatus.hasPassword());
            assertNull(publicStatus.creator());
            assertNull(publicStatus.lifetime());
            assertNull(publicStatus.expiresAt());
            assertNull(publicStatus.messageSeq());

            assertTrue(room.canJoin("member", "token-member-123", null, null));
            assertFalse(room.canJoin("stranger", "token-stranger-123", null, null));
            assertFalse(room.canJoin("stranger", "token-stranger-123", null, "wrong password"));
            assertTrue(room.canJoin("stranger", "token-stranger-123", null, "correct horse battery"));

            room.registry().claim("stranger", "token-stranger-123", memberConnection);
            room.authorize("stranger");
            assertTrue(room.canJoin("stranger", "token-stranger-123", null, null));
            assertFalse(room.canJoin("stranger", "token-stranger-123", null, "wrong password"));
            assertFalse(room.canJoin("stranger", "different-token-123", null, null));

            String invite = room.createInvite("owner");
            assertNotNull(invite);
            assertTrue(invite.length() >= 40);
            assertTrue(room.canJoin("invitee", "token-invitee-123", invite, null));
            assertFalse(room.canJoin("invitee", "token-invitee-123", invite, "wrong password"));
            assertFalse(room.revokeInvite("member", invite));
            assertTrue(room.revokeInvite("owner", invite));
            assertFalse(room.canJoin("newinvitee", "token-newinvitee-123", invite, null));
            assertTrue(room.invitesFor("member").isEmpty());

            assertFalse(room.configurePrivacy("owner", true, "short"));
            assertTrue(room.hasPassword());
            assertFalse(room.configurePrivacy("member", false, null));
            assertTrue(room.configurePrivacy("owner", false, null));
            assertFalse(room.isPrivate());
            assertFalse(room.hasPassword());
            room.endRoom(false);
            assertTrue(room.invitesFor("owner").isEmpty());

            Room inviteOnly = new Room("invite-only", scheduler, null);
            inviteOnly.registry().claim("owner", "token-owner-456", ownerConnection);
            assertTrue(inviteOnly.open("owner", "1h", true, ""));
            String onlyInvite = inviteOnly.createInvite("owner");
            assertFalse(inviteOnly.canJoin("stranger", "token-stranger-456", null, null));
            assertTrue(inviteOnly.canJoin("stranger", "token-stranger-456", onlyInvite, null));

            RoomManager manager = new RoomManager(scheduler);
            Room listed = manager.getOrCreate("listed");
            Room hidden = manager.getOrCreate("hidden");
            listed.open("listed-owner", "1h");
            hidden.open("hidden-owner", "1h");
            hidden.configurePrivacy("hidden-owner", true, "");
            assertEquals(1, manager.listActiveRooms().size());
            assertEquals("listed", manager.listActiveRooms().get(0).room());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void lastPersonLeavesClosesRoom() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            AtomicBoolean closed = new AtomicBoolean(false);
            Room room = new Room("ephemeral", scheduler, r -> closed.set(true));
            room.open("alice", "last");

            List<Object> received = new ArrayList<>();
            ChatConnection conn = received::add;

            assertEquals(ClientRegistry.Claim.NEW, room.registry().claim("alice", "token-12345", conn));
            assertEquals(1, room.registry().usernames().size());

            room.departIfStill("alice", conn);
            assertFalse(room.isOpen());
            assertTrue(closed.get());
            assertTrue(room.registry().usernames().isEmpty());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void multiRoomManagerIsolation() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            RoomManager manager = new RoomManager(scheduler);
            Room general = manager.getOrCreate("general");
            Room engineering = manager.getOrCreate("engineering");

            assertNotNull(general);
            assertNotNull(engineering);
            assertNotSame(general, engineering);

            general.open("alice", "1h");
            engineering.open("bob", "24h");

            ChatConnection conn = payload -> {};
            general.registry().claim("alice", "token-00000001", conn);
            engineering.registry().claim("alice", "token-00000001", conn);
            engineering.registry().claim("bob", "token-00000002", conn);

            assertEquals(1, general.registry().usernames().size());
            assertEquals(2, engineering.registry().usernames().size());

            List<Protocol.RoomSummary> active = manager.listActiveRooms();
            assertEquals(2, active.size());
            assertEquals("engineering", active.get(0).room());
            assertEquals("general", active.get(1).room());

            engineering.endRoom(false);
            assertNull(manager.get("engineering"));
            assertNotNull(manager.get("general"));
            assertEquals(1, manager.listActiveRooms().size());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void linkPreviewsAsyncAndCache() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        LinkPreviews previews = new LinkPreviews(uri -> {
            int n = calls.incrementAndGet();
            if ("https://example.com/slow".equals(uri.toString())) {
                started.countDown();
                release.await(3, TimeUnit.SECONDS);
                return new Protocol.LinkPreview(uri.toString(), "example.com", "Slow Example", null, null);
            }
            if ("https://example.com/empty".equals(uri.toString())) {
                return null;
            }
            return new Protocol.LinkPreview(uri.toString(), null, "Call " + n, null, null);
        });
        try {
            assertNull(previews.cachedForText("check https://example.com/slow."));

            CompletableFuture<Protocol.LinkPreview> f1 = previews.forTextAsync("look https://example.com/slow.");
            CompletableFuture<Protocol.LinkPreview> f2 = previews.forTextAsync("again https://example.com/slow)");
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
            release.countDown();

            Protocol.LinkPreview r1 = f1.get(2, TimeUnit.SECONDS);
            Protocol.LinkPreview r2 = f2.get(2, TimeUnit.SECONDS);
            assertNotNull(r1);
            assertEquals("Slow Example", r1.title());
            assertNotNull(r2);
            assertEquals("Slow Example", r2.title());

            Protocol.LinkPreview cached = previews.cachedForText("https://example.com/slow");
            assertNotNull(cached);
            assertEquals("Slow Example", cached.title());
            assertNotNull(previews.forTextAsync("https://example.com/slow").get(1, TimeUnit.SECONDS));
            assertEquals(1, calls.get());

            assertNull(previews.forTextAsync("https://example.com/empty").get(2, TimeUnit.SECONDS));
            assertNull(previews.forTextAsync("https://example.com/empty").get(2, TimeUnit.SECONDS));
            assertEquals(2, calls.get());

            assertFalse(LinkPreviews.isPublicHttp(URI.create("http://127.0.0.1/test")));
            assertFalse(LinkPreviews.isPublicHttp(URI.create("http://100.64.0.1/test")));
            assertFalse(LinkPreviews.isPublicHttp(URI.create("http://[fc00::1]/test")));
            assertFalse(LinkPreviews.isPublicHttp(URI.create("http://localhost:8080/")));
        } finally {
            previews.close();
        }
    }

    @Test
    void linkPreviewBodyReadTimesOutOnStalledStream() throws Exception {
        LinkPreviews previews = new LinkPreviews(null, Duration.ofMillis(120));
        InputStream stalled = new InputStream() {
            private final byte[] initial = "<html><title>Slow".getBytes(StandardCharsets.UTF_8);
            private int pos;
            private volatile boolean closed;

            @Override
            public int read() throws IOException {
                byte[] single = new byte[1];
                int n = read(single, 0, 1);
                return n == -1 ? -1 : single[0] & 0xFF;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (pos < initial.length) {
                    int n = Math.min(len, initial.length - pos);
                    System.arraycopy(initial, pos, b, off, n);
                    pos += n;
                    return n;
                }
                synchronized (this) {
                    while (!closed) {
                        try {
                            wait(500);
                        } catch (InterruptedException e) {
                            throw new IOException("Interrupted", e);
                        }
                    }
                    throw new IOException("Stream closed");
                }
            }

            @Override
            public void close() {
                synchronized (this) {
                    closed = true;
                    notifyAll();
                }
            }
        };
        try {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(120);
            assertThrows(IOException.class, () -> previews.readBody(stalled, deadline));
        } finally {
            stalled.close();
            previews.close();
        }
    }

    @Test
    void linkPreviewAsyncCapsHungFetcher() throws Exception {
        CountDownLatch hang = new CountDownLatch(1);
        LinkPreviews previews = new LinkPreviews(uri -> {
            hang.await(5, TimeUnit.SECONDS);
            return new Protocol.LinkPreview(uri.toString(), null, "Never", null, null);
        }, Duration.ofMillis(100));
        try {
            Protocol.LinkPreview result = previews.forTextAsync("https://example.com/hang")
                    .get(1, TimeUnit.SECONDS);
            assertNull(result);
        } finally {
            hang.countDown();
            previews.close();
        }
    }

    @Test
    void historyAttachPreview() {
        RoomHistory history = new RoomHistory();
        history.add(Protocol.MessagePayload.chat("general", "m1", "alice", "member", "see https://example.com/a", null, null, null));
        history.add(Protocol.MessagePayload.chat("general", "m2", "alice", "member", "see https://example.com/b", null, null, null));

        assertNull(history.attachPreview("m1", "stale text", new Protocol.LinkPreview("https://example.com/a", null, null, null, null)));
        Protocol.MessagePayload attached = history.attachPreview("m1", "see https://example.com/a",
                new Protocol.LinkPreview("https://example.com/a", null, "Example A", null, null));
        assertNotNull(attached);
        assertNotNull(attached.preview());

        history.delete("m2", "alice");
        assertNull(history.attachPreview("m2", "see https://example.com/b",
                new Protocol.LinkPreview("https://example.com/b", null, null, null, null)));
    }

    @Test
    void kickPreservesMuteAndRevokesAccess() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("kick-check", scheduler, null);
            ChatConnection ownerConn = payload -> {};
            ChatConnection memberConn = payload -> {};
            room.registry().claim("owner", "token-owner-1234", ownerConn);
            room.registry().claim("member", "token-member-1234", memberConn);
            room.open("owner", "1h", true, "secretpass");
            room.authorize("member");
            room.setMuted("owner", "member", true);
            assertTrue(room.isMuted("member"));

            assertTrue(room.onKicked("member", memberConn));
            assertTrue(room.isMuted("member"));
            assertFalse(room.registry().isKnown("member"));
            assertFalse(room.canJoin("member", "token-member-1234", null, null));
            assertEquals(ClientRegistry.Claim.NEW,
                    room.registry().claim("member", "token-newdev-1234", memberConn));
            assertTrue(room.isMuted("member"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void leaveReleasesUsernameAndTransfersOwner() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("leave-check", scheduler, null);
            ChatConnection ownerConn = payload -> {};
            ChatConnection modConn = payload -> {};
            ChatConnection otherConn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", ownerConn);
            room.registry().claim("bob", "token-bob-123456", modConn);
            room.open("alice", "1h", true, "secretpass");
            room.authorize("bob");
            room.promote("alice", "bob");

            room.leaveNow("alice", ownerConn);
            assertEquals("owner", room.roleOf("bob"));
            assertEquals("member", room.roleOf("alice"));
            assertFalse(room.canJoin("alice", "token-alice-1234", null, null));
            assertEquals(ClientRegistry.Claim.NEW,
                    room.registry().claim("alice", "token-other-1234", otherConn));
            assertEquals("member", room.roleOf("alice"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void batchedSeenReceipts() {
        RoomHistory history = new RoomHistory();
        history.add(Protocol.MessagePayload.chat("general", "c1", "alice", "member", "hi", null, null, null));
        history.add(Protocol.MessagePayload.chat("general", "c2", "bob", "member", "self", null, null, null));
        history.add(Protocol.MessagePayload.pm("general", "p1", "alice", "member", "bob", "psst", null, null, null));
        history.add(Protocol.MessagePayload.pm("general", "p2", "alice", "member", "carol", "secret", null, null, null));

        RoomHistory.SeenBatch batch = history.markSeen(List.of("c1", "c2", "p1", "p2", "c1"), "bob");
        assertEquals(List.of("c1"), batch.publicIds());
        assertEquals(1, batch.pmIdsByPeer().size());
        assertEquals(List.of("p1"), batch.pmIdsByPeer().get("alice"));

        RoomHistory.SeenBatch second = history.markSeen(List.of("c1", "p1"), "bob");
        assertTrue(second.publicIds().isEmpty());
        assertTrue(second.pmIdsByPeer().isEmpty());
    }

    @Test
    void cliShortMessageIdsResolveAndStayStable() {
        ChatClient client = new ChatClient("general");
        client.remember(Protocol.MessagePayload.chat("general", "uuid-first", "alice", "member", "first", null, null, null));
        client.remember(Protocol.MessagePayload.chat("general", "uuid-second", "bob", "member", "second", null, null, null));
        // Updating existing message preserves its short ID
        client.remember(new Protocol.MessagePayload(
                "chat", null, "general", "uuid-first", "alice", "member", null, "edited", null, null, null, true, null, null, null));

        assertEquals(1, client.shortIdFor("uuid-first"));
        assertEquals(2, client.shortIdFor("uuid-second"));
        assertEquals("uuid-first", client.resolveMessageId("#1"));
        assertEquals("uuid-first", client.resolveMessageId("1"));
        assertEquals("uuid-second", client.resolveMessageId("#2"));
        assertEquals("uuid-unknown", client.resolveMessageId("uuid-unknown"));
    }

    @Test
    void explicitTransferAndMemberFallbackKeepTimedRoomManageable() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("timed-room", scheduler, null);
            ChatConnection aliceConn = payload -> {};
            ChatConnection bobConn = payload -> {};
            ChatConnection carolConn = payload -> {};

            room.registry().claim("alice", "token-alice-1234", aliceConn);
            room.open("alice", "24h");
            room.registry().claim("bob", "token-bob-123456", bobConn);
            room.registry().claim("carol", "token-carol-1234", carolConn);

            // Non-owner and self-transfer are rejected
            assertFalse(room.transferOwner("bob", "carol"));
            assertFalse(room.transferOwner("alice", "alice"));
            assertFalse(room.transferOwner("alice", "missing"));

            // Explicit transfer promotes target (clearing mod badge if any) and demotes old owner to member
            room.promote("alice", "carol");
            assertTrue(room.transferOwner("alice", "carol"));
            assertEquals("owner", room.roleOf("carol"));
            assertEquals("member", room.roleOf("alice"));
            assertTrue(room.isOwner("carol"));

            // When owner leaves with no moderators remaining, longest-standing online member becomes owner
            room.leaveNow("alice", aliceConn);
            room.leaveNow("carol", carolConn);
            assertEquals("owner", room.roleOf("bob"));

            // When last member leaves a 24h room, the next joiner claims vacant ownership
            room.leaveNow("bob", bobConn);
            assertTrue(room.isOpen());
            room.registry().claim("dave", "token-dave-12345", aliceConn);
            room.claimOwnerIfVacant("dave");
            assertEquals("owner", room.roleOf("dave"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void historyPublicSequenceCountsOnlyPublicMessagesAndResetsOnClear() {
        RoomHistory history = new RoomHistory();
        assertEquals(0L, history.publicSequence());

        history.add(Protocol.MessagePayload.chat("general", "c1", "alice", "member", "public 1", null, null, null));
        assertEquals(1L, history.publicSequence());

        // PMs must not advance public channel unread sequence
        history.add(Protocol.MessagePayload.pm("general", "p1", "alice", "member", "bob", "whisper", null, null, null));
        assertEquals(1L, history.publicSequence());

        history.add(Protocol.MessagePayload.chat("general", "c2", "bob", "member", "public 2", null, null, null));
        assertEquals(2L, history.publicSequence());

        history.clear();
        assertEquals(0L, history.publicSequence());
    }

    @Test
    void historyEvictsPublicAndPrivateMessagesIndependently() {
        RoomHistory history = new RoomHistory();
        history.add(Protocol.MessagePayload.pm("general", "pm-early", "alice", "member", "bob", "secret", null, null, null));

        for (int i = 1; i <= MessageGuard.HISTORY_LIMIT + 10; i++) {
            history.add(Protocol.MessagePayload.chat("general", "chat-" + i, "carol", "member", "public " + i, null, null, null));
        }

        List<Protocol.MessagePayload> aliceHistory = history.forUser("alice");
        assertEquals(MessageGuard.HISTORY_LIMIT + 1, aliceHistory.size());
        assertEquals("pm-early", aliceHistory.get(0).id());
        assertEquals("chat-11", aliceHistory.get(1).id());
        assertEquals(MessageGuard.HISTORY_LIMIT, history.forUser("carol").size());

        for (int i = 1; i <= MessageGuard.HISTORY_LIMIT + 5; i++) {
            history.add(Protocol.MessagePayload.pm("general", "pm-" + i, "alice", "member", "bob", "whisper " + i, null, null, null));
        }

        List<Protocol.MessagePayload> bobHistory = history.forUser("bob");
        assertEquals(MessageGuard.HISTORY_LIMIT * 2, bobHistory.size());
        assertEquals("chat-11", bobHistory.get(0).id());
        assertNull(history.messageForUser("pm-early", "alice"));
        assertNotNull(history.messageForUser("pm-6", "alice"));
    }

    @Test
    void welcomePayloadPreservesTypeAndRoomFields() throws Exception {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("welcome-check", scheduler, null);
            ChatConnection conn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", conn);
            room.open("alice", "1h", true, "secretpass99");

            Protocol.UsersPayload users = room.usersPayload();
            assertEquals("users", users.type());

            Protocol.WelcomePayload welcome = Protocol.WelcomePayload.of(
                    room.name(),
                    "alice",
                    false,
                    room.history().forUser("alice"),
                    room.roomFields(),
                    users,
                    room.roleOf("alice"));
            assertEquals("welcome", welcome.type());
            assertEquals("welcome-check", welcome.room());
            assertEquals("alice", welcome.username());
            assertTrue(welcome.open());
            assertTrue(welcome.isPrivate());
            assertTrue(welcome.hasPassword());
            assertEquals("owner", welcome.role());
            assertEquals(List.of("alice"), welcome.users());

            ObjectMapper mapper = new ObjectMapper();
            JsonNode json = mapper.readTree(mapper.writeValueAsString(welcome));
            assertEquals("welcome", json.get("type").asText());
            assertTrue(json.get("private").asBoolean());
            assertTrue(json.get("hasPassword").asBoolean());
            assertFalse(json.has("isPrivate"));

            JsonNode statusJson = mapper.readTree(mapper.writeValueAsString(room.roomStatus()));
            assertTrue(statusJson.get("private").asBoolean());
            assertFalse(statusJson.has("creator"));
            assertFalse(statusJson.has("expiresAt"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void linkPreviewsExtractUrlPreservesBalancedParentheses() {
        assertEquals("https://en.wikipedia.org/wiki/Java_(programming_language)",
                LinkPreviews.extractUrl("Read https://en.wikipedia.org/wiki/Java_(programming_language)"));
        assertEquals("https://en.wikipedia.org/wiki/Java_(programming_language)",
                LinkPreviews.extractUrl("(see https://en.wikipedia.org/wiki/Java_(programming_language))."));
        assertEquals("https://example.com/docs",
                LinkPreviews.extractUrl("(check https://example.com/docs)!"));
        assertEquals("https://example.com/a_(b_(c))",
                LinkPreviews.extractUrl("Link: https://example.com/a_(b_(c)),"));
    }

    @Test
    void closedRoomCannotBeReopened() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            RoomManager manager = new RoomManager(scheduler);
            Room timed = manager.getOrCreate("timed");
            assertTrue(timed.open("alice", "1h"));
            assertFalse(timed.isClosed());

            timed.endRoom(false);
            assertTrue(timed.isClosed());
            assertFalse(timed.isOpen());
            assertNull(manager.get("timed"));
            assertFalse(timed.open("bob", "1h"));
            assertFalse(timed.isOpen());

            Room ephemeral = manager.getOrCreate("ephemeral");
            ChatConnection conn = payload -> {};
            assertEquals(ClientRegistry.Claim.NEW, ephemeral.registry().claim("alice", "token-alice-1234", conn));
            assertTrue(ephemeral.open("alice", "last"));
            ephemeral.departIfStill("alice", conn);

            assertTrue(ephemeral.isClosed());
            assertFalse(ephemeral.isOpen());
            assertNull(manager.get("ephemeral"));
            assertFalse(ephemeral.open("bob", "last"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void concurrentJoinAndCloseNeverOpensOrphanedRoom() throws Exception {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            RoomManager manager = new RoomManager(scheduler);
            int rounds = 250;
            List<Future<Void>> futures = new ArrayList<>();
            for (int w = 0; w < 4; w++) {
                final int workerId = w;
                futures.add(workers.submit(() -> {
                    ChatConnection conn = payload -> {};
                    String username = "user_" + workerId;
                    String token = "token-worker-" + workerId + "-1234";
                    for (int i = 0; i < rounds; i++) {
                        Room active;
                        while (true) {
                            Room candidate = manager.getOrCreate("contested");
                            synchronized (candidate.lock()) {
                                if (candidate.isClosed() || manager.get("contested") != candidate) {
                                    continue;
                                }
                                assertEquals(ClientRegistry.Claim.NEW,
                                        candidate.registry().claim(username, token, conn));
                                assertTrue(candidate.open(username, "last"));
                                assertFalse(candidate.isClosed());
                                assertEquals(candidate, manager.get("contested"));
                                active = candidate;
                                break;
                            }
                        }
                        if ((i + workerId) % 2 == 0) {
                            active.departIfStill(username, conn);
                        } else {
                            active.endRoom(false);
                        }
                    }
                    return null;
                }));
            }
            for (Future<Void> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            workers.shutdownNow();
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomManagerEnforcesMaxRoomsCapAndReclaimsClosedSlots() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            RoomManager manager = new RoomManager(scheduler, null, 2, Room.DEFAULT_IDLE_EMPTY_MS);
            Room first = manager.getOrCreate("one");
            Room second = manager.getOrCreate("two");
            assertNotNull(first);
            assertNotNull(second);
            assertTrue(first.open("alice", "1h"));
            assertTrue(second.open("bob", "1h"));

            // Existing rooms stay reachable while new rooms beyond cap are rejected
            assertEquals(first, manager.getOrCreate("one"));
            assertNull(manager.getOrCreate("three"));

            first.endRoom(false);
            Room third = manager.getOrCreate("three");
            assertNotNull(third);
            assertTrue(third.open("carol", "1h"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomManagerEnforcesOneRoomLimitUnderConcurrentCreation() throws Exception {
        int threads = 16;
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        ExecutorService workers = Executors.newFixedThreadPool(threads);
        try {
            RoomManager manager = new RoomManager(scheduler, null, 1, Room.DEFAULT_IDLE_EMPTY_MS);
            for (int round = 0; round < 20; round++) {
                CountDownLatch ready = new CountDownLatch(threads);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Room>> futures = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    String roomName = "race-" + round + "-" + i;
                    names.add(roomName);
                    futures.add(workers.submit(() -> {
                        ready.countDown();
                        assertTrue(start.await(2, TimeUnit.SECONDS));
                        return manager.getOrCreate(roomName);
                    }));
                }
                assertTrue(ready.await(2, TimeUnit.SECONDS));
                start.countDown();

                Room winner = null;
                int createdCount = 0;
                for (Future<Room> future : futures) {
                    Room result = future.get(2, TimeUnit.SECONDS);
                    if (result != null) {
                        winner = result;
                        createdCount += 1;
                    }
                }

                assertEquals(1, createdCount);
                assertNotNull(winner);
                assertEquals(winner, manager.getOrCreate(winner.name()));
                for (String name : names) {
                    if (name.equals(winner.name())) {
                        assertEquals(winner, manager.get(name));
                    } else {
                        assertNull(manager.get(name));
                    }
                }
                manager.removeIfUnopened(winner);
            }
        } finally {
            workers.shutdownNow();
            scheduler.shutdownNow();
        }
    }

    @Test
    void idleEmptyTimedRoomClosesAfterTtlUnlessReoccupied() throws Exception {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            CountDownLatch closed = new CountDownLatch(1);
            Room idleRoom = new Room("idle-check", scheduler, r -> closed.countDown(), 60L);
            ChatConnection conn = payload -> {};
            assertEquals(ClientRegistry.Claim.NEW, idleRoom.registry().claim("alice", "token-alice-1234", conn));
            assertTrue(idleRoom.open("alice", "24h"));

            // Leaving schedules idle reaping, but room stays briefly open for quick rejoins
            idleRoom.leaveNow("alice", conn);
            assertTrue(idleRoom.isOpen());
            assertTrue(closed.await(2, TimeUnit.SECONDS));
            assertTrue(idleRoom.isClosed());
            assertFalse(idleRoom.isOpen());

            // Reoccupying before the idle deadline cancels closure
            CountDownLatch stayedOpenClosed = new CountDownLatch(1);
            Room activeRoom = new Room("rejoin-check", scheduler, r -> stayedOpenClosed.countDown(), 120L);
            ChatConnection bobConn = payload -> {};
            assertEquals(ClientRegistry.Claim.NEW, activeRoom.registry().claim("bob", "token-bob-123456", bobConn));
            assertTrue(activeRoom.open("bob", "24h"));
            activeRoom.leaveNow("bob", bobConn);
            assertEquals(ClientRegistry.Claim.NEW, activeRoom.registry().claim("bob", "token-bob-123456", bobConn));
            activeRoom.markOccupied();
            assertFalse(stayedOpenClosed.await(220, TimeUnit.MILLISECONDS));
            assertTrue(activeRoom.isOpen());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void replySnapshotKeepsWhisperQuotesWithinOriginalConversation() {
        RoomHistory history = new RoomHistory();
        history.add(Protocol.MessagePayload.chat("general", "pub-1", "alice", "member", "public note", null, null, null));
        history.add(Protocol.MessagePayload.pm("general", "pm-1", "alice", "member", "bob", "secret note", null, null, null));

        // Public messages can be quoted publicly or privately
        assertNotNull(history.replySnapshot("pub-1", "bob", null));
        assertNotNull(history.replySnapshot("pub-1", "bob", "carol"));
        assertFalse(history.isPrivateReplyOutsideConversation("pub-1", "bob", null));

        // Whisper quotes are allowed only between the two participants
        Protocol.ReplySnapshot validReply = history.replySnapshot("pm-1", "bob", "alice");
        assertNotNull(validReply);
        assertEquals("secret note", validReply.text());
        assertFalse(history.isPrivateReplyOutsideConversation("pm-1", "bob", "alice"));
        assertNotNull(history.replySnapshot("pm-1", "alice", "bob"));
        assertFalse(history.isPrivateReplyOutsideConversation("pm-1", "alice", "bob"));

        // Public or third-party destinations drop the quote and are flagged for participants
        assertNull(history.replySnapshot("pm-1", "bob", null));
        assertTrue(history.isPrivateReplyOutsideConversation("pm-1", "bob", null));
        assertNull(history.replySnapshot("pm-1", "alice", "carol"));
        assertTrue(history.isPrivateReplyOutsideConversation("pm-1", "alice", "carol"));

        // Non-participants get null without revealing PM existence
        assertNull(history.replySnapshot("pm-1", "carol", "alice"));
        assertFalse(history.isPrivateReplyOutsideConversation("pm-1", "carol", "alice"));
    }

    @Test
    void roomTopicPermissionsNormalizationAndPrivacySummary() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("design", scheduler, null);
            ChatConnection conn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", conn);
            room.registry().claim("bob", "token-bob-123456", conn);
            room.registry().claim("carol", "token-carol-1234", conn);
            assertTrue(room.open("alice", "1h"));
            assertTrue(room.promote("alice", "bob"));

            // Owner and unmuted moderator can manage topic; regular member cannot
            assertTrue(room.canManageTopic("alice"));
            assertTrue(room.canManageTopic("bob"));
            assertFalse(room.canManageTopic("carol"));

            assertFalse(room.setTopic("carol", "Unauthorized"));
            assertNull(room.topic());

            assertTrue(room.setTopic("alice", "  Sprint\nreview  at 4pm  "));
            assertEquals("Sprint review  at 4pm", room.topic());
            assertEquals("Sprint review  at 4pm", room.roomFields().topic());
            assertEquals("Sprint review  at 4pm", room.roomStatus().topic());

            // Rejects oversized topics
            assertFalse(room.setTopic("bob", "x".repeat(Room.MAX_TOPIC + 1)));
            assertEquals("Sprint review  at 4pm", room.topic());

            // Moderator can update and clear; muted moderator cannot
            assertTrue(room.setTopic("bob", "Updated agenda"));
            assertEquals("Updated agenda", room.topic());
            assertTrue(room.setMuted("alice", "bob", true));
            assertFalse(room.canManageTopic("bob"));
            assertFalse(room.setTopic("bob", "Should fail"));

            // Private room hides topic in roomStatus() while keeping it in roomFields() for WelcomePayload
            assertTrue(room.configurePrivacy("alice", true, "secretpass99"));
            assertEquals("Updated agenda", room.roomFields().topic());
            assertNull(room.roomStatus().topic());

            // Empty topic clears it; endRoom clears topic as well
            assertTrue(room.setTopic("alice", "   "));
            assertNull(room.topic());
            assertTrue(room.setTopic("alice", "Final note"));
            room.endRoom(false);
            assertNull(room.topic());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomHistoryPinsSurviveRingBufferEvictionAndEnforceLimitsAndDeletes() {
        RoomHistory history = new RoomHistory();
        Protocol.MessagePayload first = Protocol.MessagePayload.chat(
                "general", "pin-1", "alice", "owner", "Important announcement", "2026-12-26T10:00:00Z", null, null);
        history.add(first);
        history.add(Protocol.MessagePayload.pm(
                "general", "pm-1", "alice", "owner", "bob", "Private whisper", "2026-12-26T10:00:01Z", null, null));

        // Rejects private whispers and unknown IDs
        assertEquals(RoomHistory.PinStatus.PRIVATE_DISALLOWED, history.pin("pm-1"));
        assertEquals(RoomHistory.PinStatus.NOT_FOUND, history.pin("missing"));

        // Pins public message and rejects duplicate pin
        assertEquals(RoomHistory.PinStatus.PINNED, history.pin("pin-1"));
        assertEquals(RoomHistory.PinStatus.ALREADY_PINNED, history.pin("pin-1"));
        assertEquals(1, history.pins().size());
        assertEquals("Important announcement", history.pins().get(0).text());

        // Editing a pinned message updates the pinned snapshot
        assertNotNull(history.edit("pin-1", "alice", "Updated announcement", null));
        assertEquals("Updated announcement", history.pins().get(0).text());

        // Overflowing the 200-message ring buffer evicts pin-1 from recent history but preserves it in pins
        for (int i = 1; i <= MessageGuard.HISTORY_LIMIT + 10; i++) {
            history.add(Protocol.MessagePayload.chat(
                    "general", "msg-" + i, "bob", "member", "Chat " + i, null, null, null));
        }
        assertNull(history.messageForUser("pin-1", "alice"));
        assertEquals(1, history.pins().size());
        assertEquals("Updated announcement", history.pins().get(0).text());

        // Enforces max 5 pins per room
        int base = MessageGuard.HISTORY_LIMIT + 1;
        for (int i = 0; i < RoomHistory.MAX_PINS - 1; i++) {
            assertEquals(RoomHistory.PinStatus.PINNED, history.pin("msg-" + (base + i)));
        }
        assertEquals(RoomHistory.MAX_PINS, history.pins().size());
        assertEquals(RoomHistory.PinStatus.LIMIT_REACHED, history.pin("msg-" + (base + RoomHistory.MAX_PINS)));

        // Deleting a pinned message still in history automatically unpins it
        String firstLivePin = "msg-" + base;
        assertTrue(history.isPinned(firstLivePin));
        assertNotNull(history.delete(firstLivePin, "bob"));
        assertFalse(history.isPinned(firstLivePin));

        // Unpin works even for messages that already rolled off the ring buffer
        assertTrue(history.unpin("pin-1"));
        assertFalse(history.unpin("pin-1"));

        // clear() wipes all pinned messages too
        history.clear();
        assertTrue(history.pins().isEmpty());
    }

    @Test
    void roomBansBlockUsernameTokenAndClientIpUntilUnbannedAndClearOnClose() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("ban-room", scheduler, null);
            ChatConnection aliceConn = payload -> {};
            ChatConnection bobConn = payload -> {};
            ChatConnection carolConn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", aliceConn);
            room.registry().claim("bob", "token-bob-123456", bobConn);
            room.registry().claim("carol", "token-carol-1234", carolConn);
            assertTrue(room.open("alice", "1h"));
            assertTrue(room.promote("alice", "bob"));

            room.recordClientIp("alice", "198.51.100.1");
            room.recordClientIp("bob", "198.51.100.2");
            room.recordClientIp("carol", "198.51.100.3");
            room.recordClientIp("carol", "unknown"); // must not overwrite valid IP or ban "unknown"

            // Permissions: members cannot ban; mods cannot ban owner or themselves
            assertFalse(room.ban("carol", "bob", bobConn));
            assertFalse(room.ban("bob", "alice", aliceConn));
            assertFalse(room.ban("bob", "bob", bobConn));

            // Moderator/owner can ban regular member
            assertTrue(room.ban("bob", "carol", carolConn));
            assertFalse(room.registry().isKnown("carol"));
            assertEquals(List.of("carol"), room.bannedUsers());

            // Blocks matching username, device token, and non-unknown IP (even in private room w/ password or invite)
            assertTrue(room.isBanned("CAROL", "other-token-999", "203.0.113.10"));
            assertTrue(room.isBanned("carol2", "token-carol-1234", "203.0.113.10"));
            assertTrue(room.isBanned("eve", "token-eve-123456", "198.51.100.3"));
            assertFalse(room.isBanned("eve", "token-eve-123456", "203.0.113.10"));
            assertFalse(room.isBanned("dave", "token-dave-1234", "unknown"));

            assertTrue(room.configurePrivacy("alice", true, "secretpass99"));
            String invite = room.createInvite("alice");
            assertFalse(room.canJoin("eve", "token-eve-123456", "198.51.100.3", invite, "secretpass99"));
            assertTrue(room.canJoin("eve", "token-eve-123456", "203.0.113.10", invite, null));

            // Non-mod cannot unban; owner/unmuted mod can unban
            assertFalse(room.unban("eve", "carol"));
            assertTrue(room.unban("alice", "CAROL"));
            assertTrue(room.bannedUsers().isEmpty());
            assertFalse(room.isBanned("carol", "token-carol-1234", "198.51.100.3"));
            assertTrue(room.canJoin("carol", "token-carol-1234", "198.51.100.3", invite, null));

            // Re-ban and verify endRoom wipes bans cleanly
            room.registry().claim("carol", "token-carol-1234", carolConn);
            room.recordClientIp("carol", "198.51.100.3");
            assertTrue(room.ban("alice", "carol", carolConn));
            assertEquals(List.of("carol"), room.bannedUsers());
            room.endRoom(false);
            assertTrue(room.bannedUsers().isEmpty());
            assertFalse(room.isBanned("carol", "token-carol-1234", "198.51.100.3"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void slowModeAndReadOnlyLockEnforceCooldownsPermissionsAndPrivacyRedaction() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("control-room", scheduler, null);
            ChatConnection conn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", conn);
            room.registry().claim("bob", "token-bob-123456", conn);
            room.registry().claim("carol", "token-carol-1234", conn);
            assertTrue(room.open("alice", "1h"));
            assertTrue(room.promote("alice", "bob"));

            // Member and muted mod cannot change slow mode or lock
            assertFalse(room.setSlowMode("carol", 10));
            assertFalse(room.setLocked("carol", true));
            assertTrue(room.setMuted("alice", "bob", true));
            assertFalse(room.setSlowMode("bob", 10));
            assertFalse(room.setLocked("bob", true));
            assertTrue(room.setMuted("alice", "bob", false));

            // Invalid slow mode values rejected
            assertFalse(room.setSlowMode("alice", -1));
            assertFalse(room.setSlowMode("alice", Room.MAX_SLOW_MODE_SECONDS + 1));

            // Unmuted moderator can configure slow mode and lock
            assertTrue(room.setSlowMode("bob", 10));
            assertEquals(10, room.slowModeSeconds());
            assertTrue(room.setLocked("bob", true));
            assertTrue(room.isLocked());

            // Slow mode throttles members but exempts owner & moderators
            long now = 50_000L;
            assertEquals(0L, room.slowModeRetryAfterSeconds("carol", now));
            room.recordSlowModeSend("carol", now);
            assertEquals(8L, room.slowModeRetryAfterSeconds("carol", now + 2_000L));
            assertEquals(0L, room.slowModeRetryAfterSeconds("carol", now + 10_000L));
            assertEquals(0L, room.slowModeRetryAfterSeconds("alice", now + 2_000L));
            assertEquals(0L, room.slowModeRetryAfterSeconds("bob", now + 2_000L));

            // Read-only lock blocks members only
            assertTrue(room.isLockedFor("carol"));
            assertFalse(room.isLockedFor("alice"));
            assertFalse(room.isLockedFor("bob"));

            // Public status exposes settings; private room status redacts them while keeping roomFields intact
            Protocol.RoomStatus publicStatus = room.roomStatus();
            assertEquals(10, publicStatus.slowModeSeconds());
            assertEquals(Boolean.TRUE, publicStatus.locked());

            assertTrue(room.configurePrivacy("alice", true, "secretpass99"));
            assertNull(room.roomStatus().slowModeSeconds());
            assertNull(room.roomStatus().locked());
            assertEquals(10, room.roomFields().slowModeSeconds());
            assertEquals(Boolean.TRUE, room.roomFields().locked());

            // Turning off slow mode clears pending cooldown immediately
            assertTrue(room.setSlowMode("alice", 0));
            assertEquals(0, room.slowModeSeconds());
            assertEquals(0L, room.slowModeRetryAfterSeconds("carol", now + 2_000L));

            // Ending the room resets both settings
            room.endRoom(false);
            assertEquals(0, room.slowModeSeconds());
            assertFalse(room.isLocked());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void roomHistoryPollsSupportSingleChoiceSwitchingToggleLimitsAndPins() {
        // Parse helper handles quoted args and pipe shorthand, rejecting invalid counts/duplicates
        Protocol.PollData parsedQuotes = RoomHistory.parsePollInput("\"Launch day?\" \"Friday\" \"Monday\"");
        assertNotNull(parsedQuotes);
        assertEquals("Launch day?", parsedQuotes.question());
        assertEquals(2, parsedQuotes.options().size());
        assertEquals("Friday", parsedQuotes.options().get(0).text());
        assertEquals("Monday", parsedQuotes.options().get(1).text());

        Protocol.PollData parsedPipes = RoomHistory.parsePollInput("Where to eat? | Tacos | Sushi | Pizza");
        assertNotNull(parsedPipes);
        assertEquals("Where to eat?", parsedPipes.question());
        assertEquals(3, parsedPipes.options().size());

        assertNull(RoomHistory.parsePollInput("\"Only one\" \"Opt 1\""));
        assertNull(RoomHistory.normalizePoll("Q?", List.of("Same", "same")));
        assertNull(RoomHistory.normalizePoll("   ", List.of("A", "B")));
        assertNull(RoomHistory.normalizePoll("Q?", List.of("1", "2", "3", "4", "5", "6", "7")));

        RoomHistory history = new RoomHistory();
        Protocol.MessagePayload pollMsg = Protocol.MessagePayload.poll(
                "general", "poll-1", "alice", "owner", parsedQuotes, "2026-12-26T10:00:00Z");
        history.add(pollMsg);
        history.add(Protocol.MessagePayload.chat(
                "general", "chat-1", "bob", "member", "Not a poll", null, null, null));

        // Vote, switch option cleanly, and toggle off
        Protocol.MessagePayload afterAlice = history.vote("poll-1", "alice", 0);
        assertEquals(List.of("alice"), afterAlice.poll().options().get(0).votes());
        assertTrue(afterAlice.poll().options().get(1).votes().isEmpty());

        Protocol.MessagePayload afterBob = history.vote("poll-1", "bob", 0);
        assertEquals(List.of("alice", "bob"), afterBob.poll().options().get(0).votes());

        Protocol.MessagePayload bobSwitched = history.vote("poll-1", "bob", 1);
        assertEquals(List.of("alice"), bobSwitched.poll().options().get(0).votes());
        assertEquals(List.of("bob"), bobSwitched.poll().options().get(1).votes());

        Protocol.MessagePayload aliceToggledOff = history.vote("poll-1", "alice", 0);
        assertTrue(aliceToggledOff.poll().options().get(0).votes().isEmpty());

        // Rejects out-of-range options, non-polls, and post-creation edits
        assertNull(history.vote("poll-1", "alice", -1));
        assertNull(history.vote("poll-1", "alice", 2));
        assertNull(history.vote("chat-1", "alice", 0));
        assertNull(history.edit("poll-1", "alice", "Changed question?", null));

        // Pinning keeps poll snapshot synced on votes and deleting clears poll + unpins
        assertEquals(RoomHistory.PinStatus.PINNED, history.pin("poll-1"));
        history.vote("poll-1", "carol", 1);
        assertEquals(List.of("bob", "carol"), history.pins().get(0).poll().options().get(1).votes());

        Protocol.MessagePayload deleted = history.delete("poll-1", "alice");
        assertNotNull(deleted);
        assertNull(deleted.poll());
        assertTrue(history.pins().isEmpty());
    }

    @Test
    void roomAttachmentsEnforceCapsMagicBytesSanitizationEvictionAndRoomCloseWipe() {
        RoomAttachments store = new RoomAttachments(256, 3);

        // Filename traversal & control chars stripped cleanly
        assertEquals("secret.png", RoomAttachments.sanitizeFilename("../../etc/..\\secret\r\n.png", "file.bin"));
        assertEquals("upload.bin", RoomAttachments.sanitizeFilename("///", "upload.bin"));

        // Magic bytes identify genuine PNG vs SVG/HTML spoof attempts
        byte[] realPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        RoomAttachments.Classification pngClass = RoomAttachments.classify("image", "shot.png", "image/png", realPng, null);
        assertEquals("image", pngClass.kind());
        assertEquals("image/png", pngClass.mimeType());

        byte[] svgPayload = "<svg onload=alert(1)></svg>".getBytes(StandardCharsets.UTF_8);
        RoomAttachments.Classification svgClaim = RoomAttachments.classify("image", "evil.svg", "image/svg+xml", svgPayload, null);
        assertEquals("file", svgClaim.kind());
        assertEquals("application/octet-stream", svgClaim.mimeType());

        // Snippet classification tracks line count & bounded preview
        String longCode = "line 1\nline 2\n" + "x".repeat(400);
        byte[] snippetBytes = longCode.getBytes(StandardCharsets.UTF_8);
        RoomAttachments.Classification snipClass = RoomAttachments.classify("snippet", "app.log", "text/plain", snippetBytes, "log");
        assertEquals("snippet", snipClass.kind());
        assertEquals(3, snipClass.lineCount());
        assertTrue(snipClass.preview().length() <= RoomAttachments.MAX_PREVIEW_CHARS);

        // Room-budget eviction preserves pinned attachment and evicts oldest unpinned
        byte[] chunk80 = new byte[80];
        chunk80[0] = (byte) 0x89;
        chunk80[1] = 0x50;
        chunk80[2] = 0x4E;
        chunk80[3] = 0x47;
        chunk80[4] = 0x0D;
        chunk80[5] = 0x0A;
        chunk80[6] = 0x1A;
        chunk80[7] = 0x0A;
        RoomAttachments.Classification c80 = RoomAttachments.classify("image", "p1.png", "image/png", chunk80, null);
        assertNotNull(store.store("a1", c80, chunk80, "u1", "alice", null, null, id -> "a1".equals(id)));
        assertNotNull(store.store("a2", c80, chunk80, "u1", "alice", null, null, id -> "a1".equals(id)));
        assertNotNull(store.store("a3", c80, chunk80, "u1", "alice", null, null, id -> "a1".equals(id)));
        // Adding 4th exceeds 256-byte cap & 3-item cap: evicts unpinned a2, preserves pinned a1
        assertNotNull(store.store("a4", c80, chunk80, "u1", "alice", null, null, id -> "a1".equals(id)));
        assertNotNull(store.get("a1"));
        assertNull(store.get("a2"));
        assertNotNull(store.get("a3"));
        assertNotNull(store.get("a4"));

        // Room.endRoom (closeLocked) wipes all stored attachments immediately
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("files", scheduler, null);
            ChatConnection conn = payload -> {};
            room.registry().claim("alice", "token-alice-1234", conn);
            assertTrue(room.open("alice", "1h"));
            assertNotNull(room.attachments().store("att-1", c80, chunk80, "u1", "alice", null, null, id -> false));
            assertEquals(1, room.attachments().count());
            room.endRoom(false);
            assertEquals(0, room.attachments().count());
            assertEquals(0L, room.attachments().totalBytes());
            assertNull(room.attachments().get("att-1"));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void privateRoomSupportsOptionalE2eeAndPreservesEncryptedRepliesWithoutTruncation() throws Exception {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room publicAttempt = new Room("pub", scheduler, null);
            assertFalse(publicAttempt.openWithCredentials("alice", "1h", false, "", true, null));

            Room vault = new Room("vault", scheduler, null);
            ChatConnection conn = payload -> {};
            vault.registry().claim("alice", "token-alice-1234", conn);
            assertTrue(vault.openWithCredentials("alice", "1h", true, "secretpass99", true,
                    Room.hashNewPassword("secretpass99")));
            assertTrue(vault.isE2ee());
            assertEquals(Boolean.TRUE, vault.roomStatus().e2ee());
            assertEquals(Boolean.TRUE, vault.roomFields().e2ee());

            byte[] key = E2ee.deriveKeyFromPassword("vault", "secretpass99");
            String longPlaintext = "A".repeat(1700);
            String longCipher = E2ee.encrypt(key, "vault", "chat", "alice", "", longPlaintext);
            assertTrue(longCipher.length() > MessageGuard.MAX_TEXT);

            Protocol.MessagePayload encryptedMsg = Protocol.MessagePayload.chat(
                    "vault", "enc-1", "alice", "owner", longCipher, "2026-12-28T10:00:00Z", null, null);
            assertTrue(vault.remember(encryptedMsg));

            Protocol.ReplySnapshot quote = vault.history().replySnapshot("enc-1", "alice");
            assertNotNull(quote);
            assertEquals(longCipher, quote.text());
            assertEquals(longPlaintext, E2ee.decryptReply(key, "vault", "chat", "bob", "", "alice", quote.text()));

            // Plaintext over MAX_TEXT is still rejected by RoomHistory
            Protocol.MessagePayload overPlain = Protocol.MessagePayload.chat(
                    "vault", "plain-over", "alice", "owner", "p".repeat(MessageGuard.MAX_TEXT + 1),
                    "2026-12-28T10:01:00Z", null, null);
            vault.remember(overPlain);
            assertNull(vault.history().messageForUser("plain-over", "alice"));

            // Turning room public clears E2EE
            assertTrue(vault.configurePrivacy("alice", false, null));
            assertFalse(vault.isE2ee());
        } finally {
            scheduler.shutdownNow();
        }
    }
}
