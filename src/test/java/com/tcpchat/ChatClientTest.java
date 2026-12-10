package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertEquals("design", client.currentRoom());
        assertEquals("join", ws.sent.get(6).get("type"));
        assertEquals("design", ws.sent.get(6).get("room"));
        assertEquals("secretpass99", ws.sent.get(6).get("access"));

        assertFalse(client.handleCommand("/transfer bob"));
        assertEquals(Map.of("type", "transfer", "to", "bob"), ws.sent.get(7));

        assertTrue(client.handleCommand("/quit"));
    }

    @Test
    void rememberEvictsOldestShortIdsPastHistoryLimit() {
        ChatClient client = new ChatClient("general");
        for (int i = 1; i <= MessageGuard.HISTORY_LIMIT + 5; i++) {
            client.remember(Map.of("id", "id-" + i, "type", "chat", "from", "alice", "text", "msg " + i));
        }
        // Oldest short IDs (1..5) were evicted, so #1 falls back to raw "#1" instead of stale id-1
        assertEquals("#1", client.resolveMessageId("#1"));
        assertEquals("id-" + (MessageGuard.HISTORY_LIMIT + 5),
                client.resolveMessageId("#" + (MessageGuard.HISTORY_LIMIT + 5)));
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
