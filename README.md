# Wisp

Lightweight, real-time web & terminal chat over WebSockets. Create multi-channel rooms, broadcast messages, quote replies, react with emojis, and send private whispers. Disconnects are gracefully buffered so transient refreshes don't wipe active sessions.

## Features

- **Multi-Room / Channels**: Each channel maintains its own `RoomHistory`, user presence, and independent expiration timer.
- **URL Routing**: Direct links via URL hashes (`http://localhost:8080/#engineering`) or friendly paths (`http://localhost:8080/r/engineering`).
- **Dual Interface**: Full feature parity across modern browsers and terminal CLI clients.
- **Whispers & Reactions**: Direct private messages (`pm`), quoted reply snapshots, and live emoji reactions.
- **Room Moderation**: The room creator is its owner and can promote moderators. Owners can moderate any non-owner; moderators can moderate regular users. Kicks allow rejoining, mutes block posting, editing, and reactions until unmuted or room end, and moderation deletion applies to public messages.
- **Private Rooms & Invites**: Owners can make rooms invite-only with an optional password, issue and revoke invite links, and keep current members when enabling privacy. Private rooms are excluded from public room listings.
- **Configurable Lifetimes**: Choose 1 hour, 24 hours, or automatic teardown when the last person leaves.

## Run locally

Java 17+ and Maven:

```bash
mvn -q package
java -jar target/tcpchat-1.0.0.jar
```

Open [http://localhost:8080](http://localhost:8080) (defaults to `#general`), or visit [http://localhost:8080/#engineering](http://localhost:8080/#engineering) (or [http://localhost:8080/r/engineering](http://localhost:8080/r/engineering)) to join or create a custom room.

### CLI client

In another terminal:

```bash
# Connect to default #general room:
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient

# Connect directly to a specific room (e.g. #engineering):
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient engineering

# Connect to custom host, port, and room:
java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient localhost 8080 engineering
```

CLI commands:
- `/join <room>` — switch or create another channel
- `/join <room> <invite-or-password>` — join a private room using its invite or password
- `/access <invite-or-password>` — retry a private-room join after entering your username
- `/private [password]` / `/public` — make the current room private or public (owner only); passwords must be 8–128 characters
- `/invite` — create an invite link for a private room (owner only)
- `/invites` / `/revokeinvite <token>` — list or revoke invite links (owner only)
- `/room` — view current room
- `/msg <user> <text>` — send private whisper
- `/reply <id> <text>` — reply to a recent message; replies to whispers stay private
- `/edit <id> <text>` — edit one of your messages
- `/delete <id>` — delete your message or a public message you are allowed to moderate
- `/react <id> <emoji>` — toggle a reaction on a message
- `/kick <user>` — remove a user (they may rejoin)
- `/mute <user>` / `/unmute <user>` — mute until unmuted or the room ends
- `/promote <user>` / `/demote <user>` — manage moderators (owner only)
- `/users` — list users in current room
- `/help` — display commands
- `/quit` — disconnect

Message IDs are shown alongside messages; use the full ID with these commands.
In the browser, mark a new room private when creating it, or use the owner-only Room access controls to change privacy and manage invite links. Anyone holding an invite link can join until it is revoked; share invite URLs carefully.

Use another port if 8080 is taken:

```bash
java -jar target/tcpchat-1.0.0.jar 8081
```

## Deploy / host

The app listens on `PORT`. Render sets that for you. Locally it stays on 8080.

### Docker

```bash
docker build -t wisp .
docker run --rm -p 8080:8080 wisp
```

### Render

`render.yaml` is a Render Blueprint. It builds the Dockerfile and runs a web service named `wisp`.

1. Delete the Fly app so it stops billing and serving the old site. In a terminal where `fly` works:

   ```bash
   fly apps destroy tcpchat
   ```

   Confirm the name when Fly asks. This cannot be undone.

2. Push this folder to GitHub, including `render.yaml` and `Dockerfile`.
3. In the Render dashboard, choose **New** → **Blueprint**, then select that repo.
4. Apply the Blueprint. The first deploy builds the image. When the service is **Live**, open its `onrender.com` URL in two browsers.

The Blueprint uses the free instance. It sleeps after about 15 minutes with no traffic, and the next visit waits while it wakes. Upgrade the instance in the Render dashboard if the room should stay up.

Do not add a Fly deploy again. `fly.toml` is not part of this project.
