package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;
import io.javalin.websocket.WsContext;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class WebChatServer {
    public static final int DEFAULT_PORT = 8080;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ScheduledExecutorService departures = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "departures");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService roomUpdates = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "room-updates");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService authExecutor = new ThreadPoolExecutor(
            2,
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())),
            30L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32),
            task -> {
                Thread thread = new Thread(task, "auth-hasher");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());
    private final RoomManager roomManager;
    private final MessageGuard guard;
    private final LinkPreviews linkPreviews;
    private final TrustedProxy trustedProxy;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ConcurrentHashMap<WsContext, Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<WsContext, Object> writeLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<WsContext, String> replacedContexts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Room> pendingRoomSeq = new ConcurrentHashMap<>();
    private final Set<WsContext> pendingAuth = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean roomsBroadcastPending = new AtomicBoolean(false);
    private final AtomicBoolean roomSeqBroadcastPending = new AtomicBoolean(false);
    private volatile Javalin app;

    public WebChatServer() {
        this(new MessageGuard(), new LinkPreviews(), TrustedProxy.fromEnv());
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews) {
        this(guard, linkPreviews, TrustedProxy.disabled());
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy) {
        this(guard, linkPreviews, trustedProxy, RoomManager.DEFAULT_MAX_ROOMS, Room.DEFAULT_IDLE_EMPTY_MS);
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy,
                  int maxRooms, long idleEmptyMs) {
        this.guard = guard;
        this.linkPreviews = linkPreviews;
        this.trustedProxy = trustedProxy != null ? trustedProxy : TrustedProxy.disabled();
        this.roomManager = new RoomManager(departures, this::onRoomsChanged, maxRooms, idleEmptyMs);
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            port = Integer.parseInt(envPort);
        } else if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        new WebChatServer().start(port);
    }

    void start(int port) {
        Javalin server = Javalin.create(config -> {
            config.staticFiles.add("/public", Location.CLASSPATH);
            config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.anyHost()));
        });

        server.get("/room", ctx -> {
            String roomName = ctx.queryParam("name");
            if (roomName == null || roomName.isBlank()) {
                roomName = ctx.queryParam("room");
            }
            if (roomName == null || roomName.isBlank()) {
                roomName = Room.DEFAULT_ROOM;
            }
            String normalized = Room.normalize(roomName);
            if (normalized == null) {
                ctx.status(400).json(Map.of("error", "Invalid room name"));
                return;
            }
            Room room = roomManager.get(normalized);
            if (room == null) {
                ctx.json(Map.of("room", normalized, "open", false));
            } else {
                ctx.json(room.roomStatus());
            }
        });

        server.get("/rooms", ctx -> ctx.json(roomManager.listActiveRooms()));

        server.get("/r/{room}", ctx -> {
            String room = ctx.pathParam("room");
            String normalized = Room.normalize(room);
            ctx.redirect("/#" + (normalized != null ? normalized : Room.DEFAULT_ROOM));
        });

        server.ws("/ws", ws -> {
            ws.onConnect(ctx -> {
                writeLocks.putIfAbsent(ctx, new Object());
                ctx.enableAutomaticPings(8, TimeUnit.SECONDS);
                send(ctx, roomsPayload());
            });
            ws.onMessage(ctx -> handleMessage(ctx, ctx.message()));
            ws.onClose(ctx -> leave(ctx));
            ws.onError(ctx -> leave(ctx));
        });

        server.start(port);
        this.app = server;
        System.out.println("Chat app listening on http://localhost:" + server.port());
    }

    int port() {
        Javalin server = app;
        return server != null ? server.port() : -1;
    }

    void stop() {
        Javalin server = app;
        app = null;
        if (server != null) {
            server.stop();
        }
        departures.shutdownNow();
        roomUpdates.shutdownNow();
        authExecutor.shutdownNow();
        linkPreviews.close();
    }

    private void handleMessage(WsContext ctx, String raw) {
        if (guard.tooLargeFrame(raw)) {
            send(ctx, error("Message is too large."));
            return;
        }
        Map<String, Object> incoming;
        try {
            incoming = mapper.readValue(raw, MAP_TYPE);
        } catch (Exception e) {
            send(ctx, error("Invalid message."));
            return;
        }

        String type = String.valueOf(incoming.getOrDefault("type", ""));
        Session session = sessions.get(ctx);

        if ("ping".equals(type)) {
            send(ctx, Map.of("type", "pong"));
            return;
        }

        if (session == null) {
            if ("join".equals(type)) {
                dispatchJoin(ctx, incoming, true);
            } else {
                String replacedRoom = replacedContexts.get(ctx);
                if (replacedRoom != null) {
                    sendAndClose(ctx, replacedPayload(replacedRoom), 1000, "Moved to another tab");
                } else {
                    send(ctx, error("Join with a username first."));
                }
            }
            return;
        }

        if ("join".equals(type)) {
            dispatchJoin(ctx, incoming, false);
            return;
        }

        Room room = session.room();
        String username = session.username();

        switch (type) {
            case "chat" -> broadcastChat(ctx, room, username, stringify(incoming.get("text")), stringify(incoming.get("replyTo")));
            case "pm" -> sendPrivate(ctx, room, username, stringify(incoming.get("to")), stringify(incoming.get("text")), stringify(incoming.get("replyTo")));
            case "typing" -> showTyping(room, username, stringify(incoming.get("to")));
            case "seen" -> markSeen(room, username, incoming.get("ids"));
            case "edit" -> editMessage(ctx, room, username, stringify(incoming.get("id")), stringify(incoming.get("text")));
            case "delete" -> deleteMessage(ctx, room, username, stringify(incoming.get("id")));
            case "react" -> react(ctx, room, username, stringify(incoming.get("id")), stringify(incoming.get("emoji")));
            case "kick" -> kickUser(ctx, room, username, stringify(incoming.get("to")));
            case "mute" -> setUserMuted(ctx, room, username, stringify(incoming.get("to")), true);
            case "unmute" -> setUserMuted(ctx, room, username, stringify(incoming.get("to")), false);
            case "promote" -> changeModerator(ctx, room, username, stringify(incoming.get("to")), true);
            case "demote" -> changeModerator(ctx, room, username, stringify(incoming.get("to")), false);
            case "transfer" -> transferOwnership(ctx, room, username, stringify(incoming.get("to")));
            case "privacy" -> configurePrivacy(ctx, room, username, incoming);
            case "create-invite" -> createInvite(ctx, room, username);
            case "list-invites" -> listInvites(ctx, room, username);
            case "revoke-invite" -> revokeInvite(ctx, room, username, stringify(incoming.get("invite")));
            case "end-room" -> endRoomNow(ctx, room, username);
            case "users" -> send(ctx, room.usersPayload());
            case "leave" -> departNow(ctx);
            default -> send(ctx, error("Unknown message type."));
        }
    }

    private void dispatchJoin(WsContext ctx, Map<String, Object> incoming, boolean unjoined) {
        if (guard.tooFast(ctx) || guard.joinTooFast(clientAddress(ctx))) {
            send(ctx, error("You're sending too fast. Wait a moment."));
            return;
        }
        if (unjoined) {
            replacedContexts.remove(ctx);
        }
        String rawRoom = stringify(incoming.get("room"));
        String username = stringify(incoming.get("username"));
        String token = stringify(incoming.get("token"));
        String lifetime = stringify(incoming.get("lifetime"));
        boolean privateRoom = Boolean.TRUE.equals(incoming.get("privateRoom"));
        String password = stringify(incoming.get("password"));
        String invite = stringify(incoming.get("invite"));
        String access = stringify(incoming.get("access"));
        if (hasText(password) || hasText(access)) {
            submitAuthTask(ctx, () -> join(ctx, rawRoom, username, token, lifetime,
                    privateRoom, password, invite, access));
            return;
        }
        if (pendingAuth.contains(ctx)) {
            send(ctx, error("Authentication already in progress."));
            return;
        }
        join(ctx, rawRoom, username, token, lifetime, privateRoom, password, invite, access);
    }

    private void submitAuthTask(WsContext ctx, Runnable task) {
        if (!pendingAuth.add(ctx)) {
            send(ctx, error("Authentication already in progress."));
            return;
        }
        try {
            authExecutor.execute(() -> {
                try {
                    if (ctx.session.isOpen()) {
                        task.run();
                    }
                } finally {
                    pendingAuth.remove(ctx);
                }
            });
        } catch (RejectedExecutionException e) {
            pendingAuth.remove(ctx);
            send(ctx, error("Server is busy. Try again in a moment."));
        }
    }

    private void join(WsContext ctx, String rawRoom, String name, String token, String requestedLifetime,
                      boolean privateRoom, String password, String invite, String access) {
        String username = name == null ? "" : name.trim();
        if (!Username.isValid(username)) {
            send(ctx, error("Use 1–20 letters, digits, or underscores."));
            return;
        }
        if (!Username.isValidToken(token)) {
            send(ctx, error("Missing device token."));
            return;
        }

        String targetRoomName = rawRoom;
        if (targetRoomName == null || targetRoomName.isBlank()) {
            targetRoomName = ctx.queryParam("room");
        }
        String normalizedRoom = Room.normalize(targetRoomName);
        if (normalizedRoom == null) {
            send(ctx, error("Room names must be 1–30 letters, digits, dashes, or underscores."));
            return;
        }

        boolean hasPassword = hasText(password);
        boolean hasInvite = hasText(invite);
        boolean hasAccess = hasText(access);
        if (!hasPassword && (hasInvite || hasAccess) && roomManager.get(normalizedRoom) == null) {
            send(ctx, error("This invite link is no longer valid."));
            return;
        }

        String clientIp = clientAddress(ctx);
        while (true) {
            Room targetRoom = roomManager.getOrCreate(normalizedRoom);
            if (targetRoom == null) {
                send(ctx, error("Too many active rooms right now. Try again later."));
                return;
            }
            Room.AuthSnapshot authState = targetRoom.authSnapshot();
            if (authState.closed() || roomManager.get(normalizedRoom) != targetRoom) {
                continue;
            }
            if (!authState.open() && !hasPassword && (hasInvite || hasAccess)) {
                roomManager.removeIfUnopened(targetRoom);
                send(ctx, error("This invite link is no longer valid."));
                return;
            }
            String effectivePassword = null;
            String effectiveInvite = null;
            if (hasPassword) {
                effectivePassword = password;
            } else if (hasInvite) {
                effectiveInvite = invite;
            } else if (hasAccess) {
                if (targetRoom.hasInvite(access)) {
                    effectiveInvite = access;
                } else {
                    effectivePassword = access;
                }
            }

            String authKey = clientIp + ":" + targetRoom.name();
            boolean passwordVerified = false;
            Room.PasswordCredentials precomputed = null;
            if (authState.open() && authState.privateRoom()) {
                long retryAfter = guard.authRetryAfterSeconds(authKey);
                if (retryAfter > 0) {
                    send(ctx, error("Too many failed attempts. Try again in " + retryAfter + "s."));
                    return;
                }
                if (hasText(effectivePassword)) {
                    if (!Room.matchesSnapshot(authState, effectivePassword)) {
                        long lockedFor = guard.recordAuthFailure(authKey);
                        send(ctx, error(lockedFor > 0
                                ? "Too many failed attempts. Try again in " + lockedFor + "s."
                                : "This room is private. Join with a valid invite link or room password."));
                        return;
                    }
                    passwordVerified = true;
                }
            } else if (!authState.open() && privateRoom && hasText(effectivePassword)) {
                if (effectivePassword.length() < 8 || effectivePassword.length() > 128) {
                    roomManager.removeIfUnopened(targetRoom);
                    send(ctx, error("Room passwords must be 8–128 characters."));
                    return;
                }
                if (guard.isRoomCreateLimited(clientIp)) {
                    roomManager.removeIfUnopened(targetRoom);
                    send(ctx, error("You're creating rooms too fast. Wait a moment."));
                    return;
                }
                precomputed = Room.hashNewPassword(effectivePassword);
            }

            JoinOutcome outcome;
            synchronized (targetRoom.lock()) {
                if (targetRoom.isClosed() || roomManager.get(normalizedRoom) != targetRoom) {
                    continue;
                }
                if (!targetRoom.matchesAuthSnapshot(authState)) {
                    continue;
                }
                if (!ctx.session.isOpen()) {
                    roomManager.removeIfUnopened(targetRoom);
                    return;
                }
                if (!targetRoom.isOpen() && guard.roomCreateTooFast(clientIp)) {
                    roomManager.removeIfUnopened(targetRoom);
                    send(ctx, error("You're creating rooms too fast. Wait a moment."));
                    return;
                }
                outcome = joinRoomLocked(ctx, targetRoom, username, token, requestedLifetime, privateRoom,
                        effectivePassword, effectiveInvite, passwordVerified, precomputed, authKey);
                if (outcome == null) {
                    roomManager.removeIfUnopened(targetRoom);
                    return;
                }
            }
            finishJoin(ctx, outcome);
            return;
        }
    }

    private JoinOutcome joinRoomLocked(WsContext ctx, Room targetRoom, String username, String token,
                                       String requestedLifetime, boolean privateRoom, String password,
                                       String invite, boolean passwordVerified,
                                       Room.PasswordCredentials precomputed, String authKey) {
        if (targetRoom.isOpen() && targetRoom.isPrivate()) {
            if (!passwordVerified && !targetRoom.canJoin(username, token, invite, null)) {
                long lockedFor = guard.recordAuthFailure(authKey);
                send(ctx, error(lockedFor > 0
                        ? "Too many failed attempts. Try again in " + lockedFor + "s."
                        : "This room is private. Join with a valid invite link or room password."));
                return null;
            }
            guard.clearAuthFailures(authKey);
        }
        if (!targetRoom.isOpen() && privateRoom && password != null && !password.isEmpty()
                && (password.length() < 8 || password.length() > 128)) {
            send(ctx, error("Room passwords must be 8–128 characters."));
            return null;
        }

        ChatConnection connection = payload -> send(ctx, payload);
        ClientRegistry.Claim claim = targetRoom.registry().claim(username, token, connection);
        if (claim == ClientRegistry.Claim.INVALID) {
            send(ctx, error("Use 1–20 letters, digits, or underscores."));
            return null;
        }
        if (claim == ClientRegistry.Claim.TAKEN) {
            send(ctx, error("That username belongs to another device in this room."));
            return null;
        }

        boolean reconnect = claim == ClientRegistry.Claim.RECLAIM;
        String displayName = targetRoom.registry().displayName(username);

        if (!targetRoom.openWithCredentials(displayName, requestedLifetime, privateRoom, password, precomputed)) {
            targetRoom.registry().release(displayName, connection);
            send(ctx, error("Pick 1 hour, 24 hours, or when the last person leaves."));
            return null;
        }
        targetRoom.markOccupied();
        targetRoom.authorize(displayName);
        targetRoom.claimOwnerIfVacant(displayName);

        Session existingSession = sessions.get(ctx);
        Session departedOtherRoomSession = null;
        boolean leftPublicRoom = false;
        if (existingSession != null) {
            if (existingSession.room() == targetRoom) {
                if (!Username.same(existingSession.username(), displayName)) {
                    targetRoom.leaveNow(existingSession.username(), existingSession.connection());
                }
            } else {
                leftPublicRoom = !existingSession.room().isPrivate();
                departedOtherRoomSession = existingSession;
            }
        }

        List<WsContext> replaced = new ArrayList<>();
        sessions.entrySet().removeIf(entry -> {
            boolean sameUser = entry.getValue().room() == targetRoom
                    && Username.same(entry.getValue().username(), displayName)
                    && entry.getKey() != ctx;
            if (sameUser) {
                replacedContexts.put(entry.getKey(), targetRoom.name());
                replaced.add(entry.getKey());
            }
            return sameUser;
        });

        sessions.put(ctx, new Session(targetRoom, displayName, connection));

        Map<String, Object> usersPayload = targetRoom.usersPayload();
        Map<String, Object> welcome = new LinkedHashMap<>();
        welcome.put("type", "welcome");
        welcome.put("room", targetRoom.name());
        welcome.put("username", displayName);
        welcome.put("reconnected", reconnect);
        welcome.put("history", targetRoom.history().forUser(displayName));
        welcome.putAll(targetRoom.roomFields());
        welcome.putAll(usersPayload);
        welcome.put("type", "welcome");
        welcome.put("role", targetRoom.roleOf(displayName));

        return new JoinOutcome(
                targetRoom,
                displayName,
                reconnect,
                targetRoom.isPrivate(),
                leftPublicRoom,
                departedOtherRoomSession,
                replaced,
                welcome,
                usersPayload);
    }

    private void finishJoin(WsContext ctx, JoinOutcome outcome) {
        if (outcome.departedOtherRoomSession() != null) {
            Session prior = outcome.departedOtherRoomSession();
            prior.room().leaveNow(prior.username(), prior.connection());
        }
        for (WsContext oldCtx : outcome.replaced()) {
            sendAndClose(oldCtx, replacedPayload(outcome.room().name()), 1000, "Moved to another tab");
        }
        send(ctx, outcome.welcome());
        if (!outcome.reconnected()) {
            outcome.room().registry().broadcast(system(outcome.displayName() + " joined #" + outcome.room().name()));
        }
        outcome.room().registry().broadcast(outcome.usersPayload());
        if (!outcome.privateRoom() || outcome.leftPublicRoom()) {
            scheduleRoomsBroadcast();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isEmpty();
    }

    private void broadcastChat(WsContext ctx, Room room, String from, String text, String replyTo) {
        if (room.isMuted(from)) {
            send(ctx, error("You are muted in this room."));
            return;
        }
        String message = checkedText(ctx, from, text);
        if (message == null) {
            return;
        }
        Map<String, Object> payload = baseMessage("chat", room, from, message, replyTo);
        if (!room.remember(payload)) {
            send(ctx, error("This room has ended."));
            return;
        }
        room.registry().broadcast(payload);
        if (!room.isPrivate()) {
            scheduleRoomSequenceUpdate(room);
        }
        if (!payload.containsKey("preview")) {
            schedulePreview(room, stringify(payload.get("id")), message);
        }
    }

    private void sendPrivate(WsContext ctx, Room room, String from, String to, String text, String replyTo) {
        if (room.isMuted(from)) {
            send(ctx, error("You are muted in this room."));
            return;
        }
        String target = to == null ? "" : to.trim();
        if (!Username.isValid(target)) {
            send(ctx, error("Private messages need a user and some text."));
            return;
        }
        String message = checkedText(ctx, from, text);
        if (message == null) {
            return;
        }
        if (Username.same(target, from)) {
            send(ctx, error("You cannot message yourself."));
            return;
        }
        String canonicalTo = room.registry().displayName(target);
        boolean online = room.registry().usernames().stream().anyMatch(name -> Username.same(name, target));
        if (!online) {
            send(ctx, error("User not found in this room: " + target));
            return;
        }
        Map<String, Object> payload = baseMessage("pm", room, from, message, replyTo);
        payload.put("to", canonicalTo);
        if (!room.remember(payload)) {
            send(ctx, error("This room has ended."));
            return;
        }
        deliver(room, payload, false);
        if (!payload.containsKey("preview")) {
            schedulePreview(room, stringify(payload.get("id")), message);
        }
    }

    private String checkedText(WsContext ctx, String from, String text) {
        String message = text == null ? "" : text.trim();
        if (message.isEmpty()) {
            return null;
        }
        if (guard.tooLong(message)) {
            send(ctx, error("Messages can be at most " + MessageGuard.MAX_TEXT + " characters."));
            return null;
        }
        if (guard.tooFast(Username.key(from))) {
            send(ctx, error("You're sending too fast. Wait a moment."));
            return null;
        }
        return message;
    }

    private Map<String, Object> baseMessage(String type, Room room, String from, String text, String replyTo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        payload.put("room", room.name());
        payload.put("id", UUID.randomUUID().toString());
        payload.put("from", from);
        payload.put("fromRole", room.roleOf(from));
        payload.put("text", text);
        payload.put("time", Instant.now().toString());
        Map<String, Object> reply = room.history().replySnapshot(replyTo, from);
        if (reply != null) {
            payload.put("reply", reply);
        }
        Map<String, Object> preview = linkPreviews.cachedForText(text);
        if (preview != null) {
            payload.put("preview", preview);
        }
        return payload;
    }

    private void schedulePreview(Room room, String messageId, String expectedText) {
        if (LinkPreviews.extractUrl(expectedText) == null) {
            return;
        }
        linkPreviews.forTextAsync(expectedText).thenAccept(preview -> {
            if (preview == null || !room.isOpen()) {
                return;
            }
            Map<String, Object> updated = room.history().attachPreview(messageId, expectedText, preview);
            if (updated != null && room.isOpen()) {
                deliver(room, updated, true);
            }
        });
    }

    private void showTyping(Room room, String username, String to) {
        if (room.isMuted(username)) {
            return;
        }
        if (guard.typingTooSoon(Username.key(username) + ":typing")) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "typing");
        payload.put("room", room.name());
        payload.put("from", username);
        if (Username.isValid(to)) {
            payload.put("to", room.registry().displayName(to));
            room.registry().sendTo(to, payload);
            return;
        }
        room.registry().broadcastExcept(username, payload);
    }

    private void markSeen(Room room, String username, Object rawIds) {
        if (!(rawIds instanceof List<?> ids) || ids.isEmpty()) {
            return;
        }
        RoomHistory.SeenBatch batch = room.history().markSeen(ids, username);
        if (!batch.publicIds().isEmpty()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", "seen");
            payload.put("room", room.name());
            payload.put("user", username);
            payload.put("ids", batch.publicIds());
            room.registry().broadcast(payload);
        }
        for (Map.Entry<String, List<String>> entry : batch.pmIdsByPeer().entrySet()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", "seen");
            payload.put("room", room.name());
            payload.put("user", username);
            payload.put("ids", entry.getValue());
            room.registry().sendTo(entry.getKey(), payload);
            room.registry().sendTo(username, payload);
        }
    }

    private void editMessage(WsContext ctx, Room room, String username, String id, String text) {
        if (room.isMuted(username)) {
            send(ctx, error("You are muted in this room."));
            return;
        }
        String message = checkedText(ctx, username, text);
        if (message == null) {
            return;
        }
        Map<String, Object> cachedPreview = linkPreviews.cachedForText(message);
        Map<String, Object> updated = room.history().edit(id, username, message, cachedPreview);
        if (updated == null) {
            send(ctx, error("You can only edit your own messages."));
            return;
        }
        deliver(room, updated, true);
        if (cachedPreview == null) {
            schedulePreview(room, id, message);
        }
    }

    private void deleteMessage(WsContext ctx, Room room, String username, String id) {
        if (guard.tooFast(Username.key(username))) {
            send(ctx, error("You're sending too fast. Wait a moment."));
            return;
        }
        Map<String, Object> updated = room.history().delete(id, username);
        if (updated == null) {
            Map<String, Object> target = room.history().messageForUser(id, username);
            if (target == null || !"chat".equals(target.get("type"))
                    || !room.canModerateUser(username, stringify(target.get("from")))) {
                send(ctx, error("You can only delete your own messages or messages from users you moderate."));
                return;
            }
            updated = room.history().deleteByModerator(id);
            if (updated == null) {
                send(ctx, error("That message can no longer be deleted."));
                return;
            }
        }
        deliver(room, updated, true);
    }

    private void kickUser(WsContext ctx, Room room, String actor, String targetName) {
        String target = validModerationTarget(ctx, room, actor, targetName, true);
        if (target == null) {
            return;
        }
        Map.Entry<WsContext, Session> targetSession;
        synchronized (room.lock()) {
            targetSession = sessions.entrySet().stream()
                    .filter(entry -> entry.getValue().room() == room
                            && Username.same(entry.getValue().username(), target))
                    .findFirst().orElse(null);
            if (targetSession != null) {
                if (!sessions.remove(targetSession.getKey(), targetSession.getValue())
                        || !room.onKicked(target, targetSession.getValue().connection())) {
                    send(ctx, error("That user is no longer in this room."));
                    return;
                }
            } else {
                ChatConnection graceConnection = room.registry().connectionOf(target);
                if (graceConnection == null || !room.onKicked(target, graceConnection)) {
                    send(ctx, error("That user is no longer in this room."));
                    return;
                }
            }
        }

        if (targetSession != null) {
            send(targetSession.getKey(), Map.of(
                    "type", "kicked",
                    "room", room.name(),
                    "text", "You were removed from #" + room.name() + " by " + actor + ". You may rejoin."));
            guard.forget(targetSession.getKey());
        }
        room.registry().broadcast(system(target + " was removed from the room by " + actor + "."));
        room.registry().broadcast(room.usersPayload());
        if (!room.isPrivate()) {
            scheduleRoomsBroadcast();
        }
    }

    private void setUserMuted(WsContext ctx, Room room, String actor, String targetName, boolean muted) {
        String target = validModerationTarget(ctx, room, actor, targetName, muted);
        if (target == null) {
            return;
        }
        if (room.isMuted(target) == muted) {
            send(ctx, error(muted ? "That user is already muted." : "That user is not muted."));
            return;
        }
        if (!room.setMuted(actor, target, muted)) {
            send(ctx, error("You cannot moderate that user."));
            return;
        }
        room.registry().broadcast(system(target + (muted ? " was muted by " : " was unmuted by ") + actor + "."));
        room.registry().broadcast(room.usersPayload());
    }

    private void changeModerator(WsContext ctx, Room room, String actor, String target, boolean promote) {
        if (!room.isOwner(actor)) {
            send(ctx, error("Only the room owner can manage moderators."));
            return;
        }
        if (!Username.isValid(target) || Username.same(actor, target)) {
            send(ctx, error("Choose a valid user other than yourself."));
            return;
        }
        boolean changed = promote ? room.promote(actor, target) : room.demote(actor, target);
        if (!changed) {
            send(ctx, error(promote
                    ? "That user is not in this room or is already a moderator."
                    : "That user is not a moderator."));
            return;
        }
        room.registry().broadcast(system(target + (promote
                ? " was promoted to moderator by "
                : " was removed as moderator by ") + actor + "."));
        room.registry().broadcast(room.usersPayload());
    }

    private void transferOwnership(WsContext ctx, Room room, String actor, String rawTarget) {
        if (!room.isOwner(actor)) {
            send(ctx, error("Only the room owner can transfer ownership."));
            return;
        }
        String target = rawTarget == null ? "" : rawTarget.trim();
        if (!Username.isValid(target) || Username.same(actor, target)) {
            send(ctx, error("Choose a valid user other than yourself."));
            return;
        }
        if (!room.registry().isOnline(target)) {
            send(ctx, error("That user is not online in this room."));
            return;
        }
        String canonicalTarget = room.registry().displayName(target);
        if (!room.transferOwner(actor, canonicalTarget)) {
            send(ctx, error("Could not transfer room ownership."));
            return;
        }
        room.registry().broadcast(system(canonicalTarget + " is now the room owner."));
        room.registry().broadcast(room.usersPayload());
    }

    private String validModerationTarget(WsContext ctx, Room room, String actor, String rawTarget, boolean requireOnline) {
        String target = rawTarget == null ? "" : rawTarget.trim();
        if (!Username.isValid(target)) {
            send(ctx, error("Choose a valid username."));
            return null;
        }
        if (!room.canModerateUser(actor, target)) {
            send(ctx, error("You cannot moderate that user."));
            return null;
        }
        boolean known = requireOnline ? room.registry().isOnline(target) : (room.registry().isKnown(target) || room.isMuted(target));
        if (!known) {
            send(ctx, error(requireOnline ? "That user is not online in this room." : "That user is not known in this room."));
            return null;
        }
        return room.registry().displayName(target);
    }

    private void configurePrivacy(WsContext ctx, Room room, String username, Map<String, Object> incoming) {
        if (!room.isOwner(username)) {
            send(ctx, error("Only the room owner can change room privacy."));
            return;
        }
        boolean makePrivate = Boolean.TRUE.equals(incoming.get("private"));
        String password = incoming.containsKey("password") ? stringify(incoming.get("password")) : null;
        if (makePrivate && hasText(password)) {
            if (password.length() < 8 || password.length() > 128) {
                send(ctx, error("Room passwords must be 8–128 characters."));
                return;
            }
            submitAuthTask(ctx, () -> applyPrivacyChange(
                    ctx, room, username, true, password, Room.hashNewPassword(password)));
            return;
        }
        applyPrivacyChange(ctx, room, username, makePrivate, password, null);
    }

    private void applyPrivacyChange(WsContext ctx, Room room, String username, boolean makePrivate,
                                    String password, Room.PasswordCredentials precomputed) {
        if (!room.configurePrivacyWithCredentials(username, makePrivate, password, precomputed)) {
            send(ctx, error(room.isOwner(username)
                    ? "Room passwords must be 8–128 characters."
                    : "Only the room owner can change room privacy."));
            return;
        }
        Map<String, Object> changed = new LinkedHashMap<>();
        changed.put("type", "privacy");
        changed.put("room", room.name());
        changed.put("private", room.isPrivate());
        changed.put("hasPassword", room.hasPassword());
        room.registry().broadcast(changed);
        room.registry().broadcast(system(room.isPrivate()
                ? "This room is now private. New members need an invite or password."
                : "This room is now public."));
        scheduleRoomsBroadcast();
    }

    private void createInvite(WsContext ctx, Room room, String username) {
        String invite = room.createInvite(username);
        if (invite == null) {
            send(ctx, error("Only the owner can create invites for a private room, up to 100 active links."));
            return;
        }
        send(ctx, Map.of("type", "invite-created", "room", room.name(), "invite", invite));
    }

    private void listInvites(WsContext ctx, Room room, String username) {
        if (!room.isOwner(username) || !room.isPrivate()) {
            send(ctx, error("Only the owner can list invites for a private room."));
            return;
        }
        send(ctx, Map.of("type", "invites", "room", room.name(), "invites", room.invitesFor(username)));
    }

    private void endRoomNow(WsContext ctx, Room room, String username) {
        if (!room.isOwner(username)) {
            send(ctx, error("Only the room owner can end this room."));
            return;
        }
        room.endRoom(true, "This room was ended by " + username + ". Every message is gone.");
        cleanupClosedRoomSessions(room);
        scheduleRoomsBroadcast();
    }

    private void revokeInvite(WsContext ctx, Room room, String username, String invite) {
        if (!room.revokeInvite(username, invite)) {
            send(ctx, error("Only the owner can revoke an active invite."));
            return;
        }
        send(ctx, Map.of("type", "invite-revoked", "room", room.name()));
        room.registry().broadcast(system("An invite link was revoked by " + username + "."));
    }

    private void react(WsContext ctx, Room room, String username, String id, String emoji) {
        if (room.isMuted(username)) {
            send(ctx, error("You are muted in this room."));
            return;
        }
        if (guard.tooFast(Username.key(username))) {
            send(ctx, error("You're sending too fast. Wait a moment."));
            return;
        }
        Map<String, Object> updated = room.history().react(id, username, emoji);
        if (updated == null) {
            send(ctx, error("Could not add that reaction."));
            return;
        }
        deliver(room, updated, true);
    }

    private void deliver(Room room, Map<String, Object> message, boolean mutation) {
        Map<String, Object> payload = new LinkedHashMap<>(message);
        payload.put("room", room.name());
        payload.put("messageType", message.get("type"));
        if (mutation) {
            payload.put("type", "update");
        }
        if ("pm".equals(message.get("type"))) {
            room.registry().sendTo(stringify(message.get("from")), payload);
            room.registry().sendTo(stringify(message.get("to")), payload);
            return;
        }
        room.registry().broadcast(payload);
    }

    private void onRoomsChanged() {
        cleanupClosedRoomSessions(null);
        scheduleRoomsBroadcast();
    }

    private void cleanupClosedRoomSessions(Room closedRoom) {
        sessions.entrySet().removeIf(entry -> {
            Room entryRoom = entry.getValue().room();
            boolean match = closedRoom != null ? entryRoom == closedRoom : entryRoom.isClosed();
            if (match) {
                WsContext ctx = entry.getKey();
                if (!ctx.session.isOpen()) {
                    cleanupContext(ctx);
                }
            }
            return match;
        });
        pruneClosedContexts();
    }

    private void cleanupContext(WsContext ctx) {
        replacedContexts.remove(ctx);
        writeLocks.remove(ctx);
        pendingAuth.remove(ctx);
        guard.forget(ctx);
    }

    private void pruneClosedContexts() {
        for (WsContext ctx : writeLocks.keySet()) {
            if (!ctx.session.isOpen()) {
                sessions.remove(ctx);
                cleanupContext(ctx);
            }
        }
        for (WsContext ctx : replacedContexts.keySet()) {
            if (!ctx.session.isOpen()) {
                cleanupContext(ctx);
            }
        }
    }

    private void leave(WsContext ctx) {
        Session session = sessions.remove(ctx);
        if (session != null) {
            departures.schedule(() -> {
                boolean wasPrivate = session.room().isPrivate();
                session.room().departIfStill(session.username(), session.connection());
                if (!wasPrivate) {
                    scheduleRoomsBroadcast();
                }
            }, 8, TimeUnit.SECONDS);
        }
        cleanupContext(ctx);
    }

    private void departNow(WsContext ctx) {
        Session session = sessions.remove(ctx);
        cleanupContext(ctx);
        if (session != null) {
            boolean wasPrivate = session.room().isPrivate();
            session.room().leaveNow(session.username(), session.connection());
            if (!wasPrivate) {
                scheduleRoomsBroadcast();
            }
        }
    }

    private Map<String, Object> roomsPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "rooms");
        payload.put("rooms", roomManager.listActiveRooms());
        return payload;
    }

    private void scheduleRoomsBroadcast() {
        if (app == null || roomUpdates.isShutdown()) {
            return;
        }
        if (roomsBroadcastPending.compareAndSet(false, true)) {
            try {
                roomUpdates.schedule(() -> {
                    roomsBroadcastPending.set(false);
                    if (app != null) {
                        broadcastRooms();
                    }
                }, 150, TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
                roomsBroadcastPending.set(false);
            }
        }
    }

    private void broadcastRooms() {
        String json = serialize(roomsPayload());
        if (json == null) {
            return;
        }
        for (WsContext ctx : writeLocks.keySet()) {
            if (ctx.session.isOpen()) {
                sendJson(ctx, json, -1, null);
            } else {
                sessions.remove(ctx);
                cleanupContext(ctx);
            }
        }
    }

    private void scheduleRoomSequenceUpdate(Room room) {
        if (app == null || roomUpdates.isShutdown()) {
            return;
        }
        pendingRoomSeq.put(room.name(), room);
        if (roomSeqBroadcastPending.compareAndSet(false, true)) {
            try {
                roomUpdates.schedule(() -> {
                    roomSeqBroadcastPending.set(false);
                    if (app != null) {
                        broadcastRoomSequences();
                    }
                }, 1000, TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
                roomSeqBroadcastPending.set(false);
            }
        }
    }

    private void broadcastRoomSequences() {
        if (pendingRoomSeq.isEmpty()) {
            return;
        }
        List<Room> dirtyRooms = new ArrayList<>();
        for (String key : List.copyOf(pendingRoomSeq.keySet())) {
            Room room = pendingRoomSeq.remove(key);
            if (room != null && room.isOpen() && !room.isPrivate()) {
                dirtyRooms.add(room);
            }
        }
        for (Room room : dirtyRooms) {
            Map<String, Object> delta = new LinkedHashMap<>();
            delta.put("type", "room-seq");
            delta.put("room", room.name());
            delta.put("messageSeq", room.history().publicSequence());
            String json = serialize(delta);
            if (json == null) {
                continue;
            }
            for (Map.Entry<WsContext, Session> entry : sessions.entrySet()) {
                WsContext ctx = entry.getKey();
                Session session = entry.getValue();
                if (session.room() != room && ctx.session.isOpen()) {
                    sendJson(ctx, json, -1, null);
                }
            }
        }
    }

    private record Session(Room room, String username, ChatConnection connection) {}

    private record JoinOutcome(
            Room room,
            String displayName,
            boolean reconnected,
            boolean privateRoom,
            boolean leftPublicRoom,
            Session departedOtherRoomSession,
            List<WsContext> replaced,
            Map<String, Object> welcome,
            Map<String, Object> usersPayload) {}

    private void send(WsContext ctx, Map<String, Object> payload) {
        sendAndClose(ctx, payload, -1, null);
    }

    private void sendAndClose(WsContext ctx, Map<String, Object> payload, int closeCode, String closeReason) {
        String json = serialize(payload);
        if (json == null) {
            return;
        }
        sendJson(ctx, json, closeCode, closeReason);
    }

    private String serialize(Map<String, Object> payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (Exception e) {
            return null;
        }
    }

    private void sendJson(WsContext ctx, String json, int closeCode, String closeReason) {
        Object lock = writeLocks.computeIfAbsent(ctx, ignored -> new Object());
        synchronized (lock) {
            try {
                if (ctx.session.isOpen()) {
                    ctx.send(json);
                    if (closeCode > 0) {
                        ctx.closeSession(closeCode, closeReason);
                        writeLocks.remove(ctx);
                        pendingAuth.remove(ctx);
                        guard.forget(ctx);
                    }
                }
            } catch (Exception ignored) {
                // client already gone
            }
        }
    }

    private static Map<String, Object> replacedPayload(String roomName) {
        return Map.of(
                "type", "replaced",
                "room", roomName,
                "text", "You connected to #" + roomName + " from another tab or window.");
    }

    static Map<String, Object> error(String text) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "error");
        payload.put("text", text);
        return payload;
    }

    static Map<String, Object> system(String text) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "system");
        payload.put("text", text);
        return payload;
    }

    private String clientAddress(WsContext ctx) {
        try {
            SocketAddress remote = ctx.session != null ? ctx.session.getRemoteAddress() : null;
            InetAddress direct = remote instanceof InetSocketAddress inet ? inet.getAddress() : null;
            if (direct != null) {
                return trustedProxy.resolve(direct, ctx::header);
            }
            return remote != null ? remote.toString() : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }

    private static String stringify(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
