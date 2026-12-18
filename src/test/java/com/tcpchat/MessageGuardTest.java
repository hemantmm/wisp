package com.tcpchat;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageGuardTest {

    @Test
    void exponentialAuthBackoffAndReset() {
        AtomicLong now = new AtomicLong(1_000L);
        MessageGuard guard = new MessageGuard(now::get);
        String key = "127.0.0.1:secret";

        assertEquals(0, guard.authRetryAfterSeconds(key));
        assertEquals(0, guard.recordAuthFailure(key));
        assertEquals(0, guard.recordAuthFailure(key));
        assertEquals(0, guard.authRetryAfterSeconds(key));

        // 3rd failure locks for 2s
        assertEquals(2, guard.recordAuthFailure(key));
        assertEquals(2, guard.authRetryAfterSeconds(key));

        now.addAndGet(1_500L);
        assertEquals(1, guard.authRetryAfterSeconds(key));

        now.addAndGet(500L);
        assertEquals(0, guard.authRetryAfterSeconds(key));

        // 4th failure doubles to 4s, 5th to 8s
        assertEquals(4, guard.recordAuthFailure(key));
        now.addAndGet(4_000L);
        assertEquals(8, guard.recordAuthFailure(key));

        // Success clears backoff immediately
        guard.clearAuthFailures(key);
        assertEquals(0, guard.authRetryAfterSeconds(key));
        assertEquals(0, guard.recordAuthFailure(key));
    }

    @Test
    void authFailuresExpireAfterWindow() {
        AtomicLong now = new AtomicLong(10_000L);
        MessageGuard guard = new MessageGuard(now::get);
        String key = "10.0.0.2:vault";

        assertEquals(0, guard.recordAuthFailure(key));
        assertEquals(0, guard.recordAuthFailure(key));
        assertEquals(2, guard.recordAuthFailure(key));

        // Advance past 10-minute reset window
        now.addAndGet(10 * 60_000L + 1L);
        assertEquals(0, guard.authRetryAfterSeconds(key));
        assertEquals(0, guard.recordAuthFailure(key));
    }

    @Test
    void rateLimitAndFrameLimits() {
        AtomicLong now = new AtomicLong(5_000L);
        MessageGuard guard = new MessageGuard(now::get);

        assertFalse(guard.tooLargeFrame("x".repeat(MessageGuard.MAX_FRAME)));
        assertTrue(guard.tooLargeFrame("x".repeat(MessageGuard.MAX_FRAME + 1)));

        assertFalse(guard.tooLong("x".repeat(MessageGuard.MAX_TEXT)));
        assertTrue(guard.tooLong("x".repeat(MessageGuard.MAX_TEXT + 1)));

        for (int i = 0; i < 8; i++) {
            assertFalse(guard.tooFast("alice"));
        }
        assertTrue(guard.tooFast("alice"));

        now.addAndGet(5_001L);
        assertFalse(guard.tooFast("alice"));

        for (int i = 0; i < MessageGuard.CONTROL_RATE_COUNT; i++) {
            assertFalse(guard.controlTooFast("ctx-1"));
        }
        assertTrue(guard.controlTooFast("ctx-1"));
        guard.forget("ctx-1");
        assertFalse(guard.controlTooFast("ctx-1"));
    }

    @Test
    void ipJoinAndRoomCreationLimitsEnforceWindows() {
        AtomicLong now = new AtomicLong(20_000L);
        MessageGuard guard = new MessageGuard(now::get);
        String ip = "198.51.100.10";

        assertFalse(guard.joinTooFast(null));
        assertFalse(guard.joinTooFast("unknown"));

        for (int i = 0; i < 15; i++) {
            assertFalse(guard.joinTooFast(ip));
        }
        assertTrue(guard.joinTooFast(ip));

        now.addAndGet(10_001L);
        assertFalse(guard.joinTooFast(ip));

        for (int i = 0; i < 5; i++) {
            assertFalse(guard.isRoomCreateLimited(ip));
            assertFalse(guard.roomCreateTooFast(ip));
        }
        assertTrue(guard.isRoomCreateLimited(ip));
        assertTrue(guard.roomCreateTooFast(ip));

        now.addAndGet(60_001L);
        assertFalse(guard.isRoomCreateLimited(ip));
        assertFalse(guard.roomCreateTooFast(ip));
    }
}
