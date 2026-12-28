package com.tcpchat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class ChatClient implements WebSocket.Listener {
    private static final TypeReference<List<Protocol.RoomSummary>> ROOM_SUMMARIES_TYPE = new TypeReference<>() {};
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
    static final int MAX_INCOMING_MESSAGE_CHARS = 2 * 1024 * 1024;
    private static final long[] RECONNECT_DELAYS_MS = { 500L, 1000L, 2000L, 4000L, 8000L };
    static final String PASSWORD_ENV_VAR = "WISP_PASSWORD";
    private static final String PASSWORD_LENGTH_ERROR = "Room passwords must be 8–128 characters.";
    private static final String USAGE_TEXT = """
            Usage: ChatClient [options] [room | host [port [room]] | ws://...]
            Options:
              --user <name>           join automatically as <name>
              --lifetime <1h|24h|last> room lifetime when creating a room (default: last)
              --private               mark a newly created room as private
              --e2ee                  enable client-side AES-256-GCM E2EE for a new private room
              --e2ee-key <key|pass>   set E2EE room key (base64url) or derive via PBKDF2 from passphrase
              --password <password>   room password (8–128 chars; exposed in process list, prefer env/prompt/stdin)
              --password-prompt       prompt interactively for the room password
              --password-stdin        read the room password (one line) from stdin
              --no-color              disable ANSI terminal colors
              -h, --help              show this usage help
            Environment:
              WISP_PASSWORD           room password fallback when no CLI password flag is set""";
    private static final String HELP_TEXT = """
            Commands:
              <message>            broadcast to everyone in room (or whisper target)
              /msg <user> <text>   private message
              /whisper <user|off>  toggle sticky whisper mode to a user
              /reply <id> <text>   reply to a message (use #num or ID)
              /edit <id> <text>    edit one of your messages
              /delete <id>         delete your message or one you moderate
              /react <id> <emoji>  toggle a reaction
              /poll "Q?" "A" "B"   create a live poll (2–6 options)
              /vote <id> <option>  vote or change vote on a poll
              /attach <path> [msg] attach an image or file (up to 2 MB)
              /snippet <path|text> share a code/log snippet (up to 256 KB)
              /view <id>           view an uploaded snippet in terminal
              /download <id> [out] download an attached file or image
              /kick <user>         remove a user from the room
              /ban <user>          ban a user's account, device, and IP
              /unban <user>        unban a user (owner/mod)
              /bans                list banned users (owner/mod)
              /mute <user>         mute a user until unmuted or room end
              /unmute <user>       remove a user's mute
              /slow <sec|off>      set or check slow mode cooldown (owner/mod)
              /lock                lock room for regular members (owner/mod)
              /unlock              unlock room for everyone (owner/mod)
              /promote <user>      make a user a moderator (owner only)
              /demote <user>       remove a moderator role (owner only)
              /transfer <user>     transfer room ownership (owner only)
              /private [password]  make this room invite-only (owner only)
              /public              allow anyone to join (owner only)
              /e2ee [on|off|key [k]|pass <p>|status]  manage client-side E2EE (private rooms)
              /topic [text|clear]  view, set, or clear room topic (owner/mod)
              /pin <#num|id>       pin a public message (owner/mod)
              /unpin <#num|id>     unpin a pinned message (owner/mod)
              /pins                list pinned messages in room
              /invite               create a private-room invite link (owner only)
              /invites              list active invite links (owner only)
              /revokeinvite <token> revoke a private-room invite link (owner only)
              /endroom             end and wipe this room now (owner only)
              /join <room>         switch or create room
              /rooms               list active public rooms
              /access <credential> join a private room with an invite token or password
              /room                show current room
              /users               list online users in room
              /search <query>      search recent messages locally
              /filter <mode>       filter messages (all|whispers|mentions|links)
              /export [md|json] [path]  export recent transcript to a file
              /leave [room]        leave the specified room (or all rooms)
              /help                show this help
              /quit                disconnect""";

    private static final long TYPING_PRINT_COOLDOWN_MS = 5_000L;
    private static final Pattern HTTP_URL = Pattern.compile("https?://[^\\s<]+", Pattern.CASE_INSENSITIVE);
    private final ObjectMapper mapper = new ObjectMapper();
    private final StringBuilder fragments = new StringBuilder();
    private final Object fragmentsLock = new Object();
    private boolean discardingOversizedMessage;
    private final CountDownLatch closed = new CountDownLatch(1);
    private final Map<String, Protocol.MessagePayload> recentMessages = new LinkedHashMap<>();
    private final Map<String, Protocol.MessagePayload> rawRecentMessages = new LinkedHashMap<>();
    private final List<Protocol.MessagePayload> pinnedMessages = new ArrayList<>();
    private final List<Protocol.MessagePayload> rawPinnedMessages = new ArrayList<>();
    private final ConcurrentHashMap<String, byte[]> roomKeys = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> roomE2eeEnabled = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> pendingRoomPasswords = new ConcurrentHashMap<>();
    private final Map<String, Integer> idToShort = new LinkedHashMap<>();
    private final Map<Integer, String> shortToId = new LinkedHashMap<>();
    private int nextShortId = 1;
    private final Set<String> seenMessageIds = new LinkedHashSet<>();
    private final Set<String> joinedRooms = Collections.synchronizedSet(new LinkedHashSet<>());
    private final ConcurrentHashMap<String, Long> lastTypingPrinted = new ConcurrentHashMap<>();
    private final Object whisperLock = new Object();
    private final URI serverUri;
    private final HttpClient httpClient;
    private final ScheduledExecutorService reconnectScheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "wisp-reconnect");
        thread.setDaemon(true);
        return thread;
    });
    private final Object reconnectLock = new Object();
    private final Object sendLock = new Object();
    private final ArrayDeque<String> sendQueue = new ArrayDeque<>();
    private boolean sendInFlight;
    private boolean sendDraining;
    private boolean sendRerunNeeded;
    private final Function<URI, CompletableFuture<WebSocket>> connector;
    private final LongSupplier clock;
    private final boolean colorEnabled;
    private volatile WebSocket webSocket;
    private volatile boolean joined;
    private volatile String me = "";
    private volatile String role = "member";
    private volatile String currentRoom;
    private volatile String currentTopic = "";
    private volatile int currentSlowModeSeconds;
    private volatile boolean currentLocked;
    private volatile List<String> onlineUsers = List.of();
    private volatile String whisperTo;
    private volatile boolean whisperRecipientOffline;
    private final AtomicReference<String> pendingSwitchRoom = new AtomicReference<>();
    private volatile String pendingUsername = "";
    private volatile String privateAccess = "";
    private volatile String requestedLifetime = "";
    private volatile boolean createPrivate;
    private volatile boolean createE2ee;
    private volatile String createPassword = "";
    private volatile String cachedDeviceToken;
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
            boolean e2ee,
            String e2eeKey,
            boolean noColor,
            boolean showHelp) {
        CliOptions(URI serverUri, String room, String username, String lifetime,
                   boolean privateRoom, String password, boolean noColor, boolean showHelp) {
            this(serverUri, room, username, lifetime, privateRoom, password, false, "", noColor, showHelp);
        }
    }

    public ChatClient(String initialRoom) {
        this(initialRoom, URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws"));
    }

    public ChatClient(String initialRoom, URI serverUri) {
        this(new CliOptions(serverUri, initialRoom != null ? initialRoom : Room.DEFAULT_ROOM,
                        "", "", false, "", false, "", false, false),
                defaultHttpClient(), null);
    }

    ChatClient(CliOptions options, HttpClient httpClient, Function<URI, CompletableFuture<WebSocket>> connector) {
        this(options, httpClient, connector, System::getenv);
    }

    ChatClient(
            CliOptions options,
            HttpClient httpClient,
            Function<URI, CompletableFuture<WebSocket>> connector,
            Function<String, String> envLookup) {
        this(options, httpClient, connector, envLookup, System::currentTimeMillis);
    }

    ChatClient(
            CliOptions options,
            HttpClient httpClient,
            Function<URI, CompletableFuture<WebSocket>> connector,
            Function<String, String> envLookup,
            LongSupplier clock) {
        this.currentRoom = options.room() != null ? options.room() : Room.DEFAULT_ROOM;
        this.serverUri = options.serverUri() != null
                ? options.serverUri()
                : URI.create("ws://localhost:" + WebChatServer.DEFAULT_PORT + "/ws");
        this.httpClient = httpClient != null ? httpClient : defaultHttpClient();
        this.connector = connector != null ? connector : this::defaultConnect;
        this.clock = clock != null ? clock : System::currentTimeMillis;
        String noColorEnv = envLookup != null ? envLookup.apply("NO_COLOR") : null;
        this.colorEnabled = !options.noColor() && (noColorEnv == null || noColorEnv.isEmpty());
        this.pendingUsername = options.username() != null ? options.username() : "";
        this.requestedLifetime = options.lifetime() != null ? options.lifetime() : "";
        this.createPrivate = options.privateRoom();
        this.createE2ee = options.e2ee();
        this.createPassword = options.password() != null ? options.password() : "";
        String initialKey = options.e2eeKey() != null ? options.e2eeKey().trim() : "";
        if (!initialKey.isEmpty()) {
            roomKeys.put(this.currentRoom, parseOrDeriveKey(this.currentRoom, initialKey));
            roomE2eeEnabled.put(this.currentRoom, Boolean.TRUE);
        } else if (this.createE2ee && !this.createPassword.isEmpty()) {
            roomKeys.put(this.currentRoom, E2ee.deriveKeyFromPassword(this.currentRoom, this.createPassword));
            roomE2eeEnabled.put(this.currentRoom, Boolean.TRUE);
        } else if (this.createE2ee && this.createPrivate) {
            roomKeys.put(this.currentRoom, E2ee.generateKey());
            roomE2eeEnabled.put(this.currentRoom, Boolean.TRUE);
        }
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
        return parseArgs(args, System::getenv, () -> promptConsolePassword(System.in), System.in);
    }

    static CliOptions parseArgs(
            String[] args,
            Function<String, String> envLookup,
            Supplier<String> passwordPrompter,
            InputStream stdin) {
        List<String> positional = new ArrayList<>();
        String username = "";
        String lifetime = "";
        boolean privateRoom = false;
        boolean e2ee = false;
        String e2eeKey = "";
        String password = "";
        String passwordSource = null;
        boolean noColor = false;
        boolean showHelp = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("-h".equals(arg) || "--help".equals(arg)) {
                showHelp = true;
            } else if ("--private".equals(arg)) {
                privateRoom = true;
            } else if ("--e2ee".equals(arg)) {
                e2ee = true;
            } else if (arg.startsWith("--e2ee-key=") || "--e2ee-key".equals(arg)) {
                e2eeKey = (arg.startsWith("--e2ee-key=")
                        ? arg.substring("--e2ee-key=".length())
                        : nextArgValue(args, ++i, "--e2ee-key")).trim();
                if (e2eeKey.isEmpty()) {
                    throw new IllegalArgumentException("Invalid --e2ee-key value.");
                }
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
                passwordSource = selectPasswordSource(passwordSource, "--password");
                String value = arg.startsWith("--password=") ? arg.substring("--password=".length()) : nextArgValue(args, ++i, "--password");
                password = validatePassword("--password", value);
            } else if ("--password-prompt".equals(arg)) {
                passwordSource = selectPasswordSource(passwordSource, "--password-prompt");
            } else if ("--password-stdin".equals(arg)) {
                passwordSource = selectPasswordSource(passwordSource, "--password-stdin");
            } else if (arg.startsWith("-")) {
                throw new IllegalArgumentException("Unknown option: " + arg);
            } else {
                positional.add(arg);
            }
        }
        if (!showHelp) {
            if ("--password-prompt".equals(passwordSource)) {
                String prompted = passwordPrompter != null ? passwordPrompter.get() : null;
                if (prompted == null) {
                    throw new IllegalArgumentException("Password prompt aborted.");
                }
                password = validatePassword("--password-prompt", prompted);
            } else if ("--password-stdin".equals(passwordSource)) {
                String line = readPasswordLine(stdin);
                if (line == null) {
                    throw new IllegalArgumentException("Missing password on stdin for --password-stdin.");
                }
                password = validatePassword("--password-stdin", line);
            } else if (passwordSource == null && envLookup != null) {
                String envPassword = envLookup.apply(PASSWORD_ENV_VAR);
                if (envPassword != null && !envPassword.isEmpty()) {
                    password = validatePassword(PASSWORD_ENV_VAR, envPassword);
                }
            }
        }
        String[] posArray = positional.toArray(String[]::new);
        String parsedRoom = parseRoom(posArray);
        if (e2eeKey.isEmpty()) {
            e2eeKey = parseFragmentKey(posArray);
        }
        return new CliOptions(parseUri(posArray), parsedRoom, username, lifetime,
                privateRoom, password, e2ee, e2eeKey, noColor, showHelp);
    }

    private static String selectPasswordSource(String existingSource, String nextSource) {
        if (existingSource != null) {
            throw new IllegalArgumentException("Specify only one of --password, --password-prompt, or --password-stdin.");
        }
        return nextSource;
    }

    private static String validatePassword(String source, String value) {
        if (value == null || value.length() < 8 || value.length() > 128) {
            throw new IllegalArgumentException("Invalid " + source + " value. " + PASSWORD_LENGTH_ERROR);
        }
        return value;
    }

    private static String promptConsolePassword(InputStream fallbackIn) {
        Console console = System.console();
        if (console != null) {
            char[] chars = console.readPassword("Room password: ");
            if (chars == null) {
                return null;
            }
            try {
                return new String(chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
        }
        System.err.print("Room password: ");
        System.err.flush();
        return readPasswordLine(fallbackIn);
    }

    private static String readPasswordLine(InputStream in) {
        if (in == null) {
            return null;
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            int b;
            boolean sawByte = false;
            while ((b = in.read()) != -1) {
                sawByte = true;
                if (b == '\n') {
                    break;
                }
                if (b != '\r') {
                    buffer.write(b);
                }
                if (buffer.size() > 1024) {
                    throw new IllegalArgumentException("Invalid --password-stdin value. " + PASSWORD_LENGTH_ERROR);
                }
            }
            if (!sawByte) {
                return null;
            }
            return buffer.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to read password from stdin: " + e.getMessage(), e);
        }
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
                E2ee.FragmentParts parts = E2ee.parseFragment(uri.getFragment());
                if (parts.room() != null) return parts.room();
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

    private static String parseFragmentKey(String[] args) {
        if (args.length > 0 && (args[0].startsWith("ws://") || args[0].startsWith("wss://"))) {
            URI uri = URI.create(args[0]);
            if (uri.getFragment() != null && !uri.getFragment().isBlank()) {
                E2ee.FragmentParts parts = E2ee.parseFragment(uri.getFragment());
                if (parts.key() != null && !parts.key().isBlank()) {
                    return parts.key();
                }
            }
        }
        return "";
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
        pendingSwitchRoom.set(null);
        resetSendQueue(webSocket);
        synchronized (fragmentsLock) {
            fragments.setLength(0);
            discardingOversizedMessage = false;
        }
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
        String completed = null;
        boolean oversized = false;
        synchronized (fragmentsLock) {
            if (this.webSocket != null && webSocket != this.webSocket) {
                return null;
            }
            if (discardingOversizedMessage) {
                if (last) {
                    discardingOversizedMessage = false;
                }
            } else if (data != null && data.length() > MAX_INCOMING_MESSAGE_CHARS - fragments.length()) {
                fragments.setLength(0);
                discardingOversizedMessage = !last;
                oversized = true;
            } else {
                if (data != null) {
                    fragments.append(data);
                }
                if (last) {
                    completed = fragments.toString();
                    fragments.setLength(0);
                }
            }
        }
        if (oversized) {
            printError("Received oversized server message.");
        } else if (completed != null) {
            handle(completed);
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        synchronized (fragmentsLock) {
            if (this.webSocket != null && webSocket != this.webSocket) {
                return null;
            }
            fragments.setLength(0);
            discardingOversizedMessage = false;
        }
        clearSendQueueIfCurrent(webSocket);
        handleDisconnect("Disconnected.");
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        synchronized (fragmentsLock) {
            if (this.webSocket != null && webSocket != this.webSocket) {
                return;
            }
            fragments.setLength(0);
            discardingOversizedMessage = false;
        }
        clearSendQueueIfCurrent(webSocket);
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
        JsonNode root;
        try {
            root = mapper.readTree(raw);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("Expected JSON object");
            }
        } catch (Exception e) {
            printError("Received invalid server message: " + errorDetail(e));
            return;
        }
        try {
            String type = root.path("type").asText("");
            switch (type) {
                case "welcome" -> {
                    Protocol.WelcomePayload welcome = mapper.treeToValue(root, Protocol.WelcomePayload.class);
                    joined = true;
                    allowReconnect = true;
                    me = welcome.username() != null ? welcome.username() : "";
                    currentRoom = welcome.room() != null && !welcome.room().isBlank() ? welcome.room() : currentRoom;
                    joinedRooms.add(currentRoom);
                    // An earlier welcome can arrive after the user requested another switch.
                    pendingSwitchRoom.updateAndGet(target -> currentRoom.equals(target) ? null : target);
                    role = welcome.role() != null && !welcome.role().isBlank() ? welcome.role() : "member";
                    privateRoom = welcome.isPrivate();
                    boolean e2eeActive = welcome.e2ee();
                    roomE2eeEnabled.put(currentRoom, e2eeActive);
                    String joinPassword = pendingRoomPasswords.remove(currentRoom);
                    if (e2eeActive && !roomKeys.containsKey(currentRoom)) {
                        if (joinPassword != null && !joinPassword.isEmpty() && welcome.hasPassword()) {
                            roomKeys.put(currentRoom, E2ee.deriveKeyFromPassword(currentRoom, joinPassword));
                        }
                    }
                    String createdPassword = createPassword;
                    pendingUsername = me;
                    privateAccess = "";
                    createPrivate = false;
                    createE2ee = false;
                    createPassword = "";
                    printSystem("Welcome, " + me + " to #" + currentRoom + " (" + role + "). Type /help for commands.");
                    clearSessionTransientState();
                    currentTopic = welcome.topic() != null ? welcome.topic() : "";
                    currentSlowModeSeconds = Math.max(0, welcome.slowModeSeconds());
                    currentLocked = welcome.locked();
                    synchronized (recentMessages) {
                        recentMessages.clear();
                        rawRecentMessages.clear();
                        pinnedMessages.clear();
                        rawPinnedMessages.clear();
                        if (welcome.pins() != null) {
                            for (Protocol.MessagePayload pin : welcome.pins()) {
                                Protocol.MessagePayload normPin = pin.normalized();
                                rawPinnedMessages.add(normPin);
                                pinnedMessages.add(decryptIncoming(normPin));
                            }
                        }
                        idToShort.clear();
                        shortToId.clear();
                        nextShortId = 1;
                    }
                    seenMessageIds.clear();
                    if (e2eeActive) {
                        byte[] loadedKey = roomKeys.get(currentRoom);
                        if (loadedKey == null) {
                            printSystem("End-to-end encryption (E2EE) is enabled in #" + currentRoom
                                    + ". Unlock with /e2ee key <key> or /e2ee pass <passphrase>.");
                        } else if ("owner".equals(role) && !welcome.hasPassword() && createdPassword.isEmpty()) {
                            printSystem("End-to-end encryption (E2EE) active. Share link fragment: #"
                                    + E2ee.formatFragment(currentRoom, E2ee.encodeKey(loadedKey)));
                        } else {
                            printSystem("End-to-end encryption (E2EE) active for messages in #" + currentRoom + ".");
                        }
                    }
                    if (!currentTopic.isBlank()) {
                        printSystem("Topic: " + currentTopic);
                    }
                    if (currentSlowModeSeconds > 0) {
                        printSystem("Slow mode is enabled (" + currentSlowModeSeconds + "s between messages).");
                    }
                    if (currentLocked) {
                        printSystem("This room is locked (read-only for regular members).");
                    }
                    int pinCount = snapshotPins().size();
                    if (pinCount > 0) {
                        printSystem("Pinned messages (" + pinCount + ") — type /pins to view.");
                    }
                    if (welcome.expiresAt() != null) {
                        printSystem("This room ends at " + welcome.expiresAt() + ".");
                    } else if ("last".equals(welcome.lifetime())) {
                        printSystem("This room ends when the last person leaves.");
                    }
                    if (privateRoom) {
                        printSystem("This is a private room; new members need an invite or password.");
                    }
                    printUsers(welcome.users(), welcome.roles(), welcome.mutedUsers());
                    if (welcome.history() != null && !welcome.history().isEmpty()) {
                        printSystem("Recent messages in #" + currentRoom + ":");
                        List<String> unseenIds = new ArrayList<>();
                        for (Protocol.MessagePayload rawMsg : welcome.history()) {
                            Protocol.MessagePayload normRaw = rawMsg.normalized();
                            Protocol.MessagePayload dec = decryptIncoming(normRaw);
                            rememberRaw(normRaw);
                            printMessage(dec, "");
                            String unseenId = collectUnseenId(dec);
                            if (unseenId != null) {
                                unseenIds.add(unseenId);
                            }
                        }
                        sendSeenBatch(unseenIds);
                    }
                }
                case "users" -> {
                    Protocol.UsersPayload users = mapper.treeToValue(root, Protocol.UsersPayload.class);
                    if (users.room() == null || users.room().isBlank() || users.room().equals(currentRoom)) {
                        printUsers(users.users(), users.roles(), users.mutedUsers());
                    }
                }
                case "system" -> {
                    Protocol.NoticePayload notice = mapper.treeToValue(root, Protocol.NoticePayload.class);
                    if (notice != null && (notice.room() == null || notice.room().isBlank() || notice.room().equals(currentRoom))) {
                        printSystem(notice.text());
                    }
                }
                case "chat", "pm" -> {
                    Protocol.MessagePayload rawMsg = mapper.treeToValue(root, Protocol.MessagePayload.class).normalized();
                    Protocol.MessagePayload dec = decryptIncoming(rawMsg);
                    if (rawMsg.room() != null && !rawMsg.room().isBlank() && !rawMsg.room().equals(currentRoom)) {
                        handleBackgroundRoomMessage(dec);
                    } else {
                        rememberRaw(rawMsg);
                        printMessage(dec, "");
                        noteSeen(dec);
                    }
                }
                case "update" -> {
                    Protocol.MessagePayload rawMsg = mapper.treeToValue(root, Protocol.MessagePayload.class).normalized();
                    if (rawMsg.room() != null && !rawMsg.room().isBlank() && !rawMsg.room().equals(currentRoom)) {
                        return;
                    }
                    rememberRaw(rawMsg);
                    Protocol.MessagePayload dec = decryptIncoming(rawMsg);
                    if (shouldPrintUpdate(dec)) {
                        printMessage(dec, colorize(ANSI_DIM, "* Updated "));
                    } else {
                        remember(dec);
                    }
                    noteSeen(dec);
                }
                case "seen" -> applySeen(mapper.treeToValue(root, Protocol.SeenPayload.class));
                case "ended", "replaced", "kicked", "banned", "left" ->
                        handleRoomMembershipNotice(type, mapper.treeToValue(root, Protocol.NoticePayload.class));
                case "privacy" -> {
                    Protocol.PrivacyPayload privacy = mapper.treeToValue(root, Protocol.PrivacyPayload.class);
                    String privacyRoom = privacy.room() != null && !privacy.room().isBlank() ? privacy.room() : currentRoom;
                    if (privacy.e2ee() != null) {
                        roomE2eeEnabled.put(privacyRoom, privacy.e2ee());
                    } else if (!privacy.isPrivate()) {
                        roomE2eeEnabled.put(privacyRoom, Boolean.FALSE);
                    }
                    if (!privacyRoom.equals(currentRoom)) {
                        return;
                    }
                    privateRoom = privacy.isPrivate();
                    if (!privateRoom) {
                        printSystem("This room is now public.");
                    } else {
                        String e2eeSuffix = privacy.e2ee() != null
                                ? (privacy.e2ee() ? " (E2EE enabled)" : " (E2EE off)")
                                : "";
                        printSystem("This room is now private; invite or password required for new members." + e2eeSuffix);
                    }
                }
                case "invite-created" -> {
                    Protocol.InviteCreatedPayload invite = mapper.treeToValue(root, Protocol.InviteCreatedPayload.class);
                    printSystem("Invite link (share it carefully): " + inviteUrl(invite.invite()));
                }
                case "invites" -> printInvites(mapper.treeToValue(root, Protocol.InvitesPayload.class).invites());
                case "invite-revoked" -> printSystem("Invite link revoked.");
                case "topic" -> {
                    Protocol.TopicPayload topicPayload = mapper.treeToValue(root, Protocol.TopicPayload.class);
                    if (topicPayload != null && (topicPayload.room() == null || topicPayload.room().equals(currentRoom))) {
                        currentTopic = topicPayload.topic() != null ? topicPayload.topic() : "";
                    }
                }
                case "pins" -> {
                    Protocol.PinsPayload pinsPayload = mapper.treeToValue(root, Protocol.PinsPayload.class);
                    if (pinsPayload != null && (pinsPayload.room() == null || pinsPayload.room().equals(currentRoom))) {
                        synchronized (recentMessages) {
                            pinnedMessages.clear();
                            rawPinnedMessages.clear();
                            if (pinsPayload.pins() != null) {
                                for (Protocol.MessagePayload pin : pinsPayload.pins()) {
                                    Protocol.MessagePayload normPin = pin.normalized();
                                    rawPinnedMessages.add(normPin);
                                    pinnedMessages.add(decryptIncoming(normPin));
                                }
                            }
                        }
                    }
                }
                case "room-settings" -> {
                    Protocol.RoomSettingsPayload settings = mapper.treeToValue(root, Protocol.RoomSettingsPayload.class);
                    if (settings != null && (settings.room() == null || settings.room().equals(currentRoom))) {
                        currentSlowModeSeconds = Math.max(0, settings.slowModeSeconds());
                        currentLocked = settings.locked();
                    }
                }
                case "bans" -> printBans(mapper.treeToValue(root, Protocol.BansPayload.class));
                case "typing" -> handleTyping(mapper.treeToValue(root, Protocol.TypingPayload.class));
                case "pong", "rooms", "room-seq" -> {
                }
                case "error" -> {
                    printError(mapper.treeToValue(root, Protocol.NoticePayload.class).text());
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

    private static String formatTime(String iso) {
        if (iso == null || iso.isBlank()) {
            return "";
        }
        try {
            String clock = DateTimeFormatter.ofPattern("h:mm a")
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.parse(iso));
            return "  (" + clock + ")";
        } catch (Exception e) {
            return "";
        }
    }

    private void printMessage(Protocol.MessagePayload data, String prefix) {
        printMessage(data, prefix, true);
    }

    private void printMessage(Protocol.MessagePayload data, String prefix, boolean record) {
        if (record) {
            remember(data);
            if (data.from() != null && !data.from().isBlank()) {
                String key = Username.key(data.from());
                lastTypingPrinted.remove(key);
                lastTypingPrinted.remove(key + ":pm");
            }
        }
        String from = data.from() != null ? data.from() : "unknown";
        String fromRole = data.fromRole() != null ? data.fromRole() : "member";
        String roleTag = ("owner".equals(fromRole) || "moderator".equals(fromRole))
                ? " (" + fromRole + ")"
                : "";
        String kind = data.effectiveType();
        String id = data.id() != null ? data.id() : "";
        String label;
        if ("pm".equals(kind)) {
            boolean fromMe = Username.same(from, me);
            String peer = fromMe ? String.valueOf(data.to()) : from;
            String rawLabel = fromMe
                    ? "[PM to " + peer + "] "
                    : "[PM from " + peer + roleTag + "] ";
            label = colorize(ANSI_WHISPER, rawLabel);
        } else {
            String styledRole = roleTag.isEmpty() ? "" : colorize(ANSI_DIM, roleTag);
            label = "[" + colorUsername(from) + styledRole + "] ";
        }
        boolean deleted = Boolean.TRUE.equals(data.deleted());
        boolean isPoll = !deleted && data.poll() != null;
        String text = deleted
                ? colorize(ANSI_DIM, "This message was deleted")
                : (isPoll
                ? colorize(ANSI_SYSTEM, "Poll: ") + (data.poll().question() != null ? data.poll().question() : "")
                : (data.text() != null ? data.text() : ""));
        int shortNum = shortIdFor(id);
        String messageId = shortNum > 0 ? colorize(ANSI_DIM, "[#" + shortNum + "] ") : "";
        String edited = Boolean.TRUE.equals(data.edited()) && !deleted
                ? colorize(ANSI_DIM, " (edited)")
                : "";
        System.out.println(prefix + messageId + label + text + edited + colorize(ANSI_DIM, formatTime(data.time())));

        if (data.reply() != null) {
            System.out.println(colorize(ANSI_DIM, "  Reply to ")
                    + colorUsername(String.valueOf(data.reply().from()))
                    + colorize(ANSI_DIM, ": " + data.reply().text()));
        }
        if (!deleted) {
            if (isPoll) {
                printPoll(data.poll(), shortNum > 0 ? "#" + shortNum : id);
            }
            if (data.attachment() != null) {
                printAttachment(data.attachment(), shortNum > 0 ? "#" + shortNum : id);
            }
            printPreview(data.preview());
            boolean hasReactions = printReactions(data.reactions());
            if (!prefix.isEmpty() && !hasReactions && !isPoll) {
                System.out.println(colorize(ANSI_DIM, "  Reactions: none"));
            }
        }
        printSeen(data.seen(), from);
    }

    private void printAttachment(Protocol.AttachmentMeta att, String ref) {
        String kindLabel = switch (String.valueOf(att.kind())) {
            case "image" -> "Image";
            case "snippet" -> "Snippet";
            default -> "File";
        };
        StringBuilder details = new StringBuilder();
        if (att.lineCount() != null) {
            details.append(att.lineCount()).append(att.lineCount() == 1 ? " line, " : " lines, ");
        }
        if (att.language() != null && !att.language().isBlank()) {
            details.append(att.language()).append(", ");
        }
        details.append(formatByteSize(att.sizeBytes()));
        System.out.println("  " + colorize(ANSI_SYSTEM, "[" + kindLabel + ": " + att.name() + "]")
                + colorize(ANSI_DIM, " (" + details + ")"));
        if ("snippet".equals(att.kind()) && att.preview() != null && !att.preview().isBlank()) {
            String firstLine = att.preview().replace("\r\n", "\n").replace('\r', '\n');
            if (firstLine.length() > 140) {
                firstLine = firstLine.substring(0, 139) + "…";
            }
            System.out.println(colorize(ANSI_DIM, "  Preview: " + firstLine.replace("\n", " ⏎ ")));
            if (ref != null && !ref.isBlank()) {
                System.out.println(colorize(ANSI_DIM, "  View with /view " + ref + " or /download " + ref + " [path]"));
            }
        } else if (ref != null && !ref.isBlank()) {
            System.out.println(colorize(ANSI_DIM, "  Download with /download " + ref + " [path]"));
        }
    }

    private void printPoll(Protocol.PollData poll, String ref) {
        if (poll == null || poll.options() == null || poll.options().isEmpty()) {
            return;
        }
        int totalVotes = 0;
        for (Protocol.PollOption option : poll.options()) {
            if (option.votes() != null) {
                totalVotes += option.votes().size();
            }
        }
        List<Protocol.PollOption> options = poll.options();
        for (int i = 0; i < options.size(); i++) {
            Protocol.PollOption option = options.get(i);
            List<String> votes = option.votes() != null ? option.votes() : List.of();
            int pct = totalVotes > 0 ? Math.round((votes.size() * 100.0f) / totalVotes) : 0;
            boolean mine = votes.stream().anyMatch(name -> Username.same(name, me));
            String countWord = votes.size() == 1 ? "vote" : "votes";
            String selfTag = mine ? " (you)" : "";
            String voters = votes.isEmpty() ? "" : " [" + String.join(", ", votes) + "]";
            System.out.println("  " + (i + 1) + ". " + option.text()
                    + " — " + votes.size() + " " + countWord + " (" + pct + "%)" + selfTag + voters);
        }
        if (ref != null && !ref.isBlank()) {
            System.out.println(colorize(ANSI_DIM, "  Vote with: /vote " + ref + " <1-" + options.size() + ">"));
        }
    }

    private void printPreview(Protocol.LinkPreview preview) {
        if (preview == null) {
            return;
        }
        String url = nonBlank(preview.url());
        String site = nonBlank(preview.site());
        String title = nonBlank(preview.title());
        String description = nonBlank(preview.description());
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

    private static String nonBlank(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.isEmpty() ? "" : text;
    }

    private static String errorDetail(Throwable e) {
        String message = e.getMessage();
        return (message != null && !message.isBlank()) ? message : e.getClass().getSimpleName();
    }

    private boolean printReactions(Map<String, List<String>> reactions) {
        if (reactions == null || reactions.isEmpty()) {
            return false;
        }
        StringBuilder summary = new StringBuilder("  Reactions: ");
        boolean first = true;
        for (Map.Entry<String, List<String>> entry : reactions.entrySet()) {
            List<String> people = entry.getValue();
            if (people == null || people.isEmpty()) {
                continue;
            }
            if (!first) {
                summary.append(", ");
            }
            first = false;
            summary.append(entry.getKey()).append(" (").append(String.join(", ", people)).append(")");
        }
        if (!first) {
            System.out.println(summary);
        }
        return !first;
    }

    private void printSeen(List<String> seen, String author) {
        if (seen != null) {
            List<String> readers = seen.stream()
                    .filter(name -> !Username.same(name, author)).toList();
            if (!readers.isEmpty()) {
                System.out.println(colorize(ANSI_DIM, "  Seen by " + String.join(", ", readers)));
            }
        }
    }

    void rememberRaw(Protocol.MessagePayload message) {
        if (message == null || message.id() == null || message.id().isBlank()) {
            return;
        }
        synchronized (recentMessages) {
            rawRecentMessages.put(message.id(), message.normalized());
            while (rawRecentMessages.size() > MessageGuard.HISTORY_LIMIT) {
                rawRecentMessages.remove(rawRecentMessages.keySet().iterator().next());
            }
        }
    }

    void remember(Protocol.MessagePayload message) {
        if (message == null || message.id() == null || message.id().isBlank()) {
            return;
        }
        String id = message.id();
        synchronized (recentMessages) {
            shortIdFor(id);
            recentMessages.put(id, message.normalized());
            while (recentMessages.size() > MessageGuard.HISTORY_LIMIT) {
                String oldest = recentMessages.keySet().iterator().next();
                recentMessages.remove(oldest);
                rawRecentMessages.remove(oldest);
                Integer oldShort = idToShort.remove(oldest);
                if (oldShort != null) {
                    shortToId.remove(oldShort);
                }
            }
        }
    }

    int shortIdFor(String id) {
        if (id == null || id.isBlank()) {
            return -1;
        }
        synchronized (recentMessages) {
            Integer existing = idToShort.get(id);
            if (existing != null) {
                return existing;
            }
            int assigned = nextShortId++;
            idToShort.put(id, assigned);
            shortToId.put(assigned, id);
            return assigned;
        }
    }

    String resolveMessageId(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        String numeric = trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
        if (!numeric.isEmpty() && isNumeric(numeric)) {
            try {
                synchronized (recentMessages) {
                    String resolved = shortToId.get(Integer.parseInt(numeric));
                    if (resolved != null) {
                        return resolved;
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return trimmed;
    }

    private String collectUnseenId(Protocol.MessagePayload message) {
        String id = message.id();
        if (id == null || id.isBlank()
                || Boolean.TRUE.equals(message.deleted())
                || Username.same(message.from(), me)
                || seenByMe(message.seen())) {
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
            send(new Protocol.SeenRequest("seen", List.copyOf(chunk)));
        }
    }

    private void noteSeen(Protocol.MessagePayload message) throws Exception {
        String id = collectUnseenId(message);
        if (id != null) {
            send(new Protocol.SeenRequest("seen", List.of(id)));
        }
    }

    private boolean shouldPrintUpdate(Protocol.MessagePayload data) {
        String id = data.id();
        if (id == null || id.isBlank()) {
            return true;
        }
        Protocol.MessagePayload previous;
        synchronized (recentMessages) {
            previous = recentMessages.get(id);
        }
        if (previous == null) {
            return true;
        }
        return !Objects.equals(previous.text(), data.text())
                || !Objects.equals(Boolean.TRUE.equals(previous.deleted()), Boolean.TRUE.equals(data.deleted()))
                || !Objects.equals(Boolean.TRUE.equals(previous.edited()), Boolean.TRUE.equals(data.edited()))
                || !Objects.equals(previous.reactions(), data.reactions())
                || !Objects.equals(previous.preview(), data.preview())
                || !Objects.equals(previous.poll(), data.poll());
    }

    private void applySeen(Protocol.SeenPayload data) {
        String user = data.user() == null ? "" : data.user();
        if (user.isBlank() || data.ids() == null) {
            return;
        }
        synchronized (recentMessages) {
            for (String id : data.ids()) {
                if (id == null) {
                    continue;
                }
                Protocol.MessagePayload message = recentMessages.get(id);
                if (message == null || Username.same(message.from(), user)) {
                    continue;
                }
                List<String> seen = message.seen() != null ? new ArrayList<>(message.seen()) : new ArrayList<>();
                if (seen.stream().noneMatch(name -> Username.same(name, user))) {
                    seen.add(user);
                    recentMessages.put(id, message.withSeen(List.copyOf(seen)));
                }
            }
        }
    }

    private boolean seenByMe(List<String> seen) {
        return seen != null && seen.stream().anyMatch(name -> Username.same(name, me));
    }

    private void clearSessionTransientState() {
        lastTypingPrinted.clear();
        onlineUsers = List.of();
        currentTopic = "";
        currentSlowModeSeconds = 0;
        currentLocked = false;
        synchronized (recentMessages) {
            pinnedMessages.clear();
            rawPinnedMessages.clear();
        }
        synchronized (whisperLock) {
            whisperTo = null;
            whisperRecipientOffline = false;
        }
    }

    private void handleTyping(Protocol.TypingPayload payload) {
        if (payload == null || payload.from() == null || payload.from().isBlank()) {
            return;
        }
        String from = payload.from();
        if (Username.same(from, me)) {
            return;
        }
        if (payload.room() != null && !payload.room().isBlank() && !payload.room().equals(currentRoom)) {
            return;
        }
        boolean isWhisper = payload.to() != null && !payload.to().isBlank();
        if (isWhisper && !Username.same(payload.to(), me)) {
            return;
        }
        String activeWhisper = whisperTo;
        if (activeWhisper != null && !Username.same(from, activeWhisper)) {
            return;
        }
        long now = clock.getAsLong();
        if (lastTypingPrinted.size() > 128) {
            lastTypingPrinted.entrySet().removeIf(entry -> now - entry.getValue() >= TYPING_PRINT_COOLDOWN_MS);
        }
        String key = Username.key(from) + (isWhisper ? ":pm" : "");
        Long previous = lastTypingPrinted.get(key);
        if (previous != null && now - previous < TYPING_PRINT_COOLDOWN_MS) {
            return;
        }
        lastTypingPrinted.put(key, now);
        System.out.println(colorize(ANSI_DIM, "* " + from
                + (isWhisper ? " is typing a whisper to you…" : " is typing…")));
    }

    private void printUsers(List<String> list, Map<String, String> rawRoles, List<String> rawMuted) {
        if (list != null) {
            onlineUsers = List.copyOf(list);
            updateStickyWhisperPresence(list);
            Map<String, String> roles = rawRoles != null ? rawRoles : Map.of();
            roles.entrySet().stream()
                    .filter(entry -> Username.same(entry.getKey(), me))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .ifPresent(value -> role = value);
            Set<String> muted = rawMuted != null ? Set.copyOf(rawMuted) : Set.of();
            String names = String.join(", ", list.stream().map(name -> {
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

    private void updateStickyWhisperPresence(List<String> users) {
        String pausedTarget = null;
        String resumedTarget = null;
        synchronized (whisperLock) {
            if (whisperTo == null) {
                return;
            }
            String matched = users.stream()
                    .filter(user -> Username.same(user, whisperTo))
                    .findFirst()
                    .orElse(null);
            if (matched == null) {
                if (!whisperRecipientOffline) {
                    whisperRecipientOffline = true;
                    pausedTarget = whisperTo;
                }
            } else {
                whisperTo = matched;
                if (whisperRecipientOffline) {
                    whisperRecipientOffline = false;
                    resumedTarget = matched;
                }
            }
        }
        if (pausedTarget != null) {
            printSystem("@" + pausedTarget + " left #" + currentRoom
                    + " — whisper paused. Type /whisper off to return to room chat.");
        } else if (resumedTarget != null) {
            printSystem("@" + resumedTarget + " is back in #" + currentRoom + " — whisper resumed.");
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
            if (processInputLine(line)) {
                userInitiatedClose = true;
                if (joined) {
                    send(new Protocol.SimpleRequest("leave"));
                }
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "quit");
                break;
            }
        }
        userInitiatedClose = true;
        shutdownClient();
    }

    boolean processInputLine(String line) throws Exception {
        if (line == null) {
            return false;
        }
        if (!joined) {
            String trimmed = line.trim();
            if ("/rooms".equalsIgnoreCase(trimmed)) {
                listActiveRooms();
                return false;
            }
            if (line.startsWith("/access ")) {
                String credential = line.substring("/access ".length()).trim();
                if (credential.isEmpty() || pendingUsername.isBlank()) {
                    System.out.println("Usage: /access <invite token or password>");
                    return false;
                }
                privateAccess = credential;
                send(joinPayload(currentRoom, pendingUsername, privateAccess));
                return false;
            }
            String lowerCmd = trimmed.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
            if ("/export".equals(lowerCmd) || "/search".equals(lowerCmd)
                    || "/filter".equals(lowerCmd) || "/help".equals(lowerCmd)
                    || "/quit".equals(lowerCmd)) {
                return handleCommand(line);
            }
            if (!Username.isValid(trimmed)) {
                System.out.println("Use 1–20 letters, digits, or underscores.");
                System.out.println(pendingUsername.isBlank()
                        ? "Enter username:"
                        : "Enter /access <invite token or password> to try again, or enter a username.");
                return false;
            }
            pendingUsername = trimmed;
            send(joinPayload(currentRoom, pendingUsername, privateAccess));
            return false;
        }
        if (line.isEmpty()) {
            return false;
        }
        return handleCommand(line);
    }

    /** @return true if the client should disconnect */
    boolean handleCommand(String line) throws Exception {
        if (!line.startsWith("/")) {
            if (line.length() > MessageGuard.MAX_TEXT) {
                System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                return false;
            }
            String target;
            boolean offline;
            synchronized (whisperLock) {
                target = whisperTo;
                offline = whisperRecipientOffline;
            }
            if (target != null) {
                if (offline) {
                    printSystem("@" + target + " is no longer in #" + currentRoom
                            + " — whisper paused. Type /whisper off to return to room chat.");
                    return false;
                }
                String payloadText = prepareOutgoingText(currentRoom, "pm", target, line);
                if (payloadText == null) {
                    return false;
                }
                send(new Protocol.PmRequest("pm", target, payloadText, null));
                return false;
            }
            String payloadText = prepareOutgoingText(currentRoom, "chat", "", line);
            if (payloadText == null) {
                return false;
            }
            send(new Protocol.ChatRequest("chat", payloadText, null));
            return false;
        }
        String[] parts = line.split("\\s+", 3);
        switch (parts[0].toLowerCase()) {
            case "/quit" -> {
                return true;
            }
            case "/help" -> System.out.println(HELP_TEXT);
            case "/room" -> {
                printSystem("Current room: #" + currentRoom);
                List<String> rooms;
                synchronized (joinedRooms) {
                    rooms = List.copyOf(joinedRooms);
                }
                if (rooms.size() > 1) {
                    printSystem("Joined rooms: " + rooms.stream().map(r -> "#" + r).reduce((a, b) -> a + ", " + b).orElse(""));
                }
                if (currentLocked) {
                    printSystem("Room is locked (read-only for regular members).");
                }
                if (currentSlowModeSeconds > 0) {
                    printSystem("Slow mode: " + currentSlowModeSeconds + "s between messages.");
                }
            }
            case "/rooms" -> listActiveRooms();
            case "/users" -> send(new Protocol.SimpleRequest("users"));
            case "/join", "/switch" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /join <room>");
                } else {
                    String target = Room.normalize(parts[1]);
                    if (target == null) {
                        System.out.println("Invalid room name. Use 1–30 letters, digits, dashes, or underscores.");
                    } else if (joined && parts.length == 2 && joinedRooms.contains(target) && !target.equals(currentRoom)) {
                        pendingSwitchRoom.set(target);
                        send(new Protocol.SimpleRoomRequest("focus", target));
                        System.out.println("Switching to #" + target + "…");
                    } else {
                        pendingSwitchRoom.set(target);
                        String credential = parts.length > 2 ? parts[2] : "";
                        send(joinPayload(target, me, credential));
                        System.out.println("Switching to #" + target + "…");
                    }
                }
            }
            case "/leave" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    joinedRooms.clear();
                    send(new Protocol.SimpleRequest("leave"));
                } else {
                    String target = Room.normalize(parts[1]);
                    if (target == null) {
                        System.out.println("Invalid room name. Use 1–30 letters, digits, dashes, or underscores.");
                    } else {
                        send(new Protocol.SimpleRoomRequest("leave", target));
                    }
                }
            }
            case "/access" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /access <invite token or password>");
                } else {
                    String target = Objects.requireNonNullElse(pendingSwitchRoom.get(), currentRoom);
                    String credential = line.substring(line.indexOf(' ') + 1).trim();
                    send(joinPayload(target, me, credential));
                }
            }
            case "/private" -> {
                String password = parts.length > 1 ? line.substring(line.indexOf(' ') + 1).trim() : "";
                if (!password.isEmpty() && (password.length() < 8 || password.length() > 128)) {
                    System.out.println("Room passwords must be 8–128 characters.");
                } else {
                    send(new Protocol.PrivacyRequest("privacy", true, password));
                }
            }
            case "/public" -> send(new Protocol.PrivacyRequest("privacy", false, null));
            case "/e2ee" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                handleE2eeCommand(arg);
            }
            case "/topic" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                if (arg.isEmpty()) {
                    printSystem(currentTopic.isBlank()
                            ? "No topic set for #" + currentRoom + "."
                            : "Topic for #" + currentRoom + ": " + currentTopic);
                } else if ("clear".equalsIgnoreCase(arg)) {
                    send(new Protocol.TopicRequest("topic", ""));
                } else {
                    String normalized = Room.normalizeTopic(arg);
                    if (normalized.length() > Room.MAX_TOPIC) {
                        System.out.println("Room topics can be at most " + Room.MAX_TOPIC + " characters.");
                    } else {
                        send(new Protocol.TopicRequest("topic", normalized));
                    }
                }
            }
            case "/invite" -> send(new Protocol.SimpleRequest("create-invite"));
            case "/invites" -> send(new Protocol.SimpleRequest("list-invites"));
            case "/revokeinvite" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /revokeinvite <token>");
                } else {
                    send(new Protocol.RevokeInviteRequest("revoke-invite", parts[1]));
                }
            }
            case "/endroom" -> send(new Protocol.SimpleRequest("end-room"));
            case "/msg" -> {
                if (parts.length < 3 || parts[2].isBlank()) {
                    System.out.println("Usage: /msg <user> <text>");
                } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                    System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                } else {
                    String payloadText = prepareOutgoingText(currentRoom, "pm", parts[1], parts[2]);
                    if (payloadText != null) {
                        send(new Protocol.PmRequest("pm", parts[1], payloadText, null));
                    }
                }
            }
            case "/whisper" -> setStickyWhisper(parts.length > 1 ? line.substring(line.indexOf(' ') + 1).trim() : "");
            case "/reply" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /reply <#num|id> <text>");
                } else {
                    String targetId = resolveMessageId(parts[1]);
                    Protocol.MessagePayload original;
                    synchronized (recentMessages) {
                        original = recentMessages.get(targetId);
                    }
                    if (original == null) {
                        System.out.println("Message not found. Use the #num or ID shown with a recent message.");
                    } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                        System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                    } else if ("pm".equals(original.effectiveType())) {
                        String from = String.valueOf(original.from());
                        String recipient = Username.same(from, me)
                                ? String.valueOf(original.to())
                                : from;
                        String payloadText = prepareOutgoingText(currentRoom, "pm", recipient, parts[2]);
                        if (payloadText != null) {
                            send(new Protocol.PmRequest("pm", recipient, payloadText, targetId));
                        }
                    } else {
                        String payloadText = prepareOutgoingText(currentRoom, "chat", "", parts[2]);
                        if (payloadText != null) {
                            send(new Protocol.ChatRequest("chat", payloadText, targetId));
                        }
                    }
                }
            }
            case "/edit" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /edit <#num|id> <text>");
                } else if (parts[2].length() > MessageGuard.MAX_TEXT) {
                    System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
                } else {
                    String targetId = resolveMessageId(parts[1]);
                    Protocol.MessagePayload original;
                    synchronized (recentMessages) {
                        original = recentMessages.get(targetId);
                    }
                    String editKind = original != null ? original.effectiveType() : "chat";
                    String editTo = "pm".equals(editKind) && original != null ? String.valueOf(original.to()) : "";
                    String payloadText = prepareOutgoingText(currentRoom, editKind, editTo, parts[2]);
                    if (payloadText != null) {
                        send(new Protocol.EditRequest("edit", targetId, payloadText));
                    }
                }
            }
            case "/delete" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /delete <#num|id>");
                } else {
                    send(new Protocol.IdRequest("delete", resolveMessageId(parts[1])));
                }
            }
            case "/react" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /react <#num|id> <emoji>");
                } else {
                    send(new Protocol.ReactRequest("react", resolveMessageId(parts[1]), parts[2]));
                }
            }
            case "/poll" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                Protocol.PollData poll = RoomHistory.parsePollInput(arg);
                if (poll == null) {
                    System.out.println("Usage: /poll \"Question?\" \"Option A\" \"Option B\" (2–6 options)");
                } else {
                    List<String> optionTexts = new ArrayList<>(poll.options().size());
                    for (Protocol.PollOption opt : poll.options()) {
                        optionTexts.add(opt.text());
                    }
                    send(new Protocol.PollRequest("poll", poll.question(), optionTexts));
                }
            }
            case "/vote" -> {
                if (parts.length < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                    System.out.println("Usage: /vote <#num|id> <option>");
                } else {
                    String targetId = resolveMessageId(parts[1]);
                    Protocol.MessagePayload targetMsg;
                    synchronized (recentMessages) {
                        targetMsg = recentMessages.get(targetId);
                    }
                    int optionNum = parsePositiveInt(parts[2]);
                    if (targetMsg != null && (Boolean.TRUE.equals(targetMsg.deleted()) || targetMsg.poll() == null)) {
                        System.out.println("That message is not an active poll.");
                    } else if (optionNum < 1 || (targetMsg != null && optionNum > targetMsg.poll().options().size())) {
                        String range = targetMsg != null
                                ? "1-" + targetMsg.poll().options().size()
                                : "1-" + RoomHistory.MAX_POLL_OPTIONS;
                        System.out.println("Choose a poll option number (" + range + ").");
                    } else {
                        send(new Protocol.VoteRequest("vote", targetId, optionNum - 1));
                    }
                }
            }
            case "/attach" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                handleAttachCommand(arg);
            }
            case "/snippet" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                handleSnippetCommand(arg);
            }
            case "/view" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /view <#num|id>");
                } else {
                    handleViewAttachmentCommand(parts[1]);
                }
            }
            case "/download" -> {
                int space = line.indexOf(' ');
                String arg = space > 0 ? line.substring(space + 1).trim() : "";
                handleDownloadAttachmentCommand(arg);
            }
            case "/pin" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /pin <#num|id>");
                } else {
                    send(new Protocol.IdRequest("pin", resolveMessageId(parts[1])));
                }
            }
            case "/unpin" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /unpin <#num|id>");
                } else {
                    send(new Protocol.IdRequest("unpin", resolveMessageId(parts[1])));
                }
            }
            case "/pins" -> printPins();
            case "/bans" -> send(new Protocol.SimpleRequest("bans"));
            case "/lock" -> send(new Protocol.SimpleRequest("lock"));
            case "/unlock" -> send(new Protocol.SimpleRequest("unlock"));
            case "/slow" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    printSystem("Slow mode in #" + currentRoom + ": "
                            + (currentSlowModeSeconds > 0 ? currentSlowModeSeconds + "s" : "off") + ".");
                } else {
                    Integer seconds = Room.parseSlowModeSeconds(parts[1]);
                    if (seconds == null) {
                        System.out.println("Usage: /slow <seconds|off> (0–" + Room.MAX_SLOW_MODE_SECONDS + "s)");
                    } else {
                        send(new Protocol.SlowModeRequest("slow", seconds));
                    }
                }
            }
            case "/kick", "/ban", "/unban", "/mute", "/unmute", "/promote", "/demote", "/transfer" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: " + parts[0] + " <user>");
                } else {
                    String type = parts[0].substring(1).toLowerCase();
                    send(new Protocol.ModerationRequest(type, parts[1]));
                }
            }
            case "/search" -> {
                int space = line.indexOf(' ');
                String query = space > 0 ? line.substring(space + 1).trim() : "";
                if (query.isEmpty()) {
                    System.out.println("Usage: /search <query>");
                } else {
                    searchHistory(query);
                }
            }
            case "/filter" -> {
                if (parts.length < 2 || parts[1].isBlank()) {
                    System.out.println("Usage: /filter <all|whispers|mentions|links>");
                } else {
                    filterHistory(parts[1].trim().toLowerCase(Locale.ROOT));
                }
            }
            case "/export" -> {
                int space = line.indexOf(' ');
                String argText = space > 0 ? line.substring(space + 1).trim() : "";
                exportHistory(argText);
            }
            default -> System.out.println("Unknown command. Type /help.");
        }
        return false;
    }

    private void setStickyWhisper(String rawArg) {
        String arg = rawArg == null ? "" : rawArg.trim();
        if (arg.isEmpty() || "off".equalsIgnoreCase(arg)) {
            String previous;
            synchronized (whisperLock) {
                previous = whisperTo;
                whisperTo = null;
                whisperRecipientOffline = false;
            }
            if (previous == null) {
                printSystem("Not currently in whisper mode.");
            } else {
                printSystem("Returned to #" + currentRoom + " room chat.");
            }
            return;
        }
        if (!Username.isValid(arg)) {
            printError("Choose a valid username.");
            return;
        }
        if (Username.same(arg, me)) {
            printError("You cannot message yourself.");
            return;
        }
        String canonical = onlineUsers.stream()
                .filter(user -> Username.same(user, arg))
                .findFirst()
                .orElse(null);
        if (canonical == null) {
            printError("User not found in this room: " + arg);
            return;
        }
        synchronized (whisperLock) {
            whisperTo = canonical;
            whisperRecipientOffline = false;
        }
        printSystem("Whisper mode: messages now go privately to @" + canonical
                + ". Type /whisper off to return to #" + currentRoom + ".");
    }

    private List<Protocol.MessagePayload> snapshotPins() {
        synchronized (recentMessages) {
            return List.copyOf(pinnedMessages);
        }
    }

    private void printPins() {
        List<Protocol.MessagePayload> pins = snapshotPins();
        if (pins.isEmpty()) {
            printSystem("No pinned messages in #" + currentRoom + ".");
            return;
        }
        printSystem("Pinned messages (" + pins.size() + "):");
        for (Protocol.MessagePayload pin : pins) {
            String idTag = shortIdForExisting(pin.id()) > 0
                    ? ""
                    : colorize(ANSI_DIM, "[" + pin.id() + "] ");
            printMessage(pin, idTag, false);
        }
    }

    private int shortIdForExisting(String id) {
        if (id == null || id.isBlank()) {
            return -1;
        }
        synchronized (recentMessages) {
            Integer existing = idToShort.get(id);
            return existing != null ? existing : -1;
        }
    }

    private List<Protocol.MessagePayload> snapshotHistory() {
        synchronized (recentMessages) {
            return List.copyOf(recentMessages.values());
        }
    }

    private void searchHistory(String query) {
        String needle = query.toLowerCase(Locale.ROOT);
        List<Protocol.MessagePayload> matches = snapshotHistory().stream()
                .filter(msg -> matchesQuery(msg, needle))
                .toList();
        if (matches.isEmpty()) {
            printSystem("No matching messages in recent history.");
            return;
        }
        printSystem("Matches for \"" + query + "\" (" + matches.size() + "):");
        for (Protocol.MessagePayload msg : matches) {
            printMessage(msg, "", false);
        }
    }

    private void filterHistory(String mode) {
        List<Protocol.MessagePayload> history = snapshotHistory();
        List<Protocol.MessagePayload> matches;
        switch (mode) {
            case "all" -> matches = history;
            case "whispers" -> matches = history.stream()
                    .filter(msg -> !Boolean.TRUE.equals(msg.deleted()) && "pm".equals(msg.effectiveType()))
                    .toList();
            case "mentions" -> matches = history.stream()
                    .filter(msg -> !Boolean.TRUE.equals(msg.deleted())
                            && !Username.same(msg.from(), me)
                            && mentionsMe(msg.text()))
                    .toList();
            case "links" -> matches = history.stream()
                    .filter(this::hasLink)
                    .toList();
            default -> {
                System.out.println("Usage: /filter <all|whispers|mentions|links>");
                return;
            }
        }
        if (matches.isEmpty()) {
            printSystem("No matching messages in recent history.");
            return;
        }
        printSystem("Filter \"" + mode + "\" (" + matches.size() + "):");
        for (Protocol.MessagePayload msg : matches) {
            printMessage(msg, "", false);
        }
    }

    private boolean matchesQuery(Protocol.MessagePayload msg, String needle) {
        if (msg == null || Boolean.TRUE.equals(msg.deleted())) {
            return false;
        }
        StringBuilder haystack = new StringBuilder();
        if (msg.text() != null) haystack.append(msg.text()).append('\n');
        if (msg.from() != null) haystack.append(msg.from()).append('\n');
        if ("pm".equals(msg.effectiveType()) && msg.to() != null) haystack.append(msg.to()).append('\n');
        if (msg.reply() != null) {
            if (msg.reply().from() != null) haystack.append(msg.reply().from()).append('\n');
            if (msg.reply().text() != null) haystack.append(msg.reply().text()).append('\n');
        }
        if (msg.preview() != null) {
            if (msg.preview().title() != null) haystack.append(msg.preview().title()).append('\n');
            if (msg.preview().site() != null) haystack.append(msg.preview().site()).append('\n');
            if (msg.preview().url() != null) haystack.append(msg.preview().url()).append('\n');
        }
        if (msg.attachment() != null) {
            if (msg.attachment().name() != null) haystack.append(msg.attachment().name()).append('\n');
            if (msg.attachment().language() != null) haystack.append(msg.attachment().language()).append('\n');
            if (msg.attachment().preview() != null) haystack.append(msg.attachment().preview()).append('\n');
        }
        return haystack.toString().toLowerCase(Locale.ROOT).contains(needle);
    }

    private boolean mentionsMe(String text) {
        if (me == null || me.isBlank() || text == null || text.isBlank()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
                "(?:^|[^A-Za-z0-9_])@" + Pattern.quote(me) + "(?=$|[^A-Za-z0-9_])",
                Pattern.CASE_INSENSITIVE);
        return pattern.matcher(text).find();
    }

    private boolean hasLink(Protocol.MessagePayload msg) {
        if (msg == null || Boolean.TRUE.equals(msg.deleted())) {
            return false;
        }
        if (msg.preview() != null && msg.preview().url() != null
                && (msg.preview().url().startsWith("http://") || msg.preview().url().startsWith("https://"))) {
            return true;
        }
        return msg.text() != null && HTTP_URL.matcher(msg.text()).find();
    }

    private void exportHistory(String argText) {
        List<Protocol.MessagePayload> items = snapshotHistory();
        if (items.isEmpty()) {
            printSystem("No messages to export.");
            return;
        }
        String format = null;
        String pathArg = null;
        if (!argText.isBlank()) {
            String[] tokens = argText.split("\\s+", 2);
            String first = tokens[0].toLowerCase(Locale.ROOT);
            if ("md".equals(first) || "markdown".equals(first)) {
                format = "md";
                pathArg = tokens.length > 1 ? tokens[1].trim() : null;
            } else if ("json".equals(first)) {
                format = "json";
                pathArg = tokens.length > 1 ? tokens[1].trim() : null;
            } else {
                pathArg = argText;
                format = argText.toLowerCase(Locale.ROOT).endsWith(".json") ? "json" : "md";
            }
        }
        if (format == null) {
            format = "md";
        }
        Instant now = Instant.now();
        String exportedAt = now.toString();
        String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
                .withZone(ZoneId.systemDefault())
                .format(now);
        Path target = pathArg != null && !pathArg.isBlank()
                ? Path.of(pathArg)
                : Path.of("wisp-" + currentRoom + "-" + stamp + "." + format);
        try {
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String content = "json".equals(format)
                    ? buildJsonTranscript(exportedAt, items)
                    : buildMarkdownTranscript(exportedAt, items);
            Files.writeString(target, content, StandardCharsets.UTF_8);
            printSystem("Exported " + items.size() + (items.size() == 1 ? " message" : " messages") + " to " + target);
        } catch (IOException e) {
            printError("Failed to export transcript: " + errorDetail(e));
        }
    }

    private String buildMarkdownTranscript(String exportedAt, List<Protocol.MessagePayload> items) {
        StringBuilder out = new StringBuilder();
        out.append("# #").append(currentRoom).append(" transcript\n\n");
        out.append("- **Exported:** ").append(exportedAt).append('\n');
        out.append("- **Messages:** ").append(items.size()).append("\n\n---\n\n");
        for (Protocol.MessagePayload data : items) {
            String kind = data.effectiveType();
            String from = data.from() != null ? data.from() : "unknown";
            String audience = "";
            if ("pm".equals(kind)) {
                audience = Username.same(from, me)
                        ? " *(whisper to " + data.to() + ")*"
                        : " *(whisper from " + from + ")*";
            }
            boolean deleted = Boolean.TRUE.equals(data.deleted());
            String edited = Boolean.TRUE.equals(data.edited()) && !deleted ? " *(edited)*" : "";
            String time = data.time() != null && !data.time().isBlank() ? " — `" + data.time() + "`" : "";
            out.append("### ").append(from).append(audience).append(edited).append(time).append('\n');
            if (data.reply() != null) {
                String quoteText = data.reply().text() != null ? data.reply().text().replace("\n", "\n> ") : "";
                out.append("> ").append(data.reply().from()).append(": ").append(quoteText).append("\n\n");
            }
            if (deleted) {
                out.append("_[This message was deleted]_\n");
            } else if (data.poll() != null) {
                out.append("**Poll:** ").append(data.poll().question() != null ? data.poll().question() : "").append('\n');
                if (data.poll().options() != null) {
                    int idx = 1;
                    for (Protocol.PollOption option : data.poll().options()) {
                        List<String> voters = option.votes() != null ? option.votes() : List.of();
                        String voterNote = voters.isEmpty() ? "" : " [" + String.join(", ", voters) + "]";
                        out.append("\n- ").append(idx++).append(". ").append(option.text())
                                .append(" — ").append(voters.size())
                                .append(voters.size() == 1 ? " vote" : " votes")
                                .append(voterNote);
                    }
                    out.append('\n');
                }
            } else {
                out.append(data.text() != null ? data.text() : "").append('\n');
            }
            if (!deleted && data.attachment() != null) {
                Protocol.AttachmentMeta att = data.attachment();
                out.append("\n- Attachment (").append(att.kind()).append("): `")
                        .append(att.name()).append("` (").append(formatByteSize(att.sizeBytes())).append(")\n");
            }
            if (!deleted && data.preview() != null && data.preview().url() != null && !data.preview().url().isBlank()) {
                String label = nonBlank(data.preview().title());
                if (label.isEmpty()) label = nonBlank(data.preview().site());
                if (label.isEmpty()) label = data.preview().url();
                out.append("\n- Link: [").append(label).append("](").append(data.preview().url()).append(")\n");
            }
            if (!deleted && data.reactions() != null && !data.reactions().isEmpty()) {
                List<String> parts = new ArrayList<>();
                for (Map.Entry<String, List<String>> entry : data.reactions().entrySet()) {
                    if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                        parts.add(entry.getKey() + " (" + String.join(", ", entry.getValue()) + ")");
                    }
                }
                if (!parts.isEmpty()) {
                    out.append("\n- Reactions: ").append(String.join(", ", parts)).append('\n');
                }
            }
            out.append('\n');
        }
        return out.toString();
    }

    private String buildJsonTranscript(String exportedAt, List<Protocol.MessagePayload> items) throws IOException {
        List<Map<String, Object>> normalized = new ArrayList<>(items.size());
        for (Protocol.MessagePayload data : items) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", data.id());
            item.put("type", data.effectiveType());
            item.put("from", data.from());
            item.put("to", data.to());
            item.put("text", data.text() != null ? data.text() : "");
            item.put("time", data.time());
            item.put("edited", Boolean.TRUE.equals(data.edited()) && !Boolean.TRUE.equals(data.deleted()));
            item.put("deleted", Boolean.TRUE.equals(data.deleted()));
            item.put("reply", data.reply());
            item.put("preview", data.preview());
            item.put("reactions", data.reactions());
            item.put("seen", data.seen());
            if (!Boolean.TRUE.equals(data.deleted()) && data.poll() != null) {
                item.put("poll", data.poll());
            }
            if (!Boolean.TRUE.equals(data.deleted()) && data.attachment() != null) {
                item.put("attachment", data.attachment());
            }
            normalized.add(item);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", currentRoom);
        payload.put("exportedAt", exportedAt);
        payload.put("count", normalized.size());
        payload.put("messages", normalized);
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
    }

    void setWebSocketForTest(WebSocket webSocket) {
        resetSendQueue(webSocket);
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

    private void send(Object payload) throws Exception {
        String json = mapper.writeValueAsString(payload);
        WebSocket ws;
        boolean shouldPump = false;
        synchronized (sendLock) {
            ws = this.webSocket;
            if (ws == null) {
                throw new IOException("Not connected.");
            }
            sendQueue.addLast(json);
            if (!sendInFlight && !sendDraining) {
                shouldPump = true;
            }
        }
        if (shouldPump) {
            pumpSendQueue(ws);
        }
    }

    private void pumpSendQueue(WebSocket ws) {
        while (true) {
            String nextFrame;
            synchronized (sendLock) {
                if (sendDraining) {
                    sendRerunNeeded = true;
                    return;
                }
                if (ws != this.webSocket || sendInFlight) {
                    return;
                }
                nextFrame = sendQueue.pollFirst();
                if (nextFrame == null) {
                    return;
                }
                sendDraining = true;
                sendRerunNeeded = false;
                sendInFlight = true;
            }

            Throwable syncFailure = null;
            CompletableFuture<WebSocket> future = null;
            try {
                future = ws.sendText(nextFrame, true);
                if (future == null) {
                    future = CompletableFuture.completedFuture(ws);
                }
            } catch (Throwable err) {
                syncFailure = err;
            }

            if (syncFailure != null) {
                finishSend(ws, syncFailure);
            } else {
                future.whenComplete((ignored, err) -> finishSend(ws, err));
            }

            synchronized (sendLock) {
                sendDraining = false;
                if (!sendRerunNeeded) {
                    return;
                }
                sendRerunNeeded = false;
            }
        }
    }

    private void finishSend(WebSocket ws, Throwable err) {
        if (err != null) {
            reportSendFailure(ws, err);
        }
        boolean reenter = false;
        synchronized (sendLock) {
            if (ws != this.webSocket) {
                return;
            }
            sendInFlight = false;
            if (sendDraining) {
                sendRerunNeeded = true;
            } else if (!sendQueue.isEmpty()) {
                reenter = true;
            }
        }
        if (reenter) {
            pumpSendQueue(ws);
        }
    }

    private void resetSendQueue(WebSocket nextSocket) {
        synchronized (sendLock) {
            this.webSocket = nextSocket;
            sendQueue.clear();
            sendInFlight = false;
            sendDraining = false;
            sendRerunNeeded = false;
        }
    }

    private void clearSendQueueIfCurrent(WebSocket ws) {
        synchronized (sendLock) {
            if (ws == this.webSocket) {
                sendQueue.clear();
                sendInFlight = false;
                sendRerunNeeded = false;
            }
        }
    }

    private void reportSendFailure(WebSocket ws, Throwable err) {
        boolean isCurrent;
        synchronized (sendLock) {
            isCurrent = (ws == this.webSocket);
        }
        if (isCurrent) {
            Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
            printError("Failed to send message: " + errorDetail(cause));
        }
    }

    Protocol.JoinRequest joinPayload(String room, String username, String credential) {
        String normalizedRoom = Room.normalize(room);
        String targetRoom = normalizedRoom != null ? normalizedRoom : Room.DEFAULT_ROOM;
        String effectiveCred = credential != null ? credential : "";
        String storedPass = !effectiveCred.isBlank() ? effectiveCred : createPassword;
        if (storedPass != null && !storedPass.isEmpty()) {
            pendingRoomPasswords.put(targetRoom, storedPass);
        }
        return Protocol.JoinRequest.of(
                room, username, resolvedDeviceToken(), requestedLifetime, createPrivate, createPassword, credential, createE2ee);
    }

    private String resolvedDeviceToken() {
        String existing = cachedDeviceToken;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (cachedDeviceToken == null) {
                cachedDeviceToken = deviceToken();
            }
            return cachedDeviceToken;
        }
    }

    private void handleAttachCommand(String rawArg) {
        String[] parsed = splitLeadingPathAndRest(rawArg);
        if (parsed == null || parsed[0].isEmpty()) {
            System.out.println("Usage: /attach <file-path> [caption]");
            return;
        }
        Path path = Path.of(parsed[0]);
        if (!Files.isRegularFile(path)) {
            printError("File not found: " + parsed[0]);
            return;
        }
        try {
            long size = Files.size(path);
            if (size == 0) {
                printError("Attachment is empty.");
                return;
            }
            if (size > RoomAttachments.MAX_ATTACHMENT_BYTES) {
                printError("Files can be at most " + (RoomAttachments.MAX_ATTACHMENT_BYTES / (1024 * 1024)) + " MB.");
                return;
            }
            byte[] bytes = Files.readAllBytes(path);
            String filename = path.getFileName() != null ? path.getFileName().toString() : "attachment.bin";
            String mime = Files.probeContentType(path);
            uploadAttachmentViaHttp("file", filename, mime, null, parsed[1], bytes);
        } catch (IOException e) {
            printError("Could not read file: " + errorDetail(e));
        }
    }

    private void handleSnippetCommand(String rawArg) {
        if (rawArg == null || rawArg.isBlank()) {
            System.out.println("Usage: /snippet <file-path | text>");
            return;
        }
        String[] parsed = splitLeadingPathAndRest(rawArg);
        if (parsed != null && !parsed[0].isEmpty()) {
            Path candidate = Path.of(parsed[0]);
            if (Files.isRegularFile(candidate)) {
                try {
                    long size = Files.size(candidate);
                    if (size > RoomAttachments.MAX_SNIPPET_BYTES) {
                        printError("Snippets can be at most " + (RoomAttachments.MAX_SNIPPET_BYTES / 1024) + " KB.");
                        return;
                    }
                    byte[] bytes = Files.readAllBytes(candidate);
                    String filename = candidate.getFileName() != null ? candidate.getFileName().toString() : "snippet.txt";
                    String lang = inferSnippetLanguage(filename);
                    uploadAttachmentViaHttp("snippet", filename, "text/plain", lang, parsed[1], bytes);
                    return;
                } catch (IOException e) {
                    printError("Could not read snippet file: " + errorDetail(e));
                    return;
                }
            }
        }
        byte[] bytes = rawArg.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > RoomAttachments.MAX_SNIPPET_BYTES) {
            printError("Snippets can be at most " + (RoomAttachments.MAX_SNIPPET_BYTES / 1024) + " KB.");
            return;
        }
        uploadAttachmentViaHttp("snippet", "snippet.txt", "text/plain", "text", "", bytes);
    }

    private void uploadAttachmentViaHttp(String kind, String filename, String mime, String language,
                                         String caption, byte[] bytes) {
        try {
            URI uri = httpBaseUri().resolve("/attachments");
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", mime != null && !mime.isBlank() ? mime : "application/octet-stream")
                    .header("X-Wisp-Room", urlEncodeHeader(currentRoom))
                    .header("X-Wisp-User", urlEncodeHeader(me))
                    .header("X-Wisp-Token", resolvedDeviceToken())
                    .header("X-Wisp-Kind", urlEncodeHeader(kind))
                    .header("X-Wisp-Filename", urlEncodeHeader(filename))
                    .header("X-Wisp-Mime", urlEncodeHeader(mime != null ? mime : "application/octet-stream"));
            if (language != null && !language.isBlank()) {
                builder.header("X-Wisp-Language", urlEncodeHeader(language));
            }
            String whisperTarget;
            synchronized (whisperLock) {
                whisperTarget = whisperTo;
            }
            String effectiveCaption = caption;
            if (effectiveCaption != null && !effectiveCaption.isBlank()) {
                String captionKind = (whisperTarget != null && !whisperTarget.isBlank()) ? "pm" : "chat";
                effectiveCaption = prepareOutgoingText(currentRoom, captionKind, whisperTarget, effectiveCaption);
                if (effectiveCaption == null) {
                    return;
                }
                builder.header("X-Wisp-Caption", urlEncodeHeader(effectiveCaption));
            }
            if (whisperTarget != null && !whisperTarget.isBlank()) {
                builder.header("X-Wisp-To", urlEncodeHeader(whisperTarget));
            }
            HttpResponse<String> response = httpClient.send(
                    builder.POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                printHttpError("Upload failed", response.statusCode(), response.body());
            }
        } catch (Exception e) {
            printError("Upload failed: " + errorDetail(e));
        }
    }

    private void handleViewAttachmentCommand(String idToken) {
        Protocol.AttachmentMeta att = findAttachmentForMessage(idToken);
        if (att == null) {
            return;
        }
        if (!"snippet".equals(att.kind()) && (att.mimeType() == null || !att.mimeType().startsWith("text/"))) {
            printError("Only text/snippet attachments can be viewed in terminal. Use /download.");
            return;
        }
        byte[] bytes = fetchAttachmentBytes(att.id());
        if (bytes == null) {
            return;
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        printSystem("Snippet " + att.name() + " (" + formatByteSize(bytes.length) + "):");
        System.out.println(text);
    }

    private void handleDownloadAttachmentCommand(String rawArg) {
        String[] parsed = splitLeadingPathAndRest(rawArg);
        if (parsed == null || parsed[0].isEmpty()) {
            System.out.println("Usage: /download <#num|id> [output-path]");
            return;
        }
        Protocol.AttachmentMeta att = findAttachmentForMessage(parsed[0]);
        if (att == null) {
            return;
        }
        byte[] bytes = fetchAttachmentBytes(att.id());
        if (bytes == null) {
            return;
        }
        String destArg = stripOuterQuotes(parsed[1]);
        Path dest = destArg.isEmpty()
                ? Path.of(RoomAttachments.sanitizeFilename(att.name(), "attachment.bin"))
                : Path.of(destArg);
        try {
            if (dest.getParent() != null) {
                Files.createDirectories(dest.getParent());
            }
            Files.write(dest, bytes);
            printSystem("Saved " + att.name() + " (" + formatByteSize(bytes.length) + ") to " + dest.toAbsolutePath());
        } catch (IOException e) {
            printError("Could not save file: " + errorDetail(e));
        }
    }

    private Protocol.AttachmentMeta findAttachmentForMessage(String rawToken) {
        String targetId = resolveMessageId(rawToken);
        Protocol.MessagePayload targetMsg;
        synchronized (recentMessages) {
            targetMsg = recentMessages.get(targetId);
            if (targetMsg == null) {
                for (Protocol.MessagePayload pin : pinnedMessages) {
                    if (Objects.equals(pin.id(), targetId)) {
                        targetMsg = pin;
                        break;
                    }
                }
            }
        }
        if (targetMsg == null || Boolean.TRUE.equals(targetMsg.deleted()) || targetMsg.attachment() == null) {
            printError("Attachment not found for " + rawToken + ".");
            return null;
        }
        return targetMsg.attachment();
    }

    private byte[] fetchAttachmentBytes(String attachmentId) {
        try {
            URI uri = httpBaseUri().resolve(
                    "/attachments/" + URLEncoder.encode(attachmentId, StandardCharsets.UTF_8)
                            + "?room=" + URLEncoder.encode(currentRoom, StandardCharsets.UTF_8));
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .header("X-Wisp-Room", urlEncodeHeader(currentRoom))
                    .header("X-Wisp-User", urlEncodeHeader(me))
                    .header("X-Wisp-Token", resolvedDeviceToken())
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                String msg = response.body() != null ? new String(response.body(), StandardCharsets.UTF_8) : "";
                printHttpError("Download failed", response.statusCode(), msg);
                return null;
            }
            return response.body();
        } catch (Exception e) {
            printError("Download failed: " + errorDetail(e));
            return null;
        }
    }

    private void printHttpError(String action, int status, String body) {
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = mapper.readTree(body);
                if (node.hasNonNull("error")) {
                    printError(node.get("error").asText());
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        printError(action + " (HTTP " + status + ").");
    }

    private static String[] splitLeadingPathAndRest(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        char first = trimmed.charAt(0);
        if (first == '"' || first == '\'') {
            int end = trimmed.indexOf(first, 1);
            if (end > 1) {
                return new String[]{trimmed.substring(1, end), trimmed.substring(end + 1).trim()};
            }
        }
        int space = trimmed.indexOf(' ');
        if (space < 0) {
            return new String[]{trimmed, ""};
        }
        return new String[]{trimmed.substring(0, space), trimmed.substring(space + 1).trim()};
    }

    private static String stripOuterQuotes(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\""))
                || (s.startsWith("'") && s.endsWith("'")))) {
            return s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static String urlEncodeHeader(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String inferSnippetLanguage(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "text";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String formatByteSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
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
            List<Protocol.RoomSummary> rooms = mapper.readValue(response.body(), ROOM_SUMMARIES_TYPE);
            if (rooms.isEmpty()) {
                printSystem("No active public rooms.");
                return;
            }
            printSystem("Active public rooms:");
            for (Protocol.RoomSummary entry : rooms) {
                String lifetime = formatRoomLifetime(entry);
                System.out.println("  " + colorize(ANSI_SYSTEM, "#" + entry.room()) + " — " + entry.users() + " online" + lifetime);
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

    private static String formatRoomLifetime(Protocol.RoomSummary entry) {
        String expiresAt = entry.expiresAt();
        if (expiresAt != null) {
            try {
                long seconds = Math.max(0L, Duration.between(Instant.now(), Instant.parse(expiresAt)).getSeconds());
                long hours = seconds / 3600;
                long minutes = (seconds % 3600) / 60;
                return hours > 0 ? " (ends in " + hours + "h " + minutes + "m)" : " (ends in " + minutes + "m)";
            } catch (Exception ignored) {
            }
        }
        if ("last".equals(entry.lifetime())) {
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

    private String inviteUrl(String invite) {
        String scheme = "wss".equalsIgnoreCase(serverUri.getScheme()) ? "https" : "http";
        String authority = serverUri.getHost() + (serverUri.getPort() < 0 ? "" : ":" + serverUri.getPort());
        byte[] key = Boolean.TRUE.equals(roomE2eeEnabled.get(currentRoom)) ? roomKeys.get(currentRoom) : null;
        String fragment = key != null ? E2ee.formatFragment(currentRoom, E2ee.encodeKey(key)) : currentRoom;
        return scheme + "://" + authority + "/?invite=" + invite + "#" + fragment;
    }

    private void printInvites(List<String> invites) {
        if (invites == null || invites.isEmpty()) {
            System.out.println("No active invite links.");
            return;
        }
        for (String invite : invites) {
            System.out.println(inviteUrl(invite));
        }
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void handleBackgroundRoomMessage(Protocol.MessagePayload message) {
        if (Boolean.TRUE.equals(message.deleted())) {
            return;
        }
        String roomLabel = "#" + message.room();
        String from = message.from() != null ? message.from() : "unknown";
        String text = message.text() != null && !message.text().isBlank()
                ? message.text()
                : (message.attachment() != null ? "[Attachment: " + message.attachment().name() + "]" : "");
        if ("pm".equals(message.effectiveType())) {
            printSystem("[" + roomLabel + "] [PM from " + from + "] " + text);
        } else if (!Username.same(from, me) && mentionsMe(message.text())) {
            printSystem("[" + roomLabel + "] Mention from " + from + ": " + text);
        }
    }

    private void handleRoomMembershipNotice(String type, Protocol.NoticePayload notice) throws Exception {
        String targetRoom = notice != null && notice.room() != null && !notice.room().isBlank()
                ? notice.room()
                : currentRoom;
        joinedRooms.remove(targetRoom);
        roomKeys.remove(targetRoom);
        roomE2eeEnabled.remove(targetRoom);
        pendingRoomPasswords.remove(targetRoom);
        String text = notice != null && notice.text() != null ? notice.text() : "";
        if (!targetRoom.equals(currentRoom)) {
            if ("ended".equals(type) || "left".equals(type)) {
                printSystem(text);
            } else {
                printError(text);
            }
            return;
        }

        pendingSwitchRoom.set(null);
        String nextRoom;
        synchronized (joinedRooms) {
            nextRoom = joinedRooms.stream().findFirst().orElse(null);
        }
        if (nextRoom != null) {
            if ("ended".equals(type) || "left".equals(type)) {
                printSystem(text);
            } else {
                printError(text);
            }
            send(new Protocol.SimpleRoomRequest("focus", nextRoom));
            return;
        }

        joined = false;
        if ("ended".equals(type) || "replaced".equals(type) || "banned".equals(type)) {
            allowReconnect = false;
        }
        roomKeys.clear();
        roomE2eeEnabled.clear();
        pendingRoomPasswords.clear();
        clearSessionTransientState();
        if ("ended".equals(type) || "left".equals(type)) {
            printSystem(text);
        } else {
            printError(text);
        }
        if (("ended".equals(type) || "banned".equals(type)) && !snapshotHistory().isEmpty()) {
            printSystem("You can still run /export [md|json] [path] to save recent messages.");
        }
        if ("kicked".equals(type)) {
            System.out.println("Enter username to rejoin:");
        } else if ("banned".equals(type)) {
            System.out.println("Switch to another room with /join <room> or quit with /quit.");
        }
    }

    private void printBans(Protocol.BansPayload payload) {
        List<String> banned = payload != null && payload.bannedUsers() != null ? payload.bannedUsers() : List.of();
        if (banned.isEmpty()) {
            printSystem("No banned users in #" + currentRoom + ".");
            return;
        }
        printSystem("Banned users in #" + currentRoom + ": " + String.join(", ", banned));
    }

    private static byte[] parseOrDeriveKey(String roomName, String rawKeyOrPassphrase) {
        if (E2ee.isValidKey(rawKeyOrPassphrase)) {
            return E2ee.decodeKey(rawKeyOrPassphrase);
        }
        return E2ee.deriveKeyFromPassword(roomName, rawKeyOrPassphrase);
    }

    private String prepareOutgoingText(String room, String kind, String to, String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return "";
        }
        if (plaintext.length() > MessageGuard.MAX_TEXT) {
            System.out.println("Messages can be at most " + MessageGuard.MAX_TEXT + " characters.");
            return null;
        }
        if (!Boolean.TRUE.equals(roomE2eeEnabled.get(room))) {
            return plaintext;
        }
        byte[] key = roomKeys.get(room);
        if (key == null) {
            printError("E2EE key not loaded for #" + room + ". Run /e2ee key <key> or /e2ee pass <passphrase>.");
            return null;
        }
        try {
            return E2ee.encrypt(key, room, kind, me, to, plaintext);
        } catch (GeneralSecurityException e) {
            printError("Could not encrypt message: " + errorDetail(e));
            return null;
        }
    }

    private Protocol.MessagePayload decryptIncoming(Protocol.MessagePayload raw) {
        Protocol.MessagePayload msg = raw.normalized();
        if (Boolean.TRUE.equals(msg.deleted())) {
            return msg;
        }
        String msgRoom = msg.room() != null && !msg.room().isBlank() ? msg.room() : currentRoom;
        byte[] key = roomKeys.get(msgRoom);
        String nextText = msg.text();
        boolean changed = false;
        if (E2ee.isEnvelope(nextText)) {
            changed = true;
            if (key == null) {
                nextText = "[Encrypted message — unlock with /e2ee key or /e2ee pass]";
            } else {
                try {
                    nextText = E2ee.decrypt(key, msgRoom, msg.effectiveType(), msg.from(), msg.to(), nextText);
                } catch (GeneralSecurityException | IllegalArgumentException e) {
                    nextText = "[Encrypted message — wrong or missing E2EE key]";
                }
            }
        }
        Protocol.ReplySnapshot nextReply = msg.reply();
        if (nextReply != null && E2ee.isEnvelope(nextReply.text())) {
            changed = true;
            String decReply = E2ee.decryptReply(
                    key, msgRoom, msg.effectiveType(), msg.from(), msg.to(), nextReply.from(), nextReply.text());
            if (decReply == null) {
                nextReply = new Protocol.ReplySnapshot(nextReply.id(), nextReply.from(), "[Encrypted message]");
            } else {
                if (decReply.length() > 140) {
                    decReply = decReply.substring(0, 140);
                }
                nextReply = new Protocol.ReplySnapshot(nextReply.id(), nextReply.from(), decReply);
            }
        }
        if (!changed) {
            return msg;
        }
        return new Protocol.MessagePayload(
                msg.type(), msg.messageType(), msg.room(), msg.id(), msg.from(), msg.fromRole(),
                msg.to(), nextText, msg.time(), nextReply, msg.preview(), msg.edited(),
                msg.deleted(), msg.reactions(), msg.seen(), msg.poll(), msg.attachment());
    }

    private void handleE2eeCommand(String rawArg) throws Exception {
        String arg = rawArg == null ? "" : rawArg.trim();
        if (arg.isEmpty() || "status".equalsIgnoreCase(arg)) {
            boolean enabled = Boolean.TRUE.equals(roomE2eeEnabled.get(currentRoom));
            byte[] key = roomKeys.get(currentRoom);
            printSystem("E2EE in #" + currentRoom + ": " + (enabled ? "enabled" : "off")
                    + (key != null ? " (key loaded)" : " (no key loaded)"));
            return;
        }
        if ("on".equalsIgnoreCase(arg)) {
            if (!"owner".equals(role)) {
                printError("Only the room owner can enable or disable E2EE.");
                return;
            }
            if (!privateRoom) {
                printError("Enable room privacy first with /private [password], then run /e2ee on.");
                return;
            }
            byte[] key = roomKeys.computeIfAbsent(currentRoom, ignored -> E2ee.generateKey());
            roomE2eeEnabled.put(currentRoom, Boolean.TRUE);
            reDecryptBufferedMessages();
            printSystem("Share E2EE link fragment: #" + E2ee.formatFragment(currentRoom, E2ee.encodeKey(key)));
            send(new Protocol.PrivacyRequest("privacy", true, null, Boolean.TRUE));
            return;
        }
        if ("off".equalsIgnoreCase(arg)) {
            if (!"owner".equals(role)) {
                printError("Only the room owner can enable or disable E2EE.");
                return;
            }
            send(new Protocol.PrivacyRequest("privacy", privateRoom, null, Boolean.FALSE));
            return;
        }
        String lower = arg.toLowerCase(Locale.ROOT);
        if ("key".equals(lower)) {
            byte[] key = roomKeys.get(currentRoom);
            if (key == null) {
                printSystem("No E2EE key is loaded for #" + currentRoom + ". Set one with /e2ee key <key> or /e2ee pass <passphrase>.");
            } else {
                String encoded = E2ee.encodeKey(key);
                printSystem("Room key for #" + currentRoom + ": " + encoded + " (fragment: #"
                        + E2ee.formatFragment(currentRoom, encoded) + ")");
            }
            return;
        }
        if (lower.startsWith("key ")) {
            String keyStr = arg.substring(4).trim();
            if (keyStr.isEmpty()) {
                System.out.println("Usage: /e2ee key <base64url-key>");
                return;
            }
            try {
                byte[] decoded = E2ee.decodeKey(keyStr);
                roomKeys.put(currentRoom, decoded);
                int unlocked = reDecryptBufferedMessages();
                printSystem("E2EE key updated for #" + currentRoom
                        + (unlocked > 0 ? " (" + unlocked + " messages decrypted)." : "."));
            } catch (IllegalArgumentException e) {
                printError(e.getMessage());
            }
            return;
        }
        if (lower.startsWith("pass ")) {
            String pass = arg.substring(5).trim();
            if (pass.isEmpty()) {
                System.out.println("Usage: /e2ee pass <passphrase>");
                return;
            }
            roomKeys.put(currentRoom, E2ee.deriveKeyFromPassword(currentRoom, pass));
            int unlocked = reDecryptBufferedMessages();
            printSystem("Derived E2EE room key via PBKDF2 for #" + currentRoom
                    + (unlocked > 0 ? " (" + unlocked + " messages decrypted)." : "."));
            return;
        }
        System.out.println("Usage: /e2ee [on|off|key [base64url]|pass <passphrase>|status]");
    }

    private int reDecryptBufferedMessages() {
        int decrypted = 0;
        synchronized (recentMessages) {
            for (Map.Entry<String, Protocol.MessagePayload> entry : rawRecentMessages.entrySet()) {
                Protocol.MessagePayload raw = entry.getValue();
                Protocol.MessagePayload dec = decryptIncoming(raw);
                if (E2ee.isEnvelope(raw.text()) && dec.text() != null && !dec.text().startsWith("[Encrypted message")) {
                    decrypted++;
                }
                recentMessages.put(entry.getKey(), dec);
            }
            pinnedMessages.clear();
            for (Protocol.MessagePayload rawPin : rawPinnedMessages) {
                pinnedMessages.add(decryptIncoming(rawPin));
            }
        }
        return decrypted;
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
