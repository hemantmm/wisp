package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebChatServerIntegrationTest {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WebChatServer server;
    private HttpClient http;
    private URI wsUri;
    private URI baseUri;

    @BeforeEach
    void setUp() {
        server = new WebChatServer();
        server.start(0);
        int port = server.port();
        wsUri = URI.create("ws://localhost:" + port + "/ws");
        baseUri = URI.create("http://localhost:" + port);
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void chatPrivateMessagesAndBatchedSeen() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient()) {

            alice.send(Map.of(
                    "type", "join",
                    "room", "general",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            Map<String, Object> aliceWelcome = alice.awaitType("welcome");
            assertEquals("general", aliceWelcome.get("room"));
            assertEquals("owner", aliceWelcome.get("role"));

            alice.send(Map.of("type", "chat", "text", "Hello world"));
            Map<String, Object> msg1 = alice.awaitType("chat");
            String msg1Id = String.valueOf(msg1.get("id"));

            alice.send(Map.of("type", "chat", "text", "Second message"));
            Map<String, Object> msg2 = alice.awaitType("chat");
            String msg2Id = String.valueOf(msg2.get("id"));

            // Bob joins and marks both historical messages seen in one batch
            bob.send(Map.of(
                    "type", "join",
                    "room", "general",
                    "username", "bob",
                    "token", "token-bob-123456"
            ));
            Map<String, Object> bobWelcome = bob.awaitType("welcome");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> history = (List<Map<String, Object>>) bobWelcome.get("history");
            assertEquals(2, history.size());

            bob.send(Map.of("type", "seen", "ids", List.of(msg1Id, msg2Id)));
            Map<String, Object> seenEvent = alice.awaitType("seen");
            assertEquals("bob", seenEvent.get("user"));
            assertEquals(List.of(msg1Id, msg2Id), seenEvent.get("ids"));
            // Should NOT send update storms for seen receipts
            assertFalse(alice.hasPendingType("update"));

            // PM and PM seen only go to participants
            try (TestClient carol = connectClient()) {
                carol.send(Map.of(
                        "type", "join",
                        "room", "general",
                        "username", "carol",
                        "token", "token-carol-1234"
                ));
                carol.awaitType("welcome");

                alice.send(Map.of("type", "pm", "to", "bob", "text", "Secret note"));
                Map<String, Object> pm = bob.awaitType("pm");
                String pmId = String.valueOf(pm.get("id"));
                assertEquals("Secret note", pm.get("text"));

                bob.send(Map.of("type", "seen", "ids", List.of(pmId)));
                Map<String, Object> pmSeen = alice.awaitType("seen");
                assertEquals(List.of(pmId), pmSeen.get("ids"));
                assertFalse(carol.hasPendingType("pm"));
                assertFalse(carol.hasPendingType("seen"));
            }
        }
    }

    @Test
    void failedRoomSwitchPreservesOriginalSessionAndLeaveUnlocksUsername() throws Exception {
        try (TestClient owner = connectClient();
             TestClient alice = connectClient();
             TestClient newcomer = connectClient()) {

            owner.send(Map.of(
                    "type", "join",
                    "room", "vault",
                    "username", "owner",
                    "token", "token-owner-1234",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "password", "supersecret99"
            ));
            owner.awaitType("welcome");

            alice.send(Map.of(
                    "type", "join",
                    "room", "lobby",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            alice.awaitType("welcome");

            // Attempt switch to #vault with wrong password -> rejected, stays in #lobby
            alice.send(Map.of(
                    "type", "join",
                    "room", "vault",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "password", "wrongpass"
            ));
            Map<String, Object> err = alice.awaitType("error");
            assertTrue(String.valueOf(err.get("text")).contains("private"));

            alice.send(Map.of("type", "chat", "text", "Still in lobby"));
            Map<String, Object> lobbyChat = alice.awaitType("chat");
            assertEquals("lobby", lobbyChat.get("room"));
            assertEquals("Still in lobby", lobbyChat.get("text"));

            // Attempt switch to #vault using a username taken by another device -> rejected, stays in #lobby
            alice.send(Map.of(
                    "type", "join",
                    "room", "vault",
                    "username", "owner",
                    "token", "token-alice-1234",
                    "password", "supersecret99"
            ));
            Map<String, Object> takenErr = alice.awaitType("error");
            assertTrue(String.valueOf(takenErr.get("text")).contains("another device"));

            alice.send(Map.of("type", "chat", "text", "Still here after taken error"));
            Map<String, Object> lobbyChatAfterTaken = alice.awaitType("chat");
            assertEquals("lobby", lobbyChatAfterTaken.get("room"));
            assertEquals("Still here after taken error", lobbyChatAfterTaken.get("text"));

            // Joining #vault keeps #alice active in #lobby simultaneously (preserving #lobby presence)
            alice.send(Map.of(
                    "type", "join",
                    "room", "vault",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "password", "supersecret99"
            ));
            Map<String, Object> vaultWelcome = alice.awaitType("welcome");
            assertEquals("vault", vaultWelcome.get("room"));

            newcomer.send(Map.of(
                    "type", "join",
                    "room", "lobby",
                    "username", "alice",
                    "token", "token-other-9999"
            ));
            Map<String, Object> stillTaken = newcomer.awaitType("error");
            assertTrue(String.valueOf(stillTaken.get("text")).contains("another device"));

            // Explicitly leaving #lobby unlocks username there while keeping #vault active
            alice.send(Map.of("type", "leave", "room", "lobby"));
            Map<String, Object> leftLobby = alice.awaitType("left");
            assertEquals("lobby", leftLobby.get("room"));

            newcomer.send(Map.of(
                    "type", "join",
                    "room", "lobby",
                    "username", "alice",
                    "token", "token-other-9999"
            ));
            Map<String, Object> newcomerWelcome = newcomer.awaitType("welcome");
            assertEquals("lobby", newcomerWelcome.get("room"));
            assertEquals("alice", newcomerWelcome.get("username"));

            // Explicit leave without a room leaves remaining #vault and unlocks username in #vault too
            alice.send(Map.of("type", "leave"));
            Map<String, Object> leftNotice = owner.await(m ->
                    "system".equals(m.get("type")) && String.valueOf(m.get("text")).contains("alice left"));
            assertNotNull(leftNotice);

            newcomer.send(Map.of(
                    "type", "join",
                    "room", "vault",
                    "username", "alice",
                    "token", "token-other-9999",
                    "password", "supersecret99"
            ));
            assertEquals("vault", newcomer.awaitType("welcome").get("room"));
        }
    }

    @Test
    void simultaneousMultiRoomMembershipPreservesOwnerRoleRoutesMentionsAndIsolatesLeave() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient()) {
            alice.send(Map.of("type", "join", "room", "ops", "username", "alice", "token", "token-alice-multi"));
            Map<String, Object> opsWelcome = alice.awaitType("welcome");
            assertEquals("ops", opsWelcome.get("room"));
            assertEquals("owner", opsWelcome.get("role"));

            bob.send(Map.of("type", "join", "room", "ops", "username", "bob", "token", "token-bob-multi"));
            bob.awaitType("welcome");

            // Joining #chill keeps alice's membership and owner role in #ops
            alice.send(Map.of("type", "join", "room", "chill", "username", "alice", "token", "token-alice-multi"));
            assertEquals("chill", alice.awaitType("welcome").get("room"));

            // While alice is focused on #chill, @mention and whisper from #ops arrive with room="ops"
            bob.send(Map.of("type", "chat", "text", "@alice ping in ops"));
            Map<String, Object> bgMention = alice.await(m ->
                    "chat".equals(m.get("type")) && "ops".equals(m.get("room")));
            assertEquals("bob", bgMention.get("from"));

            bob.send(Map.of("type", "pm", "to", "alice", "text", "ops whisper"));
            Map<String, Object> bgWhisper = alice.await(m ->
                    "pm".equals(m.get("type")) && "ops".equals(m.get("room")));
            assertEquals("ops whisper", bgWhisper.get("text"));

            // Focus back to #ops preserves owner role and routes subsequent chat to #ops
            alice.send(Map.of("type", "focus", "room", "ops"));
            Map<String, Object> refocusedOps = alice.awaitType("welcome");
            assertEquals("ops", refocusedOps.get("room"));
            assertEquals("owner", refocusedOps.get("role"));

            // Per-room leave removes #chill while keeping #ops open
            alice.send(Map.of("type", "leave", "room", "chill"));
            Map<String, Object> leftChill = alice.awaitType("left");
            assertEquals("chill", leftChill.get("room"));

            alice.send(Map.of("type", "chat", "text", "still in ops"));
            Map<String, Object> opsEcho = bob.await(m ->
                    "chat".equals(m.get("type")) && "still in ops".equals(m.get("text")));
            assertEquals("ops", opsEcho.get("room"));
        }
    }

    @Test
    void kickPreservesMuteOverWebSocket() throws Exception {
        try (TestClient owner = connectClient();
             TestClient troublemaker = connectClient()) {

            owner.send(Map.of(
                    "type", "join",
                    "room", "modroom",
                    "username", "owner",
                    "token", "token-owner-1234",
                    "lifetime", "1h"
            ));
            owner.awaitType("welcome");

            troublemaker.send(Map.of(
                    "type", "join",
                    "room", "modroom",
                    "username", "troll",
                    "token", "token-troll-1234"
            ));
            troublemaker.awaitType("welcome");

            owner.send(Map.of("type", "mute", "to", "troll"));
            owner.await(m -> "system".equals(m.get("type")) && String.valueOf(m.get("text")).contains("muted"));

            owner.send(Map.of("type", "kick", "to", "troll"));
            Map<String, Object> kicked = troublemaker.awaitType("kicked");
            assertEquals("modroom", kicked.get("room"));

            // Rejoin as same username: should still be muted
            troublemaker.send(Map.of(
                    "type", "join",
                    "room", "modroom",
                    "username", "troll",
                    "token", "token-troll-1234"
            ));
            troublemaker.awaitType("welcome");
            troublemaker.send(Map.of("type", "chat", "text", "Can I talk?"));
            Map<String, Object> muteErr = troublemaker.awaitType("error");
            assertEquals("You are muted in this room.", muteErr.get("text"));

            // Disconnecting abruptly starts 8s grace window; kick must still succeed immediately
            troublemaker.close();
            owner.send(Map.of("type", "kick", "to", "troll"));
            Map<String, Object> kickedNotice = owner.await(m ->
                    "system".equals(m.get("type")) && String.valueOf(m.get("text")).contains("troll was removed"));
            assertNotNull(kickedNotice);
        }
    }

    @Test
    void passwordBruteForceTriggersBackoffOverWebSocket() throws Exception {
        try (TestClient owner = connectClient();
             TestClient attacker = connectClient()) {

            owner.send(Map.of(
                    "type", "join",
                    "room", "lockedroom",
                    "username", "owner",
                    "token", "token-owner-1234",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "password", "correcthorse123"
            ));
            owner.awaitType("welcome");

            for (int attempt = 1; attempt <= 2; attempt++) {
                attacker.send(Map.of(
                        "type", "join",
                        "room", "lockedroom",
                        "username", "guest",
                        "token", "token-guest-1234",
                        "password", "wrongpass-" + attempt
                ));
                Map<String, Object> err = attacker.awaitType("error");
                assertTrue(String.valueOf(err.get("text")).contains("This room is private"));
            }

            // 3rd failed attempt triggers backoff lock
            attacker.send(Map.of(
                    "type", "join",
                    "room", "lockedroom",
                    "username", "guest",
                    "token", "token-guest-1234",
                    "password", "wrongpass-3"
            ));
            Map<String, Object> lockedErr = attacker.awaitType("error");
            assertTrue(String.valueOf(lockedErr.get("text")).contains("Too many failed attempts"));

            // Even the right password is blocked during active backoff
            attacker.send(Map.of(
                    "type", "join",
                    "room", "lockedroom",
                    "username", "guest",
                    "token", "token-guest-1234",
                    "password", "correcthorse123"
            ));
            Map<String, Object> blockedErr = attacker.awaitType("error");
            assertTrue(String.valueOf(blockedErr.get("text")).contains("Too many failed attempts"));
        }
    }

    @Test
    void httpRoomEndpointsHidePrivateRooms() throws Exception {
        try (TestClient pub = connectClient();
             TestClient priv = connectClient()) {

            pub.send(Map.of(
                    "type", "join",
                    "room", "public-hub",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            pub.awaitType("welcome");

            priv.send(Map.of(
                    "type", "join",
                    "room", "hidden-hub",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "password", "secretpass99"
            ));
            priv.awaitType("welcome");

            pub.send(Map.of("type", "chat", "text", "Hello public hub"));
            pub.awaitType("chat");

            HttpResponse<String> roomsResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/rooms")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, roomsResp.statusCode());
            assertTrue(roomsResp.body().contains("public-hub"));
            assertTrue(roomsResp.body().contains("\"messageSeq\":1"));
            assertFalse(roomsResp.body().contains("hidden-hub"));

            HttpResponse<String> privateStatusResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/room?name=hidden-hub")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, privateStatusResp.statusCode());
            Map<String, Object> privateStatus = MAPPER.readValue(privateStatusResp.body(), MAP_TYPE);
            assertEquals("hidden-hub", privateStatus.get("room"));
            assertEquals(true, privateStatus.get("open"));
            assertEquals(true, privateStatus.get("private"));
            assertEquals(true, privateStatus.get("hasPassword"));
            assertFalse(privateStatus.containsKey("creator"));
            assertFalse(privateStatus.containsKey("lifetime"));
            assertFalse(privateStatus.containsKey("expiresAt"));
            assertFalse(privateStatus.containsKey("messageSeq"));

            HttpResponse<String> invalidRoomResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/room?name=bad%20room")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(400, invalidRoomResp.statusCode());
        }
    }

    @Test
    void ownerCanEndRoomNowAndNonOwnersAreRejected() throws Exception {
        try (TestClient owner = connectClient();
             TestClient guest = connectClient()) {

            owner.send(Map.of(
                    "type", "join",
                    "room", "temp-hub",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "24h"
            ));
            owner.awaitType("welcome");

            guest.send(Map.of(
                    "type", "join",
                    "room", "temp-hub",
                    "username", "bob",
                    "token", "token-bob-123456"
            ));
            guest.awaitType("welcome");

            guest.send(Map.of("type", "end-room"));
            Map<String, Object> err = guest.awaitType("error");
            assertEquals("Only the room owner can end this room.", err.get("text"));

            owner.send(Map.of("type", "end-room"));
            Map<String, Object> ownerEnded = owner.awaitType("ended");
            Map<String, Object> guestEnded = guest.awaitType("ended");
            assertTrue(String.valueOf(ownerEnded.get("text")).contains("alice"));
            assertEquals(ownerEnded.get("text"), guestEnded.get("text"));

            HttpResponse<String> statusResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/room?name=temp-hub")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, statusResp.statusCode());
            assertTrue(statusResp.body().contains("\"open\":false"));

            // Session was cleared so chat requires rejoining, and the same socket can join a new room
            guest.send(Map.of("type", "chat", "text", "Still there?"));
            Map<String, Object> joinFirstErr = guest.awaitType("error");
            assertEquals("Join with a username first.", joinFirstErr.get("text"));

            guest.send(Map.of(
                    "type", "join",
                    "room", "next-hub",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "lifetime", "1h"
            ));
            assertEquals("next-hub", guest.awaitType("welcome").get("room"));
        }
    }

    @Test
    void secondTabReplacesFirstTabWithReplacedEventAndCloseNotice() throws Exception {
        try (TestClient tab1 = connectClient();
             TestClient tab2 = connectClient()) {

            tab1.send(Map.of(
                    "type", "join",
                    "room", "general",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            tab1.awaitType("welcome");

            tab2.send(Map.of(
                    "type", "join",
                    "room", "general",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            Map<String, Object> replaced = tab1.awaitType("replaced");
            assertEquals("general", replaced.get("room"));
            assertTrue(String.valueOf(replaced.get("text")).contains("another tab"));
            assertEquals("Moved to another tab", tab1.awaitCloseReason());

            Map<String, Object> welcome2 = tab2.awaitType("welcome");
            assertEquals(true, welcome2.get("reconnected"));

            tab2.send(Map.of("type", "chat", "text", "Active from tab 2"));
            Map<String, Object> chat = tab2.awaitType("chat");
            assertEquals("Active from tab 2", chat.get("text"));
        }
    }

    @Test
    void ownerTransferAndDepartureKeepTimedRoomManageable() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient();
             TestClient carol = connectClient()) {

            alice.send(Map.of(
                    "type", "join",
                    "room", "ops-24h",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "24h"
            ));
            alice.awaitType("welcome");

            bob.send(Map.of(
                    "type", "join",
                    "room", "ops-24h",
                    "username", "bob",
                    "token", "token-bob-123456"
            ));
            bob.awaitType("welcome");

            carol.send(Map.of(
                    "type", "join",
                    "room", "ops-24h",
                    "username", "carol",
                    "token", "token-carol-1234"
            ));
            carol.awaitType("welcome");

            // Non-owner cannot transfer ownership
            bob.send(Map.of("type", "transfer", "to", "carol"));
            Map<String, Object> err = bob.awaitType("error");
            assertEquals("Only the room owner can transfer ownership.", err.get("text"));

            // Owner transfers to carol; roles update live
            alice.send(Map.of("type", "transfer", "to", "carol"));
            Map<String, Object> transferred = carol.await(m ->
                    "users".equals(m.get("type"))
                    && m.get("roles") instanceof Map<?, ?> roles
                    && "owner".equals(roles.get("carol")));
            @SuppressWarnings("unchecked")
            Map<String, Object> rolesAfterTransfer = (Map<String, Object>) transferred.get("roles");
            assertEquals("member", rolesAfterTransfer.get("alice"));

            // Alice leaves; carol leaves with no moderators -> bob inherits ownership
            alice.send(Map.of("type", "leave"));
            bob.await(m -> "system".equals(m.get("type")) && String.valueOf(m.get("text")).contains("alice left"));
            carol.send(Map.of("type", "leave"));

            Map<String, Object> inherited = bob.await(m ->
                    "users".equals(m.get("type"))
                    && m.get("roles") instanceof Map<?, ?> roles
                    && "owner".equals(roles.get("bob")));
            assertNotNull(inherited);

            // New owner can immediately manage the room (e.g. end-room)
            bob.send(Map.of("type", "end-room"));
            Map<String, Object> ended = bob.awaitType("ended");
            assertTrue(String.valueOf(ended.get("text")).contains("bob"));
        }
    }

    @Test
    void cliClientListsPublicRoomsWithRoomsCommandAndCreatesPrivateRoomWithFlags() throws Exception {
        try (TestClient publicUser = connectClient()) {
            publicUser.send(Map.of(
                    "type", "join",
                    "room", "lobby",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "lifetime", "1h"
            ));
            publicUser.awaitType("welcome");

            ChatClient.CliOptions opts = ChatClient.parseArgs(new String[]{
                    "--user", "alice",
                    "--lifetime", "24h",
                    "--private",
                    "--password", "secretpass99",
                    "--no-color",
                    wsUri.toString() + "#secret-cli"
            });
            ChatClient cli = new ChatClient(opts, http, null);
            WebSocket ws = http.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .buildAsync(wsUri, cli)
                    .join();
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
                while (!cli.isJoined() && System.nanoTime() < deadline) {
                    Thread.sleep(20);
                }
                assertTrue(cli.isJoined());
                assertEquals("secret-cli", cli.currentRoom());
                assertEquals("owner", cli.role());

                PrintStream origOut = System.out;
                ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
                try {
                    System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));
                    assertFalse(cli.handleCommand("/rooms"));
                } finally {
                    System.setOut(origOut);
                }
                String out = outBuf.toString(StandardCharsets.UTF_8);
                assertTrue(out.contains("#lobby"));
                assertFalse(out.contains("#secret-cli"));
            } finally {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
            }
        }
    }

    @Test
    void trustedProxyIsolatesAuthBackoffPerForwardedClientIp() throws Exception {
        WebChatServer proxiedServer = new WebChatServer(
                new MessageGuard(),
                new LinkPreviews(),
                TrustedProxy.of("loopback", 1, null));
        proxiedServer.start(0);
        URI proxiedWsUri = URI.create("ws://localhost:" + proxiedServer.port() + "/ws");
        try (TestClient owner = connectClient(proxiedWsUri, Map.of("X-Forwarded-For", "198.51.100.1"));
             TestClient attacker = connectClient(proxiedWsUri, Map.of("X-Forwarded-For", "198.51.100.2"));
             TestClient legitimate = connectClient(proxiedWsUri, Map.of("X-Forwarded-For", "198.51.100.3"))) {

            owner.send(Map.of(
                    "type", "join",
                    "room", "proxied-vault",
                    "username", "owner",
                    "token", "token-owner-1234",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "password", "correcthorse123"
            ));
            owner.awaitType("welcome");

            for (int attempt = 1; attempt <= 3; attempt++) {
                attacker.send(Map.of(
                        "type", "join",
                        "room", "proxied-vault",
                        "username", "attacker",
                        "token", "token-attacker-1",
                        "password", "wrongpass-" + attempt
                ));
                attacker.awaitType("error");
            }
            attacker.send(Map.of(
                    "type", "join",
                    "room", "proxied-vault",
                    "username", "attacker",
                    "token", "token-attacker-1",
                    "password", "correcthorse123"
            ));
            Map<String, Object> lockedErr = attacker.awaitType("error");
            assertTrue(String.valueOf(lockedErr.get("text")).contains("Too many failed attempts"));

            // Different client behind the same loopback proxy is unaffected and can join
            legitimate.send(Map.of(
                    "type", "join",
                    "room", "proxied-vault",
                    "username", "legit",
                    "token", "token-legit-1234",
                    "password", "correcthorse123"
            ));
            Map<String, Object> legitWelcome = legitimate.awaitType("welcome");
            assertEquals("proxied-vault", legitWelcome.get("room"));
        } finally {
            proxiedServer.stop();
        }
    }

    @Test
    void publicChatSendsLightweightRoomSeqOnlyToOtherRooms() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient()) {

            alice.send(Map.of(
                    "type", "join",
                    "room", "room-a",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h"
            ));
            alice.awaitType("welcome");

            bob.send(Map.of(
                    "type", "join",
                    "room", "room-b",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "lifetime", "1h"
            ));
            bob.awaitType("welcome");
            alice.awaitType("rooms");
            bob.awaitType("rooms");

            alice.send(Map.of("type", "chat", "text", "Ping other rooms"));
            alice.awaitType("chat");

            Map<String, Object> seqDelta = bob.await(m -> "room-seq".equals(m.get("type"))
                    && "room-a".equals(m.get("room")));
            assertEquals(1, ((Number) seqDelta.get("messageSeq")).intValue());
            assertFalse(alice.hasPendingType("room-seq"));
            assertFalse(alice.hasPendingType("rooms"));
            assertFalse(bob.hasPendingType("rooms"));
        }
    }

    @Test
    void roomCapAndIpJoinLimitBlockResourceExhaustion() throws Exception {
        WebChatServer cappedServer = new WebChatServer(
                new MessageGuard(),
                new LinkPreviews(),
                TrustedProxy.disabled(),
                1,
                Room.DEFAULT_IDLE_EMPTY_MS);
        cappedServer.start(0);
        URI cappedWs = URI.create("ws://localhost:" + cappedServer.port() + "/ws");
        try (TestClient first = connectClient(cappedWs, Map.of());
             TestClient second = connectClient(cappedWs, Map.of())) {
            first.send(Map.of(
                    "type", "join",
                    "room", "only-room",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "24h"
            ));
            first.awaitType("welcome");

            second.send(Map.of(
                    "type", "join",
                    "room", "overflow-room",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "lifetime", "24h"
            ));
            Map<String, Object> capErr = second.awaitType("error");
            assertEquals("Too many active rooms right now. Try again later.", capErr.get("text"));
        } finally {
            cappedServer.stop();
        }
    }

    @Test
    void ephemeralAttachmentsUploadDownloadSecurityHeadersAndWipeOverHttp() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient()) {
            alice.send(Map.of(
                    "type", "join",
                    "room", "files",
                    "username", "alice",
                    "token", "token-alice-1234",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "password", "secretpass99"
            ));
            alice.awaitType("welcome");

            bob.send(Map.of(
                    "type", "join",
                    "room", "files",
                    "username", "bob",
                    "token", "token-bob-123456",
                    "password", "secretpass99"
            ));
            bob.awaitType("welcome");

            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 10, 20, 30};

            // Unauthenticated upload rejected
            HttpRequest unauthPost = HttpRequest.newBuilder(baseUri.resolve("/attachments"))
                    .header("X-Wisp-Room", "files")
                    .header("X-Wisp-User", "stranger")
                    .header("X-Wisp-Token", "wrong-token-1234")
                    .header("X-Wisp-Filename", "a.png")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(png))
                    .build();
            assertEquals(401, http.send(unauthPost, HttpResponse.BodyHandlers.ofString()).statusCode());

            // Authenticated upload succeeds and broadcasts chat payload over WebSocket
            HttpRequest authPost = HttpRequest.newBuilder(baseUri.resolve("/attachments"))
                    .header("X-Wisp-Room", "files")
                    .header("X-Wisp-User", "alice")
                    .header("X-Wisp-Token", "token-alice-1234")
                    .header("X-Wisp-Kind", "image")
                    .header("X-Wisp-Filename", "demo.png")
                    .header("X-Wisp-Mime", "image/png")
                    .header("X-Wisp-Caption", "Screenshot")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(png))
                    .build();
            HttpResponse<String> uploadResp = http.send(authPost, HttpResponse.BodyHandlers.ofString());
            assertEquals(201, uploadResp.statusCode());
            Map<String, Object> uploadJson = MAPPER.readValue(uploadResp.body(), MAP_TYPE);
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) uploadJson.get("attachment");
            String attId = (String) meta.get("id");

            Map<String, Object> chatBroadcast = bob.await(m -> "chat".equals(m.get("type"))
                    && "Screenshot".equals(m.get("text")));
            assertNotNull(chatBroadcast.get("attachment"));

            // Authenticated member downloads exact bytes with strict security headers
            HttpRequest downloadReq = HttpRequest.newBuilder(baseUri.resolve("/attachments/" + attId + "?room=files"))
                    .header("X-Wisp-Room", "files")
                    .header("X-Wisp-User", "bob")
                    .header("X-Wisp-Token", "token-bob-123456")
                    .GET()
                    .build();
            HttpResponse<byte[]> downloadResp = http.send(downloadReq, HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, downloadResp.statusCode());
            assertEquals("nosniff", downloadResp.headers().firstValue("X-Content-Type-Options").orElse(""));
            assertEquals("no-store", downloadResp.headers().firstValue("Cache-Control").orElse(""));
            assertEquals("default-src 'none'", downloadResp.headers().firstValue("Content-Security-Policy").orElse(""));
            assertEquals("image/png", downloadResp.headers().firstValue("Content-Type").orElse(""));
            assertTrue(downloadResp.headers().firstValue("Content-Disposition").orElse("").startsWith("inline;"));
            assertEquals(png.length, downloadResp.body().length);

            // Disguised SVG cannot be served as inline image
            HttpRequest svgPost = HttpRequest.newBuilder(baseUri.resolve("/attachments"))
                    .header("X-Wisp-Room", "files")
                    .header("X-Wisp-User", "alice")
                    .header("X-Wisp-Token", "token-alice-1234")
                    .header("X-Wisp-Kind", "image")
                    .header("X-Wisp-Filename", "evil.svg")
                    .header("X-Wisp-Mime", "image/svg+xml")
                    .POST(HttpRequest.BodyPublishers.ofString("<svg onload=alert(1)></svg>"))
                    .build();
            HttpResponse<String> svgResp = http.send(svgPost, HttpResponse.BodyHandlers.ofString());
            assertEquals(201, svgResp.statusCode());
            @SuppressWarnings("unchecked")
            Map<String, Object> svgMeta = (Map<String, Object>) MAPPER.readValue(svgResp.body(), MAP_TYPE).get("attachment");
            assertEquals("file", svgMeta.get("kind"));
            assertEquals("application/octet-stream", svgMeta.get("mimeType"));

            // Stranger without room token cannot download
            HttpRequest strangerGet = HttpRequest.newBuilder(baseUri.resolve("/attachments/" + attId + "?room=files"))
                    .header("X-Wisp-Room", "files")
                    .header("X-Wisp-User", "stranger")
                    .header("X-Wisp-Token", "token-stranger-1")
                    .GET()
                    .build();
            assertEquals(401, http.send(strangerGet, HttpResponse.BodyHandlers.ofByteArray()).statusCode());

            // Ending room wipes attachments immediately
            alice.send(Map.of("type", "end-room"));
            alice.awaitType("ended");
            assertEquals(404, http.send(downloadReq, HttpResponse.BodyHandlers.ofByteArray()).statusCode());
        }
    }

    @Test
    void privateE2eeRoomRoutesOnlyCiphertextForChatsWhispersRepliesAndEditsOverWebSocket() throws Exception {
        try (TestClient alice = connectClient();
             TestClient bob = connectClient();
             TestClient carol = connectClient()) {
            alice.send(Map.of(
                    "type", "join",
                    "room", "ciphervault",
                    "username", "alice",
                    "token", "token-alice-e2ee",
                    "lifetime", "1h",
                    "privateRoom", true,
                    "e2ee", true,
                    "password", "vaultsecret99"
            ));
            Map<String, Object> aliceWelcome = alice.awaitType("welcome");
            assertEquals(true, aliceWelcome.get("private"));
            assertEquals(true, aliceWelcome.get("e2ee"));

            HttpRequest roomReq = HttpRequest.newBuilder(baseUri.resolve("/room?name=ciphervault")).GET().build();
            HttpResponse<String> roomResp = http.send(roomReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, roomResp.statusCode());
            Map<String, Object> status = MAPPER.readValue(roomResp.body(), MAP_TYPE);
            assertEquals(true, status.get("private"));
            assertEquals(true, status.get("hasPassword"));
            assertEquals(true, status.get("e2ee"));

            bob.send(Map.of(
                    "type", "join",
                    "room", "ciphervault",
                    "username", "bob",
                    "token", "token-bob-e2ee",
                    "password", "vaultsecret99"
            ));
            assertEquals(true, bob.awaitType("welcome").get("e2ee"));

            byte[] key = E2ee.deriveKeyFromPassword("ciphervault", "vaultsecret99");

            // Plaintext chat and edit are blocked by server
            alice.send(Map.of("type", "chat", "text", "unencrypted leak"));
            assertTrue(String.valueOf(alice.awaitType("error").get("text")).contains("end-to-end encryption"));

            // Encrypted chat > 140 chars + reply + edit + encrypted PM work end-to-end
            String originalPlain = "Secret kickoff note https://internal.local " + "z".repeat(160);
            String chatCipher = E2ee.encrypt(key, "ciphervault", "chat", "alice", "", originalPlain);
            alice.send(Map.of("type", "chat", "text", chatCipher));
            Map<String, Object> bobChat = bob.await(m -> "chat".equals(m.get("type")) && "alice".equals(m.get("from")));
            assertEquals(chatCipher, bobChat.get("text"));
            assertEquals(null, bobChat.get("preview"));
            assertEquals(originalPlain, E2ee.decrypt(key, "ciphervault", "chat", "alice", "", String.valueOf(bobChat.get("text"))));

            String msgId = String.valueOf(bobChat.get("id"));
            String replyCipher = E2ee.encrypt(key, "ciphervault", "chat", "bob", "", "Acknowledged!");
            bob.send(Map.of("type", "chat", "text", replyCipher, "replyTo", msgId));
            Map<String, Object> aliceReplyMsg = alice.await(m -> "chat".equals(m.get("type")) && "bob".equals(m.get("from")));
            @SuppressWarnings("unchecked")
            Map<String, Object> replyObj = (Map<String, Object>) aliceReplyMsg.get("reply");
            assertEquals(chatCipher, replyObj.get("text"));
            assertEquals(originalPlain,
                    E2ee.decryptReply(key, "ciphervault", "chat", "alice", "", "bob".equals(replyObj.get("from")) ? "bob" : "alice",
                            String.valueOf(replyObj.get("text"))));

            String editedPlain = "Updated kickoff note";
            String editCipher = E2ee.encrypt(key, "ciphervault", "chat", "alice", "", editedPlain);
            alice.send(Map.of("type", "edit", "id", msgId, "text", editCipher));
            Map<String, Object> bobUpdate = bob.awaitType("update");
            assertEquals(editCipher, bobUpdate.get("text"));
            assertEquals(editedPlain, E2ee.decrypt(key, "ciphervault", "chat", "alice", "", String.valueOf(bobUpdate.get("text"))));

            String pmPlain = "Private DM secret";
            String pmCipher = E2ee.encrypt(key, "ciphervault", "pm", "alice", "bob", pmPlain);
            alice.send(Map.of("type", "pm", "to", "bob", "text", pmCipher));
            Map<String, Object> bobPm = bob.awaitType("pm");
            assertEquals(pmCipher, bobPm.get("text"));
            assertEquals(pmPlain, E2ee.decrypt(key, "ciphervault", "pm", "alice", "bob", String.valueOf(bobPm.get("text"))));

            // Carol joining via invite only sees ciphertext in history until applying client-side key
            alice.send(Map.of("type", "create-invite"));
            String invite = String.valueOf(alice.awaitType("invite-created").get("invite"));
            carol.send(Map.of("type", "join", "room", "ciphervault", "username", "carol", "token", "token-carol-e2ee", "invite", invite));
            Map<String, Object> carolWelcome = carol.awaitType("welcome");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> history = (List<Map<String, Object>>) carolWelcome.get("history");
            assertEquals(2, history.size());
            assertTrue(String.valueOf(history.get(0).get("text")).startsWith("wisp:e2ee:v1:"));
            assertFalse(String.valueOf(carolWelcome).contains("Updated kickoff note"));
        }
    }

    @Test
    void healthzAndMetricsEndpointsExposeOperationalStateWithoutPii() throws Exception {
        HttpResponse<String> initialHealth = http.send(
                HttpRequest.newBuilder(baseUri.resolve("/healthz")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, initialHealth.statusCode());
        assertEquals("no-store", initialHealth.headers().firstValue("Cache-Control").orElse(""));
        Map<String, Object> healthMap = MAPPER.readValue(initialHealth.body(), MAP_TYPE);
        assertEquals("ok", healthMap.get("status"));

        try (TestClient pub = connectClient();
             TestClient priv = connectClient()) {
            pub.send(Map.of("type", "join", "room", "ops-pub", "username", "alice_live", "token", "token-alice-obs", "lifetime", "1h"));
            pub.awaitType("welcome");
            priv.send(Map.of("type", "join", "room", "ops-priv", "username", "bob_live", "token", "token-bob-obs", "lifetime", "1h", "privateRoom", true, "e2ee", true));
            priv.awaitType("welcome");
            pub.send(Map.of("type", "chat", "text", "Hello health"));
            pub.awaitType("chat");

            HttpResponse<String> promResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/metrics")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, promResp.statusCode());
            assertEquals("no-store", promResp.headers().firstValue("Cache-Control").orElse(""));
            assertTrue(promResp.headers().firstValue("Content-Type").orElse("").contains("text/plain"));
            String prom = promResp.body();
            assertTrue(prom.contains("wisp_up 1"));
            assertTrue(prom.contains("wisp_rooms_active{visibility=\"public\"} 1"));
            assertTrue(prom.contains("wisp_rooms_active{visibility=\"private\"} 1"));
            assertTrue(prom.contains("wisp_rooms_e2ee_active 1"));
            assertTrue(prom.contains("wisp_websocket_connections_active "));
            assertFalse(prom.contains("ops-pub"));
            assertFalse(prom.contains("ops-priv"));
            assertFalse(prom.contains("alice_live"));
            assertFalse(prom.contains("bob_live"));

            HttpResponse<String> jsonResp = http.send(
                    HttpRequest.newBuilder(baseUri.resolve("/metrics?format=json")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, jsonResp.statusCode());
            Map<String, Object> metricsJson = MAPPER.readValue(jsonResp.body(), MAP_TYPE);
            assertEquals(1, ((Number) metricsJson.get("publicRooms")).intValue());
            assertEquals(1, ((Number) metricsJson.get("privateRooms")).intValue());
            assertEquals(1, ((Number) metricsJson.get("e2eeRooms")).intValue());
            assertEquals(1L, ((Number) metricsJson.get("messagesChat")).longValue());
        }
    }

    private TestClient connectClient() {
        return connectClient(wsUri, Map.of());
    }

    private TestClient connectClient(URI uri, Map<String, String> headers) {
        TestClient client = new TestClient();
        WebSocket.Builder builder = http.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(3));
        headers.forEach(builder::header);
        WebSocket ws = builder.buildAsync(uri, client).join();
        client.ws = ws;
        return client;
    }

    private static final class TestClient implements WebSocket.Listener, AutoCloseable {
        private final BlockingQueue<Map<String, Object>> inbox = new LinkedBlockingQueue<>();
        private final CompletableFuture<String> closedReason = new CompletableFuture<>();
        private final StringBuilder buffer = new StringBuilder();
        private volatile WebSocket ws;

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                try {
                    inbox.add(MAPPER.readValue(buffer.toString(), MAP_TYPE));
                } catch (Exception ignored) {
                }
                buffer.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closedReason.complete(reason == null ? "" : reason);
            return null;
        }

        String awaitCloseReason() throws Exception {
            return closedReason.get(4, TimeUnit.SECONDS);
        }

        void send(Map<String, Object> payload) throws Exception {
            ws.sendText(MAPPER.writeValueAsString(payload), true).join();
        }

        Map<String, Object> awaitType(String type) throws InterruptedException {
            return await(m -> type.equals(m.get("type")));
        }

        Map<String, Object> await(Predicate<Map<String, Object>> predicate) throws InterruptedException {
            List<Map<String, Object>> seen = new java.util.ArrayList<>();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (System.nanoTime() < deadline) {
                long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                Map<String, Object> next = inbox.poll(remainingMs, TimeUnit.MILLISECONDS);
                if (next != null) {
                    if (predicate.test(next)) {
                        return next;
                    }
                    seen.add(next);
                }
            }
            throw new AssertionError("Timed out waiting for expected WebSocket message; saw=" + seen
                    + ", closed=" + closedReason.getNow(null));
        }

        boolean hasPendingType(String type) throws InterruptedException {
            Thread.sleep(60);
            return inbox.stream().anyMatch(m -> type.equals(m.get("type")));
        }

        @Override
        public void close() {
            if (ws != null) {
                try {
                    ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
