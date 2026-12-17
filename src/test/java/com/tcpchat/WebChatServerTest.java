package com.tcpchat;

import io.javalin.websocket.WsContext;
import org.eclipse.jetty.websocket.api.RemoteEndpoint;
import org.eclipse.jetty.websocket.api.Session;
import org.eclipse.jetty.websocket.api.WriteCallback;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebChatServerTest {

    private static final class FakeEndpoint {
        final AtomicBoolean open = new AtomicBoolean(true);
        final List<String> sent = new ArrayList<>();
        final List<WriteCallback> pendingCallbacks = new ArrayList<>();
        final AtomicInteger inFlight = new AtomicInteger(0);
        boolean autoCompleteSync = true;
        int maxObservedInFlight = 0;
        int closeCode = -1;
        String closeReason;
        final WsContext ctx;

        FakeEndpoint(String id) {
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
}
