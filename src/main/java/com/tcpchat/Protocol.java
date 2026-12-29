package com.tcpchat;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

public final class Protocol {
    private Protocol() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record IncomingMessage(
            String type,
            String room,
            String username,
            String token,
            String lifetime,
            Boolean privateRoom,
            @JsonProperty("private") Boolean isPrivate,
            String password,
            String invite,
            String access,
            String text,
            String replyTo,
            String to,
            String id,
            String emoji,
            List<String> ids,
            Boolean resume,
            Integer seconds,
            String question,
            List<String> options,
            Integer option,
            Boolean leavePrevious,
            Boolean e2ee) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record JoinRequest(
            String type,
            String room,
            String username,
            String token,
            String lifetime,
            Boolean privateRoom,
            String password,
            String access,
            Boolean e2ee) {
        static JoinRequest of(String room, String username, String token, String lifetime,
                              boolean privateRoom, String password, String access) {
            return of(room, username, token, lifetime, privateRoom, password, access, false);
        }

        static JoinRequest of(String room, String username, String token, String lifetime,
                              boolean privateRoom, String password, String access, boolean e2ee) {
            return new JoinRequest(
                    "join",
                    room,
                    username,
                    token,
                    lifetime != null && !lifetime.isBlank() ? lifetime : null,
                    privateRoom ? Boolean.TRUE : null,
                    password != null && !password.isEmpty() ? password : null,
                    access != null && !access.isBlank() ? access : null,
                    e2ee ? Boolean.TRUE : null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ChatRequest(String type, String text, String replyTo) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record PmRequest(String type, String to, String text, String replyTo) {}

    record EditRequest(String type, String id, String text) {}

    record IdRequest(String type, String id) {}

    record ReactRequest(String type, String id, String emoji) {}

    record PollRequest(String type, String question, List<String> options) {}

    record VoteRequest(String type, String id, int option) {}

    record ModerationRequest(String type, String to) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record PrivacyRequest(String type, @JsonProperty("private") boolean isPrivate, String password, Boolean e2ee) {
        PrivacyRequest(String type, boolean isPrivate, String password) {
            this(type, isPrivate, password, null);
        }
    }

    record RevokeInviteRequest(String type, String invite) {}

    record SeenRequest(String type, List<String> ids) {}

    record SimpleRequest(String type) {}

    record SimpleRoomRequest(String type, String room) {}

    record SlowModeRequest(String type, int seconds) {}

    record TopicRequest(String type, String text) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReplySnapshot(String id, String from, String text) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LinkPreview(String url, String site, String title, String description, String image) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PollOption(String text, List<String> votes) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PollData(String question, List<PollOption> options) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AttachmentMeta(
            String id,
            String kind,
            String name,
            String mimeType,
            long sizeBytes,
            String language,
            Integer lineCount,
            String preview) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MessagePayload(
            String type,
            String messageType,
            String room,
            String id,
            String from,
            String fromRole,
            String to,
            String text,
            String time,
            ReplySnapshot reply,
            LinkPreview preview,
            Boolean edited,
            Boolean deleted,
            Map<String, List<String>> reactions,
            List<String> seen,
            PollData poll,
            AttachmentMeta attachment) {
        public MessagePayload(
                String type,
                String messageType,
                String room,
                String id,
                String from,
                String fromRole,
                String to,
                String text,
                String time,
                ReplySnapshot reply,
                LinkPreview preview,
                Boolean edited,
                Boolean deleted,
                Map<String, List<String>> reactions,
                List<String> seen) {
            this(type, messageType, room, id, from, fromRole, to, text, time,
                    reply, preview, edited, deleted, reactions, seen, null, null);
        }

        public MessagePayload(
                String type,
                String messageType,
                String room,
                String id,
                String from,
                String fromRole,
                String to,
                String text,
                String time,
                ReplySnapshot reply,
                LinkPreview preview,
                Boolean edited,
                Boolean deleted,
                Map<String, List<String>> reactions,
                List<String> seen,
                PollData poll) {
            this(type, messageType, room, id, from, fromRole, to, text, time,
                    reply, preview, edited, deleted, reactions, seen, poll, null);
        }

        static MessagePayload chat(String room, String id, String from, String fromRole, String text,
                                   String time, ReplySnapshot reply, LinkPreview preview) {
            return new MessagePayload("chat", null, room, id, from, fromRole, null,
                    text, time, reply, preview, null, null, null, null, null, null);
        }

        static MessagePayload pm(String room, String id, String from, String fromRole, String to, String text,
                                 String time, ReplySnapshot reply, LinkPreview preview) {
            return new MessagePayload("pm", null, room, id, from, fromRole, to,
                    text, time, reply, preview, null, null, null, null, null, null);
        }

        static MessagePayload poll(String room, String id, String from, String fromRole,
                                   PollData poll, String time) {
            return new MessagePayload("chat", null, room, id, from, fromRole, null,
                    poll.question(), time, null, null, null, null, null, null, poll, null);
        }

        static MessagePayload attachment(String room, String id, String from, String fromRole, String to,
                                         String text, String time, ReplySnapshot reply, AttachmentMeta attachment) {
            String type = to != null && !to.isBlank() ? "pm" : "chat";
            return new MessagePayload(type, null, room, id, from, fromRole,
                    "pm".equals(type) ? to : null, text, time, reply, null, null, null, null, null, null, attachment);
        }

        String effectiveType() {
            return messageType != null && !messageType.isBlank() ? messageType : (type != null ? type : "");
        }

        MessagePayload normalized() {
            if (messageType == null || messageType.isBlank()) {
                return this;
            }
            return new MessagePayload(messageType, messageType, room, id, from, fromRole, to,
                    text, time, reply, preview, edited, deleted, reactions, seen, poll, attachment);
        }

        MessagePayload asUpdate(String roomName) {
            return new MessagePayload("update", type, roomName, id, from, fromRole, to,
                    text, time, reply, preview, edited, deleted, reactions, seen, poll, attachment);
        }

        MessagePayload withSeen(List<String> updatedSeen) {
            return new MessagePayload(type, messageType, room, id, from, fromRole, to,
                    text, time, reply, preview, edited, deleted, reactions, updatedSeen, poll, attachment);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RoomStatus(
            String room,
            boolean open,
            String lifetime,
            String creator,
            @JsonProperty("private") Boolean isPrivate,
            Boolean hasPassword,
            Long messageSeq,
            String expiresAt,
            String topic,
            Integer slowModeSeconds,
            Boolean locked,
            Boolean e2ee) {
        static RoomStatus closed(String room) {
            return new RoomStatus(room, false, null, null, null, null, null, null, null, null, null, null);
        }

        static RoomStatus privateSummary(String room, boolean hasPassword) {
            return privateSummary(room, hasPassword, false);
        }

        static RoomStatus privateSummary(String room, boolean hasPassword, boolean e2ee) {
            return new RoomStatus(room, true, null, null, Boolean.TRUE, hasPassword, null, null, null, null, null,
                    e2ee ? Boolean.TRUE : null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RoomSummary(
            String room,
            boolean open,
            int users,
            @JsonProperty("private") boolean isPrivate,
            long messageSeq,
            String lifetime,
            String expiresAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UsersPayload(
            String type,
            String room,
            List<String> users,
            Map<String, String> roles,
            List<String> mutedUsers) {
        public UsersPayload(
                String type,
                List<String> users,
                Map<String, String> roles,
                List<String> mutedUsers) {
            this(type, null, users, roles, mutedUsers);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WelcomePayload(
            String type,
            String room,
            String username,
            boolean reconnected,
            List<MessagePayload> history,
            boolean open,
            String lifetime,
            String creator,
            @JsonProperty("private") boolean isPrivate,
            boolean hasPassword,
            long messageSeq,
            String expiresAt,
            String topic,
            List<MessagePayload> pins,
            List<String> users,
            Map<String, String> roles,
            List<String> mutedUsers,
            String role,
            int slowModeSeconds,
            boolean locked,
            boolean e2ee,
            List<String> bannedUsers) {
        static WelcomePayload of(
                String room,
                String username,
                boolean reconnected,
                List<MessagePayload> history,
                RoomStatus roomStatus,
                UsersPayload usersPayload,
                String role) {
            return of(room, username, reconnected, history, List.of(), roomStatus, usersPayload, role, null);
        }

        static WelcomePayload of(
                String room,
                String username,
                boolean reconnected,
                List<MessagePayload> history,
                List<MessagePayload> pins,
                RoomStatus roomStatus,
                UsersPayload usersPayload,
                String role) {
            return of(room, username, reconnected, history, pins, roomStatus, usersPayload, role, null);
        }

        static WelcomePayload of(
                String room,
                String username,
                boolean reconnected,
                List<MessagePayload> history,
                List<MessagePayload> pins,
                RoomStatus roomStatus,
                UsersPayload usersPayload,
                String role,
                List<String> bannedUsers) {
            return new WelcomePayload(
                    "welcome",
                    room,
                    username,
                    reconnected,
                    history,
                    roomStatus.open(),
                    roomStatus.lifetime(),
                    roomStatus.creator(),
                    Boolean.TRUE.equals(roomStatus.isPrivate()),
                    Boolean.TRUE.equals(roomStatus.hasPassword()),
                    roomStatus.messageSeq() != null ? roomStatus.messageSeq() : 0L,
                    roomStatus.expiresAt(),
                    roomStatus.topic(),
                    pins != null && !pins.isEmpty() ? pins : List.of(),
                    usersPayload.users(),
                    usersPayload.roles(),
                    usersPayload.mutedUsers(),
                    role,
                    roomStatus.slowModeSeconds() != null ? roomStatus.slowModeSeconds() : 0,
                    Boolean.TRUE.equals(roomStatus.locked()),
                    Boolean.TRUE.equals(roomStatus.e2ee()),
                    bannedUsers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomsPayload(String type, List<RoomSummary> rooms) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomSeqPayload(String type, String room, long messageSeq) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record NoticePayload(String type, String room, String text) {
        static NoticePayload system(String text) {
            return new NoticePayload("system", null, text);
        }

        static NoticePayload system(String room, String text) {
            return new NoticePayload("system", room, text);
        }

        static NoticePayload error(String text) {
            return new NoticePayload("error", null, text);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PongPayload(String type) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TypingPayload(String type, String room, String from, String to) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SeenPayload(String type, String room, String user, List<String> ids) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PrivacyPayload(
            String type,
            String room,
            @JsonProperty("private") boolean isPrivate,
            boolean hasPassword,
            Boolean e2ee) {
        PrivacyPayload(String type, String room, boolean isPrivate, boolean hasPassword) {
            this(type, room, isPrivate, hasPassword, null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record InviteCreatedPayload(String type, String room, String invite) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record InvitesPayload(String type, String room, List<String> invites) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TopicPayload(String type, String room, String topic, String by) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PinsPayload(String type, String room, List<MessagePayload> pins) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomSettingsPayload(String type, String room, int slowModeSeconds, boolean locked, String by) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BansPayload(String type, String room, List<String> bannedUsers) {}

    record AttachmentUploadResponse(String messageId, AttachmentMeta attachment) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record HealthStatus(
            String status,
            long uptimeSeconds,
            String startedAt,
            Map<String, String> checks) {}

    record MetricsSnapshot(
            int up,
            long uptimeSeconds,
            int wsConnectionsActive,
            int wsJoinedSockets,
            int activeRoomMemberships,
            int publicRooms,
            int privateRooms,
            int e2eeRooms,
            int attachmentsActive,
            long attachmentsBytes,
            long wsConnectionsTotal,
            long wsMessagesReceivedTotal,
            long messagesChat,
            long messagesPm,
            long messagesEdited,
            long messagesDeleted,
            long attachmentsUploaded,
            long attachmentsDownloaded,
            long authFailures,
            long rateLimitedMessage,
            long rateLimitedControl,
            long rateLimitedJoin,
            long rateLimitedRoomCreate,
            long rateLimitedAuth,
            long jvmMemoryUsedBytes,
            int jvmThreadsLive) {}

    record ErrorResponse(String error) {}
}
