const joinScreen = document.getElementById("join-screen");
const chatScreen = document.getElementById("chat-screen");
const joinForm = document.getElementById("join-form");
const usernameInput = document.getElementById("username");
const roomInput = document.getElementById("room-input");
const joinEyebrow = document.getElementById("join-eyebrow");
const joinError = document.getElementById("join-error");
const userList = document.getElementById("user-list");
const messages = document.getElementById("messages");
const composer = document.getElementById("composer");
const textInput = document.getElementById("text");
const meLabel = document.getElementById("me");
const roomTitle = document.getElementById("room-title");
const roomClock = document.getElementById("room-clock");
const roomHint = document.getElementById("room-hint");
const peopleToggle = document.getElementById("people-toggle");
const sidebarClose = document.getElementById("sidebar-close");
const scrim = document.getElementById("scrim");
const onlineCount = document.getElementById("online-count");
const onlinePill = document.getElementById("online-pill");
const leaveButton = document.getElementById("leave");
const nameFields = document.getElementById("name-fields");
const resumeCopy = document.getElementById("resume-copy");
const resumeName = document.getElementById("resume-name");
const joinSubmit = document.getElementById("join-submit");
const lifetimePicker = document.getElementById("lifetime");
const roomStatus = document.getElementById("room-status");
const typingLine = document.getElementById("typing");
const composeContext = document.getElementById("compose-context");
const composeLabel = document.getElementById("compose-label");
const composeCancel = document.getElementById("compose-cancel");
const sendButton = document.querySelector("#composer button[type=submit]");
const sidebarRoomName = document.getElementById("sidebar-room-name");
const copyLinkBtn = document.getElementById("copy-link");
const newRoomBtn = document.getElementById("new-room-btn");
const activeRoomsList = document.getElementById("active-rooms");
const makePrivateInput = document.getElementById("make-private");
const joinPasswordWrap = document.getElementById("join-password-wrap");
const joinPasswordInput = document.getElementById("join-password");
const roomAccess = document.getElementById("room-access");
const privacyToggle = document.getElementById("privacy-toggle");
const changePasswordButton = document.getElementById("change-password");
const createInviteButton = document.getElementById("create-invite");
const refreshInvitesButton = document.getElementById("refresh-invites");
const inviteList = document.getElementById("invite-list");

const HEARTBEAT_MS = 2000;
const NAME_KEY = "wisp.username";
const TOKEN_KEY = "wisp.token";
const USERNAME_PATTERN = /^[A-Za-z0-9_]{1,20}$/;
const ROOM_PATTERN = /^[A-Za-z0-9_-]{1,30}$/;
const MAX_TEXT = 2000;
const REACTIONS = ["👍", "❤️", "😂", "😮", "😢", "🎉"];
const GROUP_WINDOW_MS = 2 * 60 * 1000;
const URL_PATTERN = /https?:\/\/[^\s<]+/gi;

let socket;
let me = "";
let myRole = "member";
let userRoles = {};
let mutedUsers = new Set();
let currentRoom = "general";
let whisperTo = null;
let pendingUsername = "";
let onlineUsers = [];
let stayInRoom = false;
let joined = false;
let heartbeatTimer;
let reconnectTimer;
let reconnectAttempt = 0;
let lastSystem = "";
let replyTo = null;
let editingId = null;
let lastTypingSent = 0;
const typingUntil = new Map();
let seenTimer;
const pendingSeen = new Set();
let pendingLifetime = "1h";
let joinOnOpen = false;
let roomExpiresAt = null;
let roomPrivate = false;
let roomHasPassword = false;
let pendingPrivateRoom = false;
let pendingRoomPassword = "";
let clockTimer;
let roomOfferTimer;

function getRoomFromUrl() {
  const hash = (location.hash || "").replace(/^#\/?/, "").trim();
  return hash || "general";
}

function normalizeRoom(name) {
  if (!name) return "general";
  const clean = name.replace(/^#/, "").trim().toLowerCase();
  return ROOM_PATTERN.test(clean) ? clean : "general";
}

function wsUrl() {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  return `${proto}://${location.host}/ws`;
}

function joinPayload(room, username) {
  const payload = {
    type: "join",
    room,
    username,
    token: deviceToken(),
    lifetime: pendingLifetime
  };
  const invite = new URLSearchParams(location.search).get("invite");
  if (invite) payload.invite = invite;
  if (pendingRoomPassword) payload.password = pendingRoomPassword;
  if (pendingPrivateRoom) payload.privateRoom = true;
  return payload;
}

function startHeartbeat() {
  stopHeartbeat();
  heartbeatTimer = setInterval(() => {
    if (socket && socket.readyState === WebSocket.OPEN) {
      send({ type: "ping" });
    }
  }, HEARTBEAT_MS);
}

function stopHeartbeat() {
  clearInterval(heartbeatTimer);
  heartbeatTimer = undefined;
}

function connect() {
  if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) {
    return;
  }
  socket = new WebSocket(wsUrl());
  socket.addEventListener("open", () => {
    reconnectAttempt = 0;
    startHeartbeat();
    const name = lockedName() || me || pendingUsername;
    if (name && (stayInRoom || joinOnOpen)) {
      joinOnOpen = false;
      send(joinPayload(currentRoom, name));
    }
  });
  socket.addEventListener("message", (event) => {
    handle(JSON.parse(event.data));
  });
  socket.addEventListener("close", () => {
    stopHeartbeat();
    if (stayInRoom) {
      scheduleReconnect();
    }
  });
}

function scheduleReconnect() {
  if (reconnectTimer) return;
  reconnectAttempt += 1;
  const delay = Math.min(400 * reconnectAttempt, 4000);
  addSystem("Connection lost. Reconnecting…");
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null;
    connect();
  }, delay);
}

function send(payload) {
  if (socket && socket.readyState === WebSocket.OPEN) {
    socket.send(JSON.stringify(payload));
  }
}

function showJoinError(text) {
  joinError.hidden = false;
  joinError.textContent = text;
}

function openPeople() {
  chatScreen.classList.add("people-open");
  scrim.hidden = false;
}

function closePeople() {
  chatScreen.classList.remove("people-open");
  scrim.hidden = true;
}

function handle(data) {
  switch (data.type) {
    case "pong":
      break;
    case "error":
      if (!joined) {
        stayInRoom = false;
        showJoinScreen();
        showJoinError(data.text);
      } else {
        addSystem(data.text);
      }
      break;
    case "welcome":
      joined = true;
      me = data.username;
      myRole = data.role || "member";
      roomPrivate = Boolean(data.private);
      roomHasPassword = Boolean(data.hasPassword);
      currentRoom = data.room || currentRoom;
      location.hash = currentRoom;
      const currentUrl = new URL(location.href);
      if (currentUrl.searchParams.has("invite")) {
        currentUrl.searchParams.delete("invite");
        history.replaceState(null, "", currentUrl);
      }
      stayInRoom = true;
      pendingUsername = data.username;
      pendingPrivateRoom = false;
      pendingRoomPassword = "";
      joinPasswordInput.value = "";
      localStorage.setItem(NAME_KEY, me);
      stopRoomOffer();
      joinScreen.hidden = true;
      chatScreen.hidden = false;
      meLabel.textContent = me;
      if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
      document.title = `#${currentRoom} — Wisp`;
      setTarget(null);
      renderUsers(data.users || [], data.roles || {}, data.mutedUsers || []);
      messages.replaceChildren();
      applyRoom(data);
      updateRoomAccessControls();
      if (!data.reconnected) {
        addSystem(`Welcome, ${me} to #${currentRoom}.`);
      }
      for (const item of data.history || []) {
        renderMessage(item);
        noteSeen(item);
      }
      textInput.focus();
      refreshActiveRooms();
      break;
    case "ended":
      if (data.room && data.room !== currentRoom) {
        break;
      }
      joined = false;
      stayInRoom = false;
      stopClock();
      messages.replaceChildren();
      showJoinScreen();
      roomStatus.hidden = false;
      roomStatus.textContent = data.text;
      refreshActiveRooms();
      break;
    case "users":
      renderUsers(data.users || [], data.roles || {}, data.mutedUsers || []);
      refreshActiveRooms();
      break;
    case "system":
      addSystem(data.text);
      break;
    case "privacy":
      if (data.room && data.room !== currentRoom) break;
      roomPrivate = Boolean(data.private);
      roomHasPassword = Boolean(data.hasPassword);
      updateRoomAccessControls();
      refreshActiveRooms();
      break;
    case "invite-created":
      if (data.room === currentRoom && data.invite) copyInviteLink(data.invite);
      break;
    case "invites":
      if (data.room === currentRoom) renderInvites(data.invites || []);
      break;
    case "invite-revoked":
      if (data.room === currentRoom) send({ type: "list-invites" });
      break;
    case "kicked":
      if (data.room && data.room !== currentRoom) break;
      joined = false;
      stayInRoom = false;
      whisperTo = null;
      messages.replaceChildren();
      showJoinScreen();
      showJoinError(data.text || "You were removed from this room.");
      break;
    case "chat":
    case "pm":
    case "update":
      renderMessage(data);
      noteSeen(data);
      break;
    case "typing":
      showTyping(data.from, data.to);
      break;
    default:
      break;
  }
}

function initial(name) {
  const letter = [...String(name || "?")][0] || "?";
  return letter.toUpperCase();
}

function addPerson(target, avatarText, label, className) {
  const item = document.createElement("li");
  item.dataset.target = target;
  if (className) {
    item.className = className;
  }
  const avatar = document.createElement("span");
  avatar.className = target === "" ? "avatar room" : "avatar";
  avatar.textContent = avatarText;
  const caption = document.createElement("span");
  caption.textContent = label;
  item.append(avatar, caption);
  userList.append(item);
  return item;
}

function roleFor(name) {
  const entry = Object.entries(userRoles).find(([username]) => sameName(username, name));
  return entry ? entry[1] : "member";
}

function renderUsers(users, roles = {}, muted = []) {
  const safeUsers = (users || []).filter((name) => USERNAME_PATTERN.test(name));
  onlineUsers = safeUsers;
  userRoles = roles && typeof roles === "object" ? roles : {};
  mutedUsers = new Set((muted || []).map((name) => String(name).toLowerCase()));
  myRole = roleFor(me);
  onlineCount.textContent = String(safeUsers.length);
  userList.replaceChildren();

  const everyone = addPerson("", "All", `Everyone (#${currentRoom})`, whisperTo ? "" : "active");
  everyone.addEventListener("click", () => setTarget(null));

  for (const name of safeUsers) {
    const classes = [];
    if (sameName(name, me)) classes.push("you");
    if (sameName(whisperTo, name)) classes.push("active");
    const userRole = roleFor(name);
    const isMuted = mutedUsers.has(name.toLowerCase());
    const caption = sameName(name, me) ? `${name} (you)` : name;
    const item = addPerson(name, initial(name), caption, classes.join(" "));
    if (userRole !== "member" || isMuted) {
      const badge = document.createElement("small");
      badge.className = "user-role";
      badge.textContent = [userRole === "owner" ? "Owner" : userRole === "moderator" ? "Mod" : "", isMuted ? "Muted" : ""]
        .filter(Boolean).join(" · ");
      item.append(badge);
    }
    if (!sameName(name, me)) {
      item.addEventListener("click", () => setTarget(name));
    }
    addModerationControls(item, name, userRole, isMuted);
  }
}

function updateRoomAccessControls() {
  roomAccess.hidden = myRole !== "owner";
  privacyToggle.textContent = roomPrivate ? "Make public" : "Make private";
  changePasswordButton.hidden = !roomPrivate;
  createInviteButton.hidden = !roomPrivate;
  refreshInvitesButton.hidden = !roomPrivate;
  copyLinkBtn.hidden = roomPrivate;
  if (!roomPrivate) inviteList.replaceChildren();
}

function inviteUrl(token) {
  const url = new URL(location.origin);
  url.searchParams.set("invite", token);
  url.hash = currentRoom;
  return url.toString();
}

async function copyInviteLink(token) {
  const url = inviteUrl(token);
  try {
    await navigator.clipboard.writeText(url);
    addSystem("Invite link copied. Anyone with it can join until it is revoked.");
  } catch {
    prompt("Copy this room invite link:", url);
  }
}

function renderInvites(tokens) {
  inviteList.replaceChildren();
  for (const token of tokens) {
    const item = document.createElement("li");
    const copy = document.createElement("button");
    copy.type = "button";
    copy.textContent = "Copy invite link";
    copy.addEventListener("click", () => copyInviteLink(token));
    const revoke = document.createElement("button");
    revoke.type = "button";
    revoke.textContent = "Revoke";
    revoke.addEventListener("click", () => send({ type: "revoke-invite", invite: token }));
    item.append(copy, revoke);
    inviteList.append(item);
  }
}

function addModerationControls(item, name, userRole, isMuted) {
  if (myRole !== "owner" && myRole !== "moderator") return;
  if (sameName(name, me)) return;
  if (myRole === "moderator" && userRole !== "member") return;

  const controls = document.createElement("span");
  controls.className = "user-moderation";
  const addControl = (label, type, confirmText) => {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = label;
    button.addEventListener("click", (event) => {
      event.stopPropagation();
      if (confirmText && !confirm(confirmText)) return;
      send({ type, to: name });
    });
    controls.append(button);
  };
  addControl("Kick", "kick", `Remove ${name} from #${currentRoom}? They can rejoin.`);
  addControl(isMuted ? "Unmute" : "Mute", isMuted ? "unmute" : "mute");
  if (myRole === "owner") {
    addControl(userRole === "moderator" ? "Demote" : "Promote", userRole === "moderator" ? "demote" : "promote");
  }
  item.append(controls);
}

function setTarget(name) {
  whisperTo = name;
  if (name) {
    roomTitle.textContent = name;
    roomHint.textContent = `Private · only ${name} will see this.`;
    textInput.placeholder = `Message ${name}`;
  } else {
    roomTitle.textContent = `#${currentRoom}`;
    roomHint.textContent = `Messages go to everyone in #${currentRoom}.`;
    textInput.placeholder = `Message #${currentRoom}`;
  }
  for (const item of userList.children) {
    const target = item.dataset.target || "";
    item.classList.toggle("active", name ? sameName(target, name) : target === "");
  }
  closePeople();
  textInput.focus();
}

function switchRoom(rawTarget) {
  const target = normalizeRoom(rawTarget);
  if (!target) return;
  if (joined && target === currentRoom) return;
  currentRoom = target;
  location.hash = currentRoom;
  if (roomInput) roomInput.value = currentRoom;
  if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
  document.title = `#${currentRoom} — Wisp`;
  whisperTo = null;
  pendingPrivateRoom = false;
  pendingRoomPassword = "";
  joinPasswordInput.value = "";

  if (joined) {
    messages.replaceChildren();
    setTarget(null);
    send({ type: "join", room: currentRoom, username: me, token: deviceToken(), lifetime: pendingLifetime });
  } else {
    refreshRoomOffer();
  }
}

function addSystem(text) {
  if (text === lastSystem) return;
  lastSystem = text;
  const item = document.createElement("li");
  item.className = "system";
  item.textContent = text;
  messages.append(item);
  item.scrollIntoView({ block: "end" });
}

function formatTime(iso) {
  const date = iso ? new Date(iso) : new Date();
  if (Number.isNaN(date.getTime())) {
    return new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  }
  return date.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

function messageKind(data) {
  return data.messageType || data.type;
}

function closeMessageToolbars(except = null) {
  for (const open of messages.querySelectorAll("li.msg.toolbar-open, li.msg.picker-open")) {
    if (open !== except) {
      open.classList.remove("toolbar-open", "picker-open");
    }
  }
}

function parseTimeMs(iso) {
  const ms = iso ? Date.parse(iso) : NaN;
  return Number.isNaN(ms) ? Date.now() : ms;
}

function shouldGroupMessages(prev, curr) {
  if (!prev || !curr) return false;
  if (!prev.classList.contains("msg") || !curr.classList.contains("msg")) return false;
  if (prev.dataset.deleted === "true" || curr.dataset.deleted === "true") return false;
  if (!sameName(prev.dataset.from, curr.dataset.from)) return false;
  if (prev.dataset.kind !== curr.dataset.kind) return false;
  if (prev.dataset.peer !== curr.dataset.peer) return false;
  const prevMs = Number(prev.dataset.timeMs);
  const currMs = Number(curr.dataset.timeMs);
  return Number.isFinite(prevMs) && Number.isFinite(currMs)
    && currMs >= prevMs && currMs - prevMs <= GROUP_WINDOW_MS;
}

function refreshGroupingAround(item) {
  if (!item) return;
  const prev = item.previousElementSibling;
  const next = item.nextElementSibling;
  const groupWithPrev = shouldGroupMessages(prev, item);
  item.classList.toggle("grouped", groupWithPrev);
  if (prev && prev.classList.contains("msg")) {
    prev.classList.toggle("grouped-continued", groupWithPrev);
  }
  const groupWithNext = shouldGroupMessages(item, next);
  item.classList.toggle("grouped-continued", groupWithNext);
  if (next && next.classList.contains("msg")) {
    next.classList.toggle("grouped", groupWithNext);
  }
}

function renderMessage(data) {
  lastSystem = "";
  const kind = messageKind(data);
  let item = data.id ? messages.querySelector(`[data-id="${CSS.escape(data.id)}"]`) : null;
  const created = !item;
  if (!item) {
    item = document.createElement("li");
    if (data.id) item.dataset.id = data.id;
  }
  item.className = sameName(data.from, me) ? "msg mine" : "msg theirs";
  if (kind === "pm") item.classList.add("pm");
  if (data.edited && !data.deleted) item.classList.add("edited");
  item.dataset.from = data.from || "";
  item.dataset.kind = kind;
  item.dataset.peer = kind === "pm"
    ? String(sameName(data.from, me) ? (data.to || "") : (data.from || "")).toLowerCase()
    : "";
  item.dataset.timeMs = String(parseTimeMs(data.time));
  item.dataset.deleted = data.deleted ? "true" : "false";
  item.replaceChildren();

  if (!data.deleted) {
    item.append(messageToolbar(data, item));
  }

  const meta = document.createElement("span");
  meta.className = "meta";
  meta.textContent = kind === "pm"
    ? sameName(data.from, me)
      ? `whisper to ${data.to}`
      : `whisper from ${data.from}`
    : data.from;
  item.append(meta);

  if (data.reply) {
    const quote = document.createElement("span");
    quote.className = "quote";
    quote.textContent = `${data.reply.from}: ${data.reply.text}`;
    item.append(quote);
  }

  const body = document.createElement("span");
  body.className = data.deleted ? "body deleted" : "body";
  if (data.deleted) {
    body.textContent = "This message was deleted";
  } else {
    appendTextWithLinks(body, data.text || "");
  }
  item.append(body);

  if (!data.deleted && data.preview && /^https?:\/\//.test(data.preview.url || "")) {
    item.append(previewCard(data.preview));
  }
  if (!data.deleted) {
    const reactions = reactionRow(data);
    if (reactions) item.append(reactions);
  }

  const time = document.createElement("time");
  time.className = "time";
  time.dateTime = data.time || new Date().toISOString();
  time.textContent = formatTime(data.time) + (data.edited && !data.deleted ? " · edited" : "");
  item.title = time.textContent;
  item.append(time);

  const seen = (data.seen || []).filter((name) => !sameName(name, data.from));
  if (seen.length) {
    const receipt = document.createElement("span");
    receipt.className = "seen";
    receipt.textContent = `Seen by ${seen.join(", ")}`;
    item.append(receipt);
  }

  if (created) messages.append(item);
  refreshGroupingAround(item);
  if (created) item.scrollIntoView({ block: "end" });
}

function appendTextWithLinks(parent, text) {
  URL_PATTERN.lastIndex = 0;
  let last = 0;
  for (const match of text.matchAll(URL_PATTERN)) {
    if (match.index > last) {
      parent.append(document.createTextNode(text.slice(last, match.index)));
    }
    const url = match[0].replace(/[.,!?;:)]+$/, "");
    if (/^https?:\/\//i.test(url)) {
      const link = document.createElement("a");
      link.href = url;
      link.textContent = url;
      link.target = "_blank";
      link.rel = "noopener noreferrer";
      parent.append(link);
    } else {
      parent.append(document.createTextNode(match[0]));
    }
    last = match.index + match[0].length;
  }
  if (last < text.length) parent.append(document.createTextNode(text.slice(last)));
}

function previewCard(preview) {
  const card = document.createElement("a");
  card.className = "preview";
  card.href = preview.url;
  card.target = "_blank";
  card.rel = "noopener noreferrer";
  if (typeof preview.image === "string" && preview.image.startsWith("https://")) {
    const image = document.createElement("img");
    image.alt = "";
    image.referrerPolicy = "no-referrer";
    image.src = preview.image;
    card.append(image);
  }
  const title = document.createElement("strong");
  title.textContent = preview.title || preview.site || preview.url;
  card.append(title);
  if (preview.description) {
    const description = document.createElement("span");
    description.textContent = preview.description;
    card.append(description);
  }
  return card;
}

function reactionRow(data) {
  const reactions = data.reactions || {};
  const ordered = [
    ...REACTIONS.filter((emoji) => Array.isArray(reactions[emoji]) && reactions[emoji].length),
    ...Object.keys(reactions).filter((emoji) => !REACTIONS.includes(emoji) && Array.isArray(reactions[emoji]) && reactions[emoji].length)
  ];
  if (!ordered.length) return null;

  const row = document.createElement("div");
  row.className = "reactions";
  for (const emoji of ordered) {
    const people = reactions[emoji];
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = `${emoji} ${people.length}`;
    button.title = people.join(", ");
    if (people.some((name) => sameName(name, me))) button.classList.add("mine");
    button.addEventListener("click", () => send({ type: "react", id: data.id, emoji }));
    row.append(button);
  }
  return row;
}

function messageToolbar(data, item) {
  const bar = document.createElement("div");
  bar.className = "msg-toolbar";
  bar.setAttribute("role", "toolbar");
  bar.setAttribute("aria-label", "Message actions");

  const reactBtn = document.createElement("button");
  reactBtn.type = "button";
  reactBtn.className = "toolbar-btn react-trigger";
  reactBtn.textContent = "☺+";
  reactBtn.setAttribute("aria-label", "Add reaction");
  reactBtn.title = "React";
  reactBtn.addEventListener("click", (event) => {
    event.stopPropagation();
    const opening = !item.classList.contains("picker-open");
    closeMessageToolbars(item);
    item.classList.toggle("picker-open", opening);
    item.classList.toggle("toolbar-open", opening);
  });
  bar.append(reactBtn);

  const picker = document.createElement("div");
  picker.className = "react-picker";
  const reactions = data.reactions || {};
  for (const emoji of REACTIONS) {
    const people = reactions[emoji] || [];
    const btn = document.createElement("button");
    btn.type = "button";
    btn.textContent = emoji;
    btn.setAttribute("aria-label", `React with ${emoji}`);
    if (people.some((name) => sameName(name, me))) btn.classList.add("mine");
    btn.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      send({ type: "react", id: data.id, emoji });
    });
    picker.append(btn);
  }
  bar.append(picker);

  const reply = document.createElement("button");
  reply.type = "button";
  reply.className = "toolbar-btn";
  reply.textContent = "Reply";
  reply.addEventListener("click", (event) => {
    event.stopPropagation();
    closeMessageToolbars();
    startReply(data);
  });
  bar.append(reply);

  if (sameName(data.from, me)) {
    const edit = document.createElement("button");
    edit.type = "button";
    edit.className = "toolbar-btn";
    edit.textContent = "Edit";
    edit.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      startEdit(data);
    });
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "toolbar-btn danger";
    remove.textContent = "Delete";
    remove.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      if (!data.id) {
        addSystem("This message cannot be deleted.");
        return;
      }
      send({ type: "delete", id: data.id });
    });
    bar.append(edit, remove);
  } else if (messageKind(data) === "chat"
      && (myRole === "owner" || (myRole === "moderator" && roleFor(data.from) === "member"))) {
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "toolbar-btn danger";
    remove.textContent = "Mod delete";
    remove.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      send({ type: "delete", id: data.id });
    });
    bar.append(remove);
  }
  return bar;
}

function startReply(data) {
  editingId = null;
  replyTo = { id: data.id, from: data.from, text: data.text || "" };
  composeContext.hidden = false;
  composeLabel.textContent = `Replying to ${data.from}`;
  textInput.focus();
}

function startEdit(data) {
  if (!data.id) {
    addSystem("This message cannot be edited.");
    return;
  }
  replyTo = null;
  editingId = data.id;
  textInput.value = data.text || "";
  composeContext.hidden = false;
  composeLabel.textContent = "Editing your message. Change it, then press Save.";
  sendButton.textContent = "Save";
  textInput.focus();
  textInput.select();
  document.getElementById("composer").scrollIntoView({ block: "end" });
}

function clearComposeContext() {
  replyTo = null;
  editingId = null;
  composeContext.hidden = true;
  composeLabel.textContent = "";
  sendButton.textContent = "Send";
}

function noteSeen(data) {
  if (!data.id || data.deleted || sameName(data.from, me)) return;
  if ((data.seen || []).some((name) => sameName(name, me))) return;
  pendingSeen.add(data.id);
  clearTimeout(seenTimer);
  seenTimer = setTimeout(() => {
    const ids = [...pendingSeen].slice(0, 30);
    pendingSeen.clear();
    if (ids.length) send({ type: "seen", ids });
  }, 400);
}

function showTyping(from, to) {
  if (!from || sameName(from, me)) return;
  if (whisperTo) {
    if (!sameName(from, whisperTo)) return;
  } else if (to) {
    return;
  }
  typingUntil.set(from, Date.now() + 3000);
  renderTyping();
}

function renderTyping() {
  const now = Date.now();
  const names = [...typingUntil.entries()].filter(([, until]) => until > now).map(([name]) => name);
  for (const [name, until] of typingUntil) {
    if (until <= now) typingUntil.delete(name);
  }
  if (!names.length) {
    typingLine.hidden = true;
    typingLine.textContent = "";
    return;
  }
  typingLine.hidden = false;
  typingLine.textContent = names.length === 1 ? `${names[0]} is typing…` : `${names.join(", ")} are typing…`;
  setTimeout(renderTyping, 1000);
}

function lockedName() {
  return localStorage.getItem(NAME_KEY) || "";
}

function sameName(left, right) {
  return String(left || "").toLowerCase() === String(right || "").toLowerCase();
}

function deviceToken() {
  let token = localStorage.getItem(TOKEN_KEY);
  if (!token) {
    token = crypto.randomUUID();
    localStorage.setItem(TOKEN_KEY, token);
  }
  return token;
}

function showJoinScreen() {
  const name = lockedName();
  joinError.hidden = true;
  joinScreen.hidden = false;
  chatScreen.hidden = true;
  stopClock();
  if (roomInput) {
    roomInput.value = currentRoom;
  }
  if (joinEyebrow) {
    joinEyebrow.textContent = `Room #${currentRoom}`;
  }
  if (name) {
    usernameInput.removeAttribute("required");
    nameFields.hidden = true;
    resumeCopy.hidden = false;
    resumeName.textContent = name;
  } else {
    usernameInput.required = true;
    nameFields.hidden = false;
    resumeCopy.hidden = true;
  }
  refreshRoomOffer();
  stopRoomOffer();
  roomOfferTimer = setInterval(refreshRoomOffer, 5000);
}

function selectedLifetime() {
  const picked = document.querySelector("input[name=lifetime]:checked");
  return picked ? picked.value : "1h";
}

function stopRoomOffer() {
  clearInterval(roomOfferTimer);
  roomOfferTimer = undefined;
}

async function refreshRoomOffer() {
  let room;
  try {
    room = await (await fetch(`/room?name=${encodeURIComponent(currentRoom)}`)).json();
  } catch (error) {
    return;
  }
  if (joined) {
    return;
  }
  if (joinEyebrow) {
    joinEyebrow.textContent = `Room #${currentRoom}`;
  }
  const saved = lockedName();
  const invitePresent = Boolean(new URLSearchParams(location.search).get("invite"));
  if (room.open) {
    joinSubmit.disabled = false;
    lifetimePicker.hidden = true;
    roomStatus.hidden = false;
    const lifetimeText = room.lifetime === "last"
      ? "Messages disappear when the last person leaves."
      : `It ends in ${formatRemaining(Date.parse(room.expiresAt) - Date.now())}.`;
    roomStatus.textContent = room.private
      ? `Room #${currentRoom} is private. Join with an invite link or${room.hasPassword ? " enter the room password below." : " request an invite from the owner."}`
      : `Room #${currentRoom} is open. ${lifetimeText}`;
    joinPasswordWrap.hidden = !room.private;
    joinSubmit.textContent = saved ? `Continue as ${saved}` : "Join the room";
  } else {
    joinSubmit.disabled = invitePresent;
    lifetimePicker.hidden = invitePresent;
    joinPasswordWrap.hidden = true;
    if (invitePresent) {
      roomStatus.hidden = false;
      roomStatus.textContent = "This invite link is invalid or the room has ended.";
    } else if (!roomStatus.textContent.startsWith("This room ended")) {
      roomStatus.hidden = true;
    }
    joinSubmit.textContent = saved ? `Start #${currentRoom} as ${saved}` : `Start #${currentRoom}`;
  }
}

function renderActiveRooms(list) {
  if (!activeRoomsList) return;
  activeRoomsList.replaceChildren();
  const rooms = (list || []).filter((r) => r.open || r.room === currentRoom);
  if (!rooms.some((r) => r.room === currentRoom)) {
    rooms.unshift({ room: currentRoom, users: onlineUsers.length, open: true });
  }
  for (const r of rooms) {
    const li = document.createElement("li");
    if (r.room === currentRoom) {
      li.className = "active";
    }
    const nameSpan = document.createElement("span");
    nameSpan.textContent = `#${r.room}`;
    const badge = document.createElement("span");
    badge.className = "room-user-badge";
    badge.textContent = `${r.users || 0}`;
    li.append(nameSpan, badge);
    li.addEventListener("click", () => {
      if (r.room !== currentRoom) {
        switchRoom(r.room);
      }
    });
    activeRoomsList.append(li);
  }
}

async function refreshActiveRooms() {
  try {
    const resp = await fetch("/rooms");
    if (resp.ok) {
      const list = await resp.json();
      renderActiveRooms(list);
    }
  } catch (err) {
    // ignore
  }
}

function applyRoom(data) {
  roomExpiresAt = data.expiresAt ? Date.parse(data.expiresAt) : null;
  startClock();
}

function startClock() {
  stopClock();
  renderClock();
  if (roomExpiresAt) {
    clockTimer = setInterval(renderClock, 1000);
  }
}

function stopClock() {
  clearInterval(clockTimer);
  clockTimer = undefined;
}

function renderClock() {
  if (!roomExpiresAt) {
    roomClock.textContent = "Ends when the last person leaves";
    return;
  }
  const left = roomExpiresAt - Date.now();
  roomClock.textContent = left <= 0 ? "This room is ending" : "Ends in " + formatRemaining(left);
}

function formatRemaining(ms) {
  const total = Math.max(0, Math.ceil(ms / 1000));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const seconds = total % 60;
  const pad = (value) => String(value).padStart(2, "0");
  if (hours > 0) {
    return hours + "h " + pad(minutes) + "m " + pad(seconds) + "s";
  }
  return pad(minutes) + ":" + pad(seconds);
}

function exitRoom() {
  joined = false;
  stayInRoom = false;
  stopClock();
  clearTimeout(reconnectTimer);
  reconnectTimer = null;
  stopHeartbeat();
  if (socket && socket.readyState === WebSocket.OPEN) {
    send({ type: "leave" });
    socket.close();
  }
  whisperTo = null;
  messages.replaceChildren();
  closePeople();
  showJoinScreen();
}

makePrivateInput.addEventListener("change", () => {
  joinPasswordWrap.hidden = !makePrivateInput.checked;
});

privacyToggle.addEventListener("click", () => {
  if (roomPrivate) {
    if (confirm(`Make #${currentRoom} public? Anyone will be able to join.`)) {
      send({ type: "privacy", private: false });
    }
    return;
  }
  if (!confirm(`Make #${currentRoom} private? Current members will keep access.`)) return;
  const password = prompt("Optional room password (leave blank for invite-only):", "");
  if (password === null) return;
  if (password && (password.length < 8 || password.length > 128)) {
    alert("Room passwords must be 8–128 characters.");
    return;
  }
  send({ type: "privacy", private: true, password });
});

changePasswordButton.addEventListener("click", () => {
  const promptText = roomHasPassword
    ? "New room password (leave blank to remove the password):"
    : "Optional room password (leave blank for invite-only):";
  const password = prompt(promptText, "");
  if (password === null) return;
  if (password && (password.length < 8 || password.length > 128)) {
    alert("Room passwords must be 8–128 characters.");
    return;
  }
  send({ type: "privacy", private: true, password });
});

createInviteButton.addEventListener("click", () => send({ type: "create-invite" }));
refreshInvitesButton.addEventListener("click", () => send({ type: "list-invites" }));

peopleToggle.addEventListener("click", openPeople);
onlinePill.addEventListener("click", openPeople);
sidebarClose.addEventListener("click", closePeople);
scrim.addEventListener("click", closePeople);

if (copyLinkBtn) {
  copyLinkBtn.addEventListener("click", async () => {
    const url = `${location.origin}/#${currentRoom}`;
    try {
      await navigator.clipboard.writeText(url);
      const orig = copyLinkBtn.textContent;
      copyLinkBtn.textContent = "Copied!";
      setTimeout(() => { copyLinkBtn.textContent = orig; }, 2000);
    } catch (err) {
      prompt("Copy room link:", url);
    }
  });
}

if (newRoomBtn) {
  newRoomBtn.addEventListener("click", () => {
    const entered = prompt("Enter a channel or room name (e.g. engineering, random):", "");
    if (!entered) return;
    const clean = normalizeRoom(entered);
    if (clean) {
      switchRoom(clean);
    } else {
      alert("Use 1–30 letters, digits, dashes, or underscores.");
    }
  });
}

if (roomInput) {
  roomInput.addEventListener("input", () => {
    const val = normalizeRoom(roomInput.value);
    if (val && val !== currentRoom) {
      currentRoom = val;
      makePrivateInput.checked = false;
      joinPasswordInput.value = "";
      location.hash = currentRoom;
      refreshRoomOffer();
    }
  });
}

window.addEventListener("hashchange", () => {
  const target = normalizeRoom(getRoomFromUrl());
  if (target !== currentRoom) {
    switchRoom(target);
  }
});

joinForm.addEventListener("submit", (event) => {
  event.preventDefault();
  const saved = lockedName();
  pendingUsername = saved || usernameInput.value.trim();
  if (!USERNAME_PATTERN.test(pendingUsername)) {
    showJoinError("Use 1–20 letters, digits, or underscores.");
    return;
  }
  const enteredRoom = normalizeRoom(roomInput ? roomInput.value : currentRoom);
  if (!enteredRoom) {
    showJoinError("Room name must be 1–30 letters, digits, dashes, or underscores.");
    return;
  }
  currentRoom = enteredRoom;
  location.hash = currentRoom;
  if (saved && pendingUsername !== saved) {
    pendingUsername = saved;
  }
  pendingLifetime = selectedLifetime();
  pendingPrivateRoom = !lifetimePicker.hidden && makePrivateInput.checked;
  pendingRoomPassword = joinPasswordInput.value;
  joinOnOpen = true;
  me = pendingUsername;
  joinError.hidden = true;
  if (!socket || socket.readyState === WebSocket.CLOSED) {
    connect();
  } else if (socket.readyState === WebSocket.OPEN) {
    send(joinPayload(currentRoom, pendingUsername));
  }
});

composer.addEventListener("submit", (event) => {
  event.preventDefault();
  const text = textInput.value.trim();
  if (!socket || socket.readyState !== WebSocket.OPEN) return;
  if (editingId && !text) {
    composeLabel.textContent = "Type the new text, then press Save. Delete removes the message.";
    return;
  }
  if (!text) return;
  if (text.length > MAX_TEXT) {
    addSystem("Messages can be at most " + MAX_TEXT + " characters.");
    return;
  }
  if (editingId) {
    send({ type: "edit", id: editingId, text });
  } else if (whisperTo) {
    const payload = { type: "pm", to: whisperTo, text };
    if (replyTo) payload.replyTo = replyTo.id;
    send(payload);
  } else {
    const payload = { type: "chat", text };
    if (replyTo) payload.replyTo = replyTo.id;
    send(payload);
  }
  textInput.value = "";
  clearComposeContext();
});

textInput.addEventListener("input", () => {
  if (editingId || !socket || socket.readyState !== WebSocket.OPEN) return;
  const now = Date.now();
  if (now - lastTypingSent < 1500) return;
  lastTypingSent = now;
  const payload = { type: "typing" };
  if (whisperTo) payload.to = whisperTo;
  send(payload);
});

composeCancel.addEventListener("click", () => {
  textInput.value = "";
  clearComposeContext();
});

document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible" && stayInRoom) {
    if (!socket || socket.readyState === WebSocket.CLOSED) {
      connect();
    }
  }
});

leaveButton.addEventListener("click", exitRoom);

messages.addEventListener("click", (event) => {
  const item = event.target.closest("li.msg");
  if (!item || item.dataset.deleted === "true") {
    closeMessageToolbars();
    return;
  }
  if (event.target.closest("a, button, .msg-toolbar, .reactions")) return;
  if (window.getSelection && window.getSelection().toString()) return;
  const willOpen = !item.classList.contains("toolbar-open");
  closeMessageToolbars(item);
  item.classList.toggle("toolbar-open", willOpen);
  if (!willOpen) item.classList.remove("picker-open");
});

document.addEventListener("click", (event) => {
  if (!event.target.closest("#messages li.msg")) {
    closeMessageToolbars();
  }
});

document.addEventListener("keydown", (event) => {
  if (event.key === "Escape") {
    closeMessageToolbars();
  }
});

window.addEventListener("storage", (event) => {
  if (event.key !== NAME_KEY || !event.newValue) {
    return;
  }
  me = event.newValue;
  pendingUsername = event.newValue;
});

const savedName = lockedName();
if (savedName) {
  me = savedName;
  pendingUsername = savedName;
  meLabel.textContent = savedName;
}

async function boot() {
  currentRoom = normalizeRoom(getRoomFromUrl());
  location.hash = currentRoom;
  if (roomInput) roomInput.value = currentRoom;
  if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
  document.title = `#${currentRoom} — Wisp`;

  let room = { open: false };
  try {
    room = await (await fetch(`/room?name=${encodeURIComponent(currentRoom)}`)).json();
  } catch (error) {
    room = { open: false };
  }
  if (savedName && room.open) {
    pendingLifetime = room.lifetime || "last";
    stayInRoom = true;
    joinScreen.hidden = true;
    chatScreen.hidden = false;
    connect();
    setInterval(refreshActiveRooms, 8000);
    return;
  }
  showJoinScreen();
  connect();
  setInterval(refreshActiveRooms, 8000);
}

boot();
