package com.tcpchat;

import java.time.Instant;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Room {
    public static final String DEFAULT_ROOM = "general";
    static final int MAX_TOPIC = 200;
    static final long DEFAULT_IDLE_EMPTY_MS = TimeUnit.MINUTES.toMillis(15);
    private static final Pattern ROOM_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,30}$");
    private static final int PASSWORD_ITERATIONS = 120_000;
    private static final int PASSWORD_BYTES = 32;
    private static final int MAX_ACTIVE_INVITES = 100;
    private static final SecureRandom RANDOM = new SecureRandom();

    record PasswordCredentials(byte[] salt, byte[] hash) {}

    record AuthSnapshot(boolean closed, boolean open, boolean privateRoom, byte[] passwordSalt, byte[] passwordHash) {}

    private final String name;
    private final ClientRegistry registry = new ClientRegistry();
    private final RoomHistory history = new RoomHistory();
    private final ScheduledExecutorService scheduler;
    private final Consumer<Room> onClosed;
    private final long idleEmptyMs;
    private final Object lock = new Object();
    private final Set<String> moderators = new LinkedHashSet<>();
    private final Set<String> mutedUsers = new LinkedHashSet<>();
    private final Map<String, String> authorizedUsers = new LinkedHashMap<>();
    private final Set<String> inviteTokens = new LinkedHashSet<>();

    private String lifetime;
    private Instant expiresAt;
    private String creator;
    private String topic;
    private boolean privateRoom;
    private boolean closed;
    private byte[] passwordSalt;
    private byte[] passwordHash;
    private ScheduledFuture<?> expiryTask;
    private ScheduledFuture<?> idleTask;

    public Room(String name, ScheduledExecutorService scheduler, Consumer<Room> onClosed) {
        this(name, scheduler, onClosed, DEFAULT_IDLE_EMPTY_MS);
    }

    Room(String name, ScheduledExecutorService scheduler, Consumer<Room> onClosed, long idleEmptyMs) {
        this.name = name;
        this.scheduler = scheduler;
        this.onClosed = onClosed;
        this.idleEmptyMs = Math.max(0L, idleEmptyMs);
    }

    public static boolean isValid(String name) {
        return name != null && ROOM_PATTERN.matcher(name.trim()).matches();
    }

    public static String normalize(String name) {
        if (name == null || name.isBlank()) {
            return DEFAULT_ROOM;
        }
        String trimmed = name.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return DEFAULT_ROOM;
        }
        return isValid(trimmed) ? trimmed.toLowerCase(Locale.ROOT) : null;
    }

    public String name() {
        return name;
    }

    public ClientRegistry registry() {
        return registry;
    }

    public RoomHistory history() {
        return history;
    }

    public String roleOf(String username) {
        synchronized (lock) {
            return roleOfLocked(username);
        }
    }

    public boolean isOwner(String username) {
        synchronized (lock) {
            return Username.same(creator, username);
        }
    }

    public boolean canModerateUser(String actor, String target) {
        synchronized (lock) {
            return canModerateUserLocked(actor, target);
        }
    }

    public boolean promote(String actor, String target) {
        synchronized (lock) {
            if (!Username.same(creator, actor) || Username.same(creator, target)
                    || !registry.isKnown(target)) {
                return false;
            }
            return moderators.add(Username.key(target));
        }
    }

    public boolean demote(String actor, String target) {
        synchronized (lock) {
            if (!Username.same(creator, actor) || Username.same(creator, target)) {
                return false;
            }
            return moderators.remove(Username.key(target));
        }
    }

    public boolean transferOwner(String actor, String target) {
        synchronized (lock) {
            if (lifetime == null || !Username.same(creator, actor)
                    || Username.same(actor, target) || !registry.isOnline(target)) {
                return false;
            }
            String nextOwner = registry.displayName(target);
            creator = nextOwner;
            moderators.remove(Username.key(nextOwner));
            return true;
        }
    }

    public void claimOwnerIfVacant(String username) {
        synchronized (lock) {
            if (lifetime != null && creator == null
                    && Username.isValid(username) && registry.isOnline(username)) {
                creator = registry.displayName(username);
                moderators.remove(Username.key(creator));
            }
        }
    }

    public boolean isMuted(String username) {
        synchronized (lock) {
            return mutedUsers.contains(Username.key(username));
        }
    }

    public boolean setMuted(String actor, String target, boolean muted) {
        synchronized (lock) {
            if (!canModerateUserLocked(actor, target)) {
                return false;
            }
            if (muted) {
                return mutedUsers.add(Username.key(target));
            }
            return mutedUsers.remove(Username.key(target));
        }
    }

    public boolean onKicked(String username, ChatConnection connection) {
        synchronized (lock) {
            if (!registry.release(username, connection)) {
                return false;
            }
            String key = Username.key(username);
            moderators.remove(key);
            authorizedUsers.remove(key);
            scheduleIdleTaskIfEmptyLocked();
            return true;
        }
    }

    public Protocol.UsersPayload usersPayload() {
        Protocol.UsersPayload base = registry.usersPayload();
        Map<String, String> roles = new LinkedHashMap<>();
        List<String> muted = new ArrayList<>();
        synchronized (lock) {
            for (String username : registry.knownUsernames()) {
                roles.put(username, roleOfLocked(username));
                if (mutedUsers.contains(Username.key(username))) {
                    muted.add(username);
                }
            }
        }
        return new Protocol.UsersPayload("users", base.users(), roles, muted);
    }

    Object lock() {
        return lock;
    }

    public boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    public boolean isOpen() {
        synchronized (lock) {
            return !closed && lifetime != null;
        }
    }

    public boolean open(String displayName, String requestedLifetime) {
        return open(displayName, requestedLifetime, false, "");
    }

    public boolean open(String displayName, String requestedLifetime, boolean privateRoom, String password) {
        PasswordCredentials precomputed = null;
        if (privateRoom && password != null && !password.isEmpty() && validPassword(password)) {
            AuthSnapshot snap = authSnapshot();
            if (!snap.closed() && !snap.open()) {
                precomputed = hashNewPassword(password);
            }
        }
        return openWithCredentials(displayName, requestedLifetime, privateRoom, password, precomputed);
    }

    boolean openWithCredentials(String displayName, String requestedLifetime, boolean privateRoom, String password,
                                PasswordCredentials precomputed) {
        synchronized (lock) {
            if (closed) {
                return false;
            }
            if (lifetime != null) {
                cancelIdleTaskLocked();
                return true;
            }
            String choice = normalizeLifetime(requestedLifetime);
            if (choice == null || !validPassword(password)) {
                return false;
            }
            lifetime = choice;
            creator = displayName;
            topic = null;
            this.privateRoom = privateRoom;
            if (!privateRoom || password == null || password.isEmpty()) {
                passwordSalt = null;
                passwordHash = null;
            } else if (precomputed != null) {
                passwordSalt = precomputed.salt();
                passwordHash = precomputed.hash();
            } else {
                setPasswordLocked(password);
            }
            moderators.clear();
            mutedUsers.clear();
            authorizedUsers.clear();
            inviteTokens.clear();
            if (privateRoom) {
                String token = registry.tokenOf(displayName);
                if (token != null) {
                    authorizedUsers.put(Username.key(displayName), token);
                }
            }
            expiresAt = null;
            if (expiryTask != null) {
                expiryTask.cancel(false);
                expiryTask = null;
            }
            cancelIdleTaskLocked();
            if (!"last".equals(choice)) {
                long millis = "1h".equals(choice) ? TimeUnit.HOURS.toMillis(1) : TimeUnit.HOURS.toMillis(24);
                expiresAt = Instant.now().plusMillis(millis);
                expiryTask = scheduler.schedule(() -> endRoom(true), millis, TimeUnit.MILLISECONDS);
            }
            return true;
        }
    }

    void markOccupied() {
        synchronized (lock) {
            cancelIdleTaskLocked();
        }
    }

    public String topic() {
        synchronized (lock) {
            return topic;
        }
    }

    public boolean canManageTopic(String actor) {
        synchronized (lock) {
            return canManageTopicLocked(actor);
        }
    }

    public boolean canPin(String actor) {
        return canManageTopic(actor);
    }

    static String normalizeTopic(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\r', ' ').replace('\n', ' ').trim();
    }

    public boolean setTopic(String actor, String rawTopic) {
        String normalized = normalizeTopic(rawTopic);
        if (normalized.length() > MAX_TOPIC) {
            return false;
        }
        synchronized (lock) {
            if (!canManageTopicLocked(actor)) {
                return false;
            }
            topic = normalized.isEmpty() ? null : normalized;
            return true;
        }
    }

    private boolean canManageTopicLocked(String actor) {
        if (closed || lifetime == null || !Username.isValid(actor)) {
            return false;
        }
        if (Username.same(creator, actor)) {
            return true;
        }
        String key = Username.key(actor);
        return moderators.contains(key) && !mutedUsers.contains(key);
    }

    public boolean isPrivate() {
        synchronized (lock) {
            return privateRoom;
        }
    }

    public boolean hasPassword() {
        synchronized (lock) {
            return passwordHash != null;
        }
    }

    public boolean configurePrivacy(String actor, boolean makePrivate, String password) {
        PasswordCredentials precomputed = null;
        if (makePrivate && password != null && !password.isEmpty() && validPassword(password)
                && isOwner(actor) && isOpen()) {
            precomputed = hashNewPassword(password);
        }
        return configurePrivacyWithCredentials(actor, makePrivate, password, precomputed);
    }

    boolean configurePrivacyWithCredentials(String actor, boolean makePrivate, String password,
                                            PasswordCredentials precomputed) {
        synchronized (lock) {
            if (!Username.same(creator, actor) || closed || lifetime == null) {
                return false;
            }
            if (makePrivate && password != null && !validPassword(password)) {
                return false;
            }
            if (!makePrivate) {
                privateRoom = false;
                passwordSalt = null;
                passwordHash = null;
                authorizedUsers.clear();
                inviteTokens.clear();
                return true;
            }
            if (!privateRoom) {
                for (String known : registry.knownUsernames()) {
                    String token = registry.tokenOf(known);
                    if (token != null) {
                        authorizedUsers.put(Username.key(known), token);
                    }
                }
                privateRoom = true;
            }
            if (password != null) {
                if (password.isEmpty()) {
                    passwordSalt = null;
                    passwordHash = null;
                } else if (precomputed != null) {
                    passwordSalt = precomputed.salt();
                    passwordHash = precomputed.hash();
                } else {
                    setPasswordLocked(password);
                }
            }
            return true;
        }
    }

    AuthSnapshot authSnapshot() {
        synchronized (lock) {
            return new AuthSnapshot(closed, !closed && lifetime != null, privateRoom, passwordSalt, passwordHash);
        }
    }

    boolean matchesAuthSnapshot(AuthSnapshot expected) {
        synchronized (lock) {
            return expected != null
                    && closed == expected.closed()
                    && (!closed && lifetime != null) == expected.open()
                    && privateRoom == expected.privateRoom()
                    && passwordSalt == expected.passwordSalt()
                    && passwordHash == expected.passwordHash();
        }
    }

    static boolean matchesSnapshot(AuthSnapshot snapshot, String password) {
        if (snapshot == null || !snapshot.privateRoom()
                || password == null || password.length() < 8 || password.length() > 128
                || snapshot.passwordSalt() == null || snapshot.passwordHash() == null) {
            return false;
        }
        return MessageDigest.isEqual(snapshot.passwordHash(), hashPassword(password, snapshot.passwordSalt()));
    }

    static PasswordCredentials hashNewPassword(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return new PasswordCredentials(salt, hashPassword(password, salt));
    }

    public boolean canJoin(String username, String deviceToken, String invite, String password) {
        AuthSnapshot snapshot;
        synchronized (lock) {
            if (!privateRoom) {
                return true;
            }
            if (password != null && !password.isEmpty()) {
                snapshot = new AuthSnapshot(closed, !closed && lifetime != null, privateRoom, passwordSalt, passwordHash);
            } else {
                String authorizedToken = authorizedUsers.get(Username.key(username));
                if (authorizedToken != null && authorizedToken.equals(deviceToken)) {
                    return true;
                }
                return invite != null && inviteTokens.contains(invite);
            }
        }
        return matchesSnapshot(snapshot, password);
    }

    public boolean hasInvite(String invite) {
        synchronized (lock) {
            return privateRoom && invite != null && inviteTokens.contains(invite);
        }
    }

    public void authorize(String username) {
        synchronized (lock) {
            if (privateRoom) {
                String token = registry.tokenOf(username);
                if (token != null) {
                    authorizedUsers.put(Username.key(username), token);
                }
            }
        }
    }

    public String createInvite(String actor) {
        synchronized (lock) {
            if (!Username.same(creator, actor) || !privateRoom || inviteTokens.size() >= MAX_ACTIVE_INVITES) {
                return null;
            }
            byte[] token = new byte[32];
            RANDOM.nextBytes(token);
            String invite = Base64.getUrlEncoder().withoutPadding().encodeToString(token);
            inviteTokens.add(invite);
            return invite;
        }
    }

    public boolean revokeInvite(String actor, String invite) {
        synchronized (lock) {
            return Username.same(creator, actor) && privateRoom && inviteTokens.remove(invite);
        }
    }

    public List<String> invitesFor(String actor) {
        synchronized (lock) {
            return Username.same(creator, actor) && privateRoom ? List.copyOf(inviteTokens) : List.of();
        }
    }

    public boolean remember(Protocol.MessagePayload payload) {
        return remember(payload, null, null);
    }

    boolean remember(Protocol.MessagePayload payload, String fromId, String toId) {
        synchronized (lock) {
            if (lifetime == null) {
                return false;
            }
            history.add(payload, fromId, toId);
            return true;
        }
    }

    public Protocol.RoomStatus roomStatus() {
        synchronized (lock) {
            if (closed || lifetime == null || !privateRoom) {
                return roomFields();
            }
            return Protocol.RoomStatus.privateSummary(name, passwordHash != null);
        }
    }

    public Protocol.RoomStatus roomFields() {
        synchronized (lock) {
            boolean open = !closed && lifetime != null;
            if (!open) {
                return Protocol.RoomStatus.closed(name);
            }
            return new Protocol.RoomStatus(
                    name,
                    true,
                    lifetime,
                    creator,
                    privateRoom,
                    passwordHash != null,
                    history.publicSequence(),
                    expiresAt != null ? expiresAt.toString() : null,
                    topic);
        }
    }

    public Protocol.RoomSummary summary() {
        synchronized (lock) {
            return new Protocol.RoomSummary(
                    name,
                    lifetime != null,
                    registry.usernames().size(),
                    privateRoom,
                    history.publicSequence(),
                    lifetime,
                    lifetime != null && expiresAt != null ? expiresAt.toString() : null);
        }
    }

    public void departIfStill(String username, ChatConnection connection) {
        depart(username, connection, false);
    }

    public void leaveNow(String username, ChatConnection connection) {
        depart(username, connection, true);
    }

    private void depart(String username, ChatConnection connection, boolean explicitLeave) {
        boolean wipe;
        String newOwner = null;
        synchronized (lock) {
            if (!registry.release(username, connection)) {
                return;
            }
            wipe = "last".equals(lifetime) && registry.usernames().isEmpty();
            if (wipe) {
                closeLocked();
            } else {
                String key = Username.key(username);
                moderators.remove(key);
                if (explicitLeave) {
                    authorizedUsers.remove(key);
                }
                if (Username.same(creator, username)) {
                    for (String modKey : moderators) {
                        if (registry.isOnline(modKey)) {
                            newOwner = registry.displayName(modKey);
                            moderators.remove(modKey);
                            break;
                        }
                    }
                    if (newOwner == null) {
                        newOwner = registry.longestStandingOnline();
                    }
                    creator = newOwner;
                }
                scheduleIdleTaskIfEmptyLocked();
            }
        }
        if (wipe) {
            history.clear();
            registry.clear();
            return;
        }
        registry.broadcast(WebChatServer.system(username + " left #" + name));
        if (newOwner != null) {
            registry.broadcast(WebChatServer.system(newOwner + " is now the room owner."));
        }
        registry.broadcast(usersPayload());
    }

    public void endRoom(boolean tellPeople) {
        endRoom(tellPeople, "This room ended. Every message is gone.");
    }

    public void endRoom(boolean tellPeople, String message) {
        synchronized (lock) {
            if (closed || (lifetime == null && expiryTask == null)) {
                return;
            }
            closeLocked();
        }

        if (tellPeople) {
            String text = message != null && !message.isBlank()
                    ? message
                    : "This room ended. Every message is gone.";
            registry.broadcast(new Protocol.NoticePayload("ended", name, text));
        }

        history.clear();
        registry.clear();
    }

    private void closeLocked() {
        closed = true;
        lifetime = null;
        expiresAt = null;
        creator = null;
        topic = null;
        privateRoom = false;
        passwordSalt = null;
        passwordHash = null;
        moderators.clear();
        mutedUsers.clear();
        authorizedUsers.clear();
        inviteTokens.clear();
        if (expiryTask != null) {
            expiryTask.cancel(false);
            expiryTask = null;
        }
        cancelIdleTaskLocked();
        if (onClosed != null) {
            onClosed.accept(this);
        }
    }

    private void cancelIdleTaskLocked() {
        if (idleTask != null) {
            idleTask.cancel(false);
            idleTask = null;
        }
    }

    private void scheduleIdleTaskIfEmptyLocked() {
        if (closed || lifetime == null || "last".equals(lifetime) || idleEmptyMs <= 0) {
            return;
        }
        if (registry.usernames().isEmpty() && idleTask == null) {
            idleTask = scheduler.schedule(this::endIfIdle, idleEmptyMs, TimeUnit.MILLISECONDS);
        }
    }

    private void endIfIdle() {
        synchronized (lock) {
            idleTask = null;
            if (closed || lifetime == null || !registry.usernames().isEmpty()) {
                return;
            }
            closeLocked();
        }
        history.clear();
        registry.clear();
    }

    private static String normalizeLifetime(String raw) {
        if (raw == null || raw.isBlank()) {
            return "last";
        }
        if ("1h".equals(raw) || "24h".equals(raw) || "last".equals(raw)) {
            return raw;
        }
        return null;
    }

    private boolean canModerateUserLocked(String actor, String target) {
        if (Username.same(actor, target) || Username.same(creator, target)) {
            return false;
        }
        if (Username.same(creator, actor)) {
            return true;
        }
        return moderators.contains(Username.key(actor))
                && "member".equals(roleOfLocked(target));
    }

    private String roleOfLocked(String username) {
        if (Username.same(creator, username)) {
            return "owner";
        }
        return moderators.contains(Username.key(username)) ? "moderator" : "member";
    }

    private static boolean validPassword(String password) {
        return password == null || password.isEmpty() || password.length() >= 8 && password.length() <= 128;
    }

    private void setPasswordLocked(String password) {
        if (password == null || password.isEmpty()) {
            passwordSalt = null;
            passwordHash = null;
            return;
        }

        passwordSalt = new byte[16];
        RANDOM.nextBytes(passwordSalt);
        passwordHash = hashPassword(password, passwordSalt);
    }

    private static byte[] hashPassword(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PASSWORD_ITERATIONS, PASSWORD_BYTES * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to hash room password.", e);
        } finally {
            spec.clearPassword();
        }
    }
}
