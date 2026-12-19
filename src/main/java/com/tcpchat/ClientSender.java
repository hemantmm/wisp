package com.tcpchat;

import io.javalin.websocket.WsContext;
import org.eclipse.jetty.websocket.api.WriteCallback;

import java.util.ArrayDeque;
import java.util.function.Consumer;

final class ClientSender implements WriteCallback {
    private record OutboundFrame(String json, int closeCode, String closeReason) {}

    private static final int MAX_QUEUE_SIZE = 512;
    private final WsContext ctx;
    private final Consumer<WsContext> onClosed;
    private final ArrayDeque<OutboundFrame> queue = new ArrayDeque<>();
    private boolean sending;
    private boolean draining;
    private boolean rerunNeeded;
    private boolean closed;
    private OutboundFrame inFlight;

    ClientSender(WsContext ctx, Consumer<WsContext> onClosed) {
        this.ctx = ctx;
        this.onClosed = onClosed;
    }

    void enqueue(String json, int closeCode, String closeReason) {
        boolean shouldKick = false;
        boolean dropSlow = false;
        synchronized (this) {
            if (closed || !ctx.session.isOpen()) {
                closed = true;
                queue.clear();
                return;
            }
            if (queue.size() >= MAX_QUEUE_SIZE) {
                closed = true;
                queue.clear();
                dropSlow = true;
            } else {
                queue.addLast(new OutboundFrame(json, closeCode, closeReason));
                if (!sending) {
                    sending = true;
                    shouldKick = true;
                }
            }
        }
        if (dropSlow) {
            closeAndCleanup(1008, "Slow consumer");
            return;
        }
        if (shouldKick) {
            pump();
        }
    }

    void close() {
        synchronized (this) {
            closed = true;
            queue.clear();
        }
    }

    private void pump() {
        while (true) {
            OutboundFrame next;
            synchronized (this) {
                if (draining) {
                    rerunNeeded = true;
                    return;
                }
                if (closed || !ctx.session.isOpen()) {
                    closed = true;
                    queue.clear();
                    sending = false;
                    return;
                }
                next = queue.pollFirst();
                if (next == null) {
                    sending = false;
                    return;
                }
                draining = true;
                rerunNeeded = false;
                inFlight = next;
            }

            try {
                ctx.session.getRemote().sendString(next.json(), this);
            } catch (Exception e) {
                finishInFlight(false);
                return;
            }

            synchronized (this) {
                draining = false;
                if (!rerunNeeded) {
                    return;
                }
                rerunNeeded = false;
            }
        }
    }

    @Override
    public void writeSuccess() {
        finishInFlight(true);
    }

    @Override
    public void writeFailed(Throwable x) {
        finishInFlight(false);
    }

    private void finishInFlight(boolean ok) {
        OutboundFrame finished;
        boolean reenterPump = false;
        boolean dropFailed = false;
        synchronized (this) {
            finished = inFlight;
            inFlight = null;
            if (!ok || !ctx.session.isOpen()) {
                closed = true;
                queue.clear();
                sending = false;
                draining = false;
                rerunNeeded = false;
                dropFailed = !ok;
            } else if (finished != null && finished.closeCode() > 0) {
                closed = true;
                queue.clear();
                sending = false;
                draining = false;
                rerunNeeded = false;
            } else if (draining) {
                // Synchronous completion inside sendString(); let pump()'s loop continue
                rerunNeeded = true;
            } else {
                reenterPump = true;
            }
        }
        if (dropFailed) {
            closeAndCleanup(1011, "Write failed");
            return;
        }
        if (finished != null && finished.closeCode() > 0) {
            closeAndCleanup(finished.closeCode(), finished.closeReason());
            return;
        }
        if (reenterPump) {
            pump();
        }
    }

    private void closeAndCleanup(int code, String reason) {
        try {
            if (ctx.session.isOpen()) {
                ctx.closeSession(code, reason);
            }
        } catch (Exception ignored) {
            // client already closed
        }
        onClosed.accept(ctx);
    }
}
