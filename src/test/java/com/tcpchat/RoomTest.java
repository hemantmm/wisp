package com.tcpchat;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class RoomTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running Room & RoomManager verification tests...");
        testNormalizeAndValidation();
        testRoomOpenAndLifetime();
        testRoomHistoryIsolation();
        testRoomModeration();
        testPrivateRoomAccess();
        testLastPersonLeavesClosesRoom();
        testMultiRoomManager();
        testLinkPreviewsAsyncAndCache();
        testHistoryAttachPreview();
        testKickPreservesMuteAndRevokesAccess();
        testLeaveReleasesUsernameAndTransfersOwner();
        testBatchedSeenReceipts();
        System.out.println("All verification tests passed successfully!");
    }

    private static void testNormalizeAndValidation() {
        check("general".equals(Room.normalize(null)), "null should normalize to general");
        check("general".equals(Room.normalize("")), "empty should normalize to general");
        check("general".equals(Room.normalize("   ")), "spaces should normalize to general");
        check("general".equals(Room.normalize("#")), "# should normalize to general");
        check("engineering".equals(Room.normalize("#engineering")), "#engineering should normalize to engineering");
        check("engineering".equals(Room.normalize("engineering")), "engineering should normalize to engineering");
        check("team-alpha_1".equals(Room.normalize("#team-alpha_1")), "valid slug should normalize");
        check(Room.normalize("invalid with spaces") == null, "spaces in name should be invalid");
        check(Room.normalize("name$#special!") == null, "special chars should be invalid");
        check(Room.normalize("a".repeat(35)) == null, "names > 30 chars should be invalid");
        System.out.println("✓ Room.normalize and validation checks passed");
    }

    private static void testRoomOpenAndLifetime() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("test", scheduler, null);
            check(!room.isOpen(), "Room should initially be closed");

            check(room.open("alice", "1h"), "Room open with 1h should succeed");
            check(room.isOpen(), "Room should be open");
            check("1h".equals(room.roomFields().get("lifetime")), "Lifetime should be 1h");
            check("alice".equals(room.roomFields().get("creator")), "Creator should be alice");
            check(room.roomFields().get("expiresAt") != null, "ExpiresAt should be set");

            // Subsequent open should preserve initial lifetime
            check(room.open("bob", "24h"), "Second open should return true without changing lifetime");
            check("1h".equals(room.roomFields().get("lifetime")), "Lifetime must remain 1h");
            System.out.println("✓ Room open and lifetime checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testRoomHistoryIsolation() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("standup", scheduler, null);
            Map<String, Object> msg = Map.of("id", "msg-1", "from", "alice", "text", "Morning team!");

            check(!room.remember(msg), "Unopened room cannot remember messages");
            room.open("alice", "last");
            check(room.remember(msg), "Open room remembers messages");

            List<Map<String, Object>> history = room.history().forUser("alice");
            check(history.size() == 1, "Alice should see 1 message");
            check("Morning team!".equals(history.get(0).get("text")), "Message text matches");
            System.out.println("✓ Room history checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testRoomModeration() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room room = new Room("moderated", scheduler, null);
            ChatConnection connection = payload -> {};
            room.registry().claim("owner", "token-owner-123", connection);
            room.registry().claim("mod", "token-mod-12345", connection);
            room.registry().claim("othermod", "token-other-123", connection);
            room.registry().claim("member", "token-member-123", connection);
            room.open("owner", "1h");

            check("owner".equals(room.roleOf("owner")), "Room creator should be owner");
            check(!room.promote("member", "mod"), "Members cannot promote moderators");
            check(!room.canModerateUser("member", "mod"), "Members cannot moderate other users");
            check(room.promote("owner", "mod"), "Owner should promote a known room user");
            check(room.promote("owner", "othermod"), "Owner can promote a second moderator");
            check("moderator".equals(room.roleOf("mod")), "Promoted user should have moderator role");
            check(room.canModerateUser("mod", "member"), "Moderators can act on members");
            check(!room.canModerateUser("mod", "othermod"), "Moderators cannot act on moderators");
            check(!room.canModerateUser("mod", "owner"), "Moderators cannot act on the owner");
            check(!room.canModerateUser("mod", "mod"), "Moderators cannot act on themselves");

            check(room.setMuted("mod", "member", true), "Moderator can mute a member");
            check(room.isMuted("member"), "Muted state should be recorded");
            check(!room.setMuted("mod", "othermod", true), "Moderator cannot mute another moderator");
            check(room.setMuted("owner", "mod", true), "Owner can mute a moderator");
            check(room.setMuted("owner", "member", false), "Owner can unmute a member");
            check(!room.isMuted("member"), "Unmuted state should be cleared");
            check(room.demote("owner", "mod"), "Owner can demote a moderator");
            check("member".equals(room.roleOf("mod")), "Demoted user should return to member role");

            room.remember(Map.of("id", "public-1", "type", "chat", "from", "member", "text", "Public"));
            room.remember(Map.of("id", "private-1", "type", "pm", "from", "member",
                    "to", "owner", "text", "Private"));
            check(room.history().deleteByModerator("public-1") != null, "Moderator deletion can target public messages");
            check(room.history().deleteByModerator("private-1") == null, "Moderator deletion cannot target private messages");
            room.endRoom(false);
            check(!room.isMuted("mod"), "Room end clears mute state");
            check("member".equals(room.roleOf("othermod")), "Room end clears moderator roles");
            System.out.println("✓ Room moderation checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testPrivateRoomAccess() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            Room invalidPasswordRoom = new Room("invalid-password", scheduler, null);
            check(!invalidPasswordRoom.open("owner", "1h", true, "short"),
                    "Private room creation must reject short passwords");
            check(!invalidPasswordRoom.isOpen(), "Invalid private-room password must not open the room");

            Room room = new Room("private-room", scheduler, null);
            ChatConnection ownerConnection = payload -> {};
            ChatConnection memberConnection = payload -> {};
            room.registry().claim("owner", "token-owner-123", ownerConnection);
            room.registry().claim("member", "token-member-123", memberConnection);
            check(room.open("owner", "1h"), "Public room should open");
            check(room.configurePrivacy("owner", true, "correct horse battery"), "Owner can make room private");
            check(room.isPrivate(), "Room should report private");
            check(room.hasPassword(), "Room password should be configured");
            check(!room.roomFields().containsKey("password"), "Room status must not expose the password");

            check(room.canJoin("member", "token-member-123", null, null),
                    "Users present when privacy is enabled should keep access");
            check(!room.canJoin("stranger", "token-stranger-123", null, null),
                    "Room names alone must not grant access");
            check(!room.canJoin("stranger", "token-stranger-123", null, "wrong password"),
                    "Wrong password must be rejected");
            check(room.canJoin("stranger", "token-stranger-123", null, "correct horse battery"),
                    "Correct password should grant access");
            room.registry().claim("stranger", "token-stranger-123", memberConnection);
            room.authorize("stranger");
            check(room.canJoin("stranger", "token-stranger-123", null, null),
                    "Authorized users can reconnect without credentials using their device token");
            check(!room.canJoin("stranger", "token-stranger-123", null, "wrong password"),
                    "Authorized users supplying a wrong password must be rejected");
            check(!room.canJoin("stranger", "different-token-123", null, null),
                    "Authorized username with a different device token must not bypass access");

            String invite = room.createInvite("owner");
            check(invite != null && invite.length() >= 40, "Owner should be able to create a strong invite");
            check(room.canJoin("invitee", "token-invitee-123", invite, null),
                    "Active invite grants access");
            check(!room.canJoin("invitee", "token-invitee-123", invite, "wrong password"),
                    "Active invite must not bypass an explicit wrong password");
            check(!room.revokeInvite("member", invite), "Non-owner cannot revoke invites");
            check(room.revokeInvite("owner", invite), "Owner can revoke invite");
            check(!room.canJoin("newinvitee", "token-newinvitee-123", invite, null),
                    "Revoked invite must no longer grant access");
            check(room.invitesFor("member").isEmpty(), "Non-owner cannot list invites");

            check(!room.configurePrivacy("owner", true, "short"), "Short passwords must be rejected");
            check(room.hasPassword(), "Rejected password update must not alter room state");
            check(!room.configurePrivacy("member", false, null), "Only owner can change room privacy");
            check(room.configurePrivacy("owner", false, null), "Owner can make room public");
            check(!room.isPrivate() && !room.hasPassword(), "Making room public clears its password");
            room.endRoom(false);
            check(room.invitesFor("owner").isEmpty(), "Ending room clears invite tokens");

            Room inviteOnly = new Room("invite-only", scheduler, null);
            inviteOnly.registry().claim("owner", "token-owner-456", ownerConnection);
            check(inviteOnly.open("owner", "1h", true, ""), "Private invite-only room should open");
            String onlyInvite = inviteOnly.createInvite("owner");
            check(!inviteOnly.canJoin("stranger", "token-stranger-456", null, null),
                    "Invite-only room rejects joins without an invite");
            check(inviteOnly.canJoin("stranger", "token-stranger-456", onlyInvite, null),
                    "Invite-only room accepts active invite");

            RoomManager manager = new RoomManager(scheduler);
            Room listed = manager.getOrCreate("listed");
            Room hidden = manager.getOrCreate("hidden");
            listed.open("listed-owner", "1h");
            hidden.open("hidden-owner", "1h");
            hidden.configurePrivacy("hidden-owner", true, "");
            check(manager.listActiveRooms().size() == 1
                            && "listed".equals(manager.listActiveRooms().get(0).get("room")),
                    "Private rooms should not appear in public room listings");
            System.out.println("✓ Private room access checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testLastPersonLeavesClosesRoom() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            AtomicBoolean closed = new AtomicBoolean(false);
            Room room = new Room("ephemeral", scheduler, r -> closed.set(true));
            room.open("alice", "last");

            List<Map<String, Object>> received = new ArrayList<>();
            ChatConnection conn = received::add;

            ClientRegistry.Claim claim = room.registry().claim("alice", "token-12345", conn);
            check(claim == ClientRegistry.Claim.NEW, "Alice claim should be NEW");
            check(room.registry().usernames().size() == 1, "User list should have 1 user");

            // Alice departs
            room.departIfStill("alice", conn);
            check(!room.isOpen(), "Room with 'last' lifetime must close when empty");
            check(closed.get(), "Closure callback must have fired");
            check(room.registry().usernames().isEmpty(), "User list should be empty");
            System.out.println("✓ Last person leaves closure checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testMultiRoomManager() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            RoomManager manager = new RoomManager(scheduler);
            Room general = manager.getOrCreate("general");
            Room engineering = manager.getOrCreate("engineering");

            check(general != null && engineering != null, "Rooms should be created");
            check(general != engineering, "Rooms must be distinct instances");

            general.open("alice", "1h");
            engineering.open("bob", "24h");

            ChatConnection conn = payload -> {};
            general.registry().claim("alice", "token-00000001", conn);
            engineering.registry().claim("alice", "token-00000001", conn);
            engineering.registry().claim("bob", "token-00000002", conn);

            check(general.registry().usernames().size() == 1, "General should have 1 user");
            check(engineering.registry().usernames().size() == 2, "Engineering should have 2 users");

            List<Map<String, Object>> active = manager.listActiveRooms();
            check(active.size() == 2, "There should be 2 active rooms");
            check("engineering".equals(active.get(0).get("room")), "Engineering should be listed");
            check("general".equals(active.get(1).get("room")), "General should be listed");

            // Closing engineering shouldn't touch general
            engineering.endRoom(false);
            check(manager.get("engineering") == null, "Engineering should be unmapped after end");
            check(manager.get("general") != null, "General should still be active");
            check(manager.listActiveRooms().size() == 1, "Only 1 active room remains");
            System.out.println("✓ Multi-room manager isolation checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testLinkPreviewsAsyncAndCache() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        LinkPreviews previews = new LinkPreviews(uri -> {
            int n = calls.incrementAndGet();
            if ("https://example.com/slow".equals(uri.toString())) {
                started.countDown();
                release.await(3, TimeUnit.SECONDS);
                return Map.of("url", uri.toString(), "title", "Slow Example", "site", "example.com");
            }
            if ("https://example.com/empty".equals(uri.toString())) {
                return null;
            }
            return Map.of("url", uri.toString(), "title", "Call " + n);
        });

        check(previews.cachedForText("check https://example.com/slow.") == null,
                "Uncached URL should return null immediately");

        CompletableFuture<Map<String, Object>> f1 = previews.forTextAsync("look https://example.com/slow.");
        CompletableFuture<Map<String, Object>> f2 = previews.forTextAsync("again https://example.com/slow)");
        check(started.await(2, TimeUnit.SECONDS), "Async fetch should run in background");
        check(calls.get() == 1, "Concurrent requests for same URL should deduplicate in-flight");
        release.countDown();

        Map<String, Object> r1 = f1.get(2, TimeUnit.SECONDS);
        Map<String, Object> r2 = f2.get(2, TimeUnit.SECONDS);
        check(r1 != null && "Slow Example".equals(r1.get("title")), "First future should receive preview");
        check(r2 != null && "Slow Example".equals(r2.get("title")), "Second future should share result");
        check(r1 != r2, "Each caller should receive an isolated preview copy");

        Map<String, Object> cached = previews.cachedForText("https://example.com/slow");
        check(cached != null && "Slow Example".equals(cached.get("title")), "Subsequent lookup should hit cache");
        check(previews.forTextAsync("https://example.com/slow").get(1, TimeUnit.SECONDS) != null,
                "Cached async lookup should succeed");
        check(calls.get() == 1, "Cache hit should not invoke fetcher again");

        check(previews.forTextAsync("https://example.com/empty").get(2, TimeUnit.SECONDS) == null,
                "Null preview should resolve cleanly");
        check(previews.forTextAsync("https://example.com/empty").get(2, TimeUnit.SECONDS) == null,
                "Negative cache should resolve cleanly");
        check(calls.get() == 2, "Negative cache should prevent repeated fetches");

        check(!LinkPreviews.isPublicHttp(URI.create("http://127.0.0.1/test")), "Loopback must be blocked");
        check(!LinkPreviews.isPublicHttp(URI.create("http://100.64.0.1/test")), "CGNAT must be blocked");
        check(!LinkPreviews.isPublicHttp(URI.create("http://[fc00::1]/test")), "IPv6 ULA must be blocked");
        check(!LinkPreviews.isPublicHttp(URI.create("http://localhost:8080/")), "Localhost must be blocked");
        System.out.println("✓ LinkPreviews async and caching checks passed");
    }

    private static void testHistoryAttachPreview() {
        RoomHistory history = new RoomHistory();
        history.add(Map.of("id", "m1", "type", "chat", "from", "alice", "text", "see https://example.com/a"));
        history.add(Map.of("id", "m2", "type", "chat", "from", "alice", "text", "see https://example.com/b"));

        check(history.attachPreview("m1", "stale text", Map.of("url", "https://example.com/a")) == null,
                "Stale preview must not attach after message text changed");
        Map<String, Object> attached = history.attachPreview("m1", "see https://example.com/a",
                Map.of("url", "https://example.com/a", "title", "Example A"));
        check(attached != null && attached.get("preview") != null,
                "Matching text should attach preview");

        history.delete("m2", "alice");
        check(history.attachPreview("m2", "see https://example.com/b", Map.of("url", "https://example.com/b")) == null,
                "Deleted message must not receive delayed preview");
        System.out.println("✓ RoomHistory preview attachment checks passed");
    }

    private static void testKickPreservesMuteAndRevokesAccess() {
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
            check(room.isMuted("member"), "Member should be muted before kick");

            check(room.onKicked("member", memberConn), "Kick should succeed");
            check(room.isMuted("member"), "Kicking a muted user must preserve mute");
            check(!room.registry().isKnown("member"), "Kicked user's username slot should be released");
            check(!room.canJoin("member", "token-member-1234", null, null),
                    "Kicked user must not retain private-room token bypass");
            check(room.registry().claim("member", "token-newdev-1234", memberConn) == ClientRegistry.Claim.NEW,
                    "Kicked user (or new device) should be able to rejoin");
            check(room.isMuted("member"), "Rejoined user with same name remains muted");
            System.out.println("✓ Kick preserves mute and revokes access checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testLeaveReleasesUsernameAndTransfersOwner() {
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
            check("owner".equals(room.roleOf("bob")), "Online moderator should become owner when owner leaves");
            check("member".equals(room.roleOf("alice")), "Departed owner must not retain owner role");
            check(!room.canJoin("alice", "token-alice-1234", null, null),
                    "Explicit leave from private room should revoke device-token reauth");
            check(room.registry().claim("alice", "token-other-1234", otherConn) == ClientRegistry.Claim.NEW,
                    "Username should be unlocked immediately after Leave");
            check("member".equals(room.roleOf("alice")), "New user taking old owner's name must only be member");
            System.out.println("✓ Leave releases username and transfers owner checks passed");
        } finally {
            scheduler.shutdownNow();
        }
    }

    private static void testBatchedSeenReceipts() {
        RoomHistory history = new RoomHistory();
        history.add(Map.of("id", "c1", "type", "chat", "from", "alice", "text", "hi"));
        history.add(Map.of("id", "c2", "type", "chat", "from", "bob", "text", "self"));
        history.add(Map.of("id", "p1", "type", "pm", "from", "alice", "to", "bob", "text", "psst"));
        history.add(Map.of("id", "p2", "type", "pm", "from", "alice", "to", "carol", "text", "secret"));

        RoomHistory.SeenBatch batch = history.markSeen(List.of("c1", "c2", "p1", "p2", "c1"), "bob");
        check(batch.publicIds().size() == 1 && "c1".equals(batch.publicIds().get(0)),
                "Batch should include unseen public messages not authored by viewer");
        check(batch.pmIdsByPeer().size() == 1 && List.of("p1").equals(batch.pmIdsByPeer().get("alice")),
                "Batch should route only visible PM receipts to the sender");

        RoomHistory.SeenBatch second = history.markSeen(List.of("c1", "p1"), "bob");
        check(second.publicIds().isEmpty() && second.pmIdsByPeer().isEmpty(),
                "Duplicate seen calls should produce empty batch");
        System.out.println("✓ Batched seen receipts checks passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Test failed: " + message);
        }
    }
}
