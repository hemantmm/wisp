package com.tcpchat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

final class RoomHistory {
    static final int MAX_PINS = 5;
    static final int MIN_POLL_OPTIONS = 2;
    static final int MAX_POLL_OPTIONS = 6;
    static final int MAX_POLL_QUESTION = 200;
    static final int MAX_POLL_OPTION = 80;

    enum PinStatus {
        PINNED,
        NOT_FOUND,
        PRIVATE_DISALLOWED,
        ALREADY_PINNED,
        LIMIT_REACHED
    }

    record Participants(String fromId, String toId) {}

    private static final class Entry {
        private final String type;
        private final String room;
        private final String id;
        private final String from;
        private final String fromId;
        private final String fromRole;
        private final String to;
        private final String toId;
        private String text;
        private final String time;
        private final Protocol.ReplySnapshot reply;
        private Protocol.LinkPreview preview;
        private boolean edited;
        private boolean deleted;
        private Map<String, List<String>> reactions;
        private List<String> seen;
        private PollState poll;
        private Protocol.AttachmentMeta attachment;

        private static final class PollState {
            private final String question;
            private final List<String> optionLabels;
            private final List<List<String>> votesByOption;

            private PollState(Protocol.PollData poll) {
                this.question = poll.question();
                this.optionLabels = new ArrayList<>(poll.options().size());
                this.votesByOption = new ArrayList<>(poll.options().size());
                for (Protocol.PollOption option : poll.options()) {
                    optionLabels.add(option.text());
                    votesByOption.add(option.votes() != null ? new ArrayList<>(option.votes()) : new ArrayList<>());
                }
            }

            private Protocol.PollData toData() {
                List<Protocol.PollOption> options = new ArrayList<>(optionLabels.size());
                for (int i = 0; i < optionLabels.size(); i++) {
                    options.add(new Protocol.PollOption(optionLabels.get(i), List.copyOf(votesByOption.get(i))));
                }
                return new Protocol.PollData(question, List.copyOf(options));
            }
        }

        private Entry(Protocol.MessagePayload payload, String fromId, String toId) {
            this.type = payload.type();
            this.room = payload.room();
            this.id = payload.id();
            this.from = payload.from();
            this.fromId = fromId;
            this.fromRole = payload.fromRole();
            this.to = payload.to();
            this.toId = toId;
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
            if (payload.poll() != null) {
                this.poll = new PollState(payload.poll());
            }
            this.attachment = payload.attachment();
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
                    seenSnapshot,
                    poll != null ? poll.toData() : null,
                    attachment);
        }
    }

    private final Consumer<String> onAttachmentRemoved;
    private final LinkedHashMap<String, Entry> messages = new LinkedHashMap<>();
    private final LinkedHashMap<String, Protocol.MessagePayload> pinnedMessages = new LinkedHashMap<>();
    private final Deque<String> publicOrder = new ArrayDeque<>();
    private final Deque<String> privateOrder = new ArrayDeque<>();
    private long publicSeq;

    RoomHistory() {
        this(null);
    }

    RoomHistory(Consumer<String> onAttachmentRemoved) {
        this.onAttachmentRemoved = onAttachmentRemoved;
    }

    private void notifyAttachmentRemoved(List<String> droppedIds) {
        if (onAttachmentRemoved != null && droppedIds != null) {
            for (String attId : droppedIds) {
                if (attId != null && !attId.isBlank()) {
                    onAttachmentRemoved.accept(attId);
                }
            }
        }
    }

    synchronized Set<String> pinnedAttachmentIds() {
        if (pinnedMessages.isEmpty()) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (Protocol.MessagePayload pin : pinnedMessages.values()) {
            if (pin.attachment() != null && pin.attachment().id() != null) {
                ids.add(pin.attachment().id());
            }
        }
        return Set.copyOf(ids);
    }

    synchronized void clear() {
        messages.clear();
        pinnedMessages.clear();
        publicOrder.clear();
        privateOrder.clear();
        publicSeq = 0;
    }

    synchronized long publicSequence() {
        return publicSeq;
    }

    void add(Protocol.MessagePayload message) {
        add(message, null, null);
    }

    void add(Protocol.MessagePayload message, String fromId, String toId) {
        List<String> dropped = addLocked(message, fromId, toId);
        notifyAttachmentRemoved(dropped);
    }

    private synchronized List<String> addLocked(Protocol.MessagePayload message, String fromId, String toId) {
        if (message == null) {
            return List.of();
        }
        String text = message.text();
        int maxText = E2ee.isValidEnvelope(text) ? E2ee.MAX_CIPHERTEXT_LENGTH : MessageGuard.MAX_TEXT;
        if (text != null && text.length() > maxText) {
            return List.of();
        }
        String messageId = message.id();
        if (messageId == null || messageId.isBlank()) {
            return List.of();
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
        messages.put(messageId, new Entry(message, fromId, toId));
        Deque<String> queue = isPrivate ? privateOrder : publicOrder;
        queue.addLast(messageId);
        List<String> dropped = null;
        while (queue.size() > MessageGuard.HISTORY_LIMIT) {
            String evictedId = queue.removeFirst();
            Entry removed = messages.remove(evictedId);
            if (removed != null && removed.attachment != null && !pinnedMessages.containsKey(evictedId)) {
                if (dropped == null) {
                    dropped = new ArrayList<>();
                }
                dropped.add(removed.attachment.id());
            }
        }
        return dropped != null ? dropped : List.of();
    }

    synchronized Participants participantsOf(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        Entry message = messages.get(id);
        return message == null ? null : new Participants(message.fromId, message.toId);
    }

    synchronized Protocol.ReplySnapshot replySnapshot(String id, String viewer) {
        return replySnapshot(id, null, viewer, null, null);
    }

    synchronized Protocol.ReplySnapshot replySnapshot(String id, String viewer, String recipient) {
        return replySnapshot(id, null, viewer, null, recipient);
    }

    synchronized Protocol.ReplySnapshot replySnapshot(
            String id, String viewerId, String viewer, String recipientId, String recipient) {
        Entry message = messages.get(id);
        if (message == null || !visible(message, viewerId, viewer) || message.deleted) {
            return null;
        }
        if ("pm".equals(message.type)
                && ((recipientId == null && (recipient == null || recipient.isBlank()))
                || !visible(message, recipientId, recipient))) {
            return null;
        }
        String text = message.text == null ? "" : message.text;
        if (text.isEmpty() && message.attachment != null) {
            text = "[Attachment: " + message.attachment.name() + "]";
        }
        if (!E2ee.isEnvelope(text) && text.length() > 140) {
            text = text.substring(0, 140);
        }
        return new Protocol.ReplySnapshot(id, message.from, text);
    }

    synchronized boolean isPrivateReplyOutsideConversation(String id, String viewer, String recipient) {
        return isPrivateReplyOutsideConversation(id, null, viewer, null, recipient);
    }

    synchronized boolean isPrivateReplyOutsideConversation(
            String id, String viewerId, String viewer, String recipientId, String recipient) {
        if (id == null || id.isBlank()) {
            return false;
        }
        Entry message = messages.get(id);
        if (message == null || message.deleted || !"pm".equals(message.type)) {
            return false;
        }
        if (!visible(message, viewerId, viewer)) {
            return false;
        }
        return (recipientId == null && (recipient == null || recipient.isBlank()))
                || !visible(message, recipientId, recipient);
    }

    synchronized Protocol.MessagePayload edit(String id, String username, String text, Protocol.LinkPreview preview) {
        return edit(id, null, username, text, preview);
    }

    synchronized Protocol.MessagePayload edit(
            String id, String participantId, String username, String text, Protocol.LinkPreview preview) {
        Entry message = owned(id, participantId, username);
        if (message == null || message.poll != null) {
            return null;
        }
        message.text = text;
        message.edited = true;
        message.preview = preview;
        Protocol.MessagePayload payload = message.toPayload();
        syncPinned(id, payload);
        return payload;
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
        Protocol.MessagePayload payload = message.toPayload();
        syncPinned(id, payload);
        return payload;
    }

    Protocol.MessagePayload delete(String id, String username) {
        return delete(id, null, username);
    }

    Protocol.MessagePayload delete(String id, String participantId, String username) {
        String droppedAttId = null;
        Protocol.MessagePayload result;
        synchronized (this) {
            Entry message = owned(id, participantId, username);
            if (message == null) {
                return null;
            }
            droppedAttId = message.attachment != null ? message.attachment.id() : null;
            result = markDeletedLocked(message);
        }
        if (droppedAttId != null) {
            notifyAttachmentRemoved(List.of(droppedAttId));
        }
        return result;
    }

    synchronized Protocol.MessagePayload messageForUser(String id, String username) {
        return messageForUser(id, null, username);
    }

    synchronized Protocol.MessagePayload messageForUser(String id, String participantId, String username) {
        Entry message = messages.get(id);
        return message == null || !visible(message, participantId, username) ? null : message.toPayload();
    }

    Protocol.MessagePayload deleteByModerator(String id) {
        String droppedAttId;
        Protocol.MessagePayload result;
        synchronized (this) {
            Entry message = messages.get(id);
            if (message == null || message.deleted || !"chat".equals(message.type)) {
                return null;
            }
            droppedAttId = message.attachment != null ? message.attachment.id() : null;
            result = markDeletedLocked(message);
        }
        if (droppedAttId != null) {
            notifyAttachmentRemoved(List.of(droppedAttId));
        }
        return result;
    }

    private Protocol.MessagePayload markDeletedLocked(Entry message) {
        message.deleted = true;
        message.text = "";
        message.preview = null;
        message.reactions = null;
        message.poll = null;
        message.attachment = null;
        pinnedMessages.remove(message.id);
        return message.toPayload();
    }

    synchronized PinStatus pin(String id) {
        if (id == null || id.isBlank()) {
            return PinStatus.NOT_FOUND;
        }
        if (pinnedMessages.containsKey(id)) {
            return PinStatus.ALREADY_PINNED;
        }
        Entry message = messages.get(id);
        if (message == null || message.deleted) {
            return PinStatus.NOT_FOUND;
        }
        if (!"chat".equals(message.type)) {
            return PinStatus.PRIVATE_DISALLOWED;
        }
        if (pinnedMessages.size() >= MAX_PINS) {
            return PinStatus.LIMIT_REACHED;
        }
        pinnedMessages.put(id, message.toPayload());
        return PinStatus.PINNED;
    }

    boolean unpin(String id) {
        String droppedAttId = null;
        synchronized (this) {
            if (id == null || id.isBlank()) {
                return false;
            }
            Protocol.MessagePayload removed = pinnedMessages.remove(id);
            if (removed == null) {
                return false;
            }
            if (removed.attachment() != null && !messages.containsKey(id)) {
                droppedAttId = removed.attachment().id();
            }
        }
        if (droppedAttId != null) {
            notifyAttachmentRemoved(List.of(droppedAttId));
        }
        return true;
    }

    synchronized boolean isPinned(String id) {
        return id != null && pinnedMessages.containsKey(id);
    }

    synchronized List<Protocol.MessagePayload> pins() {
        return List.copyOf(pinnedMessages.values());
    }

    private void syncPinned(String id, Protocol.MessagePayload updated) {
        if (pinnedMessages.containsKey(id)) {
            pinnedMessages.put(id, updated);
        }
    }

    synchronized Protocol.MessagePayload react(String id, String username, String emoji) {
        return react(id, null, username, emoji);
    }

    synchronized Protocol.MessagePayload react(String id, String participantId, String username, String emoji) {
        Entry message = messages.get(id);
        if (message == null || !visible(message, participantId, username) || message.deleted || !isEmoji(emoji)) {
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
        Protocol.MessagePayload payload = message.toPayload();
        syncPinned(id, payload);
        return payload;
    }

    static Protocol.PollData normalizePoll(String rawQuestion, List<String> rawOptions) {
        String question = rawQuestion == null ? "" : rawQuestion.replace('\r', ' ').replace('\n', ' ').trim();
        if (question.isEmpty() || question.length() > MAX_POLL_QUESTION || rawOptions == null) {
            return null;
        }
        List<Protocol.PollOption> options = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String rawOption : rawOptions) {
            if (rawOption == null) {
                return null;
            }
            String option = rawOption.replace('\r', ' ').replace('\n', ' ').trim();
            if (option.isEmpty() || option.length() > MAX_POLL_OPTION || !seen.add(option.toLowerCase(Locale.ROOT))) {
                return null;
            }
            options.add(new Protocol.PollOption(option, List.of()));
        }
        if (options.size() < MIN_POLL_OPTIONS || options.size() > MAX_POLL_OPTIONS) {
            return null;
        }
        return new Protocol.PollData(question, List.copyOf(options));
    }

    static Protocol.PollData parsePollInput(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmedRaw = raw.trim();
        List<String> tokens;
        if (!trimmedRaw.startsWith("\"") && !trimmedRaw.startsWith("'") && trimmedRaw.contains("|")) {
            tokens = splitPipeTokens(trimmedRaw);
        } else {
            tokens = parsePollTokens(trimmedRaw);
            if (tokens.size() < 1 + MIN_POLL_OPTIONS && trimmedRaw.contains("|")) {
                tokens = splitPipeTokens(trimmedRaw);
            }
        }
        if (tokens.size() < 1 + MIN_POLL_OPTIONS) {
            return null;
        }
        return normalizePoll(tokens.get(0), tokens.subList(1, tokens.size()));
    }

    private static List<String> splitPipeTokens(String raw) {
        List<String> parts = new ArrayList<>();
        for (String segment : raw.split("\\|")) {
            String trimmed = segment.trim();
            if (!trimmed.isEmpty()) {
                parts.add(trimmed);
            }
        }
        return parts;
    }

    private static List<String> parsePollTokens(String raw) {
        List<String> tokens = new ArrayList<>();
        int i = 0;
        int len = raw.length();
        while (i < len) {
            while (i < len && Character.isWhitespace(raw.charAt(i))) {
                i++;
            }
            if (i >= len) {
                break;
            }
            char first = raw.charAt(i);
            StringBuilder current = new StringBuilder();
            if (first == '"' || first == '\'') {
                char quote = first;
                i++;
                while (i < len) {
                    char ch = raw.charAt(i++);
                    if (ch == '\\' && i < len) {
                        current.append(raw.charAt(i++));
                    } else if (ch == quote) {
                        break;
                    } else {
                        current.append(ch);
                    }
                }
            } else {
                while (i < len && !Character.isWhitespace(raw.charAt(i))) {
                    current.append(raw.charAt(i++));
                }
            }
            String token = current.toString().trim();
            if (!token.isEmpty()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    synchronized Protocol.MessagePayload vote(String id, String username, int optionIndex) {
        return vote(id, null, username, optionIndex);
    }

    synchronized Protocol.MessagePayload vote(String id, String participantId, String username, int optionIndex) {
        Entry message = messages.get(id);
        if (message == null || !visible(message, participantId, username)
                || message.deleted || message.poll == null || !Username.isValid(username)) {
            return null;
        }
        List<List<String>> votes = message.poll.votesByOption;
        if (optionIndex < 0 || optionIndex >= votes.size()) {
            return null;
        }
        boolean alreadyVotedThis = votes.get(optionIndex).stream().anyMatch(name -> Username.same(name, username));
        for (List<String> optionVotes : votes) {
            optionVotes.removeIf(name -> Username.same(name, username));
        }
        if (!alreadyVotedThis) {
            votes.get(optionIndex).add(username);
        }
        Protocol.MessagePayload payload = message.toPayload();
        syncPinned(id, payload);
        return payload;
    }

    record SeenBatch(
            List<String> publicIds,
            Map<String, List<String>> pmIdsByPeer,
            Map<String, List<String>> pmIdsByPeerId) {
        SeenBatch(List<String> publicIds, Map<String, List<String>> pmIdsByPeer) {
            this(publicIds, pmIdsByPeer, Map.of());
        }
    }

    synchronized SeenBatch markSeen(List<String> rawIds, String username) {
        return markSeen(rawIds, null, username);
    }

    synchronized SeenBatch markSeen(List<String> rawIds, String participantId, String username) {
        List<String> publicIds = new ArrayList<>();
        Map<String, List<String>> pmIdsByPeer = new LinkedHashMap<>();
        Map<String, List<String>> pmIdsByPeerId = new LinkedHashMap<>();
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
                    || !visible(message, participantId, username)
                    || matches(message.fromId, message.from, participantId, username)) {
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
                if (message.fromId != null && !message.fromId.isBlank()) {
                    pmIdsByPeerId.computeIfAbsent(message.fromId, ignored -> new ArrayList<>()).add(id);
                } else {
                    String peer = message.from == null ? "" : message.from;
                    pmIdsByPeer.computeIfAbsent(peer, ignored -> new ArrayList<>()).add(id);
                }
            } else {
                publicIds.add(id);
            }
        }
        return new SeenBatch(publicIds, pmIdsByPeer, pmIdsByPeerId);
    }

    synchronized Protocol.MessagePayload seen(String id, String username) {
        return seen(id, null, username);
    }

    synchronized Protocol.MessagePayload seen(String id, String participantId, String username) {
        Entry message = messages.get(id);
        if (message == null || message.deleted
                || !visible(message, participantId, username)
                || matches(message.fromId, message.from, participantId, username)) {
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
        return forUser(null, username);
    }

    synchronized List<Protocol.MessagePayload> forUser(String participantId, String username) {
        List<Protocol.MessagePayload> visible = new ArrayList<>();
        for (Entry message : messages.values()) {
            if (visible(message, participantId, username)) {
                visible.add(message.toPayload());
            }
        }
        return visible;
    }

    private Entry owned(String id, String participantId, String username) {
        Entry message = messages.get(id);
        if (message == null || message.deleted) {
            return null;
        }
        if (!matches(message.fromId, message.from, participantId, username)) {
            return null;
        }
        return message;
    }

    private static boolean visible(Entry message, String participantId, String username) {
        if (!"pm".equals(message.type)) {
            return true;
        }
        return matches(message.fromId, message.from, participantId, username)
                || matches(message.toId, message.to, participantId, username);
    }

    static boolean matchesIdentity(String storedId, String storedName, String actorId, String actorName) {
        return matches(storedId, storedName, actorId, actorName);
    }

    private static boolean matches(String storedId, String storedName, String actorId, String actorName) {
        if (storedId != null && !storedId.isBlank()) {
            return actorId != null && !actorId.isBlank() && storedId.equals(actorId);
        }
        return actorId == null && Username.same(actorName, storedName);
    }

    private static boolean isEmoji(String emoji) {
        if (emoji == null || emoji.isBlank() || emoji.length() > 16) {
            return false;
        }
        return emoji.codePoints().allMatch(code -> !Character.isISOControl(code) && code > 127);
    }
}
