package com.tcpchat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.ForbiddenResponse;
import io.javalin.http.staticfiles.Location;
import io.javalin.websocket.WsContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    static final int MAX_ROOMS_PER_SOCKET = 20;

    private final ScheduledExecutorService departures = Executors.newScheduledThreadPool(2, task -> {
        Thread thread = new Thread(task, "departures");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService roomTimers = Executors.newScheduledThreadPool(2, task -> {
        Thread thread = new Thread(task, "room-timers");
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
    private final OriginPolicy originPolicy;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ConcurrentHashMap<WsContext, SocketState> sockets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<WsContext, ClientSender> senders = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<WsContext, String> replacedContexts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Room> pendingRoomSeq = new ConcurrentHashMap<>();
    private final Set<WsContext> pendingAuth = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean roomsBroadcastPending = new AtomicBoolean(false);
    private final AtomicBoolean roomSeqBroadcastPending = new AtomicBoolean(false);
    private final Instant startedAt = Instant.now();
    private final ServerMetrics metrics = new ServerMetrics();
    private volatile Javalin app;

    public WebChatServer() {
        this(new MessageGuard(), new LinkPreviews(), TrustedProxy.fromEnv(), OriginPolicy.fromEnv());
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews) {
        this(guard, linkPreviews, TrustedProxy.disabled(), OriginPolicy.fromEnv());
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy) {
        this(guard, linkPreviews, trustedProxy, OriginPolicy.fromEnv(),
                RoomManager.DEFAULT_MAX_ROOMS, Room.DEFAULT_IDLE_EMPTY_MS);
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy,
                  int maxRooms, long idleEmptyMs) {
        this(guard, linkPreviews, trustedProxy, OriginPolicy.fromEnv(), maxRooms, idleEmptyMs);
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy, OriginPolicy originPolicy) {
        this(guard, linkPreviews, trustedProxy, originPolicy,
                RoomManager.DEFAULT_MAX_ROOMS, Room.DEFAULT_IDLE_EMPTY_MS);
    }

    WebChatServer(MessageGuard guard, LinkPreviews linkPreviews, TrustedProxy trustedProxy,
                  OriginPolicy originPolicy, int maxRooms, long idleEmptyMs) {
        this.guard = guard;
        this.linkPreviews = linkPreviews;
        this.trustedProxy = trustedProxy != null ? trustedProxy : TrustedProxy.disabled();
        this.originPolicy = originPolicy != null ? originPolicy : OriginPolicy.fromEnv();
        this.roomManager = new RoomManager(roomTimers, this::onRoomsChanged, maxRooms, idleEmptyMs);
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
            config.http.maxRequestSize = 3L * 1024 * 1024;
            config.staticFiles.add("/public", Location.CLASSPATH);
            if (originPolicy.allowsAnyOrigin()) {
                config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.anyHost()));
            } else if (!originPolicy.allowedOrigins().isEmpty()) {
                List<String> origins = originPolicy.allowedOrigins();
                String first = origins.get(0);
                String[] rest = origins.subList(1, origins.size()).toArray(String[]::new);
                config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.allowHost(first, rest)));
            }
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
                ctx.status(400).json(new Protocol.ErrorResponse("Invalid room name"));
                return;
            }
            Room room = roomManager.get(normalized);
            if (room == null) {
                ctx.json(Protocol.RoomStatus.closed(normalized));
            } else {
                ctx.json(room.roomStatus());
            }
        });

        server.get("/rooms", ctx -> ctx.json(roomManager.listActiveRooms()));
        server.get("/healthz", this::handleHealthz);
        server.get("/metrics", this::handleMetrics);

        server.post("/attachments", this::handleHttpAttachmentUpload);
        server.get("/attachments/{id}", this::handleHttpAttachmentDownload);

        server.get("/r/{room}", ctx -> {
            String room = ctx.pathParam("room");
            String normalized = Room.normalize(room);
            ctx.redirect("/#" + (normalized != null ? normalized : Room.DEFAULT_ROOM));
        });

        server.wsBeforeUpgrade("/ws", ctx -> {
            if (!isAllowedWsOrigin(ctx)) {
                ctx.skipRemainingHandlers();
                throw new ForbiddenResponse("Origin not allowed");
            }
        });

        server.ws("/ws", ws -> {
            ws.onConnect(ctx -> {
                metrics.recordWsConnection();
                senderFor(ctx);
                ctx.enableAutomaticPings(8, TimeUnit.SECONDS);
                send(ctx, roomsPayload());
            });
            ws.onMessage(ctx -> handleMessage(ctx, ctx.message()));
            ws.onClose(ctx -> leave(ctx));
            ws.onError(ctx -> leave(ctx));
        });

        this.app = server;
        try {
            server.start(port);
        } catch (RuntimeException e) {
            this.app = null;
            throw e;
        }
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
        roomTimers.shutdownNow();
        roomUpdates.shutdownNow();
        authExecutor.shutdownNow();
        senders.values().forEach(ClientSender::close);
        senders.clear();
        linkPreviews.close();
    }

    void handleMessage(WsContext ctx, String raw) {
        if (guard.tooLargeFrame(raw)) {
            send(ctx, error("Message is too large."));
            return;
        }
        metrics.recordWsMessageReceived();
        SocketState state = sockets.get(ctx);
        Session controlSession = resolveControlSession(state, null);
        Object controlKey = controlSession != null ? Username.key(controlSession.username()) : ctx;
        if (guard.controlTooFast(controlKey)) {
            metrics.recordRateLimitedControl();
            send(ctx, error("You're sending too fast. Wait a moment."));
            return;
        }
        Protocol.IncomingMessage incoming;
        try {
            incoming = mapper.readValue(raw, Protocol.IncomingMessage.class);
        } catch (Exception e) {
            send(ctx, error("Invalid message."));
            return;
        }
        if (incoming == null) {
            send(ctx, error("Invalid message."));
            return;
        }

        String type = incoming.type() != null ? incoming.type() : "";

        if ("ping".equals(type)) {
            send(ctx, new Protocol.PongPayload("pong"));
            return;
        }

        if (state == null || state.rooms.isEmpty()) {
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

        if ("focus".equals(type)) {
            focusRoom(ctx, state, nonNull(incoming.room()));
            return;
        }

        if ("leave".equals(type)) {
            departNow(ctx, incoming.room());
            return;
        }

        Session session = resolveTargetSession(ctx, state, incoming.room());
        if (session == null) {
            return;
        }

        Room room = session.room();
        String username = session.username();
        String participantId = session.participantId();

        switch (type) {
            case "chat" -> broadcastChat(ctx, room, username, participantId, nonNull(incoming.text()), nonNull(incoming.replyTo()));
            case "pm" -> sendPrivate(ctx, room, username, participantId, nonNull(incoming.to()), nonNull(incoming.text()), nonNull(incoming.replyTo()));
            case "typing" -> showTyping(room, username, nonNull(incoming.to()));
            case "seen" -> markSeen(room, username, participantId, incoming.ids());
            case "edit" -> editMessage(ctx, room, username, participantId, nonNull(incoming.id()), nonNull(incoming.text()));
            case "delete" -> deleteMessage(ctx, room, username, participantId, nonNull(incoming.id()));
            case "react" -> react(ctx, room, username, participantId, nonNull(incoming.id()), nonNull(incoming.emoji()));
            case "poll" -> createPoll(ctx, room, username, participantId, incoming.question(), incoming.options(), incoming.text());
            case "vote" -> votePoll(ctx, room, username, participantId, nonNull(incoming.id()), incoming.option());
            case "kick" -> {
                if (withinRateLimit(ctx, Username.key(username))) removeUser(ctx, room, username, nonNull(incoming.to()), false);
            }
            case "ban" -> {
                if (withinRateLimit(ctx, Username.key(username))) removeUser(ctx, room, username, nonNull(incoming.to()), true);
            }
            case "unban" -> {
                if (withinRateLimit(ctx, Username.key(username))) unbanUser(ctx, room, username, nonNull(incoming.to()));
            }
            case "bans" -> listBans(ctx, room, username);
            case "slow" -> {
                if (withinRateLimit(ctx, Username.key(username))) updateSlowMode(ctx, room, username, incoming);
            }
            case "lock" -> {
                if (withinRateLimit(ctx, Username.key(username))) updateRoomLock(ctx, room, username, true);
            }
            case "unlock" -> {
                if (withinRateLimit(ctx, Username.key(username))) updateRoomLock(ctx, room, username, false);
            }
            case "mute" -> {
                if (withinRateLimit(ctx, Username.key(username))) setUserMuted(ctx, room, username, nonNull(incoming.to()), true);
            }
            case "unmute" -> {
                if (withinRateLimit(ctx, Username.key(username))) setUserMuted(ctx, room, username, nonNull(incoming.to()), false);
            }
            case "promote" -> {
                if (withinRateLimit(ctx, Username.key(username))) changeModerator(ctx, room, username, nonNull(incoming.to()), true);
            }
            case "demote" -> {
                if (withinRateLimit(ctx, Username.key(username))) changeModerator(ctx, room, username, nonNull(incoming.to()), false);
            }
            case "transfer" -> {
                if (withinRateLimit(ctx, Username.key(username))) transferOwnership(ctx, room, username, nonNull(incoming.to()));
            }
            case "privacy" -> {
                if (withinRateLimit(ctx, Username.key(username))) configurePrivacy(ctx, room, username, incoming);
            }
            case "create-invite" -> {
                if (withinRateLimit(ctx, Username.key(username))) createInvite(ctx, room, username);
            }
            case "list-invites" -> {
                if (withinRateLimit(ctx, Username.key(username))) listInvites(ctx, room, username);
            }
            case "revoke-invite" -> {
                if (withinRateLimit(ctx, Username.key(username))) revokeInvite(ctx, room, username, nonNull(incoming.invite()));
            }
            case "end-room" -> {
                if (withinRateLimit(ctx, Username.key(username))) endRoomNow(ctx, room, username);
            }
            case "topic" -> {
                if (withinRateLimit(ctx, Username.key(username))) updateTopic(ctx, room, username, nonNull(incoming.text()));
            }
            case "pin" -> {
                if (withinRateLimit(ctx, Username.key(username))) pinMessage(ctx, room, username, nonNull(incoming.id()));
            }
            case "unpin" -> {
                if (withinRateLimit(ctx, Username.key(username))) unpinMessage(ctx, room, username, nonNull(incoming.id()));
            }
            case "users" -> send(ctx, room.usersPayload());
            default -> send(ctx, error("Unknown message type."));
        }
    }

    private static Session resolveControlSession(SocketState state, String rawRoom) {
        if (state == null || state.rooms.isEmpty()) {
            return null;
        }
        if (rawRoom != null && !rawRoom.isBlank()) {
            String norm = Room.normalize(rawRoom);
            if (norm != null) {
                Session specific = state.rooms.get(norm);
                if (specific != null) {
                    return specific;
                }
            }
        }
        String active = state.activeRoom;
        Session s = active != null ? state.rooms.get(active) : null;
        if (s != null) {
            return s;
        }
        return state.rooms.values().stream().findFirst().orElse(null);
    }

    private Session resolveTargetSession(WsContext ctx, SocketState state, String rawRoom) {
        if (rawRoom != null && !rawRoom.isBlank()) {
            String normalized = Room.normalize(rawRoom);
            if (normalized == null) {
                send(ctx, error("Room names must be 1–30 letters, digits, dashes, or underscores."));
                return null;
            }
            Session targeted = state.rooms.get(normalized);
            if (targeted == null) {
                send(ctx, error("You are not in #" + normalized + "."));
                return null;
            }
            return targeted;
        }
        Session active = resolveControlSession(state, null);
        if (active == null) {
            send(ctx, error("Join with a username first."));
        }
        return active;
    }

    private void focusRoom(WsContext ctx, SocketState state, String rawRoom) {
        String normalized = Room.normalize(rawRoom);
        if (normalized == null) {
            send(ctx, error("Room names must be 1–30 letters, digits, dashes, or underscores."));
            return;
        }
        Session session = state.rooms.get(normalized);
        if (session == null) {
            send(ctx, error("You are not in #" + normalized + "."));
            return;
        }
        Room room = session.room();
        if (!room.isOpen() || room.isClosed()) {
            state.removeRoom(normalized);
            send(ctx, new Protocol.NoticePayload("ended", normalized, "This room has ended."));
            return;
        }
        state.activeRoom = room.name();
        String name = session.username();
        send(ctx, Protocol.WelcomePayload.of(
                room.name(),
                name,
                true,
                room.history().forUser(session.participantId(), name),
                room.history().pins(),
                room.roomFields(),
                room.usersPayload(),
                room.roleOf(name),
                room.canViewBans(name) ? room.bannedUsers() : null));
    }

    private boolean withinRateLimit(WsContext ctx, Object key) {
        if (guard.tooFast(key)) {
            metrics.recordRateLimitedMessage();
            send(ctx, error("You're sending too fast. Wait a moment."));
            return false;
        }
        return true;
    }

    private void dispatchJoin(WsContext ctx, Protocol.IncomingMessage incoming, boolean unjoined) {
        if (guard.tooFast(ctx) || guard.joinTooFast(clientAddress(ctx))) {
            metrics.recordRateLimitedJoin();
            send(ctx, error("You're sending too fast. Wait a moment."));
            return;
        }
        if (unjoined) {
            replacedContexts.remove(ctx);
        }
        String rawRoom = nonNull(incoming.room());
        String username = nonNull(incoming.username());
        String token = nonNull(incoming.token());
        String lifetime = nonNull(incoming.lifetime());
        boolean privateRoom = Boolean.TRUE.equals(incoming.privateRoom());
        boolean e2ee = Boolean.TRUE.equals(incoming.e2ee());
        boolean resumeOnly = Boolean.TRUE.equals(incoming.resume());
        boolean leavePrevious = Boolean.TRUE.equals(incoming.leavePrevious());
        String password = nonNull(incoming.password());
        String invite = nonNull(incoming.invite());
        String access = nonNull(incoming.access());
        if (hasText(password) || hasText(access)) {
            submitAuthTask(ctx, () -> join(ctx, rawRoom, username, token, lifetime,
                    privateRoom, e2ee, resumeOnly, leavePrevious, password, invite, access));
            return;
        }
        if (pendingAuth.contains(ctx)) {
            send(ctx, error("Authentication already in progress."));
            return;
        }
        join(ctx, rawRoom, username, token, lifetime, privateRoom, e2ee, resumeOnly, leavePrevious, password, invite, access);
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
                      boolean privateRoom, boolean e2ee, boolean resumeOnly, boolean leavePrevious,
                      String password, String invite, String access) {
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
        if (resumeOnly) {
            Room existing = roomManager.get(normalizedRoom);
            if (existing == null || !existing.isOpen() || existing.isClosed()) {
                send(ctx, new Protocol.NoticePayload("ended", normalizedRoom, "This room has ended."));
                return;
            }
        }
        if (!hasPassword && (hasInvite || hasAccess) && roomManager.get(normalizedRoom) == null) {
            send(ctx, error("This invite link is no longer valid."));
            return;
        }

        String clientIp = clientAddress(ctx);
        while (true) {
            Room targetRoom = resumeOnly ? roomManager.get(normalizedRoom) : roomManager.getOrCreate(normalizedRoom);
            if (targetRoom == null) {
                if (resumeOnly) {
                    send(ctx, new Protocol.NoticePayload("ended", normalizedRoom, "This room has ended."));
                } else {
                    send(ctx, error("Too many active rooms right now. Try again later."));
                }
                return;
            }
            Room.AuthSnapshot authState = targetRoom.authSnapshot();
            if (authState.closed() || roomManager.get(normalizedRoom) != targetRoom) {
                continue;
            }
            if (resumeOnly && !authState.open()) {
                roomManager.removeIfUnopened(targetRoom);
                send(ctx, new Protocol.NoticePayload("ended", normalizedRoom, "This room has ended."));
                return;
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
                    metrics.recordAuthBackoffBlock();
                    send(ctx, error("Too many failed attempts. Try again in " + retryAfter + "s."));
                    return;
                }
                if (hasText(effectivePassword)) {
                    if (!Room.matchesSnapshot(authState, effectivePassword)) {
                        long lockedFor = guard.recordAuthFailure(authKey);
                        metrics.recordAuthFailure(lockedFor > 0);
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
                    metrics.recordRateLimitedRoomCreate();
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
                if (resumeOnly && !targetRoom.isOpen()) {
                    roomManager.removeIfUnopened(targetRoom);
                    send(ctx, new Protocol.NoticePayload("ended", normalizedRoom, "This room has ended."));
                    return;
                }
                if (!ctx.session.isOpen()) {
                    roomManager.removeIfUnopened(targetRoom);
                    return;
                }
                if (!targetRoom.isOpen() && guard.roomCreateTooFast(clientIp)) {
                    metrics.recordRateLimitedRoomCreate();
                    roomManager.removeIfUnopened(targetRoom);
                    send(ctx, error("You're creating rooms too fast. Wait a moment."));
                    return;
                }
                outcome = joinRoomLocked(ctx, targetRoom, username, token, clientIp, requestedLifetime, privateRoom,
                        e2ee, leavePrevious, effectivePassword, effectiveInvite, passwordVerified, precomputed, authKey);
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
                                       String clientIp, String requestedLifetime, boolean privateRoom, boolean e2ee,
                                       boolean leavePrevious, String password, String invite, boolean passwordVerified,
                                       Room.PasswordCredentials precomputed, String authKey) {
        if (targetRoom.isOpen() && targetRoom.isBanned(username, token, clientIp)) {
            send(ctx, error("You are banned from #" + targetRoom.name() + "."));
            return null;
        }
        if (targetRoom.isOpen() && targetRoom.isPrivate()) {
            if (!passwordVerified && !targetRoom.canJoin(username, token, clientIp, invite, null)) {
                long lockedFor = guard.recordAuthFailure(authKey);
                metrics.recordAuthFailure(lockedFor > 0);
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
        if (e2ee && (!targetRoom.isOpen() ? !privateRoom : !targetRoom.isPrivate())) {
            send(ctx, error("End-to-end encryption can only be enabled on private rooms."));
            return null;
        }

        SocketState existingState = sockets.get(ctx);
        if (!leavePrevious && existingState != null
                && !existingState.rooms.containsKey(targetRoom.name())
                && existingState.rooms.size() >= MAX_ROOMS_PER_SOCKET) {
            send(ctx, error("You can be in at most " + MAX_ROOMS_PER_SOCKET + " rooms at once."));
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
        String participantId = targetRoom.registry().participantIdOf(displayName);

        if (!targetRoom.openWithCredentials(displayName, requestedLifetime, privateRoom, password, e2ee, precomputed)) {
            targetRoom.registry().release(displayName, connection);
            send(ctx, error("Pick 1 hour, 24 hours, or when the last person leaves."));
            return null;
        }
        targetRoom.markOccupied();
        targetRoom.authorize(displayName);
        targetRoom.claimOwnerIfVacant(displayName);
        targetRoom.recordClientIp(displayName, clientIp);

        SocketState state = sockets.computeIfAbsent(ctx, ignored -> new SocketState());
        List<Session> departedOtherRoomSessions = new ArrayList<>();
        synchronized (state) {
            Session existingInSameRoom = state.rooms.get(targetRoom.name());
            if (existingInSameRoom != null && !Username.same(existingInSameRoom.username(), displayName)) {
                targetRoom.leaveNow(existingInSameRoom.username(), existingInSameRoom.connection());
            }
            if (leavePrevious) {
                for (Map.Entry<String, Session> entry : List.copyOf(state.rooms.entrySet())) {
                    if (!entry.getKey().equals(targetRoom.name())) {
                        state.rooms.remove(entry.getKey(), entry.getValue());
                        departedOtherRoomSessions.add(entry.getValue());
                    }
                }
            }
            state.rooms.put(targetRoom.name(), new Session(targetRoom, displayName, participantId, connection));
            state.activeRoom = targetRoom.name();
        }

        List<WsContext> replacedClose = new ArrayList<>();
        List<WsContext> replacedKeepOpen = new ArrayList<>();
        for (Map.Entry<WsContext, SocketState> entry : sockets.entrySet()) {
            WsContext otherCtx = entry.getKey();
            SocketState otherState = entry.getValue();
            if (otherState == state || otherCtx.equals(ctx)) {
                continue;
            }
            boolean shouldClose = false;
            boolean wasReplaced = false;
            synchronized (otherState) {
                Session otherSession = otherState.rooms.get(targetRoom.name());
                if (otherSession != null && Username.same(otherSession.username(), displayName)) {
                    otherState.removeRoom(targetRoom.name());
                    wasReplaced = true;
                    shouldClose = otherState.rooms.isEmpty();
                }
            }
            if (wasReplaced) {
                if (shouldClose) {
                    sockets.remove(otherCtx, otherState);
                    replacedContexts.put(otherCtx, targetRoom.name());
                    replacedClose.add(otherCtx);
                } else {
                    replacedKeepOpen.add(otherCtx);
                }
            }
        }

        Protocol.UsersPayload usersPayload = targetRoom.usersPayload();
        Protocol.WelcomePayload welcome = Protocol.WelcomePayload.of(
                targetRoom.name(),
                displayName,
                reconnect,
                targetRoom.history().forUser(participantId, displayName),
                targetRoom.history().pins(),
                targetRoom.roomFields(),
                usersPayload,
                targetRoom.roleOf(displayName),
                targetRoom.canViewBans(displayName) ? targetRoom.bannedUsers() : null);

        return new JoinOutcome(
                targetRoom,
                displayName,
                reconnect,
                targetRoom.isPrivate(),
                departedOtherRoomSessions,
                replacedClose,
                replacedKeepOpen,
                welcome,
                usersPayload);
    }

    private void finishJoin(WsContext ctx, JoinOutcome outcome) {
        boolean leftPublicRoom = false;
        for (Session prior : outcome.departedOtherRoomSessions()) {
            leftPublicRoom |= !prior.room().isPrivate();
            prior.room().leaveNow(prior.username(), prior.connection());
        }
        for (WsContext oldCtx : outcome.replacedClose()) {
            sendAndClose(oldCtx, replacedPayload(outcome.room().name()), 1000, "Moved to another tab");
        }
        for (WsContext oldCtx : outcome.replacedKeepOpen()) {
            send(oldCtx, replacedPayload(outcome.room().name()));
        }
        send(ctx, outcome.welcome());
        if (!outcome.reconnected()) {
            outcome.room().registry().broadcast(
                    system(outcome.room().name(), outcome.displayName() + " joined #" + outcome.room().name()));
        }
        outcome.room().registry().broadcast(outcome.usersPayload());
        if (!outcome.privateRoom() || leftPublicRoom) {
            scheduleRoomsBroadcast();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isEmpty();
    }

    private boolean ensureCanWrite(WsContext ctx, Room room, String username) {
        if (room.isMuted(username)) {
            send(ctx, error("You are muted in this room."));
            return false;
        }
        if (room.isLockedFor(username)) {
            send(ctx, error("This room is locked. Only the owner and moderators can send messages."));
            return false;
        }
        return true;
    }

    private boolean checkSlowMode(WsContext ctx, Room room, String username) {
        long waitSeconds = room.slowModeRetryAfterSeconds(username, guard.nowMillis());
        if (waitSeconds > 0) {
            send(ctx, error("Slow mode is enabled. Wait " + waitSeconds + "s before sending again."));
            return false;
        }
        return true;
    }

    private void broadcastChat(WsContext ctx, Room room, String from, String fromId, String text, String replyTo) {
        if (!ensureCanWrite(ctx, room, from)) {
            return;
        }
        String message = validatedMessageText(ctx, room, text);
        if (message == null || !checkSlowMode(ctx, room, from) || !withinRateLimit(ctx, Username.key(from))) {
            return;
        }
        if (room.history().isPrivateReplyOutsideConversation(replyTo, fromId, from, null, null)) {
            send(ctx, error("Replies to private messages must stay in that conversation."));
            return;
        }
        boolean encrypted = room.isE2ee() || E2ee.isEnvelope(message);
        Protocol.MessagePayload payload = Protocol.MessagePayload.chat(
                room.name(),
                UUID.randomUUID().toString(),
                from,
                room.roleOf(from),
                message,
                Instant.now().toString(),
                room.history().replySnapshot(replyTo, fromId, from, null, null),
                encrypted ? null : linkPreviews.cachedForText(message));
        if (!room.remember(payload, fromId, null)) {
            send(ctx, error("This room has ended."));
            return;
        }
        metrics.recordChatMessage();
        room.recordSlowModeSend(from, guard.nowMillis());
        room.registry().broadcast(payload);
        if (!room.isPrivate()) {
            scheduleRoomSequenceUpdate(room);
        }
        if (!encrypted && payload.preview() == null) {
            schedulePreview(room, payload.id(), message);
        }
    }

    private void sendPrivate(WsContext ctx, Room room, String from, String fromId, String to, String text, String replyTo) {
        if (!ensureCanWrite(ctx, room, from)) {
            return;
        }
        String target = to == null ? "" : to.trim();
        if (!Username.isValid(target)) {
            send(ctx, error("Private messages need a user and some text."));
            return;
        }
        String message = validatedMessageText(ctx, room, text);
        if (message == null || !checkSlowMode(ctx, room, from) || !withinRateLimit(ctx, Username.key(from))) {
            return;
        }
        if (Username.same(target, from)) {
            send(ctx, error("You cannot message yourself."));
            return;
        }
        String canonicalTo = room.registry().displayName(target);
        String toId = room.registry().participantIdOf(canonicalTo);
        boolean online = toId != null && room.registry().usernames().stream().anyMatch(name -> Username.same(name, target));
        if (!online) {
            send(ctx, error("User not found in this room: " + target));
            return;
        }
        if (room.history().isPrivateReplyOutsideConversation(replyTo, fromId, from, toId, canonicalTo)) {
            send(ctx, error("Replies to private messages must stay in that conversation."));
            return;
        }
        boolean encrypted = room.isE2ee() || E2ee.isEnvelope(message);
        Protocol.MessagePayload payload = Protocol.MessagePayload.pm(
                room.name(),
                UUID.randomUUID().toString(),
                from,
                room.roleOf(from),
                canonicalTo,
                message,
                Instant.now().toString(),
                room.history().replySnapshot(replyTo, fromId, from, toId, canonicalTo),
                encrypted ? null : linkPreviews.cachedForText(message));
        if (!room.remember(payload, fromId, toId)) {
            send(ctx, error("This room has ended."));
            return;
        }
        metrics.recordPmMessage();
        room.recordSlowModeSend(from, guard.nowMillis());
        deliver(room, payload, false);
        if (!encrypted && payload.preview() == null) {
            schedulePreview(room, payload.id(), message);
        }
    }

    private String validatedMessageText(WsContext ctx, Room room, String text) {
        String message = text == null ? "" : text.trim();
        if (message.isEmpty()) {
            return null;
        }
        if (room.isE2ee()) {
            if (!E2ee.isValidEnvelope(message)) {
                send(ctx, error("This room has end-to-end encryption enabled. Set the room key to send encrypted messages."));
                return null;
            }
            return message;
        }
        if (guard.tooLong(message)) {
            send(ctx, error("Messages can be at most " + MessageGuard.MAX_TEXT + " characters."));
            return null;
        }
        return message;
    }

    private void schedulePreview(Room room, String messageId, String expectedText) {
        if (LinkPreviews.extractUrl(expectedText) == null) {
            return;
        }
        linkPreviews.forTextAsync(expectedText).thenAccept(preview -> {
            if (preview == null || !room.isOpen()) {
                return;
            }
            Protocol.MessagePayload updated = room.history().attachPreview(messageId, expectedText, preview);
            if (updated != null && room.isOpen()) {
                deliver(room, updated, true);
                if (room.history().isPinned(messageId)) {
                    broadcastPins(room);
                }
            }
        });
    }

    private void showTyping(Room room, String username, String to) {
        if (guard.typingTooSoon(Username.key(username) + ":typing")) {
            return;
        }
        if (room.isMuted(username) || room.isLockedFor(username)) {
            return;
        }
        if (Username.isValid(to)) {
            Protocol.TypingPayload payload = new Protocol.TypingPayload(
                    "typing", room.name(), username, room.registry().displayName(to));
            room.registry().sendTo(to, payload);
            return;
        }
        room.registry().broadcastExcept(username, new Protocol.TypingPayload("typing", room.name(), username, null));
    }

    private void markSeen(Room room, String username, String participantId, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        RoomHistory.SeenBatch batch = room.history().markSeen(ids, participantId, username);
        if (!batch.publicIds().isEmpty()) {
            room.registry().broadcast(new Protocol.SeenPayload("seen", room.name(), username, batch.publicIds()));
        }
        for (Map.Entry<String, List<String>> entry : batch.pmIdsByPeerId().entrySet()) {
            Protocol.SeenPayload payload = new Protocol.SeenPayload("seen", room.name(), username, entry.getValue());
            room.registry().sendToParticipant(entry.getKey(), payload);
            room.registry().sendToParticipant(participantId, payload);
        }
        for (Map.Entry<String, List<String>> entry : batch.pmIdsByPeer().entrySet()) {
            Protocol.SeenPayload payload = new Protocol.SeenPayload("seen", room.name(), username, entry.getValue());
            room.registry().sendTo(entry.getKey(), payload);
            room.registry().sendTo(username, payload);
        }
    }

    private void editMessage(WsContext ctx, Room room, String username, String participantId, String id, String text) {
        if (!ensureCanWrite(ctx, room, username)) {
            return;
        }
        String message = validatedMessageText(ctx, room, text);
        if (message == null || !withinRateLimit(ctx, Username.key(username))) {
            return;
        }
        boolean encrypted = room.isE2ee() || E2ee.isEnvelope(message);
        Protocol.LinkPreview cachedPreview = encrypted ? null : linkPreviews.cachedForText(message);
        Protocol.MessagePayload updated = room.history().edit(id, participantId, username, message, cachedPreview);
        if (updated == null) {
            Protocol.MessagePayload existing = room.history().messageForUser(id, participantId, username);
            send(ctx, error(existing != null && existing.poll() != null
                    ? "Polls cannot be edited after posting."
                    : "You can only edit your own messages."));
            return;
        }
        deliver(room, updated, true);
        metrics.recordEditedMessage();
        if (room.history().isPinned(id)) {
            broadcastPins(room);
        }
        if (!encrypted && cachedPreview == null) {
            schedulePreview(room, id, message);
        }
    }

    private void deleteMessage(WsContext ctx, Room room, String username, String participantId, String id) {
        if (!withinRateLimit(ctx, Username.key(username))) {
            return;
        }
        boolean wasPinned = room.history().isPinned(id);
        Protocol.MessagePayload updated = room.history().delete(id, participantId, username);
        if (updated == null) {
            Protocol.MessagePayload target = room.history().messageForUser(id, participantId, username);
            if (target == null || !"chat".equals(target.type())
                    || !room.canModerateUser(username, target.from())) {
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
        metrics.recordDeletedMessage();
        if (wasPinned) {
            broadcastPins(room);
        }
    }

    private void removeUser(WsContext ctx, Room room, String actor, String targetName, boolean ban) {
        String target = validModerationTarget(ctx, room, actor, targetName, !ban);
        if (target == null) {
            return;
        }
        WsContext targetCtx = null;
        SocketState targetState = null;
        boolean emptyAfterRemoval = false;
        synchronized (room.lock()) {
            Session targetSession = null;
            for (Map.Entry<WsContext, SocketState> entry : sockets.entrySet()) {
                Session candidate = entry.getValue().rooms.get(room.name());
                if (candidate != null && Username.same(candidate.username(), target)) {
                    targetCtx = entry.getKey();
                    targetState = entry.getValue();
                    targetSession = candidate;
                    break;
                }
            }
            ChatConnection targetConnection = targetSession != null
                    ? targetSession.connection()
                    : room.registry().connectionOf(target);
            if (targetConnection == null) {
                send(ctx, error("That user is no longer in this room."));
                return;
            }
            boolean removed = ban
                    ? room.ban(actor, target, targetConnection)
                    : room.onKicked(target, targetConnection);
            if (!removed) {
                send(ctx, error("That user is no longer in this room."));
                return;
            }
            if (targetState != null) {
                synchronized (targetState) {
                    targetState.removeRoom(room.name());
                    emptyAfterRemoval = targetState.rooms.isEmpty();
                }
                if (emptyAfterRemoval) {
                    sockets.remove(targetCtx, targetState);
                }
            }
        }

        if (targetCtx != null) {
            send(targetCtx, new Protocol.NoticePayload(
                    ban ? "banned" : "kicked",
                    room.name(),
                    ban
                            ? "You were banned from #" + room.name() + " by " + actor + "."
                            : "You were removed from #" + room.name() + " by " + actor + ". You may rejoin."));
            if (emptyAfterRemoval) {
                guard.forget(targetCtx);
            }
        }
        room.registry().broadcast(system(room.name(), target + (ban
                ? " was banned from the room by "
                : " was removed from the room by ") + actor + "."));
        room.registry().broadcast(room.usersPayload());
        if (ban) {
            broadcastBansToStaff(room);
        }
        if (!room.isPrivate()) {
            scheduleRoomsBroadcast();
        }
    }

    private void unbanUser(WsContext ctx, Room room, String actor, String rawTarget) {
        if (!room.canModerateRoom(actor)) {
            send(ctx, error(room.isMuted(actor)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can unban users."));
            return;
        }
        String target = rawTarget == null ? "" : rawTarget.trim();
        if (!Username.isValid(target)) {
            send(ctx, error("Choose a valid username."));
            return;
        }
        if (!room.unban(actor, target)) {
            send(ctx, error("That user is not banned in this room."));
            return;
        }
        room.registry().broadcast(system(room.name(), target + " was unbanned by " + actor + "."));
        broadcastBansToStaff(room);
    }

    private void listBans(WsContext ctx, Room room, String actor) {
        if (!room.canViewBans(actor)) {
            send(ctx, error("Only the room owner or moderators can view banned users."));
            return;
        }
        send(ctx, new Protocol.BansPayload("bans", room.name(), room.bannedUsers()));
    }

    private void broadcastBansToStaff(Room room) {
        Protocol.BansPayload payload = new Protocol.BansPayload("bans", room.name(), room.bannedUsers());
        for (String name : room.registry().usernames()) {
            if (room.canViewBans(name)) {
                room.registry().sendTo(name, payload);
            }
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
        room.registry().broadcast(system(room.name(), target + (muted ? " was muted by " : " was unmuted by ") + actor + "."));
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
        room.registry().broadcast(system(room.name(), target + (promote
                ? " was promoted to moderator by "
                : " was removed as moderator by ") + actor + "."));
        room.registry().broadcast(room.usersPayload());
        broadcastBansToStaff(room);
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
        room.registry().broadcast(system(room.name(), canonicalTarget + " is now the room owner."));
        room.registry().broadcast(room.usersPayload());
        broadcastBansToStaff(room);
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

    private void configurePrivacy(WsContext ctx, Room room, String username, Protocol.IncomingMessage incoming) {
        if (!room.isOwner(username)) {
            send(ctx, error("Only the room owner can change room privacy."));
            return;
        }
        boolean makePrivate = Boolean.TRUE.equals(incoming.isPrivate());
        Boolean e2ee = incoming.e2ee();
        if (!makePrivate && Boolean.TRUE.equals(e2ee)) {
            send(ctx, error("End-to-end encryption can only be enabled on private rooms."));
            return;
        }
        String password = incoming.password();
        if (makePrivate && hasText(password)) {
            if (password.length() < 8 || password.length() > 128) {
                send(ctx, error("Room passwords must be 8–128 characters."));
                return;
            }
            submitAuthTask(ctx, () -> applyPrivacyChange(
                    ctx, room, username, true, password, e2ee, Room.hashNewPassword(password)));
            return;
        }
        applyPrivacyChange(ctx, room, username, makePrivate, password, e2ee, null);
    }

    private void applyPrivacyChange(WsContext ctx, Room room, String username, boolean makePrivate,
                                    String password, Boolean e2ee, Room.PasswordCredentials precomputed) {
        boolean wasPrivate = room.isPrivate();
        boolean wasE2ee = room.isE2ee();
        if (!room.configurePrivacyWithCredentials(username, makePrivate, password, e2ee, precomputed)) {
            send(ctx, error(room.isOwner(username)
                    ? (!makePrivate && Boolean.TRUE.equals(e2ee)
                        ? "End-to-end encryption can only be enabled on private rooms."
                        : "Room passwords must be 8–128 characters.")
                    : "Only the room owner can change room privacy."));
            return;
        }
        boolean nowPrivate = room.isPrivate();
        boolean nowE2ee = room.isE2ee();
        room.registry().broadcast(new Protocol.PrivacyPayload(
                "privacy", room.name(), nowPrivate, room.hasPassword(), nowE2ee));
        if (wasPrivate != nowPrivate) {
            room.registry().broadcast(system(room.name(), nowPrivate
                    ? "This room is now private. New members need an invite or password."
                    : "This room is now public."));
        } else if (wasE2ee != nowE2ee) {
            room.registry().broadcast(system(room.name(), nowE2ee
                    ? "End-to-end encryption is now enabled for messages in #" + room.name() + "."
                    : "End-to-end encryption was disabled for #" + room.name() + "."));
        } else if (nowPrivate) {
            room.registry().broadcast(system(room.name(), "Room access settings updated."));
        }
        scheduleRoomsBroadcast();
    }

    private void createInvite(WsContext ctx, Room room, String username) {
        String invite = room.createInvite(username);
        if (invite == null) {
            send(ctx, error("Only the owner can create invites for a private room, up to 100 active links."));
            return;
        }
        send(ctx, new Protocol.InviteCreatedPayload("invite-created", room.name(), invite));
    }

    private void listInvites(WsContext ctx, Room room, String username) {
        if (!room.isOwner(username) || !room.isPrivate()) {
            send(ctx, error("Only the owner can list invites for a private room."));
            return;
        }
        send(ctx, new Protocol.InvitesPayload("invites", room.name(), room.invitesFor(username)));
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

    private void updateTopic(WsContext ctx, Room room, String username, String rawTopic) {
        if (!room.canManageTopic(username)) {
            send(ctx, error(room.isMuted(username)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can change the room topic."));
            return;
        }
        String normalized = Room.normalizeTopic(rawTopic);
        if (normalized.length() > Room.MAX_TOPIC) {
            send(ctx, error("Room topics can be at most " + Room.MAX_TOPIC + " characters."));
            return;
        }
        if (!room.setTopic(username, normalized)) {
            send(ctx, error("Only the room owner or a moderator can change the room topic."));
            return;
        }
        String current = room.topic();
        room.registry().broadcast(new Protocol.TopicPayload("topic", room.name(), current, username));
        room.registry().broadcast(system(room.name(), current != null
                ? username + " set the room topic: " + current
                : username + " cleared the room topic."));
    }

    private void pinMessage(WsContext ctx, Room room, String username, String id) {
        if (!room.canPin(username)) {
            send(ctx, error(room.isMuted(username)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can pin messages."));
            return;
        }
        switch (room.history().pin(id)) {
            case PINNED -> {
                broadcastPins(room);
                room.registry().broadcast(system(room.name(), username + " pinned a message in #" + room.name() + "."));
            }
            case NOT_FOUND -> send(ctx, error("Message not found or was deleted."));
            case PRIVATE_DISALLOWED -> send(ctx, error("Private whispers cannot be pinned."));
            case ALREADY_PINNED -> send(ctx, error("That message is already pinned."));
            case LIMIT_REACHED -> send(ctx, error(
                    "You can pin up to " + RoomHistory.MAX_PINS + " messages per room. Unpin one first."));
        }
    }

    private void unpinMessage(WsContext ctx, Room room, String username, String id) {
        if (!room.canPin(username)) {
            send(ctx, error(room.isMuted(username)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can unpin messages."));
            return;
        }
        if (!room.history().unpin(id)) {
            send(ctx, error("That message is not pinned."));
            return;
        }
        broadcastPins(room);
        room.registry().broadcast(system(room.name(), username + " unpinned a message in #" + room.name() + "."));
    }

    private void broadcastPins(Room room) {
        room.registry().broadcast(new Protocol.PinsPayload("pins", room.name(), room.history().pins()));
    }

    private void updateSlowMode(WsContext ctx, Room room, String actor, Protocol.IncomingMessage incoming) {
        if (!room.canModerateRoom(actor)) {
            send(ctx, error(room.isMuted(actor)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can change slow mode."));
            return;
        }
        Integer seconds = parseSlowModeSeconds(incoming);
        if (seconds == null || seconds < 0 || seconds > Room.MAX_SLOW_MODE_SECONDS) {
            send(ctx, error("Slow mode must be off or 1–" + Room.MAX_SLOW_MODE_SECONDS + " seconds."));
            return;
        }
        if (!room.setSlowMode(actor, seconds)) {
            send(ctx, error("Only the room owner or a moderator can change slow mode."));
            return;
        }
        room.registry().broadcast(new Protocol.RoomSettingsPayload(
                "room-settings", room.name(), room.slowModeSeconds(), room.isLocked(), actor));
        room.registry().broadcast(system(room.name(), seconds > 0
                ? actor + " set slow mode to " + seconds + "s."
                : actor + " turned off slow mode."));
    }

    private static Integer parseSlowModeSeconds(Protocol.IncomingMessage incoming) {
        if (incoming.seconds() != null) {
            return incoming.seconds();
        }
        return Room.parseSlowModeSeconds(incoming.text());
    }

    private void updateRoomLock(WsContext ctx, Room room, String actor, boolean locked) {
        if (!room.canModerateRoom(actor)) {
            send(ctx, error(room.isMuted(actor)
                    ? "You are muted in this room."
                    : "Only the room owner or a moderator can lock or unlock this room."));
            return;
        }
        if (room.isLocked() == locked) {
            send(ctx, error(locked ? "This room is already locked." : "This room is not locked."));
            return;
        }
        if (!room.setLocked(actor, locked)) {
            send(ctx, error("Only the room owner or a moderator can lock or unlock this room."));
            return;
        }
        room.registry().broadcast(new Protocol.RoomSettingsPayload(
                "room-settings", room.name(), room.slowModeSeconds(), room.isLocked(), actor));
        room.registry().broadcast(system(room.name(), locked
                ? actor + " locked the room. Only moderators can send messages."
                : actor + " unlocked the room."));
    }

    private void revokeInvite(WsContext ctx, Room room, String username, String invite) {
        if (!room.revokeInvite(username, invite)) {
            send(ctx, error("Only the owner can revoke an active invite."));
            return;
        }
        send(ctx, new Protocol.NoticePayload("invite-revoked", room.name(), null));
        room.registry().broadcast(system(room.name(), "An invite link was revoked by " + username + "."));
    }

    private void react(WsContext ctx, Room room, String username, String participantId, String id, String emoji) {
        if (!ensureCanWrite(ctx, room, username)) {
            return;
        }
        if (!withinRateLimit(ctx, Username.key(username))) {
            return;
        }
        Protocol.MessagePayload updated = room.history().react(id, participantId, username, emoji);
        if (updated == null) {
            send(ctx, error("Could not add that reaction."));
            return;
        }
        deliver(room, updated, true);
        metrics.recordEditedMessage();
        if (room.history().isPinned(id)) {
            broadcastPins(room);
        }
    }

    private void createPoll(WsContext ctx, Room room, String from, String fromId,
                            String rawQuestion, List<String> rawOptions, String rawText) {
        if (!ensureCanWrite(ctx, room, from)) {
            return;
        }
        Protocol.PollData poll = (rawQuestion != null && !rawQuestion.isBlank()) || (rawOptions != null && !rawOptions.isEmpty())
                ? RoomHistory.normalizePoll(rawQuestion, rawOptions)
                : RoomHistory.parsePollInput(rawText);
        if (poll == null) {
            send(ctx, error("Polls need a question (up to " + RoomHistory.MAX_POLL_QUESTION
                    + " chars) and " + RoomHistory.MIN_POLL_OPTIONS + "–" + RoomHistory.MAX_POLL_OPTIONS
                    + " unique options."));
            return;
        }
        if (!checkSlowMode(ctx, room, from) || !withinRateLimit(ctx, Username.key(from))) {
            return;
        }
        Protocol.MessagePayload payload = Protocol.MessagePayload.poll(
                room.name(),
                UUID.randomUUID().toString(),
                from,
                room.roleOf(from),
                poll,
                Instant.now().toString());
        if (!room.remember(payload, fromId, null)) {
            send(ctx, error("This room has ended."));
            return;
        }
        metrics.recordChatMessage();
        room.recordSlowModeSend(from, guard.nowMillis());
        room.registry().broadcast(payload);
        if (!room.isPrivate()) {
            scheduleRoomSequenceUpdate(room);
        }
    }

    private void votePoll(WsContext ctx, Room room, String username, String participantId,
                          String id, Integer option) {
        if (!ensureCanWrite(ctx, room, username)) {
            return;
        }
        if (!withinRateLimit(ctx, Username.key(username))) {
            return;
        }
        if (option == null) {
            send(ctx, error("Choose a valid poll option."));
            return;
        }
        Protocol.MessagePayload updated = room.history().vote(id, participantId, username, option);
        if (updated == null) {
            send(ctx, error("Could not record your vote on that poll."));
            return;
        }
        deliver(room, updated, true);
        metrics.recordEditedMessage();
        if (room.history().isPinned(id)) {
            broadcastPins(room);
        }
    }

    private void deliver(Room room, Protocol.MessagePayload message, boolean mutation) {
        Protocol.MessagePayload payload = mutation ? message.asUpdate(room.name()) : message;
        if ("pm".equals(message.type())) {
            RoomHistory.Participants participants = room.history().participantsOf(message.id());
            if (participants != null && participants.fromId() != null) {
                room.registry().sendToParticipant(participants.fromId(), payload);
                room.registry().sendToParticipant(participants.toId(), payload);
            } else {
                room.registry().sendTo(message.from(), payload);
                room.registry().sendTo(message.to(), payload);
            }
            return;
        }
        room.registry().broadcast(payload);
    }

    private void onRoomsChanged() {
        cleanupClosedRoomSessions(null);
        scheduleRoomsBroadcast();
    }

    private void cleanupClosedRoomSessions(Room closedRoom) {
        for (Map.Entry<WsContext, SocketState> entry : sockets.entrySet()) {
            WsContext ctx = entry.getKey();
            SocketState state = entry.getValue();
            boolean shouldRemoveSocket;
            synchronized (state) {
                for (Map.Entry<String, Session> roomEntry : List.copyOf(state.rooms.entrySet())) {
                    Room r = roomEntry.getValue().room();
                    if (closedRoom != null ? r == closedRoom : r.isClosed()) {
                        state.removeRoom(roomEntry.getKey());
                    }
                }
                shouldRemoveSocket = state.rooms.isEmpty() || !ctx.session.isOpen();
            }
            if (shouldRemoveSocket) {
                sockets.remove(ctx, state);
                if (!ctx.session.isOpen()) {
                    cleanupContext(ctx);
                }
            }
        }
        pruneClosedContexts();
    }

    private void cleanupContext(WsContext ctx) {
        replacedContexts.remove(ctx);
        ClientSender sender = senders.remove(ctx);
        if (sender != null) {
            sender.close();
        }
        pendingAuth.remove(ctx);
        guard.forget(ctx);
    }

    private void pruneClosedContexts() {
        for (WsContext ctx : senders.keySet()) {
            if (!ctx.session.isOpen()) {
                sockets.remove(ctx);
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
        SocketState state = sockets.remove(ctx);
        if (state != null) {
            List<Session> toDepart;
            synchronized (state) {
                toDepart = List.copyOf(state.rooms.values());
                state.rooms.clear();
                state.activeRoom = null;
            }
            if (!toDepart.isEmpty()) {
                try {
                    departures.schedule(() -> {
                        boolean anyPublic = false;
                        for (Session session : toDepart) {
                            anyPublic |= !session.room().isPrivate();
                            session.room().departIfStill(session.username(), session.connection());
                        }
                        if (anyPublic) {
                            scheduleRoomsBroadcast();
                        }
                    }, 8, TimeUnit.SECONDS);
                } catch (RejectedExecutionException ignored) {
                    // server shutting down
                }
            }
        }
        cleanupContext(ctx);
    }

    private void departNow(WsContext ctx, String rawRoom) {
        if (rawRoom != null && !rawRoom.isBlank()) {
            String normalized = Room.normalize(rawRoom);
            if (normalized == null) {
                send(ctx, error("Room names must be 1–30 letters, digits, dashes, or underscores."));
                return;
            }
            SocketState state = sockets.get(ctx);
            Session removed = null;
            boolean emptyNow = false;
            if (state != null) {
                synchronized (state) {
                    removed = state.removeRoom(normalized);
                    emptyNow = state.rooms.isEmpty();
                }
                if (emptyNow) {
                    sockets.remove(ctx, state);
                }
            }
            if (removed == null) {
                send(ctx, error("You are not in #" + normalized + "."));
                return;
            }
            send(ctx, new Protocol.NoticePayload("left", normalized, "You left #" + normalized + "."));
            boolean wasPrivate = removed.room().isPrivate();
            removed.room().leaveNow(removed.username(), removed.connection());
            if (!wasPrivate) {
                scheduleRoomsBroadcast();
            }
            return;
        }

        SocketState state = sockets.remove(ctx);
        cleanupContext(ctx);
        if (state != null) {
            List<Session> toLeave;
            synchronized (state) {
                toLeave = List.copyOf(state.rooms.values());
                state.rooms.clear();
                state.activeRoom = null;
            }
            boolean anyPublic = false;
            for (Session session : toLeave) {
                anyPublic |= !session.room().isPrivate();
                session.room().leaveNow(session.username(), session.connection());
            }
            if (anyPublic) {
                scheduleRoomsBroadcast();
            }
        }
    }

    private Protocol.RoomsPayload roomsPayload() {
        return new Protocol.RoomsPayload("rooms", roomManager.listActiveRooms());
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
        for (WsContext ctx : senders.keySet()) {
            if (ctx.session.isOpen()) {
                sendJson(ctx, json, -1, null);
            } else {
                sockets.remove(ctx);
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
            String json = serialize(new Protocol.RoomSeqPayload(
                    "room-seq", room.name(), room.history().publicSequence()));
            if (json == null) {
                continue;
            }
            for (Map.Entry<WsContext, SocketState> entry : sockets.entrySet()) {
                WsContext ctx = entry.getKey();
                SocketState state = entry.getValue();
                if (!state.rooms.containsKey(room.name()) && ctx.session.isOpen()) {
                    sendJson(ctx, json, -1, null);
                }
            }
        }
    }

    private static final class SocketState {
        final ConcurrentHashMap<String, Session> rooms = new ConcurrentHashMap<>();
        volatile String activeRoom;

        Session removeRoom(String roomName) {
            Session removed = rooms.remove(roomName);
            if (roomName.equals(activeRoom)) {
                activeRoom = rooms.keys().hasMoreElements() ? rooms.keys().nextElement() : null;
            }
            return removed;
        }
    }

    private record Session(Room room, String username, String participantId, ChatConnection connection) {}

    private record JoinOutcome(
            Room room,
            String displayName,
            boolean reconnected,
            boolean privateRoom,
            List<Session> departedOtherRoomSessions,
            List<WsContext> replacedClose,
            List<WsContext> replacedKeepOpen,
            Protocol.WelcomePayload welcome,
            Protocol.UsersPayload usersPayload) {}

    private void send(WsContext ctx, Object payload) {
        sendAndClose(ctx, payload, -1, null);
    }

    private void sendAndClose(WsContext ctx, Object payload, int closeCode, String closeReason) {
        String json = serialize(payload);
        if (json == null) {
            return;
        }
        sendJson(ctx, json, closeCode, closeReason);
    }

    private String serialize(Object payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (Exception e) {
            return null;
        }
    }

    void sendJson(WsContext ctx, String json, int closeCode, String closeReason) {
        if (ctx == null || ctx.session == null || !ctx.session.isOpen()) {
            cleanupContext(ctx);
            return;
        }
        senderFor(ctx).enqueue(json, closeCode, closeReason);
    }

    private ClientSender senderFor(WsContext ctx) {
        return senders.computeIfAbsent(ctx, key -> new ClientSender(key, this::cleanupContext));
    }

    private static Protocol.NoticePayload replacedPayload(String roomName) {
        return new Protocol.NoticePayload(
                "replaced",
                roomName,
                "You connected to #" + roomName + " from another tab or window.");
    }

    static Protocol.NoticePayload error(String text) {
        return Protocol.NoticePayload.error(text);
    }

    static Protocol.NoticePayload system(String text) {
        return Protocol.NoticePayload.system(text);
    }

    static Protocol.NoticePayload system(String room, String text) {
        return Protocol.NoticePayload.system(room, text);
    }

    record AttachmentResult(
            int status,
            String messageId,
            Protocol.AttachmentMeta attachment,
            byte[] bytes,
            boolean inlineImage,
            String error) {}

    AttachmentResult uploadAttachment(String roomName, String username, String token, String requestedKind,
                                      String filename, String mimeType, String language,
                                      String rawCaption, String rawTo, byte[] bytes) {
        String normalizedRoom = Room.normalize(roomName);
        if (normalizedRoom == null) {
            return new AttachmentResult(400, null, null, null, false, "Invalid room name.");
        }
        Room room = roomManager.get(normalizedRoom);
        if (room == null || !room.isOpen() || room.isClosed()) {
            return new AttachmentResult(404, null, null, null, false, "This room is not open.");
        }
        if (bytes == null || bytes.length == 0) {
            return new AttachmentResult(400, null, null, null, false, "Attachment is empty.");
        }
        if (bytes.length > RoomAttachments.MAX_ATTACHMENT_BYTES) {
            return new AttachmentResult(413, null, null, null, false,
                    "Files can be at most " + (RoomAttachments.MAX_ATTACHMENT_BYTES / (1024 * 1024)) + " MB.");
        }

        String caption = rawCaption == null ? "" : rawCaption.trim();
        int maxCaption = E2ee.isEnvelope(caption) ? E2ee.MAX_CIPHERTEXT_LENGTH : MessageGuard.MAX_TEXT;
        if (caption.length() > maxCaption) {
            return new AttachmentResult(400, null, null, null, false,
                    "Captions can be at most " + MessageGuard.MAX_TEXT + " characters.");
        }

        RoomAttachments.Classification cls = RoomAttachments.classify(requestedKind, filename, mimeType, bytes, language);
        if ("snippet".equals(cls.kind()) && bytes.length > RoomAttachments.MAX_SNIPPET_BYTES) {
            return new AttachmentResult(413, null, null, null, false,
                    "Snippets can be at most " + (RoomAttachments.MAX_SNIPPET_BYTES / 1024) + " KB.");
        }
        if ("snippet".equalsIgnoreCase(requestedKind) && !"snippet".equals(cls.kind())
                && bytes.length > RoomAttachments.MAX_SNIPPET_BYTES) {
            return new AttachmentResult(413, null, null, null, false,
                    "Snippets can be at most " + (RoomAttachments.MAX_SNIPPET_BYTES / 1024) + " KB.");
        }

        Protocol.MessagePayload payload;
        RoomAttachments.StoredAttachment stored;
        synchronized (room.lock()) {
            if (!room.isOpen() || room.isClosed()) {
                return new AttachmentResult(404, null, null, null, false, "This room has ended.");
            }
            if (room.isE2ee() && !caption.isEmpty() && !E2ee.isValidEnvelope(caption)) {
                return new AttachmentResult(400, null, null, null, false,
                        "This room has end-to-end encryption enabled. Encrypt message captions or leave blank.");
            }
            if (!Username.isValid(username) || !Username.isValidToken(token)
                    || !room.registry().matchesToken(username, token) || !room.registry().isOnline(username)) {
                return new AttachmentResult(401, null, null, null, false, "Authentication required for this room.");
            }
            if (room.isBanned(username, token, null)) {
                return new AttachmentResult(403, null, null, null, false, "You are banned from #" + room.name() + ".");
            }
            if (room.isMuted(username)) {
                return new AttachmentResult(403, null, null, null, false, "You are muted in this room.");
            }
            if (room.isLockedFor(username)) {
                return new AttachmentResult(403, null, null, null, false,
                        "This room is locked. Only the owner and moderators can send messages.");
            }
            long waitSeconds = room.slowModeRetryAfterSeconds(username, guard.nowMillis());
            if (waitSeconds > 0) {
                return new AttachmentResult(429, null, null, null, false,
                        "Slow mode is enabled. Wait " + waitSeconds + "s before sending again.");
            }
            if (guard.tooFast(Username.key(username))) {
                return new AttachmentResult(429, null, null, null, false, "You're sending too fast. Wait a moment.");
            }

            String from = room.registry().displayName(username);
            String fromId = room.registry().participantIdOf(from);
            String target = rawTo == null ? "" : rawTo.trim();
            String canonicalTo = null;
            String toId = null;
            if (!target.isEmpty()) {
                if (!Username.isValid(target) || Username.same(target, from)) {
                    return new AttachmentResult(400, null, null, null, false, "Choose a valid online recipient.");
                }
                canonicalTo = room.registry().displayName(target);
                toId = room.registry().participantIdOf(canonicalTo);
                boolean online = toId != null && room.registry().usernames().stream().anyMatch(n -> Username.same(n, target));
                if (!online) {
                    return new AttachmentResult(404, null, null, null, false, "User not found in this room: " + target);
                }
            }

            String messageId = UUID.randomUUID().toString();
            String attachmentId = UUID.randomUUID().toString();
            Set<String> pinnedIds = room.history().pinnedAttachmentIds();
            stored = room.attachments().store(
                    attachmentId, cls, bytes, fromId, from, toId, canonicalTo, pinnedIds::contains);
            if (stored == null) {
                return new AttachmentResult(413, null, null, null, false, "Attachment exceeds room storage limit.");
            }
            payload = Protocol.MessagePayload.attachment(
                    room.name(),
                    messageId,
                    from,
                    room.roleOf(from),
                    canonicalTo,
                    caption,
                    Instant.now().toString(),
                    null,
                    stored.meta());
            if (!room.remember(payload, fromId, toId)) {
                room.attachments().remove(attachmentId);
                return new AttachmentResult(404, null, null, null, false, "This room has ended.");
            }
            room.recordSlowModeSend(from, guard.nowMillis());
        }

        deliver(room, payload, false);
        metrics.recordAttachmentUploaded();
        if (!"pm".equals(payload.type()) && !room.isPrivate()) {
            scheduleRoomSequenceUpdate(room);
        }
        return new AttachmentResult(201, payload.id(), stored.meta(), null, stored.isInlineImage(), null);
    }

    AttachmentResult downloadAttachment(String roomName, String attachmentId, String username, String token) {
        String normalizedRoom = Room.normalize(roomName);
        if (normalizedRoom == null || attachmentId == null || attachmentId.isBlank()) {
            return new AttachmentResult(404, null, null, null, false, "Attachment not found.");
        }
        Room room = roomManager.get(normalizedRoom);
        if (room == null || !room.isOpen() || room.isClosed()) {
            return new AttachmentResult(404, null, null, null, false, "Attachment not found.");
        }
        if (!Username.isValid(username) || !Username.isValidToken(token)
                || !room.registry().matchesToken(username, token) || !room.registry().isOnline(username)) {
            return new AttachmentResult(401, null, null, null, false, "Authentication required for this room.");
        }
        RoomAttachments.StoredAttachment stored = room.attachments().get(attachmentId);
        if (stored == null) {
            return new AttachmentResult(404, null, null, null, false, "Attachment not found.");
        }
        String participantId = room.registry().participantIdOf(username);
        if (!stored.canAccess(participantId, username)) {
            return new AttachmentResult(403, null, null, null, false, "You do not have access to this attachment.");
        }
        metrics.recordAttachmentDownloaded();
        return new AttachmentResult(200, null, stored.meta(), stored.bytes(), stored.isInlineImage(), null);
    }

    Protocol.HealthStatus healthSnapshot() {
        boolean schedulersUp = !departures.isShutdown()
                && !roomTimers.isShutdown()
                && !roomUpdates.isShutdown()
                && !authExecutor.isShutdown();
        boolean serverUp = app != null;
        String status = schedulersUp ? "ok" : "degraded";
        long uptimeSeconds = Math.max(0L, Duration.between(startedAt, Instant.now()).getSeconds());
        return new Protocol.HealthStatus(
                status,
                uptimeSeconds,
                startedAt.toString(),
                Map.of(
                        "server", serverUp ? "up" : "down",
                        "schedulers", schedulersUp ? "up" : "down"));
    }

    Protocol.MetricsSnapshot metricsSnapshot() {
        int memberships = 0;
        for (SocketState state : sockets.values()) {
            memberships += state.rooms.size();
        }
        boolean up = "ok".equals(healthSnapshot().status()) && app != null;
        return metrics.snapshot(
                startedAt,
                up,
                roomManager.snapshotStats(),
                senders.size(),
                sockets.size(),
                memberships);
    }

    String prometheusMetrics() {
        return ServerMetrics.renderPrometheus(metricsSnapshot());
    }

    private void handleHealthz(Context ctx) {
        Protocol.HealthStatus health = healthSnapshot();
        boolean ok = "ok".equals(health.status()) && "up".equals(health.checks().get("server"));
        ctx.header("Cache-Control", "no-store");
        ctx.status(ok ? 200 : 503).json(ok ? health : new Protocol.HealthStatus(
                "degraded",
                health.uptimeSeconds(),
                health.startedAt(),
                health.checks()));
    }

    private void handleMetrics(Context ctx) {
        ctx.header("Cache-Control", "no-store");
        String format = ctx.queryParam("format");
        String accept = nonNull(ctx.header("Accept")).toLowerCase(Locale.ROOT);
        boolean wantsJson = "json".equalsIgnoreCase(format)
                || (accept.contains("application/json") && !accept.contains("text/plain"));
        if (wantsJson) {
            ctx.json(metricsSnapshot());
            return;
        }
        ctx.contentType("text/plain; version=0.0.4; charset=utf-8");
        ctx.result(prometheusMetrics());
    }

    private void handleHttpAttachmentUpload(Context ctx) {
        if (!isAllowedHttpOrigin(ctx)) {
            ctx.status(403).json(new Protocol.ErrorResponse("Origin not allowed."));
            return;
        }
        long contentLength = ctx.contentLength();
        if (contentLength > RoomAttachments.MAX_ATTACHMENT_BYTES) {
            ctx.status(413).json(new Protocol.ErrorResponse(
                    "Files can be at most " + (RoomAttachments.MAX_ATTACHMENT_BYTES / (1024 * 1024)) + " MB."));
            return;
        }
        byte[] bytes;
        try {
            bytes = readBoundedBytes(ctx.req().getInputStream(), RoomAttachments.MAX_ATTACHMENT_BYTES);
        } catch (IllegalArgumentException tooLarge) {
            ctx.status(413).json(new Protocol.ErrorResponse(
                    "Files can be at most " + (RoomAttachments.MAX_ATTACHMENT_BYTES / (1024 * 1024)) + " MB."));
            return;
        } catch (IOException e) {
            ctx.status(400).json(new Protocol.ErrorResponse("Could not read uploaded attachment."));
            return;
        }

        AttachmentResult result = uploadAttachment(
                decodeHeader(ctx, "X-Wisp-Room"),
                decodeHeader(ctx, "X-Wisp-User"),
                ctx.header("X-Wisp-Token"),
                decodeHeader(ctx, "X-Wisp-Kind"),
                decodeHeader(ctx, "X-Wisp-Filename"),
                decodeHeader(ctx, "X-Wisp-Mime"),
                decodeHeader(ctx, "X-Wisp-Language"),
                decodeHeader(ctx, "X-Wisp-Caption"),
                decodeHeader(ctx, "X-Wisp-To"),
                bytes);
        if (result.error() != null) {
            ctx.status(result.status()).json(new Protocol.ErrorResponse(result.error()));
            return;
        }
        ctx.status(result.status()).json(new Protocol.AttachmentUploadResponse(result.messageId(), result.attachment()));
    }

    private void handleHttpAttachmentDownload(Context ctx) {
        if (!isAllowedHttpOrigin(ctx)) {
            ctx.status(403).json(new Protocol.ErrorResponse("Origin not allowed."));
            return;
        }
        String roomParam = ctx.queryParam("room");
        String roomName = (roomParam != null && !roomParam.isBlank())
                ? roomParam
                : decodeHeader(ctx, "X-Wisp-Room");
        AttachmentResult result = downloadAttachment(
                roomName,
                ctx.pathParam("id"),
                decodeHeader(ctx, "X-Wisp-User"),
                ctx.header("X-Wisp-Token"));
        if (result.error() != null) {
            ctx.status(result.status()).json(new Protocol.ErrorResponse(result.error()));
            return;
        }
        ctx.header("X-Content-Type-Options", "nosniff");
        ctx.header("Cache-Control", "no-store");
        ctx.header("Content-Security-Policy", "default-src 'none'");
        String disposition = (result.inlineImage() ? "inline" : "attachment")
                + "; filename=\"" + result.attachment().name() + "\"";
        ctx.header("Content-Disposition", disposition);
        ctx.contentType(result.attachment().mimeType());
        ctx.status(200).result(result.bytes());
    }

    private static byte[] readBoundedBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IllegalArgumentException("Payload exceeds maxBytes");
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static String decodeHeader(Context ctx, String headerName) {
        String raw = ctx.header(headerName);
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return raw;
        }
    }

    private boolean isAllowedWsOrigin(Context ctx) {
        return isAllowedOriginHeader(ctx, false);
    }

    private boolean isAllowedHttpOrigin(Context ctx) {
        return isAllowedOriginHeader(ctx, true);
    }

    private boolean isAllowedOriginHeader(Context ctx, boolean allowMissingOrigin) {
        String origin = ctx.header("Origin");
        if (origin == null && allowMissingOrigin) {
            return true;
        }
        InetAddress direct = TrustedProxy.parseIpLiteral(ctx.req().getRemoteAddr());
        String requestOrigin = OriginPolicy.effectiveRequestOrigin(
                ctx.scheme(), ctx.host(), direct, trustedProxy, ctx::header);
        return originPolicy.isAllowedWebSocketOrigin(origin, requestOrigin);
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

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
