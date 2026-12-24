package com.tcpchat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class RoomHistory {
    private static final class Entry {
        private final String type;
        private final String room;
        private final String id;
        private final String from;
        private final String fromRole;
        private final String to;
        private String text;
        private final String time;
        private final Protocol.ReplySnapshot reply;
        private Protocol.LinkPreview preview;
        private boolean edited;
        private boolean deleted;
        private Map<String, List<String>> reactions;
        private List<String> seen;

        private Entry(Protocol.MessagePayload payload) {
            this.type = payload.type();
            this.room = payload.room();
            this.id = payload.id();
            this.from = payload.from();
            this.fromRole = payload.fromRole();
            this.to = payload.to();
            this.text = payload.text();
            this.time = payload.time();
            this.reply = payload.reply();
            this.preview = payload.preview();
            this.edited = Boolean.TRUE.equals(payload.edited());
            this.deleted = Boolean.TRUE.equals(payload.deleted());
            if (payload.reactions() != null && !payload.reactions().isEmpty()) {
                this.reactions = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> entry : payload.reactions().entrySet()) {
                    if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                        this.reactions.put(entry.getKey(), new ArrayList<>(entry.getValue()));
                    }
                }
            }
            if (payload.seen() != null && !payload.seen().isEmpty()) {
                this.seen = new ArrayList<>(payload.seen());
            }
        }

        private Protocol.MessagePayload toPayload() {
            Map<String, List<String>> reactionsSnapshot = null;
            if (reactions != null && !reactions.isEmpty()) {
                Map<String, List<String>> copy = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> entry : reactions.entrySet()) {
                    copy.put(entry.getKey(), List.copyOf(entry.getValue()));
                }
                reactionsSnapshot = Collections.unmodifiableMap(copy);
            }
            List<String> seenSnapshot = seen != null && !seen.isEmpty() ? List.copyOf(seen) : null;
            return new Protocol.MessagePayload(
                    type,
                    null,
                    room,
                    id,
                    from,
                    fromRole,
                    to,
                    text,
                    time,
                    reply,
                    preview,
                    edited ? Boolean.TRUE : null,
                    deleted ? Boolean.TRUE : null,
                    reactionsSnapshot,
                    seenSnapshot);
        }
    }

    private final LinkedHashMap<String, Entry> messages = new LinkedHashMap<>();
    private final Deque<String> publicOrder = new ArrayDeque<>();
    private final Deque<String> privateOrder = new ArrayDeque<>();
    private long publicSeq;

    synchronized void clear() {
        messages.clear();
        publicOrder.clear();
        privateOrder.clear();
        publicSeq = 0;
    }

    synchronized long publicSequence() {
        return publicSeq;
    }

    synchronized void add(Protocol.MessagePayload message) {
        if (message == null) {
            return;
        }
        String text = message.text();
        if (text != null && text.length() > MessageGuard.MAX_TEXT) {
            return;
        }
        String messageId = message.id();
        if (messageId == null || messageId.isBlank()) {
            return;
        }
        boolean isPrivate = "pm".equals(message.type());
        if (!isPrivate) {
            publicSeq += 1;
        }
        if (messages.containsKey(messageId)) {
            publicOrder.remove(messageId);
            privateOrder.remove(messageId);
            messages.remove(messageId);
        }
        messages.put(messageId, new Entry(message));
        Deque<String> queue = isPrivate ? privateOrder : publicOrder;
        queue.addLast(messageId);
        while (queue.size() > MessageGuard.HISTORY_LIMIT) {
            messages.remove(queue.removeFirst());
        }
    }

    synchronized Protocol.ReplySnapshot replySnapshot(String id, String viewer) {
        return replySnapshot(id, viewer, null);
    }

    synchronized Protocol.ReplySnapshot replySnapshot(String id, String viewer, String recipient) {
        Entry message = messages.get(id);
        if (message == null || !visible(message, viewer) || message.deleted) {
            return null;
        }
        if ("pm".equals(message.type) && (recipient == null || recipient.isBlank() || !visible(message, recipient))) {
            return null;
        }
        String text = message.text == null ? "" : message.text;
        if (text.length() > 140) {
            text = text.substring(0, 140);
        }
        return new Protocol.ReplySnapshot(id, message.from, text);
    }

    synchronized boolean isPrivateReplyOutsideConversation(String id, String viewer, String recipient) {
        if (id == null || id.isBlank()) {
            return false;
        }
        Entry message = messages.get(id);
        if (message == null || message.deleted || !"pm".equals(message.type)) {
            return false;
        }
        if (!visible(message, viewer)) {
            return false;
        }
        return recipient == null || recipient.isBlank() || !visible(message, recipient);
    }

    synchronized Protocol.MessagePayload edit(String id, String username, String text, Protocol.LinkPreview preview) {
        Entry message = owned(id, username);
        if (message == null) {
            return null;
        }
        message.text = text;
        message.edited = true;
        message.preview = preview;
        return message.toPayload();
    }

    synchronized Protocol.MessagePayload attachPreview(String id, String expectedText, Protocol.LinkPreview preview) {
        if (preview == null) {
            return null;
        }
        Entry message = messages.get(id);
        if (message == null || message.deleted || !expectedText.equals(message.text)) {
            return null;
        }
        message.preview = preview;
        return message.toPayload();
    }

    synchronized Protocol.MessagePayload delete(String id, String username) {
        Entry message = owned(id, username);
        if (message == null) {
            return null;
        }
        return markDeleted(message);
    }

    synchronized Protocol.MessagePayload messageForUser(String id, String username) {
        Entry message = messages.get(id);
        return message == null || !visible(message, username) ? null : message.toPayload();
    }

    synchronized Protocol.MessagePayload deleteByModerator(String id) {
        Entry message = messages.get(id);
        if (message == null || message.deleted || !"chat".equals(message.type)) {
            return null;
        }
        return markDeleted(message);
    }

    private Protocol.MessagePayload markDeleted(Entry message) {
        message.deleted = true;
        message.text = "";
        message.preview = null;
        message.reactions = null;
        return message.toPayload();
    }

    synchronized Protocol.MessagePayload react(String id, String username, String emoji) {
        Entry message = messages.get(id);
        if (message == null || !visible(message, username) || message.deleted || !isEmoji(emoji)) {
            return null;
        }
        if (message.reactions == null) {
            message.reactions = new LinkedHashMap<>();
        }
        List<String> people = message.reactions.computeIfAbsent(emoji, ignored -> new ArrayList<>());
        if (people.stream().anyMatch(name -> Username.same(name, username))) {
            people.removeIf(name -> Username.same(name, username));
        } else {
            people.add(username);
        }
        if (people.isEmpty()) {
            message.reactions.remove(emoji);
        }
        if (message.reactions.isEmpty()) {
            message.reactions = null;
        }
        return message.toPayload();
    }

    record SeenBatch(List<String> publicIds, Map<String, List<String>> pmIdsByPeer) {}

    synchronized SeenBatch markSeen(List<String> rawIds, String username) {
        List<String> publicIds = new ArrayList<>();
        Map<String, List<String>> pmIdsByPeer = new LinkedHashMap<>();
        int counted = 0;
        for (String id : rawIds) {
            if (counted >= 30) {
                break;
            }
            counted++;
            if (id == null) {
                continue;
            }
            Entry message = messages.get(id);
            if (message == null || message.deleted
                    || !visible(message, username)
                    || Username.same(message.from, username)) {
                continue;
            }
            if (message.seen == null) {
                message.seen = new ArrayList<>();
            }
            if (message.seen.stream().anyMatch(name -> Username.same(name, username))) {
                continue;
            }
            message.seen.add(username);
            if ("pm".equals(message.type)) {
                String peer = message.from == null ? "" : message.from;
                pmIdsByPeer.computeIfAbsent(peer, ignored -> new ArrayList<>()).add(id);
            } else {
                publicIds.add(id);
            }
        }
        return new SeenBatch(publicIds, pmIdsByPeer);
    }

    synchronized Protocol.MessagePayload seen(String id, String username) {
        Entry message = messages.get(id);
        if (message == null || message.deleted
                || !visible(message, username)
                || Username.same(message.from, username)) {
            return null;
        }
        if (message.seen == null) {
            message.seen = new ArrayList<>();
        }
        if (message.seen.stream().anyMatch(name -> Username.same(name, username))) {
            return null;
        }
        message.seen.add(username);
        return message.toPayload();
    }

    synchronized List<Protocol.MessagePayload> forUser(String username) {
        List<Protocol.MessagePayload> visible = new ArrayList<>();
        for (Entry message : messages.values()) {
            if (visible(message, username)) {
                visible.add(message.toPayload());
            }
        }
        return visible;
    }

    private Entry owned(String id, String username) {
        Entry message = messages.get(id);
        if (message == null || message.deleted) {
            return null;
        }
        if (!Username.same(message.from, username)) {
            return null;
        }
        return message;
    }

    private static boolean visible(Entry message, String username) {
        if (!"pm".equals(message.type)) {
            return true;
        }
        return Username.same(username, message.from) || Username.same(username, message.to);
    }

    private static boolean isEmoji(String emoji) {
        if (emoji == null || emoji.isBlank() || emoji.length() > 16) {
            return false;
        }
        return emoji.codePoints().allMatch(code -> !Character.isISOControl(code) && code > 127);
    }
}
