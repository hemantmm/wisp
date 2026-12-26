package com.tcpchat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

final class MessageGuard {
    static final int MAX_TEXT = 2000;
    static final int MAX_FRAME = 8192;
    static final int HISTORY_LIMIT = 200;
    private static final int RATE_COUNT = 8;
    private static final long RATE_WINDOW_MS = 5_000;
    static final int CONTROL_RATE_COUNT = 25;
    private static final long CONTROL_RATE_WINDOW_MS = 5_000;
    private static final int JOIN_RATE_COUNT = 15;
    private static final long JOIN_RATE_WINDOW_MS = 10_000;
    private static final int ROOM_CREATE_COUNT = 5;
    private static final long ROOM_CREATE_WINDOW_MS = 60_000;
    private static final int FREE_AUTH_ATTEMPTS = 3;
    private static final long BASE_AUTH_BACKOFF_MS = 2_000;
    private static final long MAX_AUTH_BACKOFF_MS = 60_000;
    private static final long AUTH_RESET_MS = 10 * 60_000L;
    private static final int MAX_TRACKED_KEYS = 1024;

    private static final class AuthState {
        int failures;
        long lockedUntilMs;
        long lastFailureMs;
    }

    private final LongSupplier clock;
    private final ConcurrentHashMap<Object, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Object, Deque<Long>> controlHits = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Object, Deque<Long>> joinHits = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Object, Deque<Long>> roomCreateHits = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Object, Long> typing = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AuthState> authFailures = new ConcurrentHashMap<>();

    MessageGuard() {
        this(System::currentTimeMillis);
    }

    MessageGuard(LongSupplier clock) {
        this.clock = clock;
    }

    long nowMillis() {
        return clock.getAsLong();
    }

    boolean tooLargeFrame(String raw) {
        return raw != null && raw.length() > MAX_FRAME;
    }

    boolean tooLong(String text) {
        return text.length() > MAX_TEXT;
    }

    boolean tooFast(Object key) {
        return rateLimited(hits, key, RATE_COUNT, RATE_WINDOW_MS, true);
    }

    boolean controlTooFast(Object key) {
        return rateLimited(controlHits, key, CONTROL_RATE_COUNT, CONTROL_RATE_WINDOW_MS, true);
    }

    boolean joinTooFast(String clientIp) {
        if (clientIp == null || clientIp.isBlank() || "unknown".equals(clientIp)) {
            return false;
        }
        return rateLimited(joinHits, clientIp, JOIN_RATE_COUNT, JOIN_RATE_WINDOW_MS, true);
    }

    boolean isRoomCreateLimited(String clientIp) {
        if (clientIp == null || clientIp.isBlank() || "unknown".equals(clientIp)) {
            return false;
        }
        return rateLimited(roomCreateHits, clientIp, ROOM_CREATE_COUNT, ROOM_CREATE_WINDOW_MS, false);
    }

    boolean roomCreateTooFast(String clientIp) {
        if (clientIp == null || clientIp.isBlank() || "unknown".equals(clientIp)) {
            return false;
        }
        return rateLimited(roomCreateHits, clientIp, ROOM_CREATE_COUNT, ROOM_CREATE_WINDOW_MS, true);
    }

    private boolean rateLimited(ConcurrentHashMap<Object, Deque<Long>> bucket, Object key, int limit,
                                long windowMs, boolean record) {
        if (key == null) {
            return true;
        }
        long now = clock.getAsLong();
        if (bucket.size() > MAX_TRACKED_KEYS) {
            bucket.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    Deque<Long> q = entry.getValue();
                    while (!q.isEmpty() && now - q.peekFirst() > windowMs) {
                        q.removeFirst();
                    }
                    return q.isEmpty();
                }
            });
        }
        Deque<Long> times = record ? bucket.computeIfAbsent(key, ignored -> new ArrayDeque<>()) : bucket.get(key);
        if (times == null) {
            return false;
        }
        synchronized (times) {
            while (!times.isEmpty() && now - times.peekFirst() > windowMs) {
                times.removeFirst();
            }
            if (times.size() >= limit) {
                return true;
            }
            if (record) {
                times.addLast(now);
            }
            return false;
        }
    }

    boolean typingTooSoon(Object key) {
        if (key == null) {
            return true;
        }
        long now = clock.getAsLong();
        if (typing.size() > MAX_TRACKED_KEYS) {
            typing.entrySet().removeIf(entry -> now - entry.getValue() >= 1_500);
        }
        Long previous = typing.get(key);
        if (previous != null && now - previous < 1_500) {
            return true;
        }
        typing.put(key, now);
        return false;
    }

    long authRetryAfterSeconds(String key) {
        if (key == null) {
            return 0;
        }
        AuthState state = authFailures.get(key);
        if (state == null) {
            return 0;
        }
        long now = clock.getAsLong();
        synchronized (state) {
            if (state.lastFailureMs > 0 && now - state.lastFailureMs > AUTH_RESET_MS) {
                authFailures.remove(key, state);
                return 0;
            }
            if (now < state.lockedUntilMs) {
                return Math.max(1L, (state.lockedUntilMs - now + 999) / 1000);
            }
            return 0;
        }
    }

    long recordAuthFailure(String key) {
        if (key == null) {
            return 0;
        }
        long now = clock.getAsLong();
        if (authFailures.size() > MAX_TRACKED_KEYS) {
            authFailures.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    return now - entry.getValue().lastFailureMs > AUTH_RESET_MS;
                }
            });
        }
        AuthState state = authFailures.computeIfAbsent(key, ignored -> new AuthState());
        synchronized (state) {
            if (state.lastFailureMs > 0 && now - state.lastFailureMs > AUTH_RESET_MS) {
                state.failures = 0;
                state.lockedUntilMs = 0;
            }
            state.failures++;
            state.lastFailureMs = now;
            if (state.failures >= FREE_AUTH_ATTEMPTS) {
                int exponent = Math.min(state.failures - FREE_AUTH_ATTEMPTS, 5);
                long delayMs = Math.min(MAX_AUTH_BACKOFF_MS, BASE_AUTH_BACKOFF_MS << exponent);
                state.lockedUntilMs = now + delayMs;
                return Math.max(1L, (delayMs + 999) / 1000);
            }
            return 0;
        }
    }

    void clearAuthFailures(String key) {
        if (key != null) {
            authFailures.remove(key);
        }
    }

    void forget(Object key) {
        if (key != null) {
            hits.remove(key);
            controlHits.remove(key);
            typing.remove(key);
        }
    }
}
