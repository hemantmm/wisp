package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatClientTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Test
    void parseUriAndRoomSupportsUrlsHostPortAndRoomOnlyArgs() {
        assertEquals(URI.create("ws://localhost:8080/ws"), ChatClient.parseUri(new String[0]));
        assertEquals("general", ChatClient.parseRoom(new String[0]));

        assertEquals(URI.create("ws://localhost:8080/ws"), ChatClient.parseUri(new String[]{"engineering"}));
        assertEquals("engineering", ChatClient.parseRoom(new String[]{"engineering"}));

        assertEquals(URI.create("wss://chat.example.com/ws#vault"),
                ChatClient.parseUri(new String[]{"wss://chat.example.com/ws#vault"}));
        assertEquals("vault", ChatClient.parseRoom(new String[]{"wss://chat.example.com/ws#vault"}));
        assertEquals("ops", ChatClient.parseRoom(new String[]{"ws://localhost:8080/ws?room=ops"}));

        assertEquals(URI.create("wss://example.com:443/ws"),
                ChatClient.parseUri(new String[]{"example.com", "443", "#design"}));
        assertEquals("design", ChatClient.parseRoom(new String[]{"example.com", "443", "#design"}));
    }

    @Test
    void handleWelcomeReplacedAndHistorySeenBatch() throws Exception {
        RecordingWebSocket ws = new RecordingWebSocket();
        ChatClient client = new ChatClient("general");
        client.setWebSocketForTest(ws);

        String welcomeJson = MAPPER.writeValueAsString(Map.of(
                "type", "welcome",
                "room", "engineering",
                "username", "alice",
                "role", "owner",
                "private", true,
                "users", List.of("alice", "bob"),
                "history", List.of(
                        Map.of("id", "m1", "type", "chat", "from", "bob", "text", "hello"),
                        Map.of("id", "m2", "type", "chat", "from", "alice", "text", "self"),
                        Map.of("id", "m3", "type", "chat", "from", "bob", "text", "gone", "deleted", true)
                )
        ));
        client.handle(welcomeJson);

        assertTrue(client.isJoined());
        assertEquals("engineering", client.currentRoom());
        assertEquals("owner", client.role());
        assertEquals("m1", client.resolveMessageId("#1"));
        assertEquals(1, ws.sent.size());
        assertEquals("seen", ws.sent.get(0).get("type"));
        assertEquals(List.of("m1"), ws.sent.get(0).get("ids"));

        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "replaced",
                "room", "engineering",
                "text", "You connected from another tab."
        )));
        assertFalse(client.isJoined());
    }

    @Test
    void handleCommandDispatchesChatReplyEditDeleteAndRoomCommands() throws Exception {
        RecordingWebSocket ws = new RecordingWebSocket();
        ChatClient client = new ChatClient("general");
        client.setWebSocketForTest(ws);

        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "welcome",
                "room", "general",
                "username", "alice",
                "role", "owner",
                "users", List.of("alice", "bob"),
                "history", List.of(
                        Map.of("id", "pub-1", "type", "chat", "from", "bob", "text", "hi all"),
                        Map.of("id", "pm-1", "type", "pm", "from", "bob", "to", "alice", "text", "secret")
                )
        )));
        ws.sent.clear();

        assertFalse(client.handleCommand("Hello room"));
        assertEquals(Map.of("type", "chat", "text", "Hello room"), ws.sent.get(0));

        assertFalse(client.handleCommand("/reply #1 Sounds good"));
        assertEquals(Map.of("type", "chat", "text", "Sounds good", "replyTo", "pub-1"), ws.sent.get(1));

        assertFalse(client.handleCommand("/reply #2 Got it"));
        assertEquals(Map.of("type", "pm", "to", "bob", "text", "Got it", "replyTo", "pm-1"), ws.sent.get(2));

        assertFalse(client.handleCommand("/edit #1 Updated"));
        assertEquals(Map.of("type", "edit", "id", "pub-1", "text", "Updated"), ws.sent.get(3));

        assertFalse(client.handleCommand("/react #1 👍"));
        assertEquals(Map.of("type", "react", "id", "pub-1", "emoji", "👍"), ws.sent.get(4));

        assertFalse(client.handleCommand("/delete #1"));
        assertEquals(Map.of("type", "delete", "id", "pub-1"), ws.sent.get(5));

        assertFalse(client.handleCommand("/join #design secretpass99"));
        assertEquals("general", client.currentRoom());
        assertEquals("join", ws.sent.get(6).get("type"));
        assertEquals("design", ws.sent.get(6).get("room"));
        assertEquals("secretpass99", ws.sent.get(6).get("access"));

        assertFalse(client.handleCommand("/transfer bob"));
        assertEquals(Map.of("type", "transfer", "to", "bob"), ws.sent.get(7));

        assertTrue(client.handleCommand("/quit"));
    }

    @Test
    void rejectedSwitchKeepsConfirmedRoomAndAccessRetriesTheDestination() throws Exception {
        RecordingWebSocket ws = new RecordingWebSocket();
        ChatClient client = new ChatClient("general");
        client.setWebSocketForTest(ws);
        client.handle("""
                {"type":"welcome","room":"general","username":"alice"}
                """);

        client.handleCommand("/join vault wrong-password");
        client.handle("""
                {"type":"error","text":"This room is private."}
                """);
        assertTrue(client.isJoined());
        assertEquals("general", client.currentRoom());
        client.handleCommand("Still in general");
        assertEquals(Map.of("type", "chat", "text", "Still in general"), ws.sent.get(1));

        client.handleCommand("/access new-password");
        assertEquals("vault", ws.sent.get(2).get("room"));
        assertEquals("new-password", ws.sent.get(2).get("access"));
        assertEquals("general", client.currentRoom());
        client.handle("""
                {"type":"welcome","room":"vault","username":"alice"}
                """);
        assertEquals("vault", client.currentRoom());

        client.handleCommand("/switch design other-password");
        RecordingWebSocket reconnected = new RecordingWebSocket();
        client.onOpen(reconnected);
        assertEquals("vault", reconnected.sent.get(0).get("room"));
        assertNull(reconnected.sent.get(0).get("access"));
    }

    @Test
    void rememberEvictsOldestShortIdsPastHistoryLimit() {
        ChatClient client = new ChatClient("general");
        for (int i = 1; i <= MessageGuard.HISTORY_LIMIT + 5; i++) {
            client.remember(Protocol.MessagePayload.chat(
                    "general", "id-" + i, "alice", "member", "msg " + i, null, null, null));
        }
        // Oldest short IDs (1..5) were evicted, so #1 falls back to raw "#1" instead of stale id-1
        assertEquals("#1", client.resolveMessageId("#1"));
        assertEquals("id-" + (MessageGuard.HISTORY_LIMIT + 5),
                client.resolveMessageId("#" + (MessageGuard.HISTORY_LIMIT + 5)));
    }

    @Test
    void parseArgsSupportsCliFlagsAndPositionalArgs() {
        ChatClient.CliOptions opts = ChatClient.parseArgs(new String[]{
                "--user", "alice",
                "--lifetime=24h",
                "--private",
                "--password", "secretpass99",
                "--no-color",
                "engineering"
        });
        assertEquals("alice", opts.username());
        assertEquals("24h", opts.lifetime());
        assertTrue(opts.privateRoom());
        assertEquals("secretpass99", opts.password());
        assertTrue(opts.noColor());
        assertEquals("engineering", opts.room());
        assertEquals(URI.create("ws://localhost:8080/ws"), opts.serverUri());

        ChatClient.CliOptions hostPortRoom = ChatClient.parseArgs(new String[]{
                "--user=bob", "chat.example.com", "8443", "#ops"
        });
        assertEquals("bob", hostPortRoom.username());
        assertEquals("ops", hostPortRoom.room());
        assertEquals(URI.create("ws://chat.example.com:8443/ws"), hostPortRoom.serverUri());

        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(new String[]{"--lifetime", "7d"}));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(new String[]{"--user", "bad name"}));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(new String[]{"--unknown"}));
    }

    @Test
    void parseArgsSupportsEnvStdinAndPromptPasswords() throws Exception {
        Map<String, String> envWithPass = Map.of(ChatClient.PASSWORD_ENV_VAR, "env-secret-99");
        ChatClient.CliOptions envOpts = ChatClient.parseArgs(
                new String[]{"--private", "vault"},
                envWithPass::get,
                () -> { throw new AssertionError("prompter should not run"); },
                new ByteArrayInputStream(new byte[0]));
        assertEquals("env-secret-99", envOpts.password());

        // Explicit --password overrides WISP_PASSWORD
        ChatClient.CliOptions overrideOpts = ChatClient.parseArgs(
                new String[]{"--password", "cli-secret-88", "vault"},
                envWithPass::get,
                () -> null,
                new ByteArrayInputStream(new byte[0]));
        assertEquals("cli-secret-88", overrideOpts.password());

        // --password-stdin reads a single line and leaves remaining stdin unread for inputLoop
        ByteArrayInputStream stdinStream = new ByteArrayInputStream(
                "stdin-secret-77\r\nhello after\n".getBytes(StandardCharsets.UTF_8));
        ChatClient.CliOptions stdinOpts = ChatClient.parseArgs(
                new String[]{"--password-stdin", "vault"},
                k -> null,
                () -> null,
                stdinStream);
        assertEquals("stdin-secret-77", stdinOpts.password());
        assertEquals("hello after\n", new String(stdinStream.readAllBytes(), StandardCharsets.UTF_8));

        // --password-prompt invokes prompter interactively
        ChatClient.CliOptions promptOpts = ChatClient.parseArgs(
                new String[]{"--password-prompt", "vault"},
                k -> null,
                () -> "prompt-secret-66",
                new ByteArrayInputStream(new byte[0]));
        assertEquals("prompt-secret-66", promptOpts.password());

        // --help skips prompting/stdin even when --password-prompt is supplied
        ChatClient.CliOptions helpOpts = ChatClient.parseArgs(
                new String[]{"--password-prompt", "--help"},
                k -> null,
                () -> { throw new AssertionError("prompter should not run with --help"); },
                new ByteArrayInputStream(new byte[0]));
        assertTrue(helpOpts.showHelp());

        // Validation and mutual-exclusivity errors
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(
                new String[]{"--password", "secretpass99", "--password-stdin"},
                k -> null, () -> null, new ByteArrayInputStream("otherpass99\n".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(
                new String[]{"--password-prompt", "--password-stdin"},
                k -> null, () -> "secretpass99", new ByteArrayInputStream("otherpass99\n".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(
                new String[]{"--password-stdin"},
                k -> null, () -> null, new ByteArrayInputStream(new byte[0])));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(
                new String[]{"--password-prompt"},
                k -> null, () -> "short", new ByteArrayInputStream(new byte[0])));
        assertThrows(IllegalArgumentException.class, () -> ChatClient.parseArgs(
                new String[]{"vault"},
                Map.of(ChatClient.PASSWORD_ENV_VAR, "short")::get,
                () -> null,
                new ByteArrayInputStream(new byte[0])));
    }

    @Test
    void cliFlagsPopulateInitialJoinAndClearAfterWelcome() throws Exception {
        ChatClient.CliOptions opts = ChatClient.parseArgs(new String[]{
                "--user", "alice", "--lifetime", "1h", "--private", "--password", "secretpass99", "vault"
        });
        RecordingWebSocket ws = new RecordingWebSocket();
        ChatClient client = new ChatClient(opts, null, null);
        client.onOpen(ws);

        assertEquals(1, ws.sent.size());
        Map<String, Object> join = ws.sent.get(0);
        assertEquals("join", join.get("type"));
        assertEquals("vault", join.get("room"));
        assertEquals("alice", join.get("username"));
        assertEquals("1h", join.get("lifetime"));
        assertEquals(true, join.get("privateRoom"));
        assertEquals("secretpass99", join.get("password"));

        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "welcome",
                "room", "vault",
                "username", "alice",
                "role", "owner",
                "private", true,
                "users", List.of("alice")
        )));
        Protocol.JoinRequest nextJoin = client.joinPayload("lobby", "alice", "");
        assertNull(nextJoin.privateRoom());
        assertNull(nextJoin.password());
    }

    @Test
    void ansiColorsEmitForColoredClientAndAreOmittedWithNoColor() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream coloredBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(coloredBuf, true, StandardCharsets.UTF_8));
            ChatClient colored = new ChatClient(
                    ChatClient.parseArgs(new String[]{"general"}), null, null, key -> null);
            emitSampleMessages(colored);
            String coloredOut = coloredBuf.toString(StandardCharsets.UTF_8);
            assertTrue(coloredOut.contains("\u001B["), "Expected ANSI escapes when color is enabled");

            ByteArrayOutputStream emptyEnvBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(emptyEnvBuf, true, StandardCharsets.UTF_8));
            ChatClient emptyNoColor = new ChatClient(
                    ChatClient.parseArgs(new String[]{"general"}),
                    null,
                    null,
                    key -> "NO_COLOR".equals(key) ? "" : null);
            emitSampleMessages(emptyNoColor);
            assertTrue(emptyEnvBuf.toString(StandardCharsets.UTF_8).contains("\u001B["),
                    "Expected ANSI escapes when NO_COLOR is empty");

            ByteArrayOutputStream plainBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(plainBuf, true, StandardCharsets.UTF_8));
            ChatClient plain = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null, key -> null);
            emitSampleMessages(plain);
            String plainOut = plainBuf.toString(StandardCharsets.UTF_8);
            assertFalse(plainOut.contains("\u001B["), "Expected no ANSI escapes with --no-color");
            assertTrue(plainOut.contains("[PM from bob] psst"));
            assertTrue(plainOut.contains("* bob joined"));

            ByteArrayOutputStream envPlainBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(envPlainBuf, true, StandardCharsets.UTF_8));
            ChatClient envPlain = new ChatClient(
                    ChatClient.parseArgs(new String[]{"general"}),
                    null,
                    null,
                    key -> "NO_COLOR".equals(key) ? "1" : null);
            emitSampleMessages(envPlain);
            String envPlainOut = envPlainBuf.toString(StandardCharsets.UTF_8);
            assertFalse(envPlainOut.contains("\u001B["), "Expected no ANSI escapes with NO_COLOR=1");
            assertTrue(envPlainOut.contains("[PM from bob] psst"));
            assertTrue(envPlainOut.contains("* bob joined"));
        } finally {
            System.setOut(origOut);
        }
    }

    private static void emitSampleMessages(ChatClient client) throws Exception {
        client.setWebSocketForTest(new RecordingWebSocket());
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "welcome", "room", "general", "username", "alice", "role", "owner", "users", List.of("alice"))));
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "chat", "id", "c1", "from", "bob", "text", "hello")));
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "pm", "id", "p1", "from", "bob", "to", "alice", "text", "psst")));
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "system", "text", "bob joined")));
    }

    @Test
    void autoReconnectRetriesAfterDisconnectButStopsWhenReplaced() throws Exception {
        CountDownLatch reconnected = new CountDownLatch(1);
        RecordingWebSocket ws1 = new RecordingWebSocket();
        RecordingWebSocket ws2 = new RecordingWebSocket();
        ChatClient[] holder = new ChatClient[1];
        holder[0] = new ChatClient(
                ChatClient.parseArgs(new String[]{"--user", "alice", "--no-color", "general"}),
                null,
                uri -> {
                    holder[0].onOpen(ws2);
                    reconnected.countDown();
                    return CompletableFuture.completedFuture(ws2);
                });

        ChatClient client = holder[0];
        client.onOpen(ws1);
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "welcome", "room", "general", "username", "alice", "role", "owner", "users", List.of("alice"))));

        // Unexpected close triggers reconnect within backoff window (~500ms)
        client.onClose(ws1, 1006, "abnormal");
        assertTrue(client.isReconnecting());
        assertTrue(reconnected.await(3, TimeUnit.SECONDS));
        assertFalse(client.isReconnecting());
        assertEquals("join", ws2.sent.get(0).get("type"));

        // Replaced session disables auto-reconnect
        client.handle(MAPPER.writeValueAsString(Map.of(
                "type", "replaced", "room", "general", "text", "Moved to another tab.")));
        client.onClose(ws2, 1000, "Moved to another tab");
        assertFalse(client.isReconnecting());
    }

    @Test
    void displaysSenderRoleLinkPreviewsAndReportsInvalidServerMessages() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(new RecordingWebSocket());

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "general", "username", "alice", "role", "member", "users", List.of("alice", "bob"))));
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat",
                    "id", "c1",
                    "from", "bob",
                    "fromRole", "owner",
                    "text", "Check https://example.com")));
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "update",
                    "messageType", "chat",
                    "id", "c1",
                    "from", "bob",
                    "fromRole", "owner",
                    "text", "Check https://example.com",
                    "preview", Map.of(
                            "url", "https://example.com",
                            "site", "example.com",
                            "title", "Example Domain",
                            "description", "Illustrative examples"))));
            client.handle("{not-valid-json");
            client.handle(MAPPER.writeValueAsString(Map.of("type", "room-seq", "room", "other", "messageSeq", 4)));
            client.handle(MAPPER.writeValueAsString(Map.of("type", "mystery")));

            String out = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(out.contains("[bob (owner)] Check https://example.com"));
            assertTrue(out.contains("Preview: Example Domain (example.com)"));
            assertTrue(out.contains("Illustrative examples"));
            assertTrue(out.contains("Received invalid server message:"));
            assertTrue(out.contains("Unknown server message type: mystery"));
            assertFalse(out.contains("room-seq"));
            assertFalse(out.contains("{not-valid-json"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void onTextReassemblesClearsOnOpenAndDropsOversizedFragments() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws1 = new RecordingWebSocket();
            RecordingWebSocket ws2 = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--user", "alice", "--no-color", "general"}), null, null);
            client.onOpen(ws1);

            // Partial fragment on old socket must be cleared when a new socket opens
            client.onText(ws1, "{\"type\":\"chat\",\"text\":\"stale", false);
            client.onOpen(ws2);
            // Stale socket fragments after replacement are ignored
            client.onText(ws1, "ignored\"}", true);

            String chatJson = MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "id", "c1", "from", "bob", "text", "split message"));
            int mid = chatJson.length() / 2;
            client.onText(ws2, chatJson.substring(0, mid), false);
            client.onText(ws2, chatJson.substring(mid), true);

            // Oversized fragmented message is dropped without breaking subsequent valid messages
            String chunk = "x".repeat(ChatClient.MAX_INCOMING_MESSAGE_CHARS / 2 + 10);
            client.onText(ws2, "{\"type\":\"chat\",\"text\":\"" + chunk, false);
            client.onText(ws2, chunk + "\"}", true);

            client.onText(ws2, MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "id", "c2", "from", "bob", "text", "recovered")), true);

            String out = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(out.contains("[bob] split message"));
            assertTrue(out.contains("Received oversized server message."));
            assertTrue(out.contains("[bob] recovered"));
            assertFalse(out.contains("stale"));
            assertFalse(out.contains("ignored"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void sendsFramesInOrderAndReportsAsyncSendFailures() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            ManualWebSocket ws = new ManualWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);

            List<Map<String, Object>> history = new ArrayList<>();
            for (int i = 1; i <= 65; i++) {
                history.add(Map.of("id", "m" + i, "type", "chat", "from", "bob", "text", "hi " + i));
            }
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "member",
                    "users", List.of("alice", "bob"),
                    "history", history
            )));

            // Only the first seen batch (30 IDs) is in flight until its future completes
            assertEquals(1, ws.sent.size());
            assertEquals(1, ws.maxInFlight);
            assertEquals("seen", ws.sent.get(0).get("type"));
            assertEquals(30, ((List<?>) ws.sent.get(0).get("ids")).size());
            assertEquals("m1", ((List<?>) ws.sent.get(0).get("ids")).get(0));

            // Failing the first send reports the error and advances to batch 2 in order
            ws.futures.get(0).completeExceptionally(new IOException("write boom"));
            assertEquals(2, ws.sent.size());
            assertEquals(1, ws.maxInFlight);
            assertEquals(30, ((List<?>) ws.sent.get(1).get("ids")).size());
            assertEquals("m31", ((List<?>) ws.sent.get(1).get("ids")).get(0));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Failed to send message: write boom"));

            ws.futures.get(1).complete(ws);
            assertEquals(3, ws.sent.size());
            assertEquals(1, ws.maxInFlight);
            assertEquals(5, ((List<?>) ws.sent.get(2).get("ids")).size());
            assertEquals("m61", ((List<?>) ws.sent.get(2).get("ids")).get(0));

            ws.futures.get(2).complete(ws);
            assertEquals(0, ws.activeFutures());
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void reportsSyncSendFailureAndIgnoresStaleSocketFailure() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            ManualWebSocket ws1 = new ManualWebSocket();
            ws1.failNextSync = new IllegalStateException("broken pipe");
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws1);

            assertFalse(client.handleCommand("first"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Failed to send message: broken pipe"));

            // Next send still succeeds after synchronous failure
            assertFalse(client.handleCommand("second"));
            assertEquals(1, ws1.sent.size());
            assertEquals("second", ws1.sent.get(0).get("text"));

            // Replacing the socket suppresses late failure notifications from the old socket
            ManualWebSocket ws2 = new ManualWebSocket();
            client.onOpen(ws2);
            ws1.futures.get(0).completeExceptionally(new IOException("stale socket error"));
            assertFalse(outBuf.toString(StandardCharsets.UTF_8).contains("stale socket error"));

            assertFalse(client.handleCommand("third"));
            assertEquals(1, ws2.sent.size());
            assertEquals("third", ws2.sent.get(0).get("text"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void searchFilterAndExportCommandsWorkAcrossRecentMessages(@TempDir Path tempDir) throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);

            // Empty history refuses export gracefully
            Path emptyExport = tempDir.resolve("empty.md");
            assertFalse(client.handleCommand("/export md " + emptyExport));
            assertFalse(Files.exists(emptyExport));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("No messages to export"));
            outBuf.reset();

            String welcome = MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "member",
                    "users", List.of("alice", "bob", "carol"),
                    "history", List.of(
                            Map.of("type", "chat", "id", "c1", "from", "bob",
                                    "text", "Deploying build v1", "time", "2026-12-26T10:00:00Z"),
                            Map.of("type", "pm", "id", "c2", "from", "carol", "to", "alice",
                                    "text", "secret deploy token", "time", "2026-12-26T10:01:00Z"),
                            Map.of("type", "chat", "id", "c3", "from", "bob",
                                    "text", "hey @alice check this", "time", "2026-12-26T10:02:00Z"),
                            Map.of("type", "chat", "id", "c4", "from", "alice",
                                    "text", "pinging @bob", "time", "2026-12-26T10:03:00Z"),
                            Map.of("type", "chat", "id", "c5", "from", "carol",
                                    "text", "Guide at https://example.com/guide", "time", "2026-12-26T10:04:00Z")
                    )));
            client.handle(welcome);
            outBuf.reset();

            // /search filters case-insensitively
            assertFalse(client.handleCommand("/search deploy"));
            String searchOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(searchOut.contains("Matches for \"deploy\" (2)"));
            assertTrue(searchOut.contains("[#1] [bob] Deploying build v1"));
            assertTrue(searchOut.contains("[#2] [PM from carol] secret deploy token"));
            assertFalse(searchOut.contains("hey @alice check this"));
            outBuf.reset();

            // /filter whispers
            assertFalse(client.handleCommand("/filter whispers"));
            String whisperOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(whisperOut.contains("[#2] [PM from carol] secret deploy token"));
            assertFalse(whisperOut.contains("Deploying build v1"));
            outBuf.reset();

            // /filter mentions (only incoming mentions of alice)
            assertFalse(client.handleCommand("/filter mentions"));
            String mentionOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(mentionOut.contains("[#3] [bob] hey @alice check this"));
            assertFalse(mentionOut.contains("pinging @bob"));
            outBuf.reset();

            // /filter links
            assertFalse(client.handleCommand("/filter links"));
            String linksOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(linksOut.contains("[#5] [carol] Guide at https://example.com/guide"));
            assertFalse(linksOut.contains("Deploying build v1"));
            outBuf.reset();

            // /export Markdown
            Path mdFile = tempDir.resolve("transcript.md");
            assertFalse(client.handleCommand("/export md " + mdFile));
            assertTrue(Files.exists(mdFile));
            String md = Files.readString(mdFile, StandardCharsets.UTF_8);
            assertTrue(md.contains("# #general transcript"));
            assertTrue(md.contains("### bob"));
            assertTrue(md.contains("Deploying build v1"));
            assertTrue(md.contains("whisper from carol"));
            assertTrue(md.contains("secret deploy token"));

            // /export JSON
            Path jsonFile = tempDir.resolve("transcript.json");
            assertFalse(client.handleCommand("/export json " + jsonFile));
            assertTrue(Files.exists(jsonFile));
            Map<String, Object> exported = MAPPER.readValue(Files.readString(jsonFile, StandardCharsets.UTF_8), MAP_TYPE);
            assertEquals("general", exported.get("room"));
            assertEquals(5, exported.get("count"));
            assertEquals(5, ((List<?>) exported.get("messages")).size());

            // After room ends (joined becomes false), /export still saves recent messages
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "ended",
                    "room", "general",
                    "text", "This room ended.")));
            assertFalse(client.isJoined());
            Path afterEndFile = tempDir.resolve("after-end.md");
            assertFalse(client.processInputLine("/export md " + afterEndFile));
            assertTrue(Files.exists(afterEndFile));
            assertTrue(Files.readString(afterEndFile, StandardCharsets.UTF_8).contains("Deploying build v1"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void typingPayloadsPrintWithCooldownAndResetWhenMessageArrives() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            long[] now = {1_000L};
            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}),
                    null, null, key -> null, () -> now[0]);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "users", List.of("alice", "bob", "carol"))));
            outBuf.reset();

            // Ignores own typing
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "typing", "room", "general", "from", "alice")));
            assertEquals("", outBuf.toString(StandardCharsets.UTF_8));

            // Prints public typing and suppresses duplicate within cooldown
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "typing", "room", "general", "from", "bob")));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("* bob is typing…"));
            outBuf.reset();

            now[0] += 2_000L;
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "typing", "room", "general", "from", "bob")));
            assertEquals("", outBuf.toString(StandardCharsets.UTF_8));

            // Message from bob clears cooldown; private whisper typing uses whisper phrasing
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "id", "m1", "from", "bob", "text", "hi")));
            outBuf.reset();

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "typing", "room", "general", "from", "bob", "to", "alice")));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("* bob is typing a whisper to you…"));
            outBuf.reset();

            // In sticky whisper mode to bob, carol's public typing is suppressed
            assertFalse(client.handleCommand("/whisper bob"));
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "typing", "room", "general", "from", "carol")));
            assertEquals("", outBuf.toString(StandardCharsets.UTF_8));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void stickyWhisperModeRoutesPlainLinesPausesOnDepartureAndExitsCleanly() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "users", List.of("alice", "Bob"))));
            ws.sent.clear();
            outBuf.reset();

            // Rejects self and unknown users
            assertFalse(client.handleCommand("/whisper alice"));
            assertFalse(client.handleCommand("/whisper nobody"));
            assertEquals(0, ws.sent.size());
            outBuf.reset();

            // Resolves canonical name (Bob) and sends plain text as private message
            assertFalse(client.handleCommand("/whisper bob"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("@Bob"));
            assertFalse(client.handleCommand("secret line"));
            assertEquals(1, ws.sent.size());
            assertEquals("pm", ws.sent.get(0).get("type"));
            assertEquals("Bob", ws.sent.get(0).get("to"));
            assertEquals("secret line", ws.sent.get(0).get("text"));

            // When Bob leaves, whisper pauses and plain text does NOT leak to public chat
            ws.sent.clear();
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "users",
                    "users", List.of("alice"))));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("whisper paused"));
            assertFalse(client.handleCommand("should not leak"));
            assertEquals(0, ws.sent.size());

            // When Bob rejoins, whisper resumes
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "users",
                    "users", List.of("alice", "Bob"))));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("whisper resumed"));
            assertFalse(client.handleCommand("back again"));
            assertEquals(1, ws.sent.size());
            assertEquals("pm", ws.sent.get(0).get("type"));
            assertEquals("Bob", ws.sent.get(0).get("to"));

            // /whisper off returns to public room chat
            ws.sent.clear();
            assertFalse(client.handleCommand("/whisper off"));
            assertFalse(client.handleCommand("hello room"));
            assertEquals(1, ws.sent.size());
            assertEquals("chat", ws.sent.get(0).get("type"));
            assertEquals("hello room", ws.sent.get(0).get("text"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void topicCommandDisplaysUpdatesAndClearsRoomTopic() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "owner",
                    "topic", "Welcome agenda",
                    "users", List.of("alice"))));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Topic: Welcome agenda"));
            ws.sent.clear();
            outBuf.reset();

            // /topic without args prints current topic locally
            assertFalse(client.handleCommand("/topic"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Topic for #general: Welcome agenda"));
            assertEquals(0, ws.sent.size());

            // /topic <text> sends topic update
            assertFalse(client.handleCommand("/topic Ship v2 today"));
            assertEquals(1, ws.sent.size());
            assertEquals("topic", ws.sent.get(0).get("type"));
            assertEquals("Ship v2 today", ws.sent.get(0).get("text"));

            // Server topic broadcast updates local topic
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "topic",
                    "room", "general",
                    "topic", "Ship v2 today",
                    "by", "alice")));
            outBuf.reset();
            assertFalse(client.handleCommand("/topic"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Topic for #general: Ship v2 today"));

            // /topic clear clears topic
            ws.sent.clear();
            assertFalse(client.handleCommand("/topic clear"));
            assertEquals("topic", ws.sent.get(0).get("type"));
            assertEquals("", ws.sent.get(0).get("text"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void pinUnpinAndPinsCommandsTrackAndManagePinnedMessages() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "owner",
                    "pins", List.of(Map.of("type", "chat", "id", "old-pin", "from", "alice", "text", "Old rule")),
                    "users", List.of("alice"),
                    "history", List.of(
                            Map.of("type", "chat", "id", "msg-1", "from", "alice", "text", "New note")))));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Pinned messages (1)"));
            ws.sent.clear();
            outBuf.reset();

            // /pins displays pins including rolled-off ones
            assertFalse(client.handleCommand("/pins"));
            String pinsOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(pinsOut.contains("Old rule"));
            outBuf.reset();

            // /pin <#num> sends pin request
            assertFalse(client.handleCommand("/pin #1"));
            assertEquals("pin", ws.sent.get(0).get("type"));
            assertEquals("msg-1", ws.sent.get(0).get("id"));

            // Server pins broadcast updates local pins and /unpin resolves rolled-off pin IDs too
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "pins",
                    "room", "general",
                    "pins", List.of(
                            Map.of("type", "chat", "id", "old-pin", "from", "alice", "text", "Old rule"),
                            Map.of("type", "chat", "id", "msg-1", "from", "alice", "text", "New note")))));
            ws.sent.clear();
            assertFalse(client.handleCommand("/unpin old-pin"));
            assertEquals("unpin", ws.sent.get(0).get("type"));
            assertEquals("old-pin", ws.sent.get(0).get("id"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void banSlowModeAndLockCommandsHandleRequestsAndServerBroadcasts() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "owner",
                    "slowModeSeconds", 10,
                    "locked", true,
                    "users", List.of("alice", "bob"))));
            String welcomeOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(welcomeOut.contains("Slow mode is enabled (10s"));
            assertTrue(welcomeOut.contains("This room is locked"));
            ws.sent.clear();
            outBuf.reset();

            // /ban, /unban, /bans
            assertFalse(client.handleCommand("/ban bob"));
            assertEquals("ban", ws.sent.get(0).get("type"));
            assertEquals("bob", ws.sent.get(0).get("to"));
            assertFalse(client.handleCommand("/bans"));
            assertEquals("bans", ws.sent.get(1).get("type"));
            assertFalse(client.handleCommand("/unban bob"));
            assertEquals("unban", ws.sent.get(2).get("type"));
            assertEquals("bob", ws.sent.get(2).get("to"));

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "bans",
                    "room", "general",
                    "bannedUsers", List.of("bob", "mallory"))));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Banned users in #general: bob, mallory"));

            // /slow inspect, set, off, and /lock /unlock
            ws.sent.clear();
            outBuf.reset();
            assertFalse(client.handleCommand("/slow"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("10s"));
            assertFalse(client.handleCommand("/slow 25"));
            assertEquals("slow", ws.sent.get(0).get("type"));
            assertEquals(25, ((Number) ws.sent.get(0).get("seconds")).intValue());
            assertFalse(client.handleCommand("/slow off"));
            assertEquals("slow", ws.sent.get(1).get("type"));
            assertEquals(0, ((Number) ws.sent.get(1).get("seconds")).intValue());
            assertFalse(client.handleCommand("/lock"));
            assertEquals("lock", ws.sent.get(2).get("type"));
            assertFalse(client.handleCommand("/unlock"));
            assertEquals("unlock", ws.sent.get(3).get("type"));

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "room-settings",
                    "room", "general",
                    "slowModeSeconds", 0,
                    "locked", false,
                    "by", "alice")));
            outBuf.reset();
            assertFalse(client.handleCommand("/slow"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("off"));

            // Receiving a banned notice does not prompt to rejoin
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "banned",
                    "room", "general",
                    "text", "You were banned from #general by mod.")));
            String banOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(banOut.contains("You were banned from #general by mod."));
            assertFalse(banOut.contains("Enter username to rejoin:"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void pollAndVoteCommandsCreatePollsRenderNumberedOptionsAndHandleUpdates() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "general",
                    "username", "alice",
                    "role", "member",
                    "users", List.of("alice", "bob"))));
            ws.sent.clear();
            outBuf.reset();

            // /poll parses quoted question + options and rejects incomplete usage
            assertFalse(client.handleCommand("/poll \"Solo?\" \"Only one\""));
            assertTrue(ws.sent.isEmpty());
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Usage: /poll"));
            outBuf.reset();

            assertFalse(client.handleCommand("/poll \"Lunch spot?\" \"Tacos\" \"Sushi\""));
            assertEquals(1, ws.sent.size());
            assertEquals("poll", ws.sent.get(0).get("type"));
            assertEquals("Lunch spot?", ws.sent.get(0).get("question"));
            assertEquals(List.of("Tacos", "Sushi"), ws.sent.get(0).get("options"));

            // Receiving poll broadcast renders numbered options + /vote #num hint
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat",
                    "id", "poll-1",
                    "from", "alice",
                    "text", "Lunch spot?",
                    "poll", Map.of(
                            "question", "Lunch spot?",
                            "options", List.of(
                                    Map.of("text", "Tacos", "votes", List.of()),
                                    Map.of("text", "Sushi", "votes", List.of()))))));
            String pollOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(pollOut.contains("1. Tacos"));
            assertTrue(pollOut.contains("2. Sushi"));
            assertTrue(pollOut.contains("Vote with: /vote #1 <1-2>"));

            // Out-of-range vote option is rejected locally; valid /vote #1 2 maps to 0-based index 1
            ws.sent.clear();
            assertFalse(client.handleCommand("/vote #1 5"));
            assertTrue(ws.sent.isEmpty());
            assertFalse(client.handleCommand("/vote #1 2"));
            assertEquals(1, ws.sent.size());
            assertEquals("vote", ws.sent.get(0).get("type"));
            assertEquals("poll-1", ws.sent.get(0).get("id"));
            assertEquals(1, ((Number) ws.sent.get(0).get("option")).intValue());

            // Update broadcast re-renders numbered vote counts cleanly without "Reactions: none"
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "update",
                    "messageType", "chat",
                    "room", "general",
                    "id", "poll-1",
                    "from", "alice",
                    "text", "Lunch spot?",
                    "poll", Map.of(
                            "question", "Lunch spot?",
                            "options", List.of(
                                    Map.of("text", "Tacos", "votes", List.of()),
                                    Map.of("text", "Sushi", "votes", List.of("alice")))))));
            String updateOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(updateOut.contains("2. Sushi — 1 vote (100%) (you) [alice]"));
            assertFalse(updateOut.contains("Reactions: none"));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void attachSnippetDownloadAndViewCommandsUseRoomAuthAndPrintCleanly(@TempDir Path tempDir) throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingHttpClient http = new RecordingHttpClient();
            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "vault"}), http, null);
            client.setWebSocketForTest(ws);
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome",
                    "room", "vault",
                    "username", "alice",
                    "role", "owner",
                    "users", List.of("alice", "bob"))));
            String expectedToken = client.joinPayload("vault", "alice", "").token();

            // /attach <path> [caption] uploads bytes with X-Wisp-* auth headers
            Path imageFile = tempDir.resolve("screen.png");
            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
            Files.write(imageFile, png);

            http.nextStatus = 201;
            http.nextBody = MAPPER.writeValueAsBytes(Map.of(
                    "messageId", "m-att-1",
                    "attachment", Map.of("id", "att-1", "kind", "image", "name", "screen.png", "mimeType", "image/png", "sizeBytes", 10)));
            assertFalse(client.handleCommand("/attach \"" + imageFile + "\" Check bug"));
            assertEquals(1, http.requests.size());
            assertEquals("POST", http.requests.get(0).method());
            assertEquals(URI.create("http://localhost:8080/attachments"), http.requests.get(0).uri());
            assertEquals(expectedToken, http.requests.get(0).headers().firstValue("X-Wisp-Token").orElse(null));
            assertEquals("vault", http.requests.get(0).headers().firstValue("X-Wisp-Room").orElse(null));
            assertEquals("alice", http.requests.get(0).headers().firstValue("X-Wisp-User").orElse(null));
            assertEquals("Check+bug", http.requests.get(0).headers().firstValue("X-Wisp-Caption").orElse(null));

            // /snippet sends inline text as snippet kind
            http.requests.clear();
            assertFalse(client.handleCommand("/snippet System.out.println(\"hello\");"));
            assertEquals(1, http.requests.size());
            assertEquals("snippet", http.requests.get(0).headers().firstValue("X-Wisp-Kind").orElse(null));

            // Receiving snippet message prints metadata, preview, and /view + /download hint
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat",
                    "id", "m-snip-1",
                    "from", "bob",
                    "text", "",
                    "attachment", Map.of(
                            "id", "att-snip-1",
                            "kind", "snippet",
                            "name", "Main.java",
                            "mimeType", "text/plain; charset=utf-8",
                            "sizeBytes", 2800,
                            "language", "java",
                            "lineCount", 42,
                            "preview", "public class Main {}"))));
            String msgOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(msgOut.contains("Main.java"));
            assertTrue(msgOut.contains("42 lines"));
            assertTrue(msgOut.contains("/view #1"));
            assertTrue(msgOut.contains("/download #1"));

            // /view #1 fetches and prints full snippet; /download #1 writes file cleanly
            http.requests.clear();
            http.nextStatus = 200;
            http.nextBody = "full line 1\nfull line 2\n".getBytes(StandardCharsets.UTF_8);
            outBuf.reset();
            assertFalse(client.handleCommand("/view #1"));
            assertEquals("GET", http.requests.get(0).method());
            assertEquals(URI.create("http://localhost:8080/attachments/att-snip-1?room=vault"), http.requests.get(0).uri());
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("full line 2"));

            Path outPath = tempDir.resolve("saved.java");
            assertFalse(client.handleCommand("/download #1 \"" + outPath + "\""));
            assertEquals("full line 1\nfull line 2\n", Files.readString(outPath));
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void multiRoomFocusCrossChannelAlertsAndPerRoomLeaveWorkCleanly() throws Exception {
        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient client = new ChatClient(
                    ChatClient.parseArgs(new String[]{"--no-color", "general"}), null, null);
            client.setWebSocketForTest(ws);

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "general", "username", "alice", "role", "owner", "users", List.of("alice", "bob"))));
            assertFalse(client.handleCommand("/join ops"));
            assertEquals("join", ws.sent.get(ws.sent.size() - 1).get("type"));
            assertEquals("ops", ws.sent.get(ws.sent.size() - 1).get("room"));

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "ops", "username", "alice", "role", "member", "users", List.of("alice", "carol"))));

            // /room shows both active room and joined rooms
            outBuf.reset();
            assertFalse(client.handleCommand("/room"));
            String roomOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(roomOut.contains("Current room: #ops"));
            assertTrue(roomOut.contains("#general"));
            assertTrue(roomOut.contains("#ops"));

            // Background #general @mention & whisper alert cleanly without sending "seen"
            ws.sent.clear();
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "general", "id", "bg-1", "from", "bob", "text", "Hey @alice check PR")));
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "pm", "room", "general", "id", "bg-2", "from", "bob", "to", "alice", "text", "psst")));
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "general", "id", "bg-3", "from", "bob", "text", "ordinary chatter")));
            assertTrue(ws.sent.isEmpty());
            String alertOut = outBuf.toString(StandardCharsets.UTF_8);
            assertTrue(alertOut.contains("[#general] Mention from bob: Hey @alice check PR"));
            assertTrue(alertOut.contains("[#general] [PM from bob] psst"));
            assertFalse(alertOut.contains("ordinary chatter"));

            // Re-focusing an already-joined room sends lightweight focus frame rather than fresh join
            ws.sent.clear();
            assertFalse(client.handleCommand("/join general"));
            assertEquals("focus", ws.sent.get(0).get("type"));
            assertEquals("general", ws.sent.get(0).get("room"));

            // /leave <room> leaves only that room and retains the other
            ws.sent.clear();
            assertFalse(client.handleCommand("/leave ops"));
            assertEquals("leave", ws.sent.get(0).get("type"));
            assertEquals("ops", ws.sent.get(0).get("room"));
            client.handle(MAPPER.writeValueAsString(Map.of("type", "left", "room", "ops", "text", "You left #ops.")));
            assertTrue(client.isJoined());
        } finally {
            System.setOut(origOut);
        }
    }

    @Test
    void e2eeUriFragmentPasswordDerivationEncryptsAndDecryptsMessagesAndEdits() throws Exception {
        byte[] fragKey = E2ee.generateKey();
        String fragKeyB64 = E2ee.encodeKey(fragKey);
        ChatClient.CliOptions urlOpts = ChatClient.parseArgs(new String[]{
                "--private", "--e2ee", "ws://localhost:8080/ws#vault&key=" + fragKeyB64
        });
        assertEquals("vault", urlOpts.room());
        assertTrue(urlOpts.privateRoom());
        assertTrue(urlOpts.e2ee());
        assertEquals(fragKeyB64, urlOpts.e2eeKey());

        PrintStream origOut = System.out;
        try {
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));

            RecordingWebSocket ws = new RecordingWebSocket();
            ChatClient.CliOptions passOpts = ChatClient.parseArgs(new String[]{
                    "--no-color", "--user", "alice", "--private", "--password", "secretpass99", "--e2ee", "vault"
            });
            ChatClient client = new ChatClient(passOpts, null, null);
            client.setWebSocketForTest(ws);

            Protocol.JoinRequest joinReq = client.joinPayload("vault", "alice", "");
            assertEquals(Boolean.TRUE, joinReq.e2ee());

            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "vault", "username", "alice", "role", "owner",
                    "private", true, "hasPassword", true, "e2ee", true, "users", List.of("alice", "bob"))));

            byte[] vaultKey = E2ee.deriveKeyFromPassword("vault", "secretpass99");

            // 1. Outgoing public chat, PM, reply, and edit are sent as ciphertext only
            ws.sent.clear();
            assertFalse(client.handleCommand("Hello @bob https://internal.local"));
            String sentChatText = String.valueOf(ws.sent.get(0).get("text"));
            assertTrue(E2ee.isEnvelope(sentChatText));
            assertEquals("Hello @bob https://internal.local",
                    E2ee.decrypt(vaultKey, "vault", "chat", "alice", "", sentChatText));

            ws.sent.clear();
            assertFalse(client.handleCommand("/msg bob Secret whisper"));
            String sentPmText = String.valueOf(ws.sent.get(0).get("text"));
            assertTrue(E2ee.isEnvelope(sentPmText));
            assertEquals("Secret whisper",
                    E2ee.decrypt(vaultKey, "vault", "pm", "alice", "bob", sentPmText));

            // Incoming encrypted message + reply quote + edit decrypt on display
            String bobCipher = E2ee.encrypt(vaultKey, "vault", "chat", "bob", "", "Hi Alice from CLI");
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "vault", "id", "m-bob-1", "from", "bob",
                    "text", bobCipher, "time", "2026-12-28T10:00:00Z")));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Hi Alice from CLI"));

            ws.sent.clear();
            assertFalse(client.handleCommand("/reply #1 Quoted secret"));
            String sentReplyCipher = String.valueOf(ws.sent.get(0).get("text"));
            assertEquals("Quoted secret", E2ee.decrypt(vaultKey, "vault", "chat", "alice", "", sentReplyCipher));

            // Own chat message recorded via server echo can be edited encrypted
            String aliceId = "m-alice-1";
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "vault", "id", aliceId, "from", "alice",
                    "text", sentChatText, "time", "2026-12-28T10:01:00Z")));
            ws.sent.clear();
            assertFalse(client.handleCommand("/edit #2 Updated secret"));
            String editCipher = String.valueOf(ws.sent.get(0).get("text"));
            assertEquals("edit", ws.sent.get(0).get("type"));
            assertEquals("Updated secret", E2ee.decrypt(vaultKey, "vault", "chat", "alice", "", editCipher));

            // Invite link includes URL-fragment &key=...
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "invite-created", "room", "vault", "invite", "inv-tok-1")));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8)
                    .contains("?invite=inv-tok-1#vault&key=" + E2ee.encodeKey(vaultKey)));

            // Switching to #general and receiving background encrypted @mention from #vault decrypts cleanly
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "general", "username", "alice", "role", "member", "users", List.of("alice"))));
            String bgMentionCipher = E2ee.encrypt(vaultKey, "vault", "chat", "bob", "", "Ping @alice in vault");
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "vault", "id", "m-bg-e2ee", "from", "bob", "text", bgMentionCipher)));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Ping @alice in vault"));

            // Joining a locked E2EE room #sealed without key hides body, then /e2ee key <key> unlocks buffered message
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "welcome", "room", "sealed", "username", "alice", "role", "member",
                    "private", true, "e2ee", true, "users", List.of("alice", "carol"))));
            String sealedCipher = E2ee.encrypt(fragKey, "sealed", "chat", "carol", "", "Top secret payload");
            outBuf.reset();
            client.handle(MAPPER.writeValueAsString(Map.of(
                    "type", "chat", "room", "sealed", "id", "m-sealed-1", "from", "carol", "text", sealedCipher)));
            assertFalse(outBuf.toString(StandardCharsets.UTF_8).contains("Top secret payload"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Encrypted message"));

            assertFalse(client.handleCommand("/e2ee key " + fragKeyB64));
            assertFalse(client.handleCommand("/search Top secret"));
            assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Top secret payload"));
        } finally {
            System.setOut(origOut);
        }
    }

    private static final class RecordingHttpClient extends HttpClient {
        final List<HttpRequest> requests = new ArrayList<>();
        int nextStatus = 200;
        byte[] nextBody = new byte[0];

        @Override public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override public Redirect followRedirects() { return Redirect.NEVER; }
        @Override public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override public SSLContext sslContext() { return null; }
        @Override public SSLParameters sslParameters() { return null; }
        @Override public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override public Version version() { return Version.HTTP_1_1; }
        @Override public Optional<Executor> executor() { return Optional.empty(); }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
            requests.add(request);
            byte[] bytes = nextBody;
            int status = nextStatus;
            HttpHeaders headers = HttpHeaders.of(Map.of(), (a, b) -> true);
            HttpResponse.ResponseInfo info = new HttpResponse.ResponseInfo() {
                @Override public int statusCode() { return status; }
                @Override public HttpHeaders headers() { return headers; }
                @Override public Version version() { return Version.HTTP_1_1; }
            };
            HttpResponse.BodySubscriber<T> subscriber = handler.apply(info);
            subscriber.onSubscribe(new Flow.Subscription() {
                @Override public void request(long n) {}
                @Override public void cancel() {}
            });
            if (bytes.length > 0) {
                subscriber.onNext(List.of(ByteBuffer.wrap(bytes)));
            }
            subscriber.onComplete();
            T parsedBody = subscriber.getBody().toCompletableFuture().join();
            return new HttpResponse<>() {
                @Override public int statusCode() { return status; }
                @Override public HttpRequest request() { return request; }
                @Override public Optional<HttpResponse<T>> previousResponse() { return Optional.empty(); }
                @Override public HttpHeaders headers() { return headers; }
                @Override public T body() { return parsedBody; }
                @Override public Optional<javax.net.ssl.SSLSession> sslSession() { return Optional.empty(); }
                @Override public URI uri() { return request.uri(); }
                @Override public Version version() { return Version.HTTP_1_1; }
            };
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> handler) {
            return CompletableFuture.completedFuture(send(request, handler));
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> handler,
                HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            return sendAsync(request, handler);
        }
    }

    private static final class ManualWebSocket implements WebSocket {
        private final List<Map<String, Object>> sent = new ArrayList<>();
        private final List<CompletableFuture<WebSocket>> futures = new ArrayList<>();
        private int maxInFlight;
        private RuntimeException failNextSync;

        int activeFutures() {
            return (int) futures.stream().filter(f -> !f.isDone()).count();
        }

        @Override
        public CompletableFuture<WebSocket> sendText(CharSequence data, boolean last) {
            if (failNextSync != null) {
                RuntimeException err = failNextSync;
                failNextSync = null;
                throw err;
            }
            maxInFlight = Math.max(maxInFlight, activeFutures() + 1);
            try {
                sent.add(MAPPER.readValue(data.toString(), MAP_TYPE));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            CompletableFuture<WebSocket> future = new CompletableFuture<>();
            futures.add(future);
            return future;
        }

        @Override
        public CompletableFuture<WebSocket> sendBinary(ByteBuffer data, boolean last) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPing(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPong(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendClose(int statusCode, String reason) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public void request(long n) {}

        @Override
        public String getSubprotocol() { return ""; }

        @Override
        public boolean isOutputClosed() { return false; }

        @Override
        public boolean isInputClosed() { return false; }

        @Override
        public void abort() {}
    }

    private static final class RecordingWebSocket implements WebSocket {
        private final List<Map<String, Object>> sent = new ArrayList<>();

        @Override
        public CompletableFuture<WebSocket> sendText(CharSequence data, boolean last) {
            try {
                sent.add(MAPPER.readValue(data.toString(), MAP_TYPE));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendBinary(ByteBuffer data, boolean last) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPing(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendPong(ByteBuffer message) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public CompletableFuture<WebSocket> sendClose(int statusCode, String reason) {
            return CompletableFuture.completedFuture(this);
        }

        @Override
        public void request(long n) {}

        @Override
        public String getSubprotocol() { return ""; }

        @Override
        public boolean isOutputClosed() { return false; }

        @Override
        public boolean isInputClosed() { return false; }

        @Override
        public void abort() {}
    }
}
