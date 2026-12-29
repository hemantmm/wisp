package com.tcpchat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.websocket.WsContext;
import org.eclipse.jetty.websocket.api.RemoteEndpoint;
import org.eclipse.jetty.websocket.api.Session;
import org.eclipse.jetty.websocket.api.WriteCallback;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebChatServerTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final class FakeEndpoint {
        final AtomicBoolean open = new AtomicBoolean(true);
        final List<String> sent = Collections.synchronizedList(new ArrayList<>());
        final List<WriteCallback> pendingCallbacks = new ArrayList<>();
        final AtomicInteger inFlight = new AtomicInteger(0);
        boolean autoCompleteSync = true;
        int maxObservedInFlight = 0;
        int closeCode = -1;
        String closeReason;
        final WsContext ctx;

        FakeEndpoint(String id) {
            this(id, null);
        }

        FakeEndpoint(String id, InetSocketAddress remoteAddress) {
            RemoteEndpoint remote = (RemoteEndpoint) Proxy.newProxyInstance(
                    RemoteEndpoint.class.getClassLoader(),
                    new Class<?>[]{RemoteEndpoint.class},
                    (proxy, method, args) -> {
                        if ("sendString".equals(method.getName()) && args != null && args.length == 2
                                && args[0] instanceof String text && args[1] instanceof WriteCallback cb) {
                            int current = inFlight.incrementAndGet();
                            maxObservedInFlight = Math.max(maxObservedInFlight, current);
                            sent.add(text);
                            if (autoCompleteSync) {
                                inFlight.decrementAndGet();
                                cb.writeSuccess();
                            } else {
                                pendingCallbacks.add(cb);
                            }
                            return null;
                        }
                        throw new UnsupportedOperationException("Unexpected RemoteEndpoint call: " + method.getName());
                    });

            Session session = (Session) Proxy.newProxyInstance(
                    Session.class.getClassLoader(),
                    new Class<?>[]{Session.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "isOpen" -> open.get();
                        case "getRemote" -> remote;
                        case "getRemoteAddress" -> remoteAddress;
                        case "close" -> {
                            open.set(false);
                            if (args != null && args.length == 2) {
                                closeCode = (Integer) args[0];
                                closeReason = (String) args[1];
                            }
                            yield null;
                        }
                        case "hashCode" -> id.hashCode();
                        case "equals" -> args != null && args.length == 1 && args[0] == proxy;
                        case "toString" -> "FakeSession(" + id + ")";
                        default -> null;
                    });

            this.ctx = new WsContext(id, session) {};
        }

        void completeNextSuccess() {
            WriteCallback cb = pendingCallbacks.remove(0);
            inFlight.decrementAndGet();
            cb.writeSuccess();
        }

        void completeNextFailure(Throwable err) {
            WriteCallback cb = pendingCallbacks.remove(0);
            inFlight.decrementAndGet();
            cb.writeFailed(err);
        }
    }

    @Test
    void stalledClientDoesNotBlockHealthyClientsAndSlowConsumerIsClosed() {
        WebChatServer server = new WebChatServer();
        try {
            FakeEndpoint stalled = new FakeEndpoint("stalled");
            stalled.autoCompleteSync = false;
            FakeEndpoint healthy = new FakeEndpoint("healthy");

            // Stalled client keeps first write unacknowledged; healthy client receives immediately.
            server.sendJson(stalled.ctx, "{\"n\":1}", -1, null);
            server.sendJson(stalled.ctx, "{\"n\":2}", -1, null);
            server.sendJson(healthy.ctx, "{\"hello\":true}", -1, null);

            assertEquals(List.of("{\"n\":1}"), stalled.sent);
            assertEquals(1, stalled.inFlight.get());
            assertEquals(List.of("{\"hello\":true}"), healthy.sent);
            assertTrue(healthy.open.get());

            // Completing stalled write advances queued frame in FIFO order without overlapping writes.
            stalled.completeNextSuccess();
            assertEquals(List.of("{\"n\":1}", "{\"n\":2}"), stalled.sent);
            assertEquals(1, stalled.maxObservedInFlight);

            // Queue past MAX_QUEUE_SIZE (512) drops slow consumer cleanly.
            for (int i = 0; i < 600; i++) {
                server.sendJson(stalled.ctx, "{\"flood\":" + i + "}", -1, null);
            }
            assertFalse(stalled.open.get());
            assertEquals(1008, stalled.closeCode);
            assertEquals("Slow consumer", stalled.closeReason);
        } finally {
            server.stop();
        }
    }

    @Test
    void sendJsonWaitsForWriteSuccessBeforeClosingAndHandlesWriteFailure() {
        WebChatServer server = new WebChatServer();
        try {
            FakeEndpoint closing = new FakeEndpoint("closing");
            closing.autoCompleteSync = false;

            server.sendJson(closing.ctx, "{\"type\":\"replaced\"}", 1000, "Moved to another tab");
            assertEquals(List.of("{\"type\":\"replaced\"}"), closing.sent);
            assertTrue(closing.open.get());
            assertNull(closing.closeReason);

            closing.completeNextSuccess();
            assertFalse(closing.open.get());
            assertEquals(1000, closing.closeCode);
            assertEquals("Moved to another tab", closing.closeReason);

            FakeEndpoint failing = new FakeEndpoint("failing");
            failing.autoCompleteSync = false;
            server.sendJson(failing.ctx, "{\"type\":\"ping\"}", -1, null);
            failing.completeNextFailure(new IllegalStateException("broken pipe"));
            assertFalse(failing.open.get());
            assertEquals(1011, failing.closeCode);
        } finally {
            server.stop();
        }
    }

    @Test
    void controlFramesAreThrottledAndTypingDebouncesEvenWhenMuted() {
        AtomicLong now = new AtomicLong(10_000L);
        MessageGuard guard = new MessageGuard(now::get);
        WebChatServer server = new WebChatServer(guard, new LinkPreviews());
        try {
            FakeEndpoint pingClient = new FakeEndpoint("pinger");
            for (int i = 0; i < MessageGuard.CONTROL_RATE_COUNT; i++) {
                server.handleMessage(pingClient.ctx, "{\"type\":\"ping\"}");
            }
            assertEquals(MessageGuard.CONTROL_RATE_COUNT, pingClient.sent.size());
            assertTrue(pingClient.sent.stream().allMatch(s -> s.contains("\"pong\"")));

            server.handleMessage(pingClient.ctx, "{\"type\":\"ping\"}");
            assertEquals(MessageGuard.CONTROL_RATE_COUNT + 1, pingClient.sent.size());
            assertTrue(pingClient.sent.get(pingClient.sent.size() - 1).contains("You're sending too fast"));

            // Joined user control frames (users, seen, muted typing, leave) share control rate limit
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-1234\"}");
            server.handleMessage(alice.ctx, "{\"type\":\"mute\",\"to\":\"bob\"}");

            // Even though bob is muted, typingTooSoon still engages before control limit trips
            bob.sent.clear();
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"typing\"}");
            assertTrue(guard.typingTooSoon("bob:typing"), "Typing debounce should still engage while muted");
            assertFalse(alice.sent.stream().anyMatch(s -> s.contains("\"typing\"")));

            // Advance past typing debounce and exhaust control rate bucket with seen/users/leave frames
            now.addAndGet(5_001L);
            for (int i = 0; i < MessageGuard.CONTROL_RATE_COUNT; i++) {
                server.handleMessage(bob.ctx, i % 2 == 0
                        ? "{\"type\":\"users\"}"
                        : "{\"type\":\"seen\",\"ids\":[\"m1\"]}");
            }
            int beforeLimit = bob.sent.size();
            server.handleMessage(bob.ctx, "{\"type\":\"leave\"}");
            assertEquals(beforeLimit + 1, bob.sent.size());
            assertTrue(bob.sent.get(bob.sent.size() - 1).contains("You're sending too fast"));
        } finally {
            server.stop();
        }
    }

    @Test
    void concurrentOppositeRoomSwitchesDoNotDeadlock() throws Exception {
        AtomicLong now = new AtomicLong(10_000L);
        MessageGuard guard = new MessageGuard(now::get);
        WebChatServer server = new WebChatServer(guard, new LinkPreviews());
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            FakeEndpoint anchorA = new FakeEndpoint("anchorA");
            FakeEndpoint anchorB = new FakeEndpoint("anchorB");
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");

            server.handleMessage(anchorA.ctx,
                    "{\"type\":\"join\",\"room\":\"room-a\",\"username\":\"anchorA\",\"token\":\"token-anchora-1\",\"lifetime\":\"1h\"}");
            server.handleMessage(anchorB.ctx,
                    "{\"type\":\"join\",\"room\":\"room-b\",\"username\":\"anchorB\",\"token\":\"token-anchorb-1\",\"lifetime\":\"1h\"}");
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"room-a\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"room-b\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");

            for (int round = 0; round < 50; round++) {
                now.addAndGet(11_000L);
                String aliceTarget = round % 2 == 0 ? "room-b" : "room-a";
                String bobTarget = round % 2 == 0 ? "room-a" : "room-b";
                alice.sent.clear();
                bob.sent.clear();

                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                Future<?> f1 = workers.submit(() -> {
                    ready.countDown();
                    try {
                        assertTrue(start.await(2, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                    server.handleMessage(alice.ctx,
                            "{\"type\":\"join\",\"room\":\"" + aliceTarget + "\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
                });
                Future<?> f2 = workers.submit(() -> {
                    ready.countDown();
                    try {
                        assertTrue(start.await(2, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                    server.handleMessage(bob.ctx,
                            "{\"type\":\"join\",\"room\":\"" + bobTarget + "\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
                });

                assertTrue(ready.await(2, TimeUnit.SECONDS));
                start.countDown();
                f1.get(3, TimeUnit.SECONDS);
                f2.get(3, TimeUnit.SECONDS);

                assertTrue(alice.sent.stream().anyMatch(s ->
                        s.contains("\"type\":\"welcome\"") && s.contains("\"room\":\"" + aliceTarget + "\"")));
                assertTrue(bob.sent.stream().anyMatch(s ->
                        s.contains("\"type\":\"welcome\"") && s.contains("\"room\":\"" + bobTarget + "\"")));
            }
        } finally {
            workers.shutdownNow();
            server.stop();
        }
    }

    @Test
    void serverRejectsWhisperQuotesAddressedOutsideConversation() throws Exception {
        WebChatServer server = new WebChatServer();
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            FakeEndpoint carol = new FakeEndpoint("carol");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");

            alice.sent.clear();
            bob.sent.clear();
            carol.sent.clear();

            server.handleMessage(alice.ctx, "{\"type\":\"pm\",\"to\":\"bob\",\"text\":\"top secret\"}");
            String pmFrame = bob.sent.stream().filter(s -> s.contains("\"type\":\"pm\"")).findFirst().orElseThrow();
            String pmId = mapper.readTree(pmFrame).get("id").asText();
            assertTrue(carol.sent.isEmpty());

            alice.sent.clear();
            bob.sent.clear();
            carol.sent.clear();

            // Bob replying publicly with Alice's whisper quote must be rejected
            server.handleMessage(bob.ctx,
                    "{\"type\":\"chat\",\"text\":\"leaked reply\",\"replyTo\":\"" + pmId + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Replies to private messages must stay in that conversation.")));
            assertTrue(alice.sent.isEmpty());
            assertTrue(carol.sent.isEmpty());

            // Bob quoting Alice's whisper in a PM to Carol must be rejected
            bob.sent.clear();
            server.handleMessage(bob.ctx,
                    "{\"type\":\"pm\",\"to\":\"carol\",\"text\":\"telling carol\",\"replyTo\":\"" + pmId + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Replies to private messages must stay in that conversation.")));
            assertTrue(carol.sent.isEmpty());

            // Bob replying directly to Alice succeeds and keeps the quote snapshot
            bob.sent.clear();
            server.handleMessage(bob.ctx,
                    "{\"type\":\"pm\",\"to\":\"alice\",\"text\":\"got it\",\"replyTo\":\"" + pmId + "\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"pm\"") && s.contains("top secret") && s.contains("got it")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"pm\"") && s.contains("top secret") && s.contains("got it")));
            assertTrue(carol.sent.isEmpty());

            // Non-participant probing the PM ID does not learn that it exists or receive its text
            alice.sent.clear();
            bob.sent.clear();
            carol.sent.clear();
            server.handleMessage(carol.ctx,
                    "{\"type\":\"chat\",\"text\":\"probe\",\"replyTo\":\"" + pmId + "\"}");
            assertFalse(carol.sent.stream().anyMatch(s -> s.contains("private messages")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"text\":\"probe\"") && !s.contains("top secret")));
        } finally {
            server.stop();
        }
    }

    @Test
    void reusedUsernameCannotReadPreviousWhispersOrModifyPreviousMessages() throws Exception {
        AtomicLong now = new AtomicLong(10_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        try {
            FakeEndpoint alice1 = new FakeEndpoint("alice1");
            FakeEndpoint aliceReconnect = new FakeEndpoint("aliceReconnect");
            FakeEndpoint aliceNewcomer = new FakeEndpoint("aliceNewcomer");
            FakeEndpoint bob = new FakeEndpoint("bob");

            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\",\"lifetime\":\"1h\"}");
            server.handleMessage(alice1.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");

            alice1.sent.clear();
            bob.sent.clear();

            // Original Alice sends a public message and a private whisper to Bob
            server.handleMessage(alice1.ctx, "{\"type\":\"chat\",\"text\":\"alice original public\"}");
            String pubFrame = alice1.sent.stream().filter(s -> s.contains("\"type\":\"chat\"")).findFirst().orElseThrow();
            String pubId = mapper.readTree(pubFrame).get("id").asText();

            server.handleMessage(alice1.ctx, "{\"type\":\"pm\",\"to\":\"bob\",\"text\":\"alice original secret\"}");
            String pmFrame = bob.sent.stream().filter(s -> s.contains("\"type\":\"pm\"")).findFirst().orElseThrow();
            String pmId = mapper.readTree(pmFrame).get("id").asText();

            // Legitimate reconnect with same token keeps whisper history and edit ownership
            server.handleMessage(aliceReconnect.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
            String reconnectWelcome = aliceReconnect.sent.stream()
                    .filter(s -> s.contains("\"type\":\"welcome\"")).findFirst().orElseThrow();
            assertTrue(reconnectWelcome.contains("alice original secret"));

            aliceReconnect.sent.clear();
            server.handleMessage(aliceReconnect.ctx,
                    "{\"type\":\"edit\",\"id\":\"" + pubId + "\",\"text\":\"alice legitimate edit\"}");
            assertTrue(aliceReconnect.sent.stream().anyMatch(s -> s.contains("alice legitimate edit")));

            // Original Alice explicitly leaves, freeing the username
            server.handleMessage(aliceReconnect.ctx, "{\"type\":\"leave\"}");

            // A different person joins with the same username "alice"
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-newcomer-99\"}");
            String newcomerWelcome = aliceNewcomer.sent.stream()
                    .filter(s -> s.contains("\"type\":\"welcome\"")).findFirst().orElseThrow();
            assertTrue(newcomerWelcome.contains("alice legitimate edit"));
            assertFalse(newcomerWelcome.contains("alice original secret"));

            // Newcomer cannot edit/delete original Alice's public or private messages
            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"edit\",\"id\":\"" + pubId + "\",\"text\":\"hijacked\"}");
            assertTrue(aliceNewcomer.sent.stream().anyMatch(s -> s.contains("You can only edit your own messages.")));

            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"delete\",\"id\":\"" + pubId + "\"}");
            assertTrue(aliceNewcomer.sent.stream().anyMatch(s -> s.contains("You can only delete your own messages")));

            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"edit\",\"id\":\"" + pmId + "\",\"text\":\"hijacked pm\"}");
            assertTrue(aliceNewcomer.sent.stream().anyMatch(s -> s.contains("You can only edit your own messages.")));

            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"delete\",\"id\":\"" + pmId + "\"}");
            assertTrue(aliceNewcomer.sent.stream().anyMatch(s -> s.contains("You can only delete your own messages")));

            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"react\",\"id\":\"" + pmId + "\",\"emoji\":\"👍\"}");
            assertTrue(aliceNewcomer.sent.stream().anyMatch(s -> s.contains("Could not add that reaction.")));

            // Bob marking old Alice's whisper seen must not deliver a receipt to newcomer Alice
            aliceNewcomer.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"seen\",\"ids\":[\"" + pmId + "\"]}");
            assertTrue(aliceNewcomer.sent.isEmpty());

            // Newcomer probing old Alice's whisper ID in a reply does not leak the quote
            now.addAndGet(5_001L);
            bob.sent.clear();
            aliceNewcomer.sent.clear();
            server.handleMessage(aliceNewcomer.ctx,
                    "{\"type\":\"chat\",\"text\":\"probe\",\"replyTo\":\"" + pmId + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"text\":\"probe\"") && !s.contains("alice original secret")));
        } finally {
            server.stop();
        }
    }

    @Test
    void resumeJoinDoesNotRecreateExpiredPrivateRoom() {
        WebChatServer server = new WebChatServer();
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint aliceRejoin = new FakeEndpoint("aliceRejoin");
            FakeEndpoint bob = new FakeEndpoint("bob");

            // Create a private room and verify a resume-only reconnect works while it is still open
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\",\"privateRoom\":true}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"room\":\"vault\"")));

            server.handleMessage(aliceRejoin.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"resume\":true}");
            assertTrue(aliceRejoin.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"reconnected\":true")));

            // End the private room so it is no longer present
            server.handleMessage(aliceRejoin.ctx, "{\"type\":\"end-room\"}");
            assertTrue(aliceRejoin.sent.stream().anyMatch(s -> s.contains("\"type\":\"ended\"")));

            // Resume-only reconnect must report "This room has ended." instead of creating a new public room
            FakeEndpoint aliceLate = new FakeEndpoint("aliceLate");
            server.handleMessage(aliceLate.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\",\"resume\":true}");
            assertEquals(1, aliceLate.sent.size());
            assertTrue(aliceLate.sent.get(0).contains("\"type\":\"ended\""));
            assertTrue(aliceLate.sent.get(0).contains("This room has ended."));

            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"bob\",\"token\":\"token-bob-123456\",\"resume\":true}");
            assertEquals(1, bob.sent.size());
            assertTrue(bob.sent.get(0).contains("\"type\":\"ended\""));
            assertTrue(bob.sent.get(0).contains("This room has ended."));
        } finally {
            server.stop();
        }
    }

    @Test
    void roomTopicUpdatesBroadcastToRoomIncludedInWelcomeAndEnforcePermissions() {
        WebChatServer server = new WebChatServer();
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"design\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"design\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");

            // Member cannot set topic
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"topic\",\"text\":\"Nope\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Only the room owner or a moderator can change the room topic.")));

            // Owner sets topic; everyone receives topic payload + system notice
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"topic\",\"text\":\"Agenda: https://example.com\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"topic\"") && s.contains("Agenda: https://example.com")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"topic\"") && s.contains("Agenda: https://example.com")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("alice set the room topic: Agenda: https://example.com")));

            // Promoted moderator can update topic; new joiner receives topic in welcome
            server.handleMessage(alice.ctx, "{\"type\":\"promote\",\"to\":\"bob\"}");
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"topic\",\"text\":\"Standup notes\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"topic\"") && s.contains("Standup notes")));

            FakeEndpoint carol = new FakeEndpoint("carol");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"design\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"topic\":\"Standup notes\"")));

            // Oversized topic is rejected
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"topic\",\"text\":\"" + "a".repeat(Room.MAX_TOPIC + 1) + "\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("at most " + Room.MAX_TOPIC + " characters")));

            // Clearing topic broadcasts null/cleared topic and notice
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"topic\",\"text\":\"\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"topic\"")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("alice cleared the room topic.")));
        } finally {
            server.stop();
        }
    }

    @Test
    void pinAndUnpinBroadcastPinsEnforcePermissionsLimitsAndSyncOnDelete() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");

            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Rule 1\"}");
            String ruleId = MAPPER.readTree(
                    alice.sent.stream().filter(s -> s.contains("\"Rule 1\"")).findFirst().orElseThrow()
            ).get("id").asText();

            // Member cannot pin
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"pin\",\"id\":\"" + ruleId + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Only the room owner or a moderator can pin messages.")));

            // Owner pins; everyone gets pins payload + system notice, and new joiner sees pins in welcome
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"pin\",\"id\":\"" + ruleId + "\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"pins\"") && s.contains("\"Rule 1\"")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"pins\"") && s.contains("\"Rule 1\"")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("alice pinned a message")));

            FakeEndpoint carol = new FakeEndpoint("carol");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"pins\":[") && s.contains("\"Rule 1\"")));

            // Deleting the pinned message automatically updates pins
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"delete\",\"id\":\"" + ruleId + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"pins\"") && s.contains("\"pins\":[]")));

            // Promoted moderator can pin up to MAX_PINS and unpin
            server.handleMessage(alice.ctx, "{\"type\":\"promote\",\"to\":\"bob\"}");
            now.addAndGet(5_001L);
            List<String> ids = new ArrayList<>();
            for (int i = 1; i <= RoomHistory.MAX_PINS + 1; i++) {
                alice.sent.clear();
                server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Pin " + i + "\"}");
                ids.add(MAPPER.readTree(
                        alice.sent.stream().filter(s -> s.contains("\"type\":\"chat\"")).findFirst().orElseThrow()
                ).get("id").asText());
            }
            for (int i = 0; i < RoomHistory.MAX_PINS; i++) {
                server.handleMessage(bob.ctx, "{\"type\":\"pin\",\"id\":\"" + ids.get(i) + "\"}");
            }
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"pin\",\"id\":\"" + ids.get(RoomHistory.MAX_PINS) + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("up to " + RoomHistory.MAX_PINS)));

            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"unpin\",\"id\":\"" + ids.get(0) + "\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"pins\"") && !s.contains("\"Pin 1\"")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("bob unpinned a message")));
        } finally {
            server.stop();
        }
    }

    @Test
    void banUnbanAndBansListBlockDeviceTokenAndClientIpRejoins() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice", new InetSocketAddress("198.51.100.1", 50001));
            FakeEndpoint bob = new FakeEndpoint("bob", new InetSocketAddress("198.51.100.2", 50002));
            FakeEndpoint carol = new FakeEndpoint("carol", new InetSocketAddress("198.51.100.3", 50003));

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");

            // Members do not see bannedUsers in welcome or access /bans
            assertFalse(carol.sent.stream().anyMatch(s -> s.contains("\"bannedUsers\"")));
            carol.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"bans\"}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("Only the room owner or moderators can view banned users.")));

            // Banning bob disconnects bob with banned notice and updates owner with bans payload
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"ban\",\"to\":\"bob\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"banned\"") && s.contains("banned from #general")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("bob was banned from the room by alice")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"bans\"") && s.contains("\"bob\"")));

            // Rejoin blocked by device token (even with new name & different IP) and by client IP (even with new token)
            FakeEndpoint bobNewIp = new FakeEndpoint("bob2", new InetSocketAddress("203.0.113.50", 50004));
            server.handleMessage(bobNewIp.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob2\",\"token\":\"token-bob-123456\"}");
            assertTrue(bobNewIp.sent.stream().anyMatch(s -> s.contains("You are banned from #general.")));

            FakeEndpoint sameIpDifferentToken = new FakeEndpoint("bob3", new InetSocketAddress("198.51.100.2", 50005));
            server.handleMessage(sameIpDifferentToken.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob3\",\"token\":\"token-fresh-9999\"}");
            assertTrue(sameIpDifferentToken.sent.stream().anyMatch(s -> s.contains("You are banned from #general.")));

            // Promoted moderator sees banned users in /bans and can unban
            server.handleMessage(alice.ctx, "{\"type\":\"promote\",\"to\":\"carol\"}");
            carol.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"bans\"}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("\"type\":\"bans\"") && s.contains("\"bob\"")));

            alice.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"unban\",\"to\":\"bob\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("bob was unbanned by carol.")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"bans\"") && s.contains("\"bannedUsers\":[]")));

            // Bob can rejoin once unbanned
            FakeEndpoint bobReturn = new FakeEndpoint("bobReturn", new InetSocketAddress("198.51.100.2", 50006));
            server.handleMessage(bobReturn.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
            assertTrue(bobReturn.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"")));
        } finally {
            server.stop();
        }
    }

    @Test
    void slowModeAndReadOnlyLockThrottleAndRestrictMembersWhileAllowingStaff() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            FakeEndpoint carol = new FakeEndpoint("carol");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");
            server.handleMessage(alice.ctx, "{\"type\":\"promote\",\"to\":\"carol\"}");

            // Member cannot toggle slow mode or lock
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"slow\",\"seconds\":15}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Only the room owner or a moderator can change slow mode.")));

            // Owner enables 15s slow mode
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"slow\",\"seconds\":15}");
            assertTrue(bob.sent.stream().anyMatch(s ->
                    s.contains("\"type\":\"room-settings\"") && s.contains("\"slowModeSeconds\":15") && s.contains("\"locked\":false")));

            // Member's 1st message succeeds; 2nd at +5s waits 10s (both chat and pm)
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"First\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"First\"")));
            String bobMsgId = MAPPER.readTree(
                    alice.sent.stream().filter(s -> s.contains("\"First\"")).findFirst().orElseThrow()
            ).get("id").asText();

            now.addAndGet(5_000L);
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"Second\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Slow mode is enabled. Wait 10s before sending again.")));

            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"pm\",\"to\":\"alice\",\"text\":\"Whisper blocked by slow mode\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Slow mode is enabled. Wait 10s before sending again.")));

            // Moderator is exempt from slow mode
            alice.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"chat\",\"text\":\"Mod 1\"}");
            server.handleMessage(carol.ctx, "{\"type\":\"chat\",\"text\":\"Mod 2\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"Mod 2\"")));

            // After 15s total, member can send again; then owner disables slow mode with text "off"
            now.addAndGet(10_000L);
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"Second\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"Second\"")));

            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"slow\",\"text\":\"off\"}");
            assertTrue(bob.sent.stream().anyMatch(s ->
                    s.contains("\"type\":\"room-settings\"") && s.contains("\"slowModeSeconds\":0")));

            // Moderator locks room: blocks member chat, pm, edit, react, and typing; owner & mod can still send
            bob.sent.clear();
            alice.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"lock\"}");
            assertTrue(bob.sent.stream().anyMatch(s ->
                    s.contains("\"type\":\"room-settings\"") && s.contains("\"locked\":true")));

            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"Blocked chat\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"pm\",\"to\":\"alice\",\"text\":\"Blocked pm\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"edit\",\"id\":\"" + bobMsgId + "\",\"text\":\"Edited while locked\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"react\",\"id\":\"" + bobMsgId + "\",\"emoji\":\"👍\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"typing\"}");
            assertFalse(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"typing\"")));

            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Owner while locked\"}");
            server.handleMessage(carol.ctx, "{\"type\":\"chat\",\"text\":\"Mod while locked\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"Mod while locked\"")));

            // New joiner sees locked=true and slowModeSeconds=0 in welcome payload
            FakeEndpoint dave = new FakeEndpoint("dave");
            server.handleMessage(dave.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"dave\",\"token\":\"token-dave-1234\"}");
            assertTrue(dave.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"locked\":true")));

            // Unlock lets member chat again
            server.handleMessage(alice.ctx, "{\"type\":\"unlock\"}");
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"After unlock\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"After unlock\"")));
        } finally {
            server.stop();
        }
    }

    @Test
    void pollsAndVotesBroadcastUpdatesEnforceModerationAndSyncPins() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            FakeEndpoint carol = new FakeEndpoint("carol");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"general\",\"username\":\"carol\",\"token\":\"token-carol-1234\"}");

            // Invalid poll (< 2 options) fails with helpful error
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"poll\",\"question\":\"Solo?\",\"options\":[\"Only\"]}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"error\"")));

            // Owner creates poll -> broadcast as chat message with poll options
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx,
                    "{\"type\":\"poll\",\"question\":\"Best lunch?\",\"options\":[\"Tacos\",\"Sushi\"]}");
            String pollMsgJson = bob.sent.stream()
                    .filter(s -> s.contains("\"type\":\"chat\"") && s.contains("\"Best lunch?\""))
                    .findFirst().orElseThrow();
            String pollId = MAPPER.readTree(pollMsgJson).get("id").asText();
            assertEquals("Tacos", MAPPER.readTree(pollMsgJson).get("poll").get("options").get(0).get("text").asText());

            // Bob & Carol vote; Bob switches option -> emits "update" broadcast like reactions
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":0}");
            server.handleMessage(carol.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":0}");
            server.handleMessage(bob.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":1}");

            String lastUpdate = alice.sent.stream()
                    .filter(s -> s.contains("\"type\":\"update\"") && s.contains(pollId))
                    .reduce((first, second) -> second).orElseThrow();
            var updatePoll = MAPPER.readTree(lastUpdate).get("poll");
            assertEquals(1, updatePoll.get("options").get(0).get("votes").size());
            assertEquals("carol", updatePoll.get("options").get(0).get("votes").get(0).asText());
            assertEquals(1, updatePoll.get("options").get(1).get("votes").size());
            assertEquals("bob", updatePoll.get("options").get(1).get("votes").get(0).asText());

            // Pinning the poll causes vote updates to broadcast updated pins too
            server.handleMessage(alice.ctx, "{\"type\":\"pin\",\"id\":\"" + pollId + "\"}");
            carol.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":1}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("\"type\":\"pins\"") && s.contains("\"alice\"")));

            // Locking room blocks member voting & poll creation, while owner still votes
            server.handleMessage(alice.ctx, "{\"type\":\"lock\"}");
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":0}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            bob.sent.clear();
            server.handleMessage(bob.ctx,
                    "{\"type\":\"poll\",\"question\":\"Blocked poll?\",\"options\":[\"A\",\"B\"]}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("This room is locked.")));

            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":0}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"update\"") && s.contains(pollId)));

            // Unlock + mute + slow mode also apply cleanly to votes and poll creation
            now.addAndGet(5_001L);
            server.handleMessage(alice.ctx, "{\"type\":\"unlock\"}");
            server.handleMessage(alice.ctx, "{\"type\":\"mute\",\"to\":\"bob\"}");
            bob.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"vote\",\"id\":\"" + pollId + "\",\"option\":0}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("You are muted in this room.")));

            server.handleMessage(alice.ctx, "{\"type\":\"unmute\",\"to\":\"bob\"}");
            server.handleMessage(alice.ctx, "{\"type\":\"slow\",\"seconds\":20}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"poll\",\"question\":\"First poll?\",\"options\":[\"A\",\"B\"]}");
            bob.sent.clear();
            server.handleMessage(bob.ctx,
                    "{\"type\":\"poll\",\"question\":\"Too soon?\",\"options\":[\"C\",\"D\"]}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Slow mode is enabled.")));
        } finally {
            server.stop();
        }
    }

    @Test
    void ephemeralAttachmentsEnforceRoomAuthWhisperIsolationModerationCapsAndWipe() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            FakeEndpoint carol = new FakeEndpoint("carol");

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\",\"privateRoom\":true,\"password\":\"secretpass99\"}");
            awaitWelcome(alice);
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"bob\",\"token\":\"token-bob-123456\",\"password\":\"secretpass99\"}");
            awaitWelcome(bob);
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"vault\",\"username\":\"carol\",\"token\":\"token-carol-1234\",\"password\":\"secretpass99\"}");
            awaitWelcome(carol);

            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 9, 8, 7, 6};

            // Unauthorized stranger or spoofed username cannot upload
            WebChatServer.AttachmentResult badAuth = server.uploadAttachment(
                    "vault", "bob", "wrong-token-0000", "image", "a.png", "image/png", null, null, null, png);
            assertEquals(401, badAuth.status());

            // Oversized snippet (> MAX_SNIPPET_BYTES) rejected
            byte[] hugeSnippet = new byte[RoomAttachments.MAX_SNIPPET_BYTES + 1];
            WebChatServer.AttachmentResult tooBig = server.uploadAttachment(
                    "vault", "alice", "token-alice-1234", "snippet", "huge.txt", "text/plain", "java", null, null, hugeSnippet);
            assertEquals(413, tooBig.status());

            // Alice uploads public PNG screenshot -> broadcast to room with attachment meta, downloadable only by room members
            bob.sent.clear();
            WebChatServer.AttachmentResult publicUpload = server.uploadAttachment(
                    "vault", "alice", "token-alice-1234", "image", "screen.png", "image/png", null, "See log", null, png);
            assertEquals(201, publicUpload.status());
            String publicAttId = publicUpload.attachment().id();
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"chat\"") && s.contains(publicAttId) && s.contains("See log")));

            assertEquals(200, server.downloadAttachment("vault", publicAttId, "bob", "token-bob-123456").status());
            assertEquals(401, server.downloadAttachment("vault", publicAttId, "stranger", "token-stranger-1").status());

            // Whisper attachment from Alice to Bob is blocked for third room member Carol
            carol.sent.clear();
            bob.sent.clear();
            byte[] secretSnippet = ("stack line 1\n".repeat(250)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            WebChatServer.AttachmentResult pmUpload = server.uploadAttachment(
                    "vault", "alice", "token-alice-1234", "snippet", "trace.log", "text/plain", "text", null, "bob", secretSnippet);
            assertEquals(201, pmUpload.status());
            String pmAttId = pmUpload.attachment().id();
            assertFalse(carol.sent.stream().anyMatch(s -> s.contains(pmAttId)));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"pm\"") && s.contains(pmAttId)));
            assertEquals(200, server.downloadAttachment("vault", pmAttId, "bob", "token-bob-123456").status());
            assertEquals(403, server.downloadAttachment("vault", pmAttId, "carol", "token-carol-1234").status());

            // Kicked/banned/muted/locked users cannot upload or download
            server.handleMessage(alice.ctx, "{\"type\":\"ban\",\"to\":\"carol\"}");
            assertEquals(401, server.downloadAttachment("vault", publicAttId, "carol", "token-carol-1234").status());

            server.handleMessage(alice.ctx, "{\"type\":\"lock\"}");
            WebChatServer.AttachmentResult lockedUpload = server.uploadAttachment(
                    "vault", "bob", "token-bob-123456", "file", "note.txt", "text/plain", null, null, null, new byte[]{65, 66});
            assertEquals(403, lockedUpload.status());

            // Deleting the message immediately removes attachment bytes from memory
            server.handleMessage(alice.ctx, "{\"type\":\"delete\",\"id\":\"" + publicUpload.messageId() + "\"}");
            assertEquals(404, server.downloadAttachment("vault", publicAttId, "bob", "token-bob-123456").status());

            // Ending room wipes remaining attachments immediately
            server.handleMessage(alice.ctx, "{\"type\":\"end-room\"}");
            assertEquals(404, server.downloadAttachment("vault", pmAttId, "bob", "token-bob-123456").status());
        } finally {
            server.stop();
        }
    }

    @Test
    void simultaneousMultiRoomMembershipPreservesRolesRoutesCrossRoomAlertsAndIsolatesLeave() throws Exception {
        AtomicLong now = new AtomicLong(1_000L);
        WebChatServer server = new WebChatServer(new MessageGuard(now::get), new LinkPreviews());
        try {
            FakeEndpoint alice = new FakeEndpoint("alice");
            FakeEndpoint bob = new FakeEndpoint("bob");
            FakeEndpoint carol = new FakeEndpoint("carol");

            // Alice opens #room-a as owner; Bob joins #room-a
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"room-a\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"room-a\",\"username\":\"bob\",\"token\":\"token-bob-123456\"}");

            // Carol opens #room-b; Alice joins #room-b on the SAME socket without losing #room-a!
            server.handleMessage(carol.ctx,
                    "{\"type\":\"join\",\"room\":\"room-b\",\"username\":\"carol\",\"token\":\"token-carol-1234\",\"lifetime\":\"1h\"}");
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"room-b\",\"username\":\"alice\",\"token\":\"token-alice-1234\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"room\":\"room-b\"")));
            assertFalse(bob.sent.stream().anyMatch(s -> s.contains("alice left #room-a")));

            // Active room is now #room-b -> default chat goes to #room-b only
            alice.sent.clear();
            bob.sent.clear();
            carol.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Hello B\"}");
            assertTrue(carol.sent.stream().anyMatch(s -> s.contains("\"room\":\"room-b\"") && s.contains("Hello B")));
            assertFalse(bob.sent.stream().anyMatch(s -> s.contains("Hello B")));

            // Cross-channel @mention and whisper in #room-a reach Alice's socket immediately while viewing #room-b
            alice.sent.clear();
            server.handleMessage(bob.ctx, "{\"type\":\"chat\",\"text\":\"@alice look in room A\"}");
            server.handleMessage(bob.ctx, "{\"type\":\"pm\",\"to\":\"alice\",\"text\":\"secret in A\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"room\":\"room-a\"") && s.contains("@alice look in room A")));
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"room\":\"room-a\"") && s.contains("secret in A")));

            // Explicit room field targets #room-a without changing active focus (#room-b)
            bob.sent.clear();
            carol.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"room\":\"room-a\",\"text\":\"Direct to A\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"room\":\"room-a\"") && s.contains("Direct to A")));
            assertFalse(carol.sent.stream().anyMatch(s -> s.contains("Direct to A")));

            // Switching focus back to #room-a returns welcome with preserved owner role
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"focus\",\"room\":\"room-a\"}");
            String focusWelcome = alice.sent.stream()
                    .filter(s -> s.contains("\"type\":\"welcome\"") && s.contains("\"room\":\"room-a\""))
                    .findFirst().orElseThrow();
            assertTrue(focusWelcome.contains("\"role\":\"owner\""));
            assertTrue(focusWelcome.contains("\"reconnected\":true"));

            // Getting kicked from #room-b does NOT kick Alice from #room-a
            now.addAndGet(5_001L);
            alice.sent.clear();
            server.handleMessage(carol.ctx, "{\"type\":\"kick\",\"to\":\"alice\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"kicked\"") && s.contains("\"room\":\"room-b\"")));
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Still owner in A\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Still owner in A")));

            // Leaving #room-a explicitly frees alice in #room-a cleanly
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"join\",\"room\":\"room-c\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"leave\",\"room\":\"room-a\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"left\"") && s.contains("\"room\":\"room-a\"")));
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("alice left #room-a")));
            server.handleMessage(carol.ctx, "{\"type\":\"chat\",\"room\":\"room-c\",\"text\":\"hi\"}"); // carol not in C
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"room\":\"room-c\",\"text\":\"Still in C\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("Still in C")));
        } finally {
            server.stop();
        }
    }

    @Test
    void privateE2eeRoomRoutesCiphertextOnlyAndSupportsPrivacyToggle() throws Exception {
        AtomicInteger fetches = new AtomicInteger();
        LinkPreviews trackingPreviews = new LinkPreviews(uri -> {
            fetches.incrementAndGet();
            return new Protocol.LinkPreview(uri.toString(), "Example", "Leaked", "Desc", null);
        });
        WebChatServer server = new WebChatServer(new MessageGuard(), trackingPreviews);
        FakeEndpoint alice = new FakeEndpoint("alice");
        FakeEndpoint bob = new FakeEndpoint("bob");
        try {
            // Public room cannot enable E2EE
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"public-fail\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"e2ee\":true}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("private")));

            // Private invite-only room with E2EE opens cleanly and sets e2ee=true in welcome
            alice.sent.clear();
            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"e2ee-vault\",\"username\":\"alice\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\",\"privateRoom\":true,\"e2ee\":true}");
            awaitWelcome(alice);
            String welcomeJson = alice.sent.stream().filter(s -> s.contains("\"type\":\"welcome\"")).findFirst().orElseThrow();
            assertTrue(welcomeJson.contains("\"e2ee\":true"));

            // Invite bob
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"create-invite\"}");
            String inviteJson = alice.sent.stream().filter(s -> s.contains("\"type\":\"invite-created\"")).findFirst().orElseThrow();
            String token = inviteJson.replaceAll(".*\"invite\":\"([^\"]+)\".*", "$1");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"e2ee-vault\",\"username\":\"bob\",\"token\":\"token-bob-123456\",\"invite\":\"" + token + "\"}");
            awaitWelcome(bob);

            // Plaintext chat / pm / edit are rejected in an E2EE room
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"https://secret.invalid plain text\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"error\"") && s.contains("end-to-end encryption")));
            assertEquals(0, fetches.get());

            // Valid ciphertext envelopes (including >2000-char encrypted body + encrypted edit) are routed intact
            byte[] key = E2ee.generateKey();
            String secretUrlText = "Check https://internal.local " + "x".repeat(1600);
            String cipher = E2ee.encrypt(key, "e2ee-vault", "chat", "alice", "", secretUrlText);
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"" + cipher + "\"}");
            String routedChat = bob.sent.stream().filter(s -> s.contains("\"type\":\"chat\"")).findFirst().orElseThrow();
            assertTrue(routedChat.contains(cipher));
            assertEquals(0, fetches.get());

            String msgId = routedChat.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"edit\",\"id\":\"" + msgId + "\",\"text\":\"plain edit\"}");
            assertTrue(alice.sent.stream().anyMatch(s -> s.contains("\"type\":\"error\"") && s.contains("end-to-end encryption")));

            String editedCipher = E2ee.encrypt(key, "e2ee-vault", "chat", "alice", "", "Edited secret");
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"edit\",\"id\":\"" + msgId + "\",\"text\":\"" + editedCipher + "\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"update\"") && s.contains(editedCipher)));

            // Owner can toggle E2EE off via privacy request while staying private
            alice.sent.clear();
            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"privacy\",\"private\":true,\"e2ee\":false}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("\"type\":\"privacy\"") && s.contains("\"e2ee\":false")));

            bob.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"Now plaintext works\"}");
            assertTrue(bob.sent.stream().anyMatch(s -> s.contains("Now plaintext works")));
        } finally {
            server.stop();
        }
    }

    @Test
    void healthAndMetricsTrackOperationalCountersWithoutLeakingRoomOrUserPii() throws Exception {
        WebChatServer server = new WebChatServer(new MessageGuard(), new LinkPreviews());
        FakeEndpoint alice = new FakeEndpoint("alice-metrics");
        FakeEndpoint bob = new FakeEndpoint("bob-metrics");
        FakeEndpoint intruder = new FakeEndpoint("intruder-metrics");
        try {
            Protocol.HealthStatus beforeStop = server.healthSnapshot();
            assertEquals("up", beforeStop.checks().get("schedulers"));

            server.handleMessage(alice.ctx,
                    "{\"type\":\"join\",\"room\":\"secretpubname\",\"username\":\"alice_secret\",\"token\":\"token-alice-1234\",\"lifetime\":\"1h\"}");
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"secretprivname\",\"username\":\"bob_secret\",\"token\":\"token-bob-123456\",\"lifetime\":\"1h\",\"privateRoom\":true,\"password\":\"superpass99\",\"e2ee\":true}");
            awaitWelcome(bob);
            server.handleMessage(bob.ctx,
                    "{\"type\":\"join\",\"room\":\"secretpubname\",\"username\":\"bob_secret\",\"token\":\"token-bob-123456\"}");

            // Failed auth attempt on private room
            server.handleMessage(intruder.ctx,
                    "{\"type\":\"join\",\"room\":\"secretprivname\",\"username\":\"mallory\",\"token\":\"token-mal-1234\",\"password\":\"wrongpass1\"}");
            long errDeadline = System.currentTimeMillis() + 3_000L;
            while (System.currentTimeMillis() < errDeadline
                    && intruder.sent.stream().noneMatch(s -> s.contains("\"type\":\"error\""))) {
                Thread.sleep(20);
            }

            // Public chat, PM, and edit in public room
            alice.sent.clear();
            server.handleMessage(alice.ctx, "{\"type\":\"chat\",\"text\":\"hello world\"}");
            String chatJson = alice.sent.stream().filter(s -> s.contains("\"type\":\"chat\"")).findFirst().orElseThrow();
            String msgId = chatJson.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
            server.handleMessage(alice.ctx, "{\"type\":\"pm\",\"to\":\"bob_secret\",\"text\":\"hi\"}");
            server.handleMessage(alice.ctx, "{\"type\":\"edit\",\"id\":\"" + msgId + "\",\"text\":\"hello edited\"}");

            Protocol.MetricsSnapshot snap = server.metricsSnapshot();
            assertEquals(1, snap.publicRooms());
            assertEquals(1, snap.privateRooms());
            assertEquals(1, snap.e2eeRooms());
            assertEquals(3, snap.activeRoomMemberships());
            assertTrue(snap.messagesChat() >= 1);
            assertTrue(snap.messagesPm() >= 1);
            assertTrue(snap.messagesEdited() >= 1);
            assertTrue(snap.authFailures() >= 1);

            String prom = server.prometheusMetrics();
            assertTrue(prom.contains("wisp_rooms_active{visibility=\"public\"} 1"));
            assertTrue(prom.contains("wisp_rooms_active{visibility=\"private\"} 1"));
            assertTrue(prom.contains("wisp_rooms_e2ee_active 1"));
            assertTrue(prom.contains("wisp_messages_routed_total{kind=\"chat\"} "));
            assertTrue(prom.contains("wisp_rate_limited_total{scope=\"auth\"} "));
            assertFalse(prom.contains("secretpubname"));
            assertFalse(prom.contains("secretprivname"));
            assertFalse(prom.contains("alice_secret"));
            assertFalse(prom.contains("bob_secret"));
            assertFalse(prom.contains("mallory"));

            String renderYaml = java.nio.file.Files.readString(java.nio.file.Path.of("render.yaml"));
            assertTrue(renderYaml.contains("healthCheckPath: /healthz"));
        } finally {
            server.stop();
        }
        Protocol.HealthStatus afterStop = server.healthSnapshot();
        assertEquals("down", afterStop.checks().get("schedulers"));
        assertEquals("degraded", afterStop.status());
    }

    private static void awaitWelcome(FakeEndpoint endpoint) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3_000L;
        while (System.currentTimeMillis() < deadline) {
            if (endpoint.sent.stream().anyMatch(s -> s.contains("\"type\":\"welcome\""))) {
                return;
            }
            Thread.sleep(10L);
        }
        throw new AssertionError("Timed out waiting for welcome frame: " + endpoint.sent);
    }
}
