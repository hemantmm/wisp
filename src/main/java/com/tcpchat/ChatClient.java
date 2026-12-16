package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class ChatClient implements WebSocket.Listener {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<Map<String, Object>>> LIST_OF_MAPS = new TypeReference<>() {};
    private static final String ANSI_RESET = "\u001B[0m";
    private static final String ANSI_DIM = "\u001B[2m";
    private static final String ANSI_SYSTEM = "\u001B[36m";
    private static final String ANSI_WHISPER = "\u001B[35m";
    private static final String ANSI_ERROR = "\u001B[31m";
    private static final String[] USER_COLORS = {
            "\u001B[32m", "\u001B[33m", "\u001B[34m", "\u001B[35m",
            "\u001B[36m", "\u001B[92m", "\u001B[93m", "\u001B[94m", "\u001B[96m"
    };
    private static final int MAX_RECONNECT_ATTEMPTS = 5;
    private static final long[] RECONNECT_DELAYS_MS = { 500L, 1000L, 2000L, 4000L, 8000L };
    private static final String USAGE_TEXT = """
            Usage: ChatClient [options] [room | host [port [room]] | ws://...]
            Options:
              --user <name>           join automatically as <name>
              --lifetime <1h|24h|last> room lifetime when creating a room (default: last)
              --private               mark a newly created room as private
              --password <password>   room password (8–128 chars) for creating or joining
              --no-color              disable ANSI terminal colors
              -h, --help              show this usage help""";
    private static final String HELP_TEXT = """
            Commands:
              <message>            broadcast to everyone in room
              /msg <user> <text>   private message
              /reply <id> <text>   reply to a message (use #num or ID)
              /edit <id> <text>    edit one of your messages
              /delete <id>         delete your message or one you moderate
              /react <id> <emoji>  toggle a reaction
              /kick <user>         remove a user from the room
              /mute <user>         mute a user until unmuted or room end
              /unmute <user>       remove a user's mute
              /promote <user>      make a user a moderator (owner only)
              /demote <user>       remove a moderator role (owner only)
              /transfer <user>     transfer room ownership (owner only)
              /private [password]  make this room invite-only (owner only)
              /public              allow anyone to join (owner only)
              /invite               create a private-room invite link (owner only)
              /invites              list active invite links (owner only)
              /revokeinvite <token> revoke a private-room invite link (owner only)
              /endroom             end and wipe this room now (owner only)
              /join <room>         switch or create room
              /rooms               list active public rooms
              /access <credential> join a private room with an invite token or password
              /room                show current room
              /users               list online users in room
              /help                show this help
              /quit                disconnect""";

    private final ObjectMapper mapper = new ObjectMapper();
    private final StringBuilder fragments = new StringBuilder();
    private final CountDownLatch closed = new CountDownLatch(1);
    private final Map<String, Map<String, Object>> recentMessages = new LinkedHashMap<>();
    private final Map<String, Integer> idToShort = new LinkedHashMap<>();
    private final Map<Integer, String> shortToId = new LinkedHashMap<>();
    private int nextShortId = 1;
    private final Set<String> seenMessageIds = new LinkedHashSet<>();
    private final URI serverUri;
    private final HttpClient httpClient;
    private final ScheduledExecutorService reconnectScheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "wisp-reconnect");
        thread.setDaemon(true);
        return thread;
    });
    private final Object reconnectLock = new Object();
    private final Function<URI, CompletableFuture<WebSocket>> connector;
    private final boolean colorEnabled;
    private volatile WebSocket webSocket;
    private volatile boolean joined;
    private volatile String me = "";
    private volatile String role = "member";
    private volatile String currentRoom;
    private volatile String pendingUsername = "";
    private volatile String privateAccess = "";
    private volatile String requestedLifetime = "";
    private volatile boolean createPrivate;
    private volatile String createPassword = "";
    private volatile boolean privateRoom;
    private volatile boolean userInitiatedClose;
    private volatile boolean allowReconnect = true;
    private volatile boolean reconnecting;
    private int reconnectAttempts;

    record CliOptions(
            URI serverUri,
            String room,
            String username,
            String lifetime,
            boolean privateRoom,
            String password,
            boolean noColor,
            boolean showHelp) {}

    public ChatClient(String initialRoom) {
        this(initialRoom, URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws"));
    }

    public ChatClient(String initialRoom, URI serverUri) {
        this(new CliOptions(serverUri, initialRoom != null ? initialRoom : Room.DEFAULT_ROOM,
                        "", "", false, "", false, false),
                defaultHttpClient(), null);
    }

    ChatClient(CliOptions options, HttpClient httpClient, Function<URI, CompletableFuture<WebSocket>> connector) {
        this.currentRoom = options.room() != null ? options.room() : Room.DEFAULT_ROOM;
        this.serverUri = options.serverUri() != null
                ? options.serverUri()
                : URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws");
        this.httpClient = httpClient != null ? httpClient : defaultHttpClient();
        this.connector = connector != null ? connector : this::defaultConnect;
        String noColorEnv = System.getenv("NO_COLOR");
        this.colorEnabled = !options.noColor() && (noColorEnv == null || noColorEnv.isEmpty());
        this.pendingUsername = options.username() != null ? options.username() : "";
        this.requestedLifetime = options.lifetime() != null ? options.lifetime() : "";
        this.createPrivate = options.privateRoom();
        this.createPassword = options.password() != null ? options.password() : "";
    }

    private static HttpClient defaultHttpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    private CompletableFuture<WebSocket> defaultConnect(URI uri) {
        String origin = ("wss".equalsIgnoreCase(uri.getScheme()) ? "https" : "http")
                + "://" + uri.getHost()
                + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
        return httpClient.newWebSocketBuilder()
                .header("Origin", origin)
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(uri, this);
    }

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        CliOptions options;
        try {
            options = parseArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(USAGE_TEXT);
            System.exit(1);
            return;
        }
        if (options.showHelp()) {
            System.out.println(USAGE_TEXT);
            System.out.println();
            System.out.println(HELP_TEXT);
            return;
        }

        ChatClient client = new ChatClient(options, defaultHttpClient(), null);
        client.printSystem("Connecting to " + options.serverUri() + " (room: #" + options.room() + ")");
        System.out.println(HELP_TEXT);
        System.out.println();

        client.connector.apply(options.serverUri()).join();
        client.inputLoop();
        client.closed.await();
    }

    static CliOptions parseArgs(String[] args) {
        List<String> positional = new ArrayList<>();
        String username = "";
        String lifetime = "";
        boolean privateRoom = false;
        String password = "";
        boolean noColor = false;
        boolean showHelp = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("-h".equals(arg) || "--help".equals(arg)) {
                showHelp = true;
            } else if ("--private".equals(arg)) {
                privateRoom = true;
            } else if ("--no-color".equals(arg)) {
                noColor = true;
            } else if (arg.startsWith("--user=") || "--user".equals(arg)) {
                String value = arg.startsWith("--user=") ? arg.substring("--user=".length()) : nextArgValue(args, ++i, "--user");
                if (!Username.isValid(value.trim())) {
                    throw new IllegalArgumentException("Invalid --user value. Use 1–20 letters, digits, or underscores.");
                }
                username = value.trim();
            } else if (arg.startsWith("--lifetime=") || "--lifetime".equals(arg)) {
                String value = arg.startsWith("--lifetime=") ? arg.substring("--lifetime=".length()) : nextArgValue(args, ++i, "--lifetime");
                if (!"1h".equals(value) && !"24h".equals(value) && !"last".equals(value)) {
                    throw new IllegalArgumentException("Invalid --lifetime value. Pick 1h, 24h, or last.");
                }
                lifetime = value;
            } else if (arg.startsWith("--password=") || "--password".equals(arg)) {
                String value = arg.startsWith("--password=") ? arg.substring("--password=".length()) : nextArgValue(args, ++i, "--password");
                if (value.length() < 8 || value.length() > 128) {
                    throw new IllegalArgumentException("Invalid --password value. Room passwords must be 8–128 characters.");
                }
                password = value;
            } else if (arg.startsWith("-")) {
                throw new IllegalArgumentException("Unknown option: " + arg);
            } else {
                positional.add(arg);
            }
        }
        String[] posArray = positional.toArray(String[]::new);
        return new CliOptions(parseUri(posArray), parseRoom(posArray), username, lifetime,
                privateRoom, password, noColor, showHelp);
    }

    private static String nextArgValue(String[] args, int index, String flag) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("Missing value for " + flag + ".");
        }
        return args[index];
    }

    static URI parseUri(String[] args) {
        if (args.length == 0) {
            return URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws");
        }
        if (args[0].startsWith("ws://") || args[0].startsWith("wss://")) {
            return URI.create(args[0]);
        }
        // If single argument is just a room name like "engineering"
        if (args.length == 1 && !args[0].contains(":") && !args[0].equalsIgnoreCase("localhost") && !args[0].contains(".")) {
            return URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws");
        }
        String host = args[0];
        int port = args.length > 1 && isNumeric(args[1]) ? Integer.parseInt(args[1]) : WebChatServer.DEFAULT_PORT;
        String scheme = port == 443 ? "wss" : "ws";
        return URI.create(scheme + "://" + host + ":" + port + "/ws");
    }

    static String parseRoom(String[] args) {
        if (args.length == 0) {
            return Room.DEFAULT_ROOM;
        }
        if (args[0].startsWith("ws://") || args[0].startsWith("wss://")) {
            URI uri = URI.create(args[0]);
            if (uri.getQuery() != null) {
                for (String param : uri.getQuery().split("&")) {
                    String[] pair = param.split("=", 2);
                    if ("room".equalsIgnoreCase(pair[0]) && pair.length > 1) {
                        String norm = Room.normalize(pair[1]);
                        if (norm != null) return norm;
                    }
                }
            }
            if (uri.getFragment() != null && !uri.getFragment().isBlank()) {
                String norm = Room.normalize(uri.getFragment());
                if (norm != null) return norm;
            }
            if (args.length > 1) {
                String norm = Room.normalize(args[1]);
                if (norm != null) return norm;
            }
            return Room.DEFAULT_ROOM;
        }
        if (args.length == 1 && !args[0].contains(":") && !args[0].equalsIgnoreCase("localhost") && !args[0].contains(".")) {
            String norm = Room.normalize(args[0]);
            return norm != null ? norm : Room.DEFAULT_ROOM;
        }
        if (args.length >= 3 && !args[2].isBlank()) {
            String norm = Room.normalize(args[2]);
            return norm != null ? norm : Room.DEFAULT_ROOM;
        }
        return Room.DEFAULT_ROOM;
    }

    private static boolean isNumeric(String s) {
        if (s == null || s.isBlank()) return false;
        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        synchronized (reconnectLock) {
            reconnecting = false;
            reconnectAttempts = 0;
        }
        allowReconnect = true;
        webSocket.request(1);
        if (!pendingUsername.isBlank()) {
            try {
                send(joinPayload(currentRoom, pendingUsername, privateAccess));
            } catch (Exception e) {
                printError("Could not join room: " + e.getMessage());
            }
            return;
        }
        System.out.println("Enter username:");
        System.out.flush();
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        fragments.append(data);
        if (last) {
            handle(fragments.toString());
            fragments.setLength(0);
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        handleDisconnect("Disconnected.");
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        handleDisconnect("Connection error: " + error.getMessage());
    }

    void handleDisconnect(String message) {
        if (userInitiatedClose || !allowReconnect || pendingUsername.isBlank() || (!joined && !reconnecting)) {
            printSystem(message);
            shutdownClient();
            return;
        }
        scheduleReconnect();
    }

    private void scheduleReconnect() {
        long delayMs;
        int attempt;
        synchronized (reconnectLock) {
            if (userInitiatedClose || !allowReconnect || reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
                printError("Could not reconnect to server. Exiting.");
                shutdownClient();
                return;
            }
            attempt = ++reconnectAttempts;
            reconnecting = true;
            delayMs = RECONNECT_DELAYS_MS[Math.min(attempt - 1, RECONNECT_DELAYS_MS.length - 1)];
        }
        printSystem("Connection lost. Reconnecting in " + (delayMs / 1000.0) + "s (attempt "
                + attempt + "/" + MAX_RECONNECT_ATTEMPTS + ")…");
        reconnectScheduler.schedule(this::attemptReconnect, delayMs, TimeUnit.MILLISECONDS);
    }

    void attemptReconnect() {
        if (userInitiatedClose || !allowReconnect) {
            return;
        }
        try {
            connector.apply(serverUri).whenComplete((ws, err) -> {
                if (err != null) {
                    scheduleReconnect();
                }
            });
        } catch (Exception e) {
            scheduleReconnect();
        }
    }

    private void shutdownClient() {
        reconnecting = false;
        reconnectScheduler.shutdownNow();
        closed.countDown();
    }

    void handle(String raw) {
        Map<String, Object> data;
        try {
            data = mapper.readValue(raw, MAP_TYPE);
        } catch (Exception e) {
            printError("Received invalid server message: " + errorDetail(e));
            return;
        }
        try {
            String type = String.valueOf(data.getOrDefault("type", ""));
            switch (type) {
                case "welcome" -> {
                    joined = true;
                    allowReconnect = true;
                    me = String.valueOf(data.get("username"));
                    currentRoom = String.valueOf(data.getOrDefault("room", currentRoom));
                    role = String.valueOf(data.getOrDefault("role", "member"));
                    privateRoom = Boolean.TRUE.equals(data.get("private"));
                    pendingUsername = me;
                    privateAccess = "";
                    createPrivate = false;
                    createPassword = "";
                    printSystem("Welcome, " + me + " to #" + currentRoom + " (" + role + "). Type /help for commands.");
                    recentMessages.clear();
                    idToShort.clear();
                    shortToId.clear();
                    nextShortId = 1;
                    seenMessageIds.clear();
                    if (data.get("expiresAt") != null) {
                        printSystem("This room ends at " + data.get("expiresAt") + ".");
                    } else if ("last".equals(String.valueOf(data.get("lifetime")))) {
                        printSystem("This room ends when the last person leaves.");
                    }
                    if (privateRoom) {
                        printSystem("This is a private room; new members need an invite or password.");
                    }
                    printUsers(data.get("users"), data.get("roles"), data.get("mutedUsers"));
                    if (data.get("history") instanceof List<?> history && !history.isEmpty()) {
                        printSystem("Recent messages in #" + currentRoom + ":");
                        List<String> unseenIds = new ArrayList<>();
                        for (Object item : history) {
                            if (item instanceof Map<?, ?> message) {
                                Map<String, Object> typedMessage = stringMap(message);
                                printMessage(typedMessage, "");
                                String unseenId = collectUnseenId(typedMessage);
                                if (unseenId != null) {
                                    unseenIds.add(unseenId);
                                }
                            }
                        }
                        sendSeenBatch(unseenIds);
                    }
                }
                case "users" -> printUsers(data.get("users"), data.get("roles"), data.get("mutedUsers"));
                case "system" -> printSystem(String.valueOf(data.get("text")));
                case "chat" -> {
                    printMessage(data, "");
                    noteSeen(data);
                }
                case "pm" -> {
                    printMessage(data, "");
                    noteSeen(data);
                }
                case "update" -> {
                    if (shouldPrintUpdate(data)) {
                        printMessage(data, colorize(ANSI_DIM, "* Updated "));
                    } else {
                        remember(data);
                    }
                    noteSeen(data);
                }
                case "seen" -> applySeen(data);
                case "ended" -> {
                    joined = false;
                    allowReconnect = false;
                    printSystem(String.valueOf(data.get("text")));
                }
                case "replaced" -> {
                    joined = false;
                    allowReconnect = false;
                    printError(String.valueOf(data.get("text")));
                }
                case "kicked" -> {
                    joined = false;
                    printError(String.valueOf(data.get("text")));
                    System.out.println("Enter username to rejoin:");
                }
                case "privacy" -> {
                    privateRoom = Boolean.TRUE.equals(data.get("private"));
                    printSystem(privateRoom
                            ? "This room is now private; invite or password required for new members."
                            : "This room is now public.");
                }
                case "invite-created" -> printSystem("Invite link (share it carefully): " + inviteUrl(data.get("invite")));
                case "invites" -> printInvites(data.get("invites"));
                case "invite-revoked" -> printSystem("Invite link revoked.");
                case "typing", "pong", "rooms", "room-seq" -> {
                }
                case "error" -> {
                    printError(String.valueOf(data.get("text")));
                    if (!joined) {
                        System.out.println(pendingUsername.isBlank()
                                ? "Enter username:"
                                : "Enter /access <invite token or password> to try again, or enter a username.");
                        System.out.flush();
                    }
                }
                default -> printError("Unknown server message type: " + type);
            }
        } catch (Exception e) {
            printError("Failed to process server message: " + errorDetail(e));
        }
    }

    private static String formatTime(Object iso) {
        if (iso == null) {
            return "";
        }
        try {
            String clock = DateTimeFormatter.ofPattern("h:mm a")
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.parse(String.valueOf(iso)));
            return "  (" + clock + ")";
        } catch (Exception e) {
            return "";
        }
    }

    private void printMessage(Map<String, Object> data, String prefix) {
        remember(data);
        String from = String.valueOf(data.getOrDefault("from", "unknown"));
        String fromRole = String.valueOf(data.getOrDefault("fromRole", "member"));
        String roleTag = ("owner".equals(fromRole) || "moderator".equals(fromRole))
                ? " (" + fromRole + ")"
                : "";
        String kind = String.valueOf(data.getOrDefault("messageType", data.getOrDefault("type", "")));
        String id = String.valueOf(data.getOrDefault("id", ""));
        String label;
        if ("pm".equals(kind)) {
            boolean fromMe = Username.same(from, me);
            String peer = fromMe ? String.valueOf(data.get("to")) : from;
            String rawLabel = fromMe
                    ? "[PM to " + peer + "] "
                    : "[PM from " + peer + roleTag + "] ";
            label = colorize(ANSI_WHISPER, rawLabel);
        } else {
            String styledRole = roleTag.isEmpty() ? "" : colorize(ANSI_DIM, roleTag);
            label = "[" + colorUsername(from) + styledRole + "] ";
        }
        String text = Boolean.TRUE.equals(data.get("deleted"))
                ? colorize(ANSI_DIM, "This message was deleted")
                : String.valueOf(data.getOrDefault("text", ""));
        int shortNum = shortIdFor(id);
        String messageId = shortNum > 0 ? colorize(ANSI_DIM, "[#" + shortNum + "] ") : "";
        String edited = Boolean.TRUE.equals(data.get("edited")) && !Boolean.TRUE.equals(data.get("deleted"))
                ? colorize(ANSI_DIM, " (edited)")
                : "";
        System.out.println(prefix + messageId + label + text + edited + colorize(ANSI_DIM, formatTime(data.get("time"))));

        if (data.get("reply") instanceof Map<?, ?> reply) {
            System.out.println(colorize(ANSI_DIM, "  Reply to ")
                    + colorUsername(String.valueOf(reply.get("from")))
                    + colorize(ANSI_DIM, ": " + reply.get("text")));
        }
        if (!Boolean.TRUE.equals(data.get("deleted"))) {
            printPreview(data.get("preview"));
            boolean hasReactions = printReactions(data.get("reactions"));
            if (!prefix.isEmpty() && !hasReactions) {
                System.out.println(colorize(ANSI_DIM, "  Reactions: none"));
            }
        }
        printSeen(data.get("seen"), from);
    }

    private void printPreview(Object rawPreview) {
        if (!(rawPreview instanceof Map<?, ?> preview)) {
            return;
        }
        String url = nonBlank(preview.get("url"));
        String site = nonBlank(preview.get("site"));
        String title = nonBlank(preview.get("title"));
        String description = nonBlank(preview.get("description"));
        if (title.isEmpty() && description.isEmpty() && site.isEmpty() && url.isEmpty()) {
            return;
        }
        String headline = !title.isEmpty() ? title : (!site.isEmpty() ? site : url);
        String suffix = (!title.isEmpty() && !site.isEmpty()) ? " (" + site + ")" : "";
        System.out.println(colorize(ANSI_DIM, "  Preview: " + headline + suffix));
        if (!description.isEmpty()) {
            System.out.println(colorize(ANSI_DIM, "    " + description));
        }
    }

    private static String nonBlank(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? "" : text;
    }

    private static String errorDetail(Exception e) {
        String message = e.getMessage();
        return (message != null && !message.isBlank()) ? message : e.getClass().getSimpleName();
    }

    private boolean printReactions(Object rawReactions) {
        if (!(rawReactions instanceof Map<?, ?> reactions) || reactions.isEmpty()) {
            return false;
        }
        StringBuilder summary = new StringBuilder("  Reactions: ");
        boolean first = true;
        for (Map.Entry<?, ?> entry : reactions.entrySet()) {
            if (!(entry.getValue() instanceof List<?> people) || people.isEmpty()) {
                continue;
            }
            if (!first) {
                summary.append(", ");
            }
            first = false;
            summary.append(entry.getKey()).append(" (").append(String.join(", ",
                    people.stream().map(String::valueOf).toList())).append(")");
        }
        if (!first) {
            System.out.println(summary);
        }
        return !first;
    }

    private void printSeen(Object rawSeen, String author) {
        if (rawSeen instanceof List<?> seen) {
            List<String> readers = seen.stream().map(String::valueOf)
                    .filter(name -> !Username.same(name, author)).toList();
            if (!readers.isEmpty()) {
                System.out.println(colorize(ANSI_DIM, "  Seen by " + String.join(", ", readers)));
            }
        }
    }

    void remember(Map<String, Object> message) {
        Object rawId = message.get("id");
        if (!(rawId instanceof String id) || id.isBlank()) {
            return;
        }
        shortIdFor(id);
        Map<String, Object> snapshot = new LinkedHashMap<>(message);
        if (snapshot.containsKey("messageType")) {
            snapshot.put("type", snapshot.get("messageType"));
        }
        recentMessages.put(id, snapshot);
        while (recentMessages.size() > MessageGuard.HISTORY_LIMIT) {
            String oldest = recentMessages.keySet().iterator().next();
            recentMessages.remove(oldest);
            Integer oldShort = idToShort.remove(oldest);
            if (oldShort != null) {
                shortToId.remove(oldShort);
            }
        }
    }

    int shortIdFor(String id) {
        if (id == null || id.isBlank()) {
            return -1;
        }
        Integer existing = idToShort.get(id);
        if (existing != null) {
            return existing;
        }
        int assigned = nextShortId++;
        idToShort.put(id, assigned);
        shortToId.put(assigned, id);
        return assigned;
    }

    String resolveMessageId(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        String numeric = trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
        if (!numeric.isEmpty() && isNumeric(numeric)) {
            try {
                String resolved = shortToId.get(Integer.parseInt(numeric));
                if (resolved != null) {
                    return resolved;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return trimmed;
    }

    private String collectUnseenId(Map<String, Object> message) {
        Object rawId = message.get("id");
        if (!(rawId instanceof String id) || id.isBlank()
                || Boolean.TRUE.equals(message.get("deleted"))
                || Username.same(String.valueOf(message.get("from")), me)
                || seenByMe(message.get("seen"))) {
            return null;
        }
        if (!seenMessageIds.add(id)) {
            return null;
        }
        while (seenMessageIds.size() > MessageGuard.HISTORY_LIMIT) {
            seenMessageIds.remove(seenMessageIds.iterator().next());
        }
        return id;
    }

    private void sendSeenBatch(List<String> ids) throws Exception {
        for (int i = 0; i < ids.size(); i += 30) {
            List<String> chunk = ids.subList(i, Math.min(i + 30, ids.size()));
            send(Map.of("type", "seen", "ids", List.copyOf(chunk)));
        }
    }

    private void noteSeen(Map<String, Object> message) throws Exception {
        String id = collectUnseenId(message);
        if (id != null) {
            send(Map.of("type", "seen", "ids", List.of(id)));
        }
    }

    private boolean shouldPrintUpdate(Map<String, Object> data) {
        Object rawId = data.get("id");
        if (!(rawId instanceof String id) || id.isBlank()) {
            return true;
        }
        Map<String, Object> previous = recentMessages.get(id);
        if (previous == null) {
            return true;
        }
        return !Objects.equals(previous.get("text"), data.get("text"))
                || !Objects.equals(Boolean.TRUE.equals(previous.get("deleted")), Boolean.TRUE.equals(data.get("deleted")))
                || !Objects.equals(Boolean.TRUE.equals(previous.get("edited")), Boolean.TRUE.equals(data.get("edited")))
                || !Objects.equals(previous.get("reactions"), data.get("reactions"))
                || !Objects.equals(previous.get("preview"), data.get("preview"));
    }

    private void applySeen(Map<String, Object> data) {
        String user = data.get("user") == null ? "" : String.valueOf(data.get("user"));
        if (user.isBlank() || !(data.get("ids") instanceof List<?> ids)) {
            return;
        }
        for (Object rawId : ids) {
            if (!(rawId instanceof String id)) {
                continue;
            }
            Map<String, Object> message = recentMessages.get(id);
            if (message == null || Username.same(String.valueOf(message.get("from")), user)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<String> seen = message.get("seen") instanceof List<?> existing
                    ? new ArrayList<>(existing.stream().map(String::valueOf).toList())
                    : new ArrayList<>();
            if (seen.stream().noneMatch(name -> Username.same(name, user))) {
                seen.add(user);
                message.put("seen", seen);
            }
        }
    }

    private boolean seenByMe(Object rawSeen) {
        return rawSeen instanceof List<?> seen
                && seen.stream().anyMatch(name -> Username.same(String.valueOf(name), me));
    }

    private static Map<String, Object> stringMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private void printUsers(Object users, Object rawRoles, Object rawMuted) {
        if (users instanceof List<?> list) {
            Map<String, String> roles = new LinkedHashMap<>();
            if (rawRoles instanceof Map<?, ?> roleMap) {
                roleMap.forEach((name, userRole) -> roles.put(String.valueOf(name), String.valueOf(userRole)));
            }
            roles.entrySet().stream()
                    .filter(entry -> Username.same(entry.getKey(), me))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .ifPresent(value -> role = value);
            Set<String> muted = rawMuted instanceof List<?> mutedList
                    ? mutedList.stream().map(String::valueOf).collect(java.util.stream.Collectors.toSet())
                    : Set.of();
            String names = String.join(", ", list.stream().map(value -> {
                String name = String.valueOf(value);
                String userRole = roles.entrySet().stream()
                        .filter(entry -> Username.same(entry.getKey(), name))
                        .map(Map.Entry::getValue)
                        .findFirst().orElse("member");
                String status = "owner".equals(userRole) || "moderator".equals(userRole)
                        ? " (" + userRole + ")"
                        : "";
                if (muted.stream().anyMatch(user -> Username.same(user, name))) {
                    status += " (muted)";
                }
                return colorUsername(name) + colorize(ANSI_DIM, status);
            }).toList());
            System.out.println(colorize(ANSI_SYSTEM, "Online in #" + currentRoom + ": ") + (names.isEmpty() ? "(none)" : names));
        }
    }

    private void inputLoop() throws Exception {
        BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String line;
        while ((line = stdin.readLine()) != null) {
            if (reconnecting) {
                if ("/quit".equalsIgnoreCase(line.trim())) {
                    userInitiatedClose = true;
                    break;
                }
                printSystem("Reconnecting… please wait.");
                continue;
            }
            WebSocket ws = webSocket;
            if (ws == null || ws.isOutputClosed()) {
                if (reconnecting) {
                    continue;
                }
                break;
            }
            if (!joined) {
                if ("/rooms".equalsIgnoreCase(line.trim())) {
                    listActiveRooms();
                    continue;
                }
                if (line.startsWith("/access ")) {
                    String credential = line.substring("/access ".length()).trim();
                    if (credential.isEmpty() || pendingUsername.isBlank()) {
                        System.out.println("Usage: /access <invite token or password>");
                        continue;
                    }
                    privateAccess = credential;
                    send(joinPayload(currentRoom, pendingUsername, privateAccess));
                    continue;
                }
                String username = line.trim();
                if (!Username.isValid(username)) {
                    System.out.println("Use 1–20 letters, digits, or underscores.");
                    System.out.println(pendingUsername.isBlank()
                            ? "Enter username:"
                            : "Enter /access <invite token or password> to try again, or enter a username.");
                    continue;
                }
                pendingUsername = username;
                send(joinPayload(currentRoom, pendingUsername, privateAccess));
                continue;
            }
            if (line.isEmpty()) {
                continue;
            }
            if (handleCommand(line)) {
                userInitiatedClose = true;
                send(Map.of("type", "leave"));
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "quit");
                break;
            }
        }
        userInitiatedClose = true;
        shutdownClient();
    }

    /** @return true if the client should disconnect */
    boolean handleCommand(String line) throws Exception {
        if (!line.startsWith("/")) {
            if (line.length() > MessageGuard.MAX_TEXT) {
                System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                return false;
            }
            send(Map.of("type", "chat", "text", line));
            return false;
        }
        String[] parts = line.split("\\s+", 3);
        switch (parts[0].toLowerCase()) {
            case "/quit" -> {
                return true;
            }
            case "/help" -> System.out.println(HELP_TEXT);
            case "/room" -> printSystem("Current room: #" + currentRoom);
            case "/rooms" -> listActiveRooms();
            case "/users" -> send(Map.of("type", "users"));
            case "/join", "/switch" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /join <room>");
                } else {
                    String target = Room.normalize(parts[1]);
                    if (target == null) {
                        System.out.println("Invalid room name. Use 1–30 letters, digits, dashes, or underscores.");
                    } else {
                        currentRoom = target;
                        privateAccess = parts.length > 2 ? parts[2] : "";
                        send(joinPayload(currentRoom, me, privateAccess));
                        System.out.println("Switching to #" + currentRoom + "…");
                    }
                }
            }
            case "/access" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /access <invite token or password>");
                } else {
                    privateAccess = line.substring(line.indexOf(' ') + 1).trim();
                    send(joinPayload(currentRoom, me, privateAccess));
                }
            }
            case "/private" -> {
                String password = parts.length > 1 ? line.substring(line.indexOf(' ') + 1).trim() : "";
                if (!password.isEmpty() && (password.length() < 8 || password.length() > 128)) {
                    System.out.println("Room passwords must be 8–128 characters.");
                } else {
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("type", "privacy");
                    payload.put("private", true);
                    payload.put("password", password);
                    send(payload);
                }
            }
            case "/public" -> send(Map.of("type", "privacy", "private", false));
            case "/invite" -> send(Map.of("type", "create-invite"));
            case "/invites" -> send(Map.of("type", "list-invites"));
            case "/revokeinvite" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /revokeinvite <token>");
                } else {
                    send(Map.of("type", "revoke-invite", "invite", parts[1]));
                }
            }
            case "/endroom" -> send(Map.of("type", "end-room"));
            case "/msg" -> {
                if (parts.length < 3 || parts[2].isBlank()) {
                    System.out.println("Usage: /msg <user> <text>");
                } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                    System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                } else {
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("type", "pm");
                    payload.put("to", parts[1]);
                    payload.put("text", parts[2]);
                    send(payload);
                }
            }
            case "/reply" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /reply <#num|id> <text>");
                } else {
                    String targetId = resolveMessageId(parts[1]);
                    Map<String, Object> original = recentMessages.get(targetId);
                    if (original == null) {
                        System.out.println("Message not found. Use the #num or ID shown with a recent message.");
                    } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                        System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                    } else if ("pm".equals(original.get("type"))) {
                        String from = String.valueOf(original.get("from"));
                        String recipient = Username.same(from, me)
                                ? String.valueOf(original.get("to"))
                                : from;
                        send(Map.of("type", "pm", "to", recipient, "text", parts[2], "replyTo", targetId));
                    } else {
                        send(Map.of("type", "chat", "text", parts[2], "replyTo", targetId));
                    }
                }
            }
            case "/edit" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /edit <#num|id> <text>");
                } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                    System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                } else {
                    send(Map.of("type", "edit", "id", resolveMessageId(parts[1]), "text", parts[2]));
                }
            }
            case "/delete" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /delete <#num|id>");
                } else {
                    send(Map.of("type", "delete", "id", resolveMessageId(parts[1])));
                }
            }
            case "/react" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /react <#num|id> <emoji>");
                } else {
                    send(Map.of("type", "react", "id", resolveMessageId(parts[1]), "emoji", parts[2]));
                }
            }
            case "/kick", "/mute", "/unmute", "/promote", "/demote", "/transfer" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: " + parts[0] + " <user>");
                } else {
                    String type = parts[0].substring(1).toLowerCase();
                    send(Map.of("type", type, "to", parts[1]));
                }
            }
            default -> System.out.println("Unknown command. Type /help.");
        }
        return false;
    }

    void setWebSocketForTest(WebSocket webSocket) {
        this.webSocket = webSocket;
    }

    boolean isJoined() {
        return joined;
    }

    String currentRoom() {
        return currentRoom;
    }

    String role() {
        return role;
    }

    private void send(Map<String, Object> payload) throws Exception {
        webSocket.sendText(mapper.writeValueAsString(payload), true);
    }

    Map<String, Object> joinPayload(String room, String username, String credential) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "join");
        payload.put("room", room);
        payload.put("username", username);
        payload.put("token", deviceToken());
        if (requestedLifetime != null && !requestedLifetime.isBlank()) {
            payload.put("lifetime", requestedLifetime);
        }
        if (createPrivate) {
            payload.put("privateRoom", true);
        }
        if (createPassword != null && !createPassword.isEmpty()) {
            payload.put("password", createPassword);
        }
        if (credential != null && !credential.isBlank()) {
            payload.put("access", credential);
        }
        return payload;
    }

    void listActiveRooms() {
        try {
            URI roomsUri = httpBaseUri().resolve("/rooms");
            HttpRequest request = HttpRequest.newBuilder(roomsUri)
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                printError("Could not fetch rooms (HTTP " + response.statusCode() + ").");
                return;
            }
            List<Map<String, Object>> rooms = mapper.readValue(response.body(), LIST_OF_MAPS);
            if (rooms.isEmpty()) {
                printSystem("No active public rooms.");
                return;
            }
            printSystem("Active public rooms:");
            for (Map<String, Object> entry : rooms) {
                String name = String.valueOf(entry.get("room"));
                Object users = entry.getOrDefault("users", 0);
                String lifetime = formatRoomLifetime(entry);
                System.out.println("  " + colorize(ANSI_SYSTEM, "#" + name) + " — " + users + " online" + lifetime);
            }
        } catch (Exception e) {
            printError("Could not fetch rooms: " + e.getMessage());
        }
    }

    URI httpBaseUri() {
        String scheme = "wss".equalsIgnoreCase(serverUri.getScheme()) ? "https" : "http";
        String authority = serverUri.getHost() + (serverUri.getPort() < 0 ? "" : ":" + serverUri.getPort());
        return URI.create(scheme + "://" + authority);
    }

    private static String formatRoomLifetime(Map<String, Object> entry) {
        Object expiresAt = entry.get("expiresAt");
        if (expiresAt != null) {
            try {
                long seconds = Math.max(0L, Duration.between(Instant.now(), Instant.parse(String.valueOf(expiresAt))).getSeconds());
                long hours = seconds / 3600;
                long minutes = (seconds % 3600) / 60;
                return hours > 0 ? " (ends in " + hours + "h " + minutes + "m)" : " (ends in " + minutes + "m)";
            } catch (Exception ignored) {
            }
        }
        if ("last".equals(entry.get("lifetime"))) {
            return " (ends when last person leaves)";
        }
        return "";
    }

    private String colorize(String code, String text) {
        if (!colorEnabled || text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        return code + text + ANSI_RESET;
    }

    private String colorUsername(String name) {
        if (!colorEnabled || name == null || name.isEmpty()) {
            return name == null ? "" : name;
        }
        String key = name.toLowerCase(Locale.ROOT);
        int hash = 0x811c9dc5;
        for (int i = 0; i < key.length(); i++) {
            hash ^= key.charAt(i);
            hash *= 0x01000193;
        }
        String code = USER_COLORS[Integer.remainderUnsigned(hash, USER_COLORS.length)];
        return code + name + ANSI_RESET;
    }

    private void printSystem(String text) {
        System.out.println(colorize(ANSI_SYSTEM, "* " + text));
    }

    private void printError(String text) {
        System.out.println(colorize(ANSI_ERROR, text));
    }

    boolean isReconnecting() {
        return reconnecting;
    }

    private String inviteUrl(Object rawInvite) {
        String scheme = "wss".equalsIgnoreCase(serverUri.getScheme()) ? "https" : "http";
        String authority = serverUri.getHost() + (serverUri.getPort() < 0 ? "" : ":" + serverUri.getPort());
        return scheme + "://" + authority + "/?invite=" + rawInvite + "#" + currentRoom;
    }

    private void printInvites(Object rawInvites) {
        if (!(rawInvites instanceof List<?> invites) || invites.isEmpty()) {
            System.out.println("No active invite links.");
            return;
        }
        for (Object invite : invites) {
            System.out.println(inviteUrl(invite));
        }
    }

    private static String deviceToken() {
        try {
            Path path = Path.of(System.getProperty("user.home"), ".wisp-device-token");
            if (Files.isRegularFile(path)) {
                String stored = Files.readString(path, StandardCharsets.UTF_8).trim();
                if (Username.isValidToken(stored)) {
                    return stored;
                }
            }
            String token = UUID.randomUUID().toString();
            Files.writeString(path, token, StandardCharsets.UTF_8);
            return token;
        } catch (Exception e) {
            return UUID.randomUUID().toString();
        }
    }
}
