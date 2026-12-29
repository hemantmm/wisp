package com.tcpchat;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.LongAdder;

/** Lock-free operational counters and Prometheus/JSON metrics formatting without PII or high-cardinality labels. */
final class ServerMetrics {
    private final LongAdder wsConnectionsTotal = new LongAdder();
    private final LongAdder wsMessagesReceivedTotal = new LongAdder();
    private final LongAdder messagesChat = new LongAdder();
    private final LongAdder messagesPm = new LongAdder();
    private final LongAdder messagesEdited = new LongAdder();
    private final LongAdder messagesDeleted = new LongAdder();
    private final LongAdder attachmentsUploaded = new LongAdder();
    private final LongAdder attachmentsDownloaded = new LongAdder();
    private final LongAdder authFailures = new LongAdder();
    private final LongAdder rateLimitedMessage = new LongAdder();
    private final LongAdder rateLimitedControl = new LongAdder();
    private final LongAdder rateLimitedJoin = new LongAdder();
    private final LongAdder rateLimitedRoomCreate = new LongAdder();
    private final LongAdder rateLimitedAuth = new LongAdder();

    void recordWsConnection() {
        wsConnectionsTotal.increment();
    }

    void recordWsMessageReceived() {
        wsMessagesReceivedTotal.increment();
    }

    void recordChatMessage() {
        messagesChat.increment();
    }

    void recordPmMessage() {
        messagesPm.increment();
    }

    void recordEditedMessage() {
        messagesEdited.increment();
    }

    void recordDeletedMessage() {
        messagesDeleted.increment();
    }

    void recordAttachmentUploaded() {
        attachmentsUploaded.increment();
    }

    void recordAttachmentDownloaded() {
        attachmentsDownloaded.increment();
    }

    void recordAuthFailure(boolean lockedOut) {
        authFailures.increment();
        if (lockedOut) {
            rateLimitedAuth.increment();
        }
    }

    void recordAuthBackoffBlock() {
        rateLimitedAuth.increment();
    }

    void recordRateLimitedMessage() {
        rateLimitedMessage.increment();
    }

    void recordRateLimitedControl() {
        rateLimitedControl.increment();
    }

    void recordRateLimitedJoin() {
        rateLimitedJoin.increment();
    }

    void recordRateLimitedRoomCreate() {
        rateLimitedRoomCreate.increment();
    }

    Protocol.MetricsSnapshot snapshot(
            Instant startedAt,
            boolean up,
            RoomManager.RoomStats rooms,
            int wsConnectionsActive,
            int wsJoinedSockets,
            int activeRoomMemberships) {
        long uptimeSeconds = Math.max(0L, Duration.between(startedAt, Instant.now()).getSeconds());
        Runtime rt = Runtime.getRuntime();
        long heapUsedBytes = Math.max(0L, rt.totalMemory() - rt.freeMemory());
        int threadsLive = ManagementFactory.getThreadMXBean().getThreadCount();
        return new Protocol.MetricsSnapshot(
                up ? 1 : 0,
                uptimeSeconds,
                wsConnectionsActive,
                wsJoinedSockets,
                activeRoomMemberships,
                rooms.publicRooms(),
                rooms.privateRooms(),
                rooms.e2eeRooms(),
                rooms.attachmentCount(),
                rooms.attachmentBytes(),
                wsConnectionsTotal.sum(),
                wsMessagesReceivedTotal.sum(),
                messagesChat.sum(),
                messagesPm.sum(),
                messagesEdited.sum(),
                messagesDeleted.sum(),
                attachmentsUploaded.sum(),
                attachmentsDownloaded.sum(),
                authFailures.sum(),
                rateLimitedMessage.sum(),
                rateLimitedControl.sum(),
                rateLimitedJoin.sum(),
                rateLimitedRoomCreate.sum(),
                rateLimitedAuth.sum(),
                heapUsedBytes,
                threadsLive);
    }

    static String renderPrometheus(Protocol.MetricsSnapshot s) {
        StringBuilder sb = new StringBuilder(1536);
        appendGauge(sb, "wisp_up", "Whether the Wisp server and internal schedulers are healthy (1 or 0).", s.up());
        appendGauge(sb, "wisp_uptime_seconds", "Seconds since the server instance started.", s.uptimeSeconds());
        appendGauge(sb, "wisp_websocket_connections_active", "Current open WebSocket connections.", s.wsConnectionsActive());
        appendGauge(sb, "wisp_websocket_joined_sockets", "Current WebSocket connections joined to at least one room.", s.wsJoinedSockets());
        appendGauge(sb, "wisp_room_memberships_active", "Current active per-room socket memberships across all channels.", s.activeRoomMemberships());

        sb.append("# HELP wisp_rooms_active Current open rooms partitioned by visibility.\n");
        sb.append("# TYPE wisp_rooms_active gauge\n");
        sb.append("wisp_rooms_active{visibility=\"public\"} ").append(s.publicRooms()).append('\n');
        sb.append("wisp_rooms_active{visibility=\"private\"} ").append(s.privateRooms()).append('\n');

        appendGauge(sb, "wisp_rooms_e2ee_active", "Current open private rooms with E2EE enabled.", s.e2eeRooms());
        appendGauge(sb, "wisp_attachments_active", "Current ephemeral attachments retained in memory.", s.attachmentsActive());
        appendGauge(sb, "wisp_attachments_bytes", "Total ephemeral attachment bytes retained in memory.", s.attachmentsBytes());

        appendCounter(sb, "wisp_ws_connections_total", "Total WebSocket connections accepted.", s.wsConnectionsTotal());
        appendCounter(sb, "wisp_ws_messages_received_total", "Total inbound WebSocket frames received.", s.wsMessagesReceivedTotal());

        sb.append("# HELP wisp_messages_routed_total Total messages processed by kind.\n");
        sb.append("# TYPE wisp_messages_routed_total counter\n");
        sb.append("wisp_messages_routed_total{kind=\"chat\"} ").append(s.messagesChat()).append('\n');
        sb.append("wisp_messages_routed_total{kind=\"pm\"} ").append(s.messagesPm()).append('\n');
        sb.append("wisp_messages_routed_total{kind=\"edit\"} ").append(s.messagesEdited()).append('\n');
        sb.append("wisp_messages_routed_total{kind=\"delete\"} ").append(s.messagesDeleted()).append('\n');

        appendCounter(sb, "wisp_attachments_uploaded_total", "Total ephemeral attachments uploaded.", s.attachmentsUploaded());
        appendCounter(sb, "wisp_attachments_downloaded_total", "Total ephemeral attachments served.", s.attachmentsDownloaded());
        appendCounter(sb, "wisp_auth_failures_total", "Total private room authentication failures.", s.authFailures());

        sb.append("# HELP wisp_rate_limited_total Total requests rejected by rate limits or auth backoff.\n");
        sb.append("# TYPE wisp_rate_limited_total counter\n");
        sb.append("wisp_rate_limited_total{scope=\"message\"} ").append(s.rateLimitedMessage()).append('\n');
        sb.append("wisp_rate_limited_total{scope=\"control\"} ").append(s.rateLimitedControl()).append('\n');
        sb.append("wisp_rate_limited_total{scope=\"join\"} ").append(s.rateLimitedJoin()).append('\n');
        sb.append("wisp_rate_limited_total{scope=\"room_create\"} ").append(s.rateLimitedRoomCreate()).append('\n');
        sb.append("wisp_rate_limited_total{scope=\"auth\"} ").append(s.rateLimitedAuth()).append('\n');

        appendGauge(sb, "wisp_jvm_memory_used_bytes", "Approximate JVM used memory in bytes.", s.jvmMemoryUsedBytes());
        appendGauge(sb, "wisp_jvm_threads_live", "Current live JVM threads.", s.jvmThreadsLive());
        return sb.toString();
    }

    private static void appendGauge(StringBuilder sb, String name, String help, long value) {
        sb.append("# HELP ").append(name).append(' ').append(help).append('\n');
        sb.append("# TYPE ").append(name).append(" gauge\n");
        sb.append(name).append(' ').append(value).append('\n');
    }

    private static void appendCounter(StringBuilder sb, String name, String help, long value) {
        sb.append("# HELP ").append(name).append(' ').append(help).append('\n');
        sb.append("# TYPE ").append(name).append(" counter\n");
        sb.append(name).append(' ').append(value).append('\n');
    }
}
