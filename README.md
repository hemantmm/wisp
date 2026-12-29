# Wisp

**Real-time communication between your browser and terminal, powered by Java and WebSockets.**

Wisp is a lightweight, multi-room chat application with a browser interface and a Java-based terminal client. It supports real-time messaging, private conversations, room moderation, invite-only rooms, and configurable room lifetimes.

<p align="center">
  

https://github.com/user-attachments/assets/043593fe-f134-4a96-a733-5575784bb8b8


</p>

<p align="center">
  <sub>Hosted on Render's free tier — initial load may take ~30 seconds to wake up.</sub>
</p>

## Features

- **Real-time messaging:** Instant WebSocket communication with typing indicators, read receipts, and link previews.
- **In-room search, filters & transcript export:** Search messages locally (`Ctrl/Cmd+K` in the browser or `/search`), filter by whispers, mentions, or links, and export transcripts as Markdown or JSON.
- **Multi-room chat & simultaneous membership:** Join multiple channels over a single session (preserving owner/moderator roles across rooms), switch focus via sidebar or `/join`, receive real-time background `@mention` and whisper alerts, and route directly via `/#room` or `/r/room`.
- **Browser + CLI clients:** Full feature parity across modern web browsers and the Java terminal client.
- **Private conversations:** Direct whispers (`pm`), quoted reply snapshots, message editing, and live emoji reactions.
- **Room privacy & optional E2EE:** Create invite-only or password-protected private rooms with revocable invite links, plus optional client-side end-to-end encryption (`AES-256-GCM` with `PBKDF2-HMAC-SHA256` or URL-fragment `#room&key=...` keys in WebCrypto and Java `javax.crypto`) so the server only routes ciphertext for message bodies, whispers, replies, and edits.
- **Moderation:** Owner and moderator permissions to kick, mute/unmute, promote/demote, and delete public messages.
- **Configurable room lifetimes:** Rooms can expire after 1 hour, 24 hours, or automatically when the last person leaves. Timed rooms (1h / 24h) also close and wipe history if left empty for 15 minutes (or immediately when ended by the owner), and because history is stored in memory, a server restart clears all rooms and messages.
- **Reconnect handling:** Gracefully buffers transient disconnects so page refreshes don't drop active sessions.

## Tech Stack

- **Backend:** Java 17, Javalin
- **Communication:** WebSockets
- **Frontend:** HTML, CSS, Vanilla JavaScript (native ES modules: `state.js`, `connection.js`, `e2ee.js`, `modals.js`, `render.js`, `commands.js`, `rooms.js`, `app.js`)
- **Build:** Maven
- **Deployment:** Docker, Render

## Run Locally

Requires **Java 17+** and **Maven**:

```bash
mvn -q package
java -jar target/tcpchat-1.0.0.jar
```

Open [http://localhost:8080](http://localhost:8080) (defaults to `#general`), or visit [http://localhost:8080/#engineering](http://localhost:8080/#engineering) or [http://localhost:8080/r/engineering](http://localhost:8080/r/engineering) to join or create a custom room.

To run on a custom port if `8080` is in use:

```bash
java -jar target/tcpchat-1.0.0.jar 8081
```

### CLI Client

In another terminal:

```bash
# Connect to the default #general room:
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient

# Connect directly to a specific room (e.g. #engineering):
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient engineering

# Connect to a custom host, port, and room:
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient localhost 8080 engineering
```

#### CLI Commands

- `/join <room>` — join another channel simultaneously or focus a room you have already joined
- `/join <room> <invite-or-password>` — join a private room using its invite or password
- `/leave [room]` — leave the current or named room while staying connected to other joined rooms
- `/access <invite-or-password>` — retry a private-room join after entering your username
- `/private [password]` / `/public` — make the current room private or public (owner only; passwords must be 8–128 characters)
- `/e2ee [on|off|key [k]|pass <p>|status]` — enable, disable, or unlock client-side AES-256-GCM end-to-end encryption in private rooms (CLI `--e2ee` / `--e2ee-key` or `#room&key=...` URI fragment)
- `/topic [text|clear]` — view, set, or clear the room topic (owner and moderators may edit)
- `/pin <id>` / `/unpin <id>` / `/pins` — pin, unpin (up to 5 per room, owner/moderators), or view pinned messages
- `/invite` — create an invite link for a private room (owner only)
- `/invites` / `/revokeinvite <token>` — list or revoke invite links (owner only)
- `/room` — view current room and all joined channels
- `/rooms` — list active public rooms
- `/msg <user> <text>` — send a private whisper
- `/whisper <user|off>` — toggle sticky whisper mode in the CLI (auto-pauses if the recipient leaves)
- `/reply <id> <text>` — reply to a recent message (replies to whispers stay private)
- `/edit <id> <text>` — edit one of your messages
- `/delete <id>` — delete your message or a public message you are allowed to moderate
- `/react <id> <emoji>` — toggle a reaction on a message
- `/poll "Question?" "A" "B"` — create a live single-choice poll (`2`–`6` options; or `Q | A | B`)
- `/vote <id> <option>` — vote, switch, or toggle your vote on a poll (`1`-based option number in chat; clickable bars in browser)
- `/attach <path> [caption]` — upload an ephemeral image or file (up to 2 MB per file, 16 MB per room; wiped on delete or room end)
- `/snippet <path|text>` — upload an expandable code or log snippet (up to 256 KB; auto-triggered in browser on >2000-char pastes)
- `/view <id>` — expand and read an attached snippet in the terminal (or toggle **Expand** in browser)
- `/download <id> [path]` — download an attached file or image from the room
- `/kick <user>` — remove a user (they may rejoin)
- `/ban <user>` / `/unban <user>` / `/bans` — ban a user's account, device, and IP until unbanned, or list banned users (owner/moderators)
- `/mute <user>` / `/unmute <user>` — mute until unmuted or the room ends
- `/slow [seconds|off]` — view or set per-room slow mode cooldown (`0`–`300` seconds; moderators exempt)
- `/lock` / `/unlock` — toggle read-only room lock so only owner and moderators can send messages
- `/promote <user>` / `/demote <user>` — manage moderators (owner only)
- `/users` — list users in the current room
- `/search <query>` — search recent messages locally
- `/filter <all|whispers|mentions|links>` — filter recent messages
- `/export [md|json] [path]` — export recent room transcript to Markdown or JSON
- `/help` — display commands
- `/quit` — disconnect

Message IDs (`#num` or full ID) are shown alongside messages in the CLI and in the browser message toolbar; both clients support the same slash commands. In the browser, you can also mark a new room private when creating it or use the owner-only **Room access** controls to manage privacy and invite links.

## Deploy

The server listens on the `PORT` environment variable (defaulting to `8080` locally).

### Health & Metrics

- `GET /healthz` — Returns `Cache-Control: no-store` JSON (`{ status, uptimeSeconds, startedAt, checks: { server, schedulers } }`) with HTTP `200` when healthy or `503` when degraded/shutting down. `render.yaml` sets `healthCheckPath: /healthz`.
- `GET /metrics` — Returns `Cache-Control: no-store` aggregate operational counters (active public/private/E2EE rooms, WebSocket connections/memberships, message/edit/delete/attachment totals, and auth/rate-limit counters) with zero room names, usernames, or client IPs. Responds with Prometheus exposition text (`text/plain; version=0.0.4; charset=utf-8`) by default, or JSON via `?format=json` / `Accept: application/json`.

### Docker

```bash
docker build -t wisp .
docker run --rm -p 8080:8080 wisp
```

### Render

`render.yaml` is a Render Blueprint that builds the `Dockerfile` and deploys a web service named `wisp`:

1. Push this repository to GitHub (including `render.yaml` and `Dockerfile`).
2. In the Render dashboard, select **New** → **Blueprint** and choose your repository.
3. Apply the Blueprint to build and deploy the service.

The Blueprint defaults to Render's free instance, which spins down after ~15 minutes of inactivity and wakes on the next request.
