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
const changeNameJoin = document.getElementById("change-name-join");
const changeNameSidebar = document.getElementById("change-name-sidebar");
const joinSubmit = document.getElementById("join-submit");
const lifetimePicker = document.getElementById("lifetime");
const roomStatus = document.getElementById("room-status");
const typingLine = document.getElementById("typing");
const composeContext = document.getElementById("compose-context");
const composeLabel = document.getElementById("compose-label");
const composeCancel = document.getElementById("compose-cancel");
const whisperBanner = document.getElementById("whisper-banner");
const whisperChipLabel = document.getElementById("whisper-chip-label");
const whisperClear = document.getElementById("whisper-clear");
const attachmentBanner = document.getElementById("attachment-banner");
const attachmentChipLabel = document.getElementById("attachment-chip-label");
const attachmentClear = document.getElementById("attachment-clear");
const attachInput = document.getElementById("attach-input");
const attachBtn = document.getElementById("attach-btn");
const sendButton = document.querySelector("#composer button[type=submit]");
const sidebarRoomName = document.getElementById("sidebar-room-name");
const copyLinkBtn = document.getElementById("copy-link");
const newRoomBtn = document.getElementById("new-room-btn");
const activeRoomsList = document.getElementById("active-rooms");
const makePrivateInput = document.getElementById("make-private");
const joinE2eeWrap = document.getElementById("join-e2ee-wrap");
const makeE2eeInput = document.getElementById("make-e2ee");
const joinPasswordWrap = document.getElementById("join-password-wrap");
const joinPasswordInput = document.getElementById("join-password");
const roomAccess = document.getElementById("room-access");
const roomModerationSection = document.getElementById("room-moderation");
const roomLockBtn = document.getElementById("room-lock-btn");
const roomSlowBtn = document.getElementById("room-slow-btn");
const bannedUsersWrap = document.getElementById("banned-users-wrap");
const bannedCountEl = document.getElementById("banned-count");
const bannedListEl = document.getElementById("banned-list");
const roomModeBadges = document.getElementById("room-mode-badges");
const roomE2eeBadge = document.getElementById("room-e2ee-badge");
const roomLockBadge = document.getElementById("room-lock-badge");
const roomSlowBadge = document.getElementById("room-slow-badge");
const privacyToggle = document.getElementById("privacy-toggle");
const changePasswordButton = document.getElementById("change-password");
const e2eeToggleButton = document.getElementById("e2ee-toggle");
const roomE2eeBtn = document.getElementById("room-e2ee-btn");
const createInviteButton = document.getElementById("create-invite");
const refreshInvitesButton = document.getElementById("refresh-invites");
const endRoomButton = document.getElementById("end-room-btn");
const inviteList = document.getElementById("invite-list");
const joinRoomsWrap = document.getElementById("join-rooms-wrap");
const joinRoomsList = document.getElementById("join-rooms-list");
const emptyRoomCard = document.getElementById("empty-room-card");
const emptyRoomEyebrow = document.getElementById("empty-room-eyebrow");
const emptyRoomTitle = document.getElementById("empty-room-title");
const emptyRoomCopy = document.getElementById("empty-room-copy");
const emptyCopyLink = document.getElementById("empty-copy-link");
const emptyCopyCli = document.getElementById("empty-copy-cli");
const emptyCliCmd = document.getElementById("empty-cli-cmd");
const newMessagesBtn = document.getElementById("new-messages-btn");
const suggestionMenu = document.getElementById("slash-menu");
const modalBackdrop = document.getElementById("modal-backdrop");
const modalDialog = document.getElementById("modal-dialog");
const modalTitle = document.getElementById("modal-title");
const modalMessage = document.getElementById("modal-message");
const modalForm = document.getElementById("modal-form");
const modalFieldWrap = document.getElementById("modal-field-wrap");
const modalFieldLabel = document.getElementById("modal-field-label");
const modalInputWrap = document.querySelector(".modal-input-wrap");
const modalPrefix = document.getElementById("modal-prefix");
const modalInput = document.getElementById("modal-input");
const modalTogglePw = document.getElementById("modal-toggle-pw");
const modalRoomOptions = document.getElementById("modal-room-options");
const modalRoomStatus = document.getElementById("modal-room-status");
const modalRoomCreate = document.getElementById("modal-room-create");
const modalMakePrivate = document.getElementById("modal-make-private");
const modalE2eeWrap = document.getElementById("modal-e2ee-wrap");
const modalMakeE2ee = document.getElementById("modal-make-e2ee");
const modalRoomPasswordWrap = document.getElementById("modal-room-password-wrap");
const modalRoomPassword = document.getElementById("modal-room-password");
const modalToggleRoomPw = document.getElementById("modal-toggle-room-pw");
const modalError = document.getElementById("modal-error");
const modalCancel = document.getElementById("modal-cancel");
const modalConfirm = document.getElementById("modal-confirm");
const toastRegion = document.getElementById("toast-region");
const soundToggle = document.getElementById("sound-toggle");
const notifyToggle = document.getElementById("notify-toggle");
const headerMuteBtn = document.getElementById("header-mute-btn");
const searchToggleBtn = document.getElementById("search-toggle");
const messageSearchBar = document.getElementById("message-search-bar");
const searchInput = document.getElementById("search-input");
const searchClearBtn = document.getElementById("search-clear");
const searchCloseBtn = document.getElementById("search-close");
const searchCountEl = document.getElementById("search-count");
const searchExportBtn = document.getElementById("search-export-btn");
const filterChips = [...document.querySelectorAll("#filter-chips [data-filter]")];
const filterEmptyState = document.getElementById("filter-empty-state");
const filterEmptyTitle = document.getElementById("filter-empty-title");
const filterEmptyCopy = document.getElementById("filter-empty-copy");
const filterClearBtn = document.getElementById("filter-clear-btn");
const exportChatBtn = document.getElementById("export-chat-btn");
const exportJsonBtn = document.getElementById("export-json-btn");
const endedExportWrap = document.getElementById("ended-export-wrap");
const endedExportLabel = document.getElementById("ended-export-label");
const endedExportMdBtn = document.getElementById("ended-export-md");
const endedExportJsonBtn = document.getElementById("ended-export-json");
const roomTopicBtn = document.getElementById("room-topic-btn");
const roomTopicBar = document.getElementById("room-topic-bar");
const roomTopicText = document.getElementById("room-topic-text");
const editTopicBtn = document.getElementById("edit-topic-btn");
const roomPinsBar = document.getElementById("room-pins-bar");
const pinsToggleBtn = document.getElementById("pins-toggle");
const roomPinsPreview = document.getElementById("room-pins-preview");
const roomPinsList = document.getElementById("room-pins-list");

const NAME_KEY = "wisp.username";
const TOKEN_KEY = "wisp.token";
const SOUND_MUTED_KEY = "wisp.soundMuted";
const NOTIFY_KEY = "wisp.notifications";
const THEME_KEY = "wisp.theme";
const THEMES = ["midnight", "aurora", "ember", "daylight"];
const USERNAME_PATTERN = /^[A-Za-z0-9_]{1,20}$/;
const ROOM_PATTERN = /^[A-Za-z0-9_-]{1,30}$/;
const MAX_TEXT = 2000;
const MAX_TOPIC = 200;
const MAX_SLOW_MODE_SECONDS = 300;
const MIN_POLL_OPTIONS = 2;
const MAX_POLL_OPTIONS = 6;
const MAX_POLL_QUESTION = 200;
const MAX_POLL_OPTION = 80;
const MAX_ATTACHMENT_BYTES = 2 * 1024 * 1024;
const MAX_SNIPPET_BYTES = 256 * 1024;
const MAX_RENDERED_MESSAGES = 400; // Matches RoomHistory limit (200 public + 200 private)
let maxRenderedMessages = MAX_RENDERED_MESSAGES;
const REACTIONS = ["👍", "❤️", "😂", "😮", "😢", "🎉"];
const EXTRA_REACTIONS = [
  "🔥", "👏", "🙌", "💯", "🚀", "✨",
  "👀", "🤔", "🤯", "🥳", "😎", "🙏",
  "💪", "✅", "❌", "⚡", "💡", "🫡"
];
const GROUP_WINDOW_MS = 2 * 60 * 1000;
const URL_PATTERN = /https?:\/\/[^\s<]+/gi;

let me = "";
let myRole = "member";
let userRoles = {};
let mutedUsers = new Set();
let currentRoom = "general";
let whisperTo = null;
let whisperRecipientOffline = false;
let pendingUsername = "";
let onlineUsers = [];
let stayInRoom = false;
let joined = false;
let lastSystem = "";
let replyTo = null;
let editingId = null;
let lastTypingSent = 0;
const typingUntil = new Map();
let typingTimer;
let seenTimer;
const pendingSeen = new Set();
const sentSeenIds = new Set();
const visibleMessageEls = new Set();
const seenObserver = typeof IntersectionObserver !== "undefined"
  ? new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) {
          visibleMessageEls.add(entry.target);
          if (joined && !document.hidden) {
            markMessageElementSeen(entry.target);
          }
        } else {
          visibleMessageEls.delete(entry.target);
        }
      }
    }, { root: messages, threshold: 0.05 })
  : null;
let pendingLifetime = "1h";
let joinOnOpen = false;
let roomExpiresAt = null;
let roomTopic = "";
let roomSlowModeSeconds = 0;
let roomLocked = false;
let bannedUsersList = [];
let pendingBansSystemLog = false;
let pinnedMessages = [];
let pinsExpanded = false;
let roomPrivate = false;
let roomHasPassword = false;
let roomE2ee = false;
let pendingPrivateRoom = false;
let pendingE2eeRoom = false;
let pendingRoomPassword = "";
const pendingJoinE2eePasswords = new Map();
const roomE2eeKeys = new Map();
const rawPinsByRoom = new Map();
let activeSessionGen = 0;
let e2eeTaskChain = Promise.resolve();
const E2EE_PREFIX = "wisp:e2ee:v1:";
const E2EE_AAD_PREFIX = "wisp-e2ee:v1";
const E2EE_SALT_PREFIX = "wisp-e2ee-v1:";
const E2EE_PBKDF2_ITERATIONS = 210000;
const E2EE_KEY_BYTES = 32;
const E2EE_IV_BYTES = 12;
let clockTimer;
let roomOfferTimer;
let roomOfferSeq = 0;
let roomOfferController = null;
let roomSwitchSeq = 0;
let roomSwitchController = null;
let pendingSwitchRoom = null;
let unreadTabCount = 0;
let unreadBelowCount = 0;
let replayingHistory = false;
let highlightTimer;
let suggestions = [];
let suggestionIndex = 0;
let waitingForMentionMatch = false;
let pendingAttachment = null;
const attachmentObjectUrls = new Map();
let searchOpen = false;
let searchQuery = "";
let activeMessageFilter = "all";
let endedTranscript = null;
let soundMuted = localStorage.getItem(SOUND_MUTED_KEY) === "true";
let notifyEnabled = localStorage.getItem(NOTIFY_KEY) === "true"
  && typeof Notification !== "undefined"
  && Notification.permission === "granted";
let audioCtx = null;
const roomSeenSeq = new Map();
const joinedRooms = new Map();
const idToShort = new Map();
const shortToId = new Map();
let nextShortId = 1;
let latestRooms = [];

function updateDocumentTitle() {
  if (!joined) {
    document.title = currentRoom ? `#${currentRoom} — Wisp` : "Wisp — live chat";
    return;
  }
  document.title = unreadTabCount > 0
    ? `(${unreadTabCount}) #${currentRoom} — Wisp`
    : `#${currentRoom} — Wisp`;
}

function isNearBottom() {
  return messages.scrollHeight - messages.scrollTop - messages.clientHeight <= 80;
}

function scrollToBottom(smooth = false) {
  unreadBelowCount = 0;
  if (newMessagesBtn) newMessagesBtn.hidden = true;
  messages.scrollTo({
    top: messages.scrollHeight,
    behavior: smooth ? "smooth" : "auto"
  });
  if (!seenObserver) {
    scanVisibleSeen();
  }
}

function showNewMessagesPill() {
  if (!newMessagesBtn) return;
  newMessagesBtn.hidden = false;
  newMessagesBtn.textContent = unreadBelowCount === 1
    ? "↓ 1 new message"
    : `↓ ${unreadBelowCount} new messages`;
}

function parseRoomHash(rawHash) {
  let clean = String(rawHash || "").replace(/^#\/?/, "").trim();
  if (!clean) return { room: "general", key: "" };
  let roomPart = clean;
  let queryPart = "";
  const amp = clean.indexOf("&");
  const q = clean.indexOf("?");
  const split = amp < 0 ? q : (q < 0 ? amp : Math.min(amp, q));
  if (split >= 0) {
    roomPart = clean.slice(0, split);
    queryPart = clean.slice(split + 1);
  }
  let key = "";
  if (queryPart) {
    for (const part of queryPart.split("&")) {
      const eq = part.indexOf("=");
      if (eq > 0) {
        const k = part.slice(0, eq).trim().toLowerCase();
        if (k === "key" || k === "k") {
          key = part.slice(eq + 1).trim();
          break;
        }
      }
    }
  }
  return { room: roomPart.trim() || "general", key };
}

function getRoomFromUrl() {
  return parseRoomHash(location.hash).room || "general";
}

function formatRoomHash(roomName, explicitKey = "") {
  const room = normalizeRoom(roomName) || "general";
  let key = explicitKey || "";
  if (!key) {
    const entry = roomE2eeKeys.get(room);
    if (entry && entry.keyB64 && (entry.source === "fragment" || entry.source === "generated" || entry.source === "manual")) {
      key = entry.keyB64;
    }
  }
  return key ? `${room}&key=${key}` : room;
}

function syncLocationHash(roomName = currentRoom) {
  const next = formatRoomHash(roomName);
  if (location.hash !== `#${next}`) {
    location.hash = next;
  }
}

function isE2eeSupported() {
  return typeof crypto !== "undefined" && Boolean(crypto.subtle) && typeof crypto.getRandomValues === "function";
}

function bytesToB64u(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function b64uToBytes(str) {
  const clean = String(str || "").trim().replace(/-/g, "+").replace(/_/g, "/");
  if (!clean || /[^A-Za-z0-9+/=]/.test(clean)) {
    throw new Error("Invalid base64url token");
  }
  const pad = "==".slice(0, (4 - (clean.replace(/=+$/, "").length % 4)) % 4);
  const bin = atob(clean.replace(/=+$/, "") + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

function isE2eeEnvelope(text) {
  return typeof text === "string" && text.startsWith(E2EE_PREFIX);
}

function hasE2eeContent(data) {
  return Boolean(data && !data.deleted && (isE2eeEnvelope(data.text) || isE2eeEnvelope(data.reply?.text)));
}

async function importRawE2eeKey(keyBytes, source = "manual") {
  if (!isE2eeSupported()) {
    throw new Error("WebCrypto is unavailable in this browser context.");
  }
  if (!(keyBytes instanceof Uint8Array) || keyBytes.length !== E2EE_KEY_BYTES) {
    throw new Error("Room key must be 256 bits.");
  }
  const cryptoKey = await crypto.subtle.importKey("raw", keyBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
  return { keyBytes, keyB64: bytesToB64u(keyBytes), cryptoKey, source };
}

async function setRoomE2eeKey(roomName, rawKeyOrB64, source = "manual") {
  const room = normalizeRoom(roomName) || "general";
  const keyBytes = rawKeyOrB64 instanceof Uint8Array ? rawKeyOrB64 : b64uToBytes(rawKeyOrB64);
  const entry = await importRawE2eeKey(keyBytes, source);
  roomE2eeKeys.set(room, entry);
  return entry;
}

async function ensureRandomE2eeKey(roomName, source = "generated") {
  const room = normalizeRoom(roomName) || "general";
  if (roomE2eeKeys.has(room)) return roomE2eeKeys.get(room);
  if (!isE2eeSupported()) return null;
  const keyBytes = crypto.getRandomValues(new Uint8Array(E2EE_KEY_BYTES));
  return setRoomE2eeKey(room, keyBytes, source);
}

async function deriveAndStoreE2eeKey(roomName, passphrase, source = "password") {
  if (!isE2eeSupported()) {
    throw new Error("WebCrypto is unavailable in this browser context.");
  }
  const room = normalizeRoom(roomName) || "general";
  const enc = new TextEncoder();
  const baseKey = await crypto.subtle.importKey("raw", enc.encode(passphrase), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt: enc.encode(`${E2EE_SALT_PREFIX}${room}`), iterations: E2EE_PBKDF2_ITERATIONS, hash: "SHA-256" },
    baseKey,
    E2EE_KEY_BYTES * 8
  );
  return setRoomE2eeKey(room, new Uint8Array(bits), source);
}

function buildE2eeAad(roomName, kind, from, to = "") {
  const room = normalizeRoom(roomName) || "general";
  const normKind = String(kind || "").toLowerCase() === "pm" ? "pm" : "chat";
  const fromLower = String(from || "").trim().toLowerCase();
  const toLower = normKind === "pm" ? String(to || "").trim().toLowerCase() : "";
  return new TextEncoder().encode(`${E2EE_AAD_PREFIX}|${room}|${normKind}|${fromLower}|${toLower}`);
}

async function encryptE2eeText(roomName, kind, from, to, plaintext) {
  const entry = roomE2eeKeys.get(normalizeRoom(roomName) || "general");
  if (!entry || !entry.cryptoKey) {
    throw new Error("Missing room E2EE key.");
  }
  const iv = crypto.getRandomValues(new Uint8Array(E2EE_IV_BYTES));
  const aad = buildE2eeAad(roomName, kind, from, to);
  const encoded = new TextEncoder().encode(String(plaintext ?? ""));
  const ct = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: aad, tagLength: 128 },
    entry.cryptoKey,
    encoded
  );
  return `${E2EE_PREFIX}${bytesToB64u(iv)}.${bytesToB64u(new Uint8Array(ct))}`;
}

async function decryptE2eeEnvelope(roomName, kind, from, to, envelope) {
  const entry = roomE2eeKeys.get(normalizeRoom(roomName) || "general");
  if (!entry || !entry.cryptoKey || !isE2eeEnvelope(envelope)) {
    return null;
  }
  const rest = envelope.slice(E2EE_PREFIX.length);
  const dot = rest.indexOf(".");
  if (dot <= 0 || dot >= rest.length - 1 || rest.includes(".", dot + 1)) {
    return null;
  }
  try {
    const iv = b64uToBytes(rest.slice(0, dot));
    const ct = b64uToBytes(rest.slice(dot + 1));
    if (iv.length !== E2EE_IV_BYTES || ct.length < 16) return null;
    const aad = buildE2eeAad(roomName, kind, from, to);
    const pt = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv, additionalData: aad, tagLength: 128 },
      entry.cryptoKey,
      ct
    );
    return new TextDecoder().decode(pt);
  } catch {
    return null;
  }
}

async function decryptE2eeReply(roomName, outerKind, outerFrom, outerTo, replyFrom, replyText) {
  if (!isE2eeEnvelope(replyText)) return replyText;
  if (String(outerKind || "").toLowerCase() === "pm") {
    let peer = "";
    if (sameName(replyFrom, outerFrom)) peer = outerTo;
    else if (sameName(replyFrom, outerTo)) peer = outerFrom;
    if (peer) {
      const pmPlain = await decryptE2eeEnvelope(roomName, "pm", replyFrom, peer, replyText);
      if (pmPlain !== null) return pmPlain;
    }
  }
  return decryptE2eeEnvelope(roomName, "chat", replyFrom, "", replyText);
}

async function decryptMessagePayload(rawData, targetRoom = currentRoom) {
  if (!hasE2eeContent(rawData)) {
    return rawData;
  }
  const msgRoom = rawData.room || targetRoom || currentRoom;
  const kind = messageKind(rawData);
  const out = { ...rawData, _rawServerMsg: rawData };
  if (isE2eeEnvelope(rawData.text)) {
    const pt = await decryptE2eeEnvelope(msgRoom, kind, rawData.from, rawData.to || "", rawData.text);
    if (pt === null) {
      out._encryptedLocked = true;
      out.text = "";
    } else {
      out._encryptedLocked = false;
      out.text = pt;
    }
  }
  if (rawData.reply && isE2eeEnvelope(rawData.reply.text)) {
    const decReply = await decryptE2eeReply(msgRoom, kind, rawData.from, rawData.to || "", rawData.reply.from, rawData.reply.text);
    out.reply = {
      ...rawData.reply,
      text: decReply === null ? "[Encrypted message]" : (decReply.length > 140 ? decReply.slice(0, 140) : decReply)
    };
  }
  return out;
}

function enqueueE2eeTask(fn) {
  const next = e2eeTaskChain.then(fn, fn);
  e2eeTaskChain = next.catch(() => {});
  return next;
}

function getRoomFromUrl_unused() {}

function normalizeRoom(name) {
  if (name === null || name === undefined) return "general";
  let clean = String(name).trim();
  if (clean.startsWith("#")) clean = clean.slice(1).trim();
  if (!clean) return "general";
  clean = clean.toLowerCase();
  return ROOM_PATTERN.test(clean) ? clean : null;
}

function wsUrl() {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  return `${proto}://${location.host}/ws`;
}

function joinPayload(room, username, options = {}) {
  const payload = {
    type: "join",
    room,
    username,
    token: deviceToken()
  };
  const invite = new URLSearchParams(location.search).get("invite");
  if (options.resume) {
    payload.resume = true;
    if (invite && !pendingRoomPassword) payload.invite = invite;
    return payload;
  }
  payload.lifetime = pendingLifetime;
  if (invite && !pendingRoomPassword) payload.invite = invite;
  if (pendingRoomPassword) {
    payload.password = pendingRoomPassword;
    pendingJoinE2eePasswords.set(room, pendingRoomPassword);
  }
  if (pendingPrivateRoom) {
    payload.privateRoom = true;
    if (pendingE2eeRoom) payload.e2ee = true;
  }
  return payload;
}

const connection = createChatConnection({
  url: wsUrl(),
  onOpen() {
    const name = lockedName() || me || pendingUsername;
    if (name && (stayInRoom || joinOnOpen)) {
      const isResume = !joinOnOpen && stayInRoom;
      joinOnOpen = false;
      if (isResume) {
        for (const r of [...joinedRooms.keys()]) {
          if (r !== currentRoom) joinedRooms.delete(r);
        }
      }
      send(joinPayload(currentRoom, name, { resume: isResume }));
    }
  },
  onMessage: handle,
  onClose() {
    cancelPendingRoomSwitch();
    pendingSwitchRoom = null;
    if (joined) {
      syncLocationHash(currentRoom);
    }
  },
  shouldReconnect: () => stayInRoom,
  onReconnectScheduled: () => addSystem("Connection lost. Reconnecting…")
});
const { send } = connection;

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
      } else if (pendingSwitchRoom) {
        pendingSwitchRoom = null;
        syncLocationHash(currentRoom);
        showToast(data.text, "error");
      } else {
        addSystem(data.text);
        showToast(data.text, "error");
      }
      break;
    case "welcome":
      joined = true;
      joinOnOpen = false;
      cancelPendingRoomSwitch();
      pendingSwitchRoom = null;
      me = data.username;
      myRole = data.role || "member";
      roomPrivate = Boolean(data.private);
      roomHasPassword = Boolean(data.hasPassword);
      roomE2ee = Boolean(data.e2ee);
      currentRoom = data.room || currentRoom;
      activeSessionGen += 1;
      const welcomeGen = activeSessionGen;
      const joinPassword = pendingJoinE2eePasswords.get(currentRoom) || "";
      pendingJoinE2eePasswords.delete(currentRoom);
      const needsInviteKeyGen = roomE2ee && !roomE2eeKeys.has(currentRoom) && myRole === "owner" && !roomHasPassword && !joinPassword;
      if (needsInviteKeyGen && isE2eeSupported()) {
        const freshBytes = crypto.getRandomValues(new Uint8Array(E2EE_KEY_BYTES));
        roomE2eeKeys.set(currentRoom, { keyBytes: freshBytes, keyB64: bytesToB64u(freshBytes), cryptoKey: null, source: "generated" });
      }
      syncLocationHash(currentRoom);
      const currentUrl = new URL(location.href);
      if (currentUrl.searchParams.has("invite")) {
        currentUrl.searchParams.delete("invite");
        currentUrl.hash = formatRoomHash(currentRoom);
        history.replaceState(null, "", currentUrl);
      }
      stayInRoom = true;
      pendingUsername = data.username;
      pendingPrivateRoom = false;
      pendingE2eeRoom = false;
      pendingRoomPassword = "";
      joinPasswordInput.value = "";
      if (makeE2eeInput) makeE2eeInput.checked = false;
      localStorage.setItem(NAME_KEY, me);
      stopRoomOffer();
      joinScreen.hidden = true;
      chatScreen.hidden = false;
      meLabel.textContent = me;
      if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
      roomSeenSeq.set(currentRoom, Number(data.messageSeq || 0));
      joinedRooms.set(currentRoom, {
        role: myRole,
        username: me,
        private: roomPrivate,
        usersCount: Array.isArray(data.users) ? data.users.length : 1,
        publicUnread: 0,
        whisperUnread: 0,
        mentions: 0
      });
      unreadTabCount = 0;
      unreadBelowCount = 0;
      if (newMessagesBtn) newMessagesBtn.hidden = true;
      updateDocumentTitle();
      if (editingId) {
        textInput.value = "";
        resizeComposer();
      }
      clearComposeContext();
      clearPendingAttachment();
      revokeAllAttachmentUrls();
      closeSuggestions();
      typingUntil.clear();
      renderTyping();
      resetSeenTracking();
      setTarget(null);
      endedTranscript = null;
      syncEndedExportControls();
      idToShort.clear();
      shortToId.clear();
      nextShortId = 1;
      closeSearchBar({ clear: true, restoreFocus: false });
      renderUsers(data.users || [], data.roles || {}, data.mutedUsers || []);
      roomTopic = data.topic || "";
      roomSlowModeSeconds = Math.max(0, Number(data.slowModeSeconds || 0));
      roomLocked = Boolean(data.locked);
      bannedUsersList = Array.isArray(data.bannedUsers) ? data.bannedUsers : [];
      pendingBansSystemLog = false;
      const rawPins = Array.isArray(data.pins) ? data.pins : [];
      rawPinsByRoom.set(currentRoom, rawPins);
      pinnedMessages = rawPins;
      pinsExpanded = false;
      renderRoomTopic();
      renderPins();
      messages.replaceChildren();
      applyRoom(data);
      updateRoomAccessControls();
      if (!data.reconnected) {
        addSystem(`Welcome, ${me} to #${currentRoom}.`);
      }
      const rawHistory = Array.isArray(data.history) ? data.history : [];
      const keyPendingEntry = roomE2eeKeys.get(currentRoom);
      const needsAsyncKeyInit = roomE2ee && (
        (keyPendingEntry && !keyPendingEntry.cryptoKey)
        || (!keyPendingEntry && roomHasPassword && Boolean(joinPassword))
      );
      const needsAsyncHistoryDecrypt = needsAsyncKeyInit
        || rawHistory.some(hasE2eeContent)
        || rawPins.some(hasE2eeContent);

      if (!needsAsyncHistoryDecrypt) {
        replayingHistory = true;
        for (const item of rawHistory) {
          const el = renderMessage(item);
          noteSeen(item, el);
        }
        replayingHistory = false;
        refreshSearchSummary();
        scrollToBottom();
        updateEmptyRoomCard();
        textInput.focus();
        renderActiveRooms(latestRooms);
      } else {
        const welcomeRoom = currentRoom;
        textInput.focus();
        renderActiveRooms(latestRooms);
        enqueueE2eeTask(async () => {
          if (welcomeGen !== activeSessionGen || currentRoom !== welcomeRoom) return;
          try {
            const existing = roomE2eeKeys.get(welcomeRoom);
            if (existing && !existing.cryptoKey && existing.keyBytes) {
              await importRawE2eeKey(existing.keyBytes, existing.source).then((imp) => roomE2eeKeys.set(welcomeRoom, imp));
            } else if (!existing && roomHasPassword && joinPassword) {
              await deriveAndStoreE2eeKey(welcomeRoom, joinPassword, "password");
            }
          } catch {
            // keep locked if WebCrypto failed
          }
          if (welcomeGen !== activeSessionGen || currentRoom !== welcomeRoom) return;
          syncRoomModeUi();
          const decPins = [];
          for (const pin of rawPins) {
            decPins.push(await decryptMessagePayload(pin, welcomeRoom));
          }
          if (welcomeGen !== activeSessionGen || currentRoom !== welcomeRoom) return;
          pinnedMessages = decPins;
          renderPins();
          replayingHistory = true;
          messages.replaceChildren();
          for (const item of rawHistory) {
            const dec = await decryptMessagePayload(item, welcomeRoom);
            if (welcomeGen !== activeSessionGen || currentRoom !== welcomeRoom) {
              replayingHistory = false;
              return;
            }
            const el = renderMessage(dec);
            noteSeen(dec, el);
          }
          replayingHistory = false;
          refreshSearchSummary();
          scrollToBottom();
          updateEmptyRoomCard();
        });
      }
      break;
    case "ended":
      handleRoomMembershipEnded(data);
      break;
    case "users": {
      if (data.room && data.room !== currentRoom) {
        const bgEntry = joinedRooms.get(data.room);
        if (bgEntry && Array.isArray(data.users)) {
          bgEntry.usersCount = data.users.length;
          renderActiveRooms(latestRooms);
        }
        break;
      }
      const activeEntry = joinedRooms.get(currentRoom);
      if (activeEntry && Array.isArray(data.users)) {
        activeEntry.usersCount = data.users.length;
      }
      renderUsers(data.users || [], data.roles || {}, data.mutedUsers || []);
      updateRoomAccessControls();
      updateEmptyRoomCard();
      break;
    }
    case "rooms":
      renderActiveRooms(data.rooms || []);
      break;
    case "room-seq":
      updateRoomSequence(data.room, data.messageSeq);
      break;
    case "system":
      if (data.room && data.room !== currentRoom) break;
      addSystem(data.text);
      break;
    case "privacy":
      if (data.room && data.room !== currentRoom) {
        if (data.e2ee === false || !data.private) {
          roomE2eeKeys.delete(data.room);
        }
        break;
      }
      roomPrivate = Boolean(data.private);
      roomHasPassword = Boolean(data.hasPassword);
      if (typeof data.e2ee === "boolean") {
        roomE2ee = Boolean(data.e2ee);
      } else if (!roomPrivate) {
        roomE2ee = false;
      }
      if (!roomE2ee) {
        roomE2eeKeys.delete(currentRoom);
      }
      syncLocationHash(currentRoom);
      updateRoomAccessControls();
      updateEmptyRoomCard();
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
    case "topic":
      if (data.room && data.room !== currentRoom) break;
      roomTopic = data.topic || "";
      renderRoomTopic();
      break;
    case "pins": {
      if (data.room && data.room !== currentRoom) break;
      const rawPins = Array.isArray(data.pins) ? data.pins : [];
      rawPinsByRoom.set(currentRoom, rawPins);
      if (!rawPins.some(hasE2eeContent)) {
        pinnedMessages = rawPins;
        renderPins();
      } else {
        const pinsGen = activeSessionGen;
        const pinsRoom = currentRoom;
        enqueueE2eeTask(async () => {
          const decPins = [];
          for (const pin of rawPins) {
            decPins.push(await decryptMessagePayload(pin, pinsRoom));
          }
          if (pinsGen === activeSessionGen && currentRoom === pinsRoom) {
            pinnedMessages = decPins;
            renderPins();
          }
        });
      }
      break;
    }
    case "room-settings":
      if (data.room && data.room !== currentRoom) break;
      roomSlowModeSeconds = Math.max(0, Number(data.slowModeSeconds || 0));
      roomLocked = Boolean(data.locked);
      syncRoomModeUi();
      break;
    case "bans":
      if (data.room && data.room !== currentRoom) break;
      bannedUsersList = Array.isArray(data.bannedUsers) ? data.bannedUsers : [];
      renderBannedUsers();
      if (pendingBansSystemLog) {
        pendingBansSystemLog = false;
        addSystem(bannedUsersList.length
          ? `Banned users in #${currentRoom}: ${bannedUsersList.join(", ")}`
          : `No banned users in #${currentRoom}.`);
      }
      break;
    case "kicked":
    case "banned":
    case "replaced":
    case "left":
      handleRoomMembershipEnded(data);
      break;
    case "chat":
    case "pm":
    case "update": {
      const targetRoom = data.room || currentRoom;
      if (!hasE2eeContent(data)) {
        if (targetRoom !== currentRoom) {
          handleBackgroundRoomMessage(targetRoom, data);
          break;
        }
        const el = renderMessage(data);
        noteSeen(data, el);
        break;
      }
      const msgGen = activeSessionGen;
      enqueueE2eeTask(async () => {
        const dec = await decryptMessagePayload(data, targetRoom);
        if (targetRoom !== currentRoom) {
          handleBackgroundRoomMessage(targetRoom, dec);
          return;
        }
        if (msgGen !== activeSessionGen) return;
        const el = renderMessage(dec);
        noteSeen(dec, el);
      });
      break;
    }
    case "seen":
      if (data.room && data.room !== currentRoom) break;
      applySeenEvent(data.user, data.ids);
      break;
    case "typing":
      if (data.room && data.room !== currentRoom) break;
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

const AVATAR_PALETTE = [
  { bg: "#4338ca", fg: "#eef2ff", meta: "#a5b4fc", metaLight: "#4338ca" },
  { bg: "#0f766e", fg: "#ecfdf5", meta: "#5eead4", metaLight: "#0f766e" },
  { bg: "#7e22ce", fg: "#f3e8ff", meta: "#d8b4fe", metaLight: "#7e22ce" },
  { bg: "#b45309", fg: "#fef3c7", meta: "#fcd34d", metaLight: "#b45309" },
  { bg: "#0369a1", fg: "#e0f2fe", meta: "#7dd3fc", metaLight: "#0369a1" },
  { bg: "#be185d", fg: "#fce7f3", meta: "#f9a8d4", metaLight: "#be185d" },
  { bg: "#4d7c0f", fg: "#ecfccb", meta: "#bef264", metaLight: "#3f6212" },
  { bg: "#c2410c", fg: "#ffedd5", meta: "#fdba74", metaLight: "#c2410c" },
  { bg: "#155e75", fg: "#cffafe", meta: "#67e8f9", metaLight: "#0e7490" },
  { bg: "#6d28d9", fg: "#ede9fe", meta: "#c4b5fd", metaLight: "#5b21b6" }
];

function avatarStyle(name) {
  const key = String(name || "").toLowerCase();
  let hash = 2166136261;
  for (let i = 0; i < key.length; i++) {
    hash ^= key.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return AVATAR_PALETTE[(hash >>> 0) % AVATAR_PALETTE.length];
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
  if (target !== "") {
    const palette = avatarStyle(target);
    avatar.style.background = palette.bg;
    avatar.style.color = palette.fg;
  }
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
  if (document.activeElement === textInput && (!suggestionMenu.hidden || waitingForMentionMatch)) {
    updateSuggestions();
  }
  userRoles = roles && typeof roles === "object" ? roles : {};
  mutedUsers = new Set((muted || []).map((name) => String(name).toLowerCase()));
  myRole = roleFor(me);
  for (const item of messages.querySelectorAll("li.msg.toolbar-open, li.msg:hover, li.msg:focus-within")) {
    syncModerationAction(item);
  }
  if (whisperTo && !safeUsers.some((name) => sameName(name, whisperTo))) {
    const hasDraft = Boolean(textInput && textInput.value.trim()) || Boolean(replyTo && replyTo.kind === "pm");
    if (hasDraft) {
      const wasOnline = !whisperRecipientOffline;
      whisperRecipientOffline = true;
      syncComposerTarget();
      if (wasOnline) {
        showToast(`${whisperTo} left #${currentRoom}. Your draft is still private — choose a new audience to send.`, "info");
      }
    } else {
      const leftUser = whisperTo;
      setTarget(null);
      showToast(`${leftUser} is no longer in #${currentRoom}. Switched to room chat.`, "info");
    }
  } else if (whisperTo && whisperRecipientOffline) {
    whisperRecipientOffline = false;
    syncComposerTarget();
  }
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

function syncTopicControls() {
  const canEdit = Boolean(joined && (myRole === "owner" || myRole === "moderator"));
  if (roomTopicBtn) {
    roomTopicBtn.hidden = !canEdit;
    roomTopicBtn.textContent = roomTopic ? "Edit topic" : "Set topic";
  }
  if (editTopicBtn) {
    editTopicBtn.hidden = !canEdit;
  }
}

function renderRoomTopic() {
  const clean = String(roomTopic || "").trim();
  if (roomTopicBar && roomTopicText) {
    roomTopicBar.hidden = !joined || !clean;
    roomTopicText.replaceChildren();
    if (clean) {
      appendTextWithLinks(roomTopicText, clean);
    }
  }
  syncTopicControls();
}

async function openTopicModal() {
  if (!joined || (myRole !== "owner" && myRole !== "moderator")) {
    showToast("Only the room owner or a moderator can change the room topic.", "error");
    return;
  }
  const next = await promptModal({
    title: `Topic for #${currentRoom}`,
    message: "Set an agenda, link, or room rule (leave blank to clear).",
    label: "Room topic",
    value: roomTopic,
    placeholder: "Agenda, links, or rules…",
    maxLength: MAX_TOPIC,
    confirmLabel: "Save topic",
    validate(raw) {
      const normalized = String(raw || "").replace(/[\r\n]+/g, " ").trim();
      if (normalized.length > MAX_TOPIC) {
        return `Room topics can be at most ${MAX_TOPIC} characters.`;
      }
      return "";
    }
  });
  if (next === null) return;
  const normalized = String(next).replace(/[\r\n]+/g, " ").trim();
  send({ type: "topic", text: normalized });
}

function canManagePins() {
  return Boolean(joined && (myRole === "owner" || myRole === "moderator"));
}

function isMessagePinned(id) {
  return Boolean(id && pinnedMessages.some((pin) => pin.id === id));
}

function syncMessagePinState(item) {
  if (!item || !item._msgData) return;
  const data = item._msgData;
  const pinned = !data.deleted && isMessagePinned(data.id);
  item.classList.toggle("pinned", pinned);
  syncModerationAction(item);
}

function renderPins() {
  const count = pinnedMessages.length;
  if (roomPinsBar) {
    roomPinsBar.hidden = !joined || count === 0;
  }
  if (!count) {
    pinsExpanded = false;
  }
  if (pinsToggleBtn) {
    pinsToggleBtn.textContent = `📌 Pinned (${count})`;
    pinsToggleBtn.setAttribute("aria-expanded", String(Boolean(count && pinsExpanded)));
  }
  if (roomPinsPreview) {
    if (count > 0) {
      const latest = pinnedMessages[count - 1];
      const snippet = String(latest.text || "").replace(/\s+/g, " ").trim();
      roomPinsPreview.textContent = `${latest.from || "unknown"}: ${snippet}`;
    } else {
      roomPinsPreview.textContent = "";
    }
  }
  if (roomPinsList) {
    roomPinsList.hidden = !count || !pinsExpanded;
    roomPinsList.replaceChildren();
    if (count > 0 && pinsExpanded) {
      const canUnpin = canManagePins();
      for (const pin of pinnedMessages) {
        const li = document.createElement("li");
        li.className = "pin-item";
        li.dataset.id = pin.id || "";
        const copy = document.createElement("div");
        copy.className = "pin-item-copy";
        const meta = document.createElement("span");
        meta.className = "pin-item-meta";
        const shortId = pin.id ? idToShort.get(pin.id) : null;
        const idLabel = shortId != null ? `#${shortId} · ` : "";
        meta.textContent = `${idLabel}${pin.from || "unknown"} · ${formatTime(pin.time)}`;
        const textEl = document.createElement("span");
        textEl.className = "pin-item-text";
        appendTextWithLinks(textEl, pin.text || "");
        copy.append(meta, textEl);
        li.append(copy);

        const actions = document.createElement("div");
        actions.className = "pin-item-actions";
        if (pin.id && messages.querySelector(`[data-id="${CSS.escape(pin.id)}"]`)) {
          const jumpBtn = document.createElement("button");
          jumpBtn.type = "button";
          jumpBtn.className = "text-btn pin-jump-btn";
          jumpBtn.textContent = "Jump";
          jumpBtn.addEventListener("click", () => jumpToMessage(pin.id));
          actions.append(jumpBtn);
        }
        if (canUnpin && pin.id) {
          const unpinBtn = document.createElement("button");
          unpinBtn.type = "button";
          unpinBtn.className = "text-btn danger pin-unpin-btn";
          unpinBtn.textContent = "Unpin";
          unpinBtn.addEventListener("click", () => send({ type: "unpin", id: pin.id }));
          actions.append(unpinBtn);
        }
        if (actions.children.length) {
          li.append(actions);
        }
        roomPinsList.append(li);
      }
    }
  }
  for (const item of messages.children) {
    if (item.classList?.contains("msg")) {
      syncMessagePinState(item);
    }
  }
}

function updateRoomAccessControls() {
  roomAccess.hidden = myRole !== "owner";
  privacyToggle.textContent = roomPrivate ? "Make public" : "Make private";
  changePasswordButton.hidden = !roomPrivate;
  if (e2eeToggleButton) {
    e2eeToggleButton.hidden = !roomPrivate;
    e2eeToggleButton.textContent = roomE2ee ? "Disable E2EE" : "Enable E2EE";
  }
  if (roomE2eeBtn) {
    roomE2eeBtn.hidden = !joined || !roomE2ee;
  }
  createInviteButton.hidden = !roomPrivate;
  refreshInvitesButton.hidden = !roomPrivate;
  if (endRoomButton) endRoomButton.hidden = myRole !== "owner";
  copyLinkBtn.hidden = roomPrivate && !roomHasPassword;
  if (!roomPrivate) inviteList.replaceChildren();
  syncTopicControls();
  renderPins();
  syncRoomModeUi();
}

function isReadOnlyLocked() {
  return Boolean(joined && roomLocked && myRole === "member");
}

function parseSlowModeInput(raw) {
  const text = String(raw ?? "").trim().toLowerCase();
  if (!text) return null;
  if (text === "off" || text === "none" || text === "0") return 0;
  const cleaned = text.endsWith("s") ? text.slice(0, -1).trim() : text;
  if (!/^\d+$/.test(cleaned)) return null;
  const parsed = Number.parseInt(cleaned, 10);
  return parsed >= 0 && parsed <= MAX_SLOW_MODE_SECONDS ? parsed : null;
}

function renderBannedUsers() {
  const canView = Boolean(joined && (myRole === "owner" || myRole === "moderator"));
  if (!bannedUsersWrap || !bannedListEl || !bannedCountEl) return;
  bannedListEl.replaceChildren();
  if (!canView || !bannedUsersList.length) {
    bannedUsersWrap.hidden = true;
    bannedCountEl.textContent = "0";
    return;
  }
  bannedCountEl.textContent = String(bannedUsersList.length);
  bannedUsersWrap.hidden = false;
  for (const name of bannedUsersList) {
    const li = document.createElement("li");
    const label = document.createElement("span");
    label.textContent = name;
    const btn = document.createElement("button");
    btn.type = "button";
    btn.textContent = "Unban";
    btn.addEventListener("click", () => send({ type: "unban", to: name }));
    li.append(label, btn);
    bannedListEl.append(li);
  }
}

function syncRoomModeUi() {
  const canModerate = Boolean(joined && (myRole === "owner" || myRole === "moderator"));
  if (roomModerationSection) {
    roomModerationSection.hidden = !canModerate;
  }
  if (roomLockBtn) {
    roomLockBtn.textContent = roomLocked ? "Unlock room" : "Lock room";
    roomLockBtn.setAttribute("aria-pressed", String(roomLocked));
  }
  if (roomSlowBtn) {
    roomSlowBtn.textContent = roomSlowModeSeconds > 0
      ? `Slow mode: ${roomSlowModeSeconds}s`
      : "Slow mode: Off";
    roomSlowBtn.setAttribute("aria-pressed", String(roomSlowModeSeconds > 0));
  }
  if (roomE2eeBadge) {
    const hasKey = Boolean(roomE2eeKeys.get(currentRoom)?.cryptoKey || roomE2eeKeys.get(currentRoom)?.keyBytes);
    roomE2eeBadge.hidden = !joined || !roomE2ee;
    roomE2eeBadge.classList.toggle("locked", Boolean(joined && roomE2ee && !hasKey));
    roomE2eeBadge.textContent = hasKey ? "🔒 E2EE" : "🔒 E2EE · Unlock";
    roomE2eeBadge.title = hasKey
      ? "End-to-end encrypted room (click to view or manage key)"
      : "End-to-end encrypted room — click to enter room key or passphrase";
  }
  if (roomLockBadge) {
    roomLockBadge.hidden = !joined || !roomLocked;
  }
  if (roomSlowBadge) {
    roomSlowBadge.hidden = !joined || roomSlowModeSeconds <= 0;
    if (roomSlowModeSeconds > 0) {
      roomSlowBadge.textContent = `${roomSlowModeSeconds}s slow`;
    }
  }
  if (roomModeBadges) {
    roomModeBadges.hidden = !joined || (!roomE2ee && !roomLocked && roomSlowModeSeconds <= 0);
  }
  if (!canModerate) {
    bannedUsersList = [];
  }
  renderBannedUsers();
  syncComposerTarget();
}

async function openSlowModeModal() {
  if (myRole !== "owner" && myRole !== "moderator") return;
  const raw = await promptModal({
    title: "Slow mode",
    message: `Set a cooldown between messages (1–${MAX_SLOW_MODE_SECONDS} seconds) or "off" to disable. Moderators are exempt.`,
    label: "Cooldown (seconds or off)",
    value: roomSlowModeSeconds > 0 ? String(roomSlowModeSeconds) : "0",
    placeholder: "e.g. 15 or off",
    confirmLabel: "Save",
    validate: (val) => parseSlowModeInput(val) === null
      ? `Enter "off" or 0–${MAX_SLOW_MODE_SECONDS} seconds.`
      : ""
  });
  if (raw === null) return;
  const seconds = parseSlowModeInput(raw);
  if (seconds !== null) {
    send({ type: "slow", seconds });
  }
}

function inviteUrl(token) {
  const url = new URL(location.origin);
  url.searchParams.set("invite", token);
  const keyEntry = roomE2ee ? roomE2eeKeys.get(currentRoom) : null;
  url.hash = keyEntry?.keyB64 ? formatRoomHash(currentRoom, keyEntry.keyB64) : currentRoom;
  return url.toString();
}

async function copyInviteLink(token) {
  const url = inviteUrl(token);
  try {
    await navigator.clipboard.writeText(url);
    showToast("Invite link copied. Anyone with it can join until revoked.", "success");
  } catch {
    await promptModal({
      title: "Copy invite link",
      message: "Share this invite link carefully. Anyone with it can join until it is revoked.",
      label: "Invite URL",
      value: url,
      readOnly: true,
      confirmLabel: "Done",
      cancelLabel: ""
    });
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
  const addControl = (label, type, confirmOptions) => {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = label;
    button.addEventListener("click", async (event) => {
      event.stopPropagation();
      if (confirmOptions && !(await confirmModal(confirmOptions))) return;
      send({ type, to: name });
    });
    controls.append(button);
  };
  addControl("Kick", "kick", {
    title: `Remove ${name}?`,
    message: `Remove ${name} from #${currentRoom}? They can rejoin.`,
    confirmLabel: "Kick",
    danger: true
  });
  addControl("Ban", "ban", {
    title: `Ban ${name}?`,
    message: `Ban ${name} from #${currentRoom}? They will be removed and blocked from rejoining until unbanned.`,
    confirmLabel: "Ban",
    danger: true
  });
  addControl(isMuted ? "Unmute" : "Mute", isMuted ? "unmute" : "mute");
  if (myRole === "owner") {
    addControl(userRole === "moderator" ? "Demote" : "Promote", userRole === "moderator" ? "demote" : "promote");
    addControl("Make owner", "transfer", {
      title: `Transfer ownership to ${name}?`,
      message: `${name} will become the owner of #${currentRoom} and you will become a member.`,
      confirmLabel: "Transfer ownership",
      danger: true
    });
  }
  item.append(controls);
}

function syncComposerTarget() {
  const offline = Boolean(whisperTo && whisperRecipientOffline);
  const locked = isReadOnlyLocked();
  if (composer) {
    composer.classList.toggle("whispering", Boolean(whisperTo));
    composer.classList.toggle("whisper-offline", offline);
    composer.classList.toggle("room-locked", locked);
  }
  if (whisperBanner && whisperChipLabel) {
    whisperBanner.hidden = !whisperTo;
    if (!whisperTo) {
      whisperChipLabel.textContent = "";
    } else if (offline) {
      whisperChipLabel.textContent = `@${whisperTo} left — whisper paused`;
    } else {
      whisperChipLabel.textContent = `Whispering to @${whisperTo}`;
    }
  }
  if (whisperTo) {
    roomTitle.textContent = whisperTo;
    roomHint.textContent = locked
      ? "This room is locked. Only the owner and moderators can send messages."
      : (offline
        ? `${whisperTo} is no longer in #${currentRoom} · sending paused.`
        : `Private · only ${whisperTo} will see this.`);
    textInput.placeholder = locked
      ? "Room is locked · read-only"
      : (offline ? `${whisperTo} left — choose a new audience` : `Whisper to @${whisperTo}`);
  } else {
    roomTitle.textContent = `#${currentRoom}`;
    roomHint.textContent = locked
      ? "This room is locked. Only the owner and moderators can send messages."
      : (roomSlowModeSeconds > 0
        ? `Slow mode active (${roomSlowModeSeconds}s between messages in #${currentRoom}).`
        : `Messages go to everyone in #${currentRoom}.`);
    textInput.placeholder = locked
      ? "Room is locked · only owner and moderators can send messages"
      : `Message #${currentRoom}`;
  }
  textInput.disabled = locked;
  if (attachBtn) {
    attachBtn.disabled = locked || offline;
  }
  if (sendButton && !editingId) {
    sendButton.textContent = whisperTo ? "Whisper" : "Send";
    sendButton.disabled = offline || locked;
  }
}

function setTarget(name) {
  if (replyTo && replyTo.kind === "pm" && (!name || !sameName(replyTo.peer, name))) {
    clearComposeContext();
  }
  whisperTo = name;
  whisperRecipientOffline = Boolean(
    name && joined && !onlineUsers.some((user) => sameName(user, name))
  );
  syncComposerTarget();
  for (const item of userList.children) {
    const target = item.dataset.target || "";
    item.classList.toggle("active", name ? sameName(target, name) : target === "");
  }
  closePeople();
  textInput.focus();
}

function extractInviteToken(raw) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) return "";
  try {
    const parsed = new URL(trimmed, location.origin);
    const invite = parsed.searchParams.get("invite");
    if (invite) return invite.trim();
  } catch {
    // treat as raw token
  }
  return trimmed;
}

function cancelPendingRoomSwitch() {
  roomSwitchSeq += 1;
  if (roomSwitchController) {
    const controller = roomSwitchController;
    roomSwitchController = null;
    controller.abort();
  }
}

async function switchRoom(rawTarget, switchOptions = "") {
  const opts = typeof switchOptions === "string"
    ? { access: switchOptions }
    : (switchOptions || {});
  const parsedHash = parseRoomHash(rawTarget);
  const target = normalizeRoom(parsedHash.room || rawTarget);
  if (!target) {
    if (joined) {
      showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
      syncLocationHash(currentRoom);
    } else {
      showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
    }
    return;
  }
  const explicitKey = (opts.e2eeKey || parsedHash.key || "").trim();
  if (explicitKey) {
    try {
      await setRoomE2eeKey(target, explicitKey, "fragment");
    } catch {
      showToast("Invalid E2EE key in room link.", "error");
    }
  }
  if (joined && target === currentRoom) {
    cancelPendingRoomSwitch();
    if (explicitKey && roomE2ee) {
      syncLocationHash(currentRoom);
      await reDecryptActiveRoom();
    }
    return;
  }

  if (joined && joinedRooms.has(target)) {
    if (!connection.isOpen()) {
      cancelPendingRoomSwitch();
      showToast("Connection lost. Reconnecting…", "error");
      syncLocationHash(currentRoom);
      return;
    }
    cancelPendingRoomSwitch();
    pendingSwitchRoom = target;
    send({ type: "focus", room: target });
    return;
  }

  if (!joined) {
    cancelPendingRoomSwitch();
    currentRoom = target;
    syncLocationHash(currentRoom);
    joinError.hidden = true;
    if (roomInput) roomInput.value = currentRoom;
    if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
    updateDocumentTitle();
    whisperTo = null;
    pendingPrivateRoom = false;
    pendingE2eeRoom = false;
    pendingRoomPassword = "";
    joinPasswordInput.value = "";
    if (makeE2eeInput) makeE2eeInput.checked = false;
    if (roomStatus && (roomStatus.textContent.startsWith("This room ended")
        || roomStatus.textContent.startsWith("This room has ended"))) {
      roomStatus.textContent = "";
      roomStatus.hidden = true;
    }
    refreshRoomOffer();
    if (connection.isOpen()) {
      renderActiveRooms(latestRooms);
    } else {
      refreshActiveRooms();
    }
    return;
  }

  if (!connection.isOpen()) {
    cancelPendingRoomSwitch();
    showToast("Connection lost. Reconnecting…", "error");
    syncLocationHash(currentRoom);
    return;
  }

  cancelPendingRoomSwitch();
  const seq = roomSwitchSeq;
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  roomSwitchController = controller;
  let roomInfo = null;
  try {
    const resp = await fetch(
      `/room?name=${encodeURIComponent(target)}`,
      controller ? { signal: controller.signal } : undefined
    );
    if (seq !== roomSwitchSeq || !joined || !connection.isOpen()) return;
    if (!resp.ok) {
      showToast("Could not check room status. Try again.", "error");
      syncLocationHash(currentRoom);
      return;
    }
    roomInfo = await resp.json();
    if (seq !== roomSwitchSeq || !joined || !connection.isOpen()) return;
  } catch {
    if (seq !== roomSwitchSeq || !joined || !connection.isOpen()) return;
    showToast("Could not check room status. Try again.", "error");
    syncLocationHash(currentRoom);
    return;
  } finally {
    if (roomSwitchController === controller) {
      roomSwitchController = null;
    }
  }
  if (target === currentRoom) return;

  let password = "";
  let invite = "";
  let access = opts.access ? String(opts.access).trim() : "";
  const isExistingOpen = Boolean(roomInfo && roomInfo.open);

  if (isExistingOpen && !access && roomInfo.private) {
    if (roomInfo.hasPassword) {
      const entered = await promptModal({
        title: `Join #${target}`,
        message: "This room is private. Enter the room password or cancel to stay here.",
        label: "Room password",
        type: "password",
        placeholder: "8–128 characters",
        maxLength: 128,
        confirmLabel: "Join room",
        validate: (value) => (value ? "" : "Enter the room password.")
      });
      if (seq !== roomSwitchSeq || !joined || !connection.isOpen() || target === currentRoom) return;
      if (entered === null) {
        syncLocationHash(currentRoom);
        return;
      }
      password = entered;
    } else {
      const entered = await promptModal({
        title: `Join #${target}`,
        message: "This room is invite-only. Paste an invite link or token, or cancel to stay here.",
        label: "Invite link or token",
        type: "text",
        placeholder: "Paste invite URL or token",
        confirmLabel: "Join room",
        validate: (value) => (extractInviteToken(value) ? "" : "Enter an invite link or token.")
      });
      if (seq !== roomSwitchSeq || !joined || !connection.isOpen() || target === currentRoom) return;
      if (entered === null) {
        syncLocationHash(currentRoom);
        return;
      }
      try {
        const parsedInviteUrl = new URL(entered.trim(), location.origin);
        const fragParts = parseRoomHash(parsedInviteUrl.hash);
        if (fragParts.key) {
          await setRoomE2eeKey(target, fragParts.key, "fragment");
        }
      } catch {
        // ignore raw token without URL
      }
      invite = extractInviteToken(entered);
    }
  } else if (access) {
    try {
      const parsedAccessUrl = new URL(access, location.origin);
      const fragParts = parseRoomHash(parsedAccessUrl.hash);
      if (fragParts.key) {
        await setRoomE2eeKey(target, fragParts.key, "fragment");
      }
    } catch {
      // ignore raw credential
    }
    const extracted = extractInviteToken(access);
    if (extracted !== access) {
      invite = extracted;
      access = "";
    }
  }

  if (seq !== roomSwitchSeq || !joined || !connection.isOpen() || target === currentRoom) return;
  pendingSwitchRoom = target;
  const payload = {
    type: "join",
    room: target,
    username: me,
    token: deviceToken(),
    lifetime: opts.lifetime || pendingLifetime
  };
  if (isExistingOpen) {
    if (password) {
      payload.password = password;
      pendingJoinE2eePasswords.set(target, password);
    }
    if (invite) payload.invite = invite;
    if (access) {
      payload.access = access;
      pendingJoinE2eePasswords.set(target, access);
    }
  } else {
    if (opts.privateRoom) {
      payload.privateRoom = true;
      if (opts.e2ee) payload.e2ee = true;
      if (opts.password) {
        payload.password = opts.password;
        pendingJoinE2eePasswords.set(target, opts.password);
      }
    }
    if (access) payload.access = access;
  }
  send(payload);
}

function addSystem(text) {
  if (text === lastSystem) return;
  lastSystem = text;
  const shouldScroll = isNearBottom();
  const item = document.createElement("li");
  item.className = "system";
  item.textContent = text;
  item.hidden = isFilteringMessages();
  messages.append(item);
  trimRenderedMessages(!shouldScroll);
  if (shouldScroll && !item.hidden) scrollToBottom();
}

function formatTime(iso) {
  const date = iso ? new Date(iso) : new Date();
  if (Number.isNaN(date.getTime())) {
    return new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  }
  return date.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

function jumpToMessage(id) {
  let target = messages.querySelector(`[data-id="${CSS.escape(id)}"]`);
  if (!target) {
    showToast("The original message is no longer in the displayed history.", "info");
    return;
  }
  if (target.hidden && isFilteringMessages()) {
    resetMessageFilters();
    target = messages.querySelector(`[data-id="${CSS.escape(id)}"]`) || target;
  }
  clearTimeout(highlightTimer);
  messages.querySelector(".reply-highlight")?.classList.remove("reply-highlight");
  target.classList.add("reply-highlight");
  target.tabIndex = -1;
  target.focus({ preventScroll: true });
  target.scrollIntoView({ block: "center" });
  highlightTimer = setTimeout(() => target.classList.remove("reply-highlight"), 1800);
}

function messageKind(data) {
  return data.messageType || data.type;
}

function closeMessageToolbars(except = null) {
  for (const open of messages.querySelectorAll("li.msg.toolbar-open, li.msg.picker-open, li.msg.picker-expanded")) {
    if (open !== except) {
      open.classList.remove("toolbar-open", "picker-open", "picker-expanded");
      const toggle = open.querySelector(".react-more-toggle");
      if (toggle) {
        toggle.textContent = "+";
        toggle.setAttribute("aria-label", "More emojis");
      }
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

function syncPickerReactions(item, data) {
  const reactions = data.reactions || {};
  for (const btn of item.querySelectorAll(".react-picker button[data-emoji]")) {
    const people = reactions[btn.dataset.emoji] || [];
    btn.classList.toggle("mine", people.some((name) => sameName(name, me)));
  }
}

function shortIdForMessage(id) {
  if (!id) return null;
  if (idToShort.has(id)) return idToShort.get(id);
  const assigned = nextShortId++;
  idToShort.set(id, assigned);
  shortToId.set(assigned, id);
  return assigned;
}

function resolveMessageTarget(raw) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) return null;
  const numeric = trimmed.startsWith("#") ? trimmed.slice(1) : trimmed;
  let id = trimmed;
  if (/^\d+$/.test(numeric)) {
    const mapped = shortToId.get(Number(numeric));
    if (mapped) id = mapped;
  }
  const item = messages.querySelector(`[data-id="${CSS.escape(id)}"]`);
  if (item && item._msgData) {
    return { id, item, data: item._msgData };
  }
  const pinned = pinnedMessages.find((pin) => pin.id === id);
  if (pinned) {
    return { id, item: null, data: pinned };
  }
  return null;
}

function canDeleteMessage(data) {
  if (!data || data.deleted) return false;
  if (sameName(data.from, me)) return true;
  return messageKind(data) === "chat"
    && (myRole === "owner" || (myRole === "moderator" && roleFor(data.from) === "member"));
}

function renderMessage(data) {
  lastSystem = "";
  const kind = messageKind(data);
  let item = data.id ? messages.querySelector(`[data-id="${CSS.escape(data.id)}"]`) : null;
  const created = !item;
  if (!item) {
    item = document.createElement("li");
    if (data.id) item.dataset.id = data.id;
    item.addEventListener("mouseenter", () => syncModerationAction(item));
    item.addEventListener("focusin", () => syncModerationAction(item));
  }
  item._msgData = data;
  const shortId = shortIdForMessage(data.id);
  if (shortId != null) {
    item.dataset.shortId = String(shortId);
  }

  const isMine = sameName(data.from, me);
  const isMention = !isMine && kind === "chat" && !data.deleted && mentionsMe(data.text || "");
  item.classList.add("msg");
  item.classList.toggle("mine", isMine);
  item.classList.toggle("theirs", !isMine);
  item.classList.toggle("pm", kind === "pm");
  item.classList.toggle("mentioned", isMention);
  item.classList.toggle("pinned", !data.deleted && isMessagePinned(data.id));
  item.classList.toggle("poll-message", Boolean(!data.deleted && data.poll));
  item.classList.toggle("edited", Boolean(data.edited && !data.deleted));
  item.dataset.from = data.from || "";
  item.dataset.kind = kind;
  item.dataset.peer = kind === "pm"
    ? String(isMine ? (data.to || "") : (data.from || "")).toLowerCase()
    : "";
  item.dataset.timeMs = String(parseTimeMs(data.time));
  item.dataset.deleted = data.deleted ? "true" : "false";

  let toolbar = item.querySelector(":scope > .msg-toolbar");
  if (data.deleted) {
    if (toolbar) toolbar.remove();
    toolbar = null;
    item.classList.remove("toolbar-open", "picker-open", "picker-expanded");
  } else if (!toolbar) {
    toolbar = messageToolbar(data, item, shortId);
    item.prepend(toolbar);
    syncModerationAction(item);
  } else {
    syncPickerReactions(item, data);
  }

  const metaText = kind === "pm"
    ? isMine
      ? `whisper to ${data.to}`
      : `whisper from ${data.from}`
    : data.from;
  let meta = item.querySelector(":scope > .meta");
  if (!meta) {
    meta = document.createElement("span");
    meta.className = "meta";
    item.insertBefore(meta, toolbar ? toolbar.nextSibling : item.firstChild);
  }
  if (meta.textContent !== metaText) meta.textContent = metaText;
  if (!isMine && kind !== "pm" && data.from) {
    const palette = avatarStyle(data.from);
    meta.style.setProperty("--sender-dark", palette.meta);
    meta.style.setProperty("--sender-light", palette.metaLight);
  } else {
    meta.style.removeProperty("--sender-dark");
    meta.style.removeProperty("--sender-light");
  }

  let quote = item.querySelector(":scope > .quote");
  if (data.reply) {
    const quoteText = `${data.reply.from}: ${data.reply.text}`;
    if (!quote) {
      quote = document.createElement("button");
      quote.type = "button";
      quote.addEventListener("click", () => jumpToMessage(item._msgData.reply.id));
      quote.className = "quote";
      meta.insertAdjacentElement("afterend", quote);
    }
    quote.disabled = !data.reply.id;
    quote.setAttribute("aria-label", `Jump to quoted message from ${data.reply.from}: ${data.reply.text}`);
    if (quote.textContent !== quoteText) quote.textContent = quoteText;
  } else if (quote) {
    quote.remove();
    quote = null;
  }

  let body = item.querySelector(":scope > .body");
  if (!body) {
    body = document.createElement("span");
    body.className = "body";
    (quote || meta).insertAdjacentElement("afterend", body);
  }
  const text = data.text || "";
  if (data.deleted) {
    if (!body.classList.contains("deleted")) {
      body.className = "body deleted";
      body.textContent = "This message was deleted";
      delete item.dataset.rawText;
      delete item.dataset.highlightQuery;
    }
  } else if (data._encryptedLocked) {
    body.className = "body";
    body.replaceChildren();
    const note = document.createElement("span");
    note.className = "e2ee-locked-note";
    note.textContent = "🔒 Encrypted message — unlock room key to read";
    body.append(note);
    item.dataset.rawText = "";
    delete item.dataset.highlightQuery;
  } else if (created || body.classList.contains("deleted") || item.dataset.rawText !== text || body.querySelector(".e2ee-locked-note")) {
    body.className = "body";
    body.replaceChildren();
    renderFormattedBody(body, text);
    item.dataset.rawText = text;
    delete item.dataset.highlightQuery;
  }

  const hasPreview = !data.deleted && data.preview && /^https?:\/\//.test(data.preview.url || "");
  const previewKey = hasPreview ? JSON.stringify(data.preview) : "";
  let previewEl = item.querySelector(":scope > .preview");
  if (!hasPreview) {
    if (previewEl) previewEl.remove();
    previewEl = null;
    delete item.dataset.previewKey;
  } else if (!previewEl || item.dataset.previewKey !== previewKey) {
    const nextPreview = previewCard(data.preview);
    if (previewEl) {
      previewEl.replaceWith(nextPreview);
    } else {
      body.insertAdjacentElement("afterend", nextPreview);
    }
    previewEl = nextPreview;
    item.dataset.previewKey = previewKey;
  }

  const pollKey = !data.deleted && data.poll ? JSON.stringify(data.poll) : "";
  let pollEl = item.querySelector(":scope > .poll-card");
  if (data.deleted || !data.poll) {
    if (pollEl) pollEl.remove();
    pollEl = null;
    delete item.dataset.pollKey;
  } else if (item.dataset.pollKey !== pollKey) {
    const nextPoll = pollCard(data);
    if (pollEl) {
      pollEl.replaceWith(nextPoll);
    } else {
      (previewEl || body).insertAdjacentElement("afterend", nextPoll);
    }
    pollEl = nextPoll;
    item.dataset.pollKey = pollKey;
  }

  const attachmentKey = !data.deleted && data.attachment ? JSON.stringify(data.attachment) : "";
  let attachmentEl = item.querySelector(":scope > .attachment-card");
  if (data.deleted || !data.attachment) {
    if (attachmentEl) attachmentEl.remove();
    attachmentEl = null;
    revokeAttachmentUrlsForMessage(data.id);
    delete item.dataset.attachmentKey;
  } else if (item.dataset.attachmentKey !== attachmentKey) {
    const nextAttachment = attachmentCard(data, item);
    if (attachmentEl) {
      attachmentEl.replaceWith(nextAttachment);
    } else {
      (pollEl || previewEl || body).insertAdjacentElement("afterend", nextAttachment);
    }
    attachmentEl = nextAttachment;
    item.dataset.attachmentKey = attachmentKey;
  }

  const reactionsKey = !data.deleted ? JSON.stringify(data.reactions || {}) : "";
  let reactionsEl = item.querySelector(":scope > .reactions");
  if (data.deleted) {
    if (reactionsEl) reactionsEl.remove();
    reactionsEl = null;
    delete item.dataset.reactionsKey;
  } else if (item.dataset.reactionsKey !== reactionsKey) {
    const nextReactions = reactionRow(data);
    if (nextReactions) {
      if (reactionsEl) {
        reactionsEl.replaceWith(nextReactions);
      } else {
        (attachmentEl || pollEl || previewEl || body).insertAdjacentElement("afterend", nextReactions);
      }
      reactionsEl = nextReactions;
    } else if (reactionsEl) {
      reactionsEl.remove();
      reactionsEl = null;
    }
    item.dataset.reactionsKey = reactionsKey;
  }

  let time = item.querySelector(":scope > .time");
  const timeText = formatTime(data.time) + (data.edited && !data.deleted ? " · edited" : "");
  if (!time) {
    time = document.createElement("time");
    time.className = "time";
    (reactionsEl || attachmentEl || pollEl || previewEl || body).insertAdjacentElement("afterend", time);
  }
  const isoTime = data.time || new Date().toISOString();
  if (time.dateTime !== isoTime) time.dateTime = isoTime;
  if (time.textContent !== timeText) time.textContent = timeText;
  const fullTitle = shortId != null ? `#${shortId} · ${timeText}` : timeText;
  if (item.title !== fullTitle) item.title = fullTitle;

  const seen = (data.seen || []).filter((name) => !sameName(name, data.from));
  const seenText = seen.length ? `Seen by ${seen.join(", ")}` : "";
  let receipt = item.querySelector(":scope > .seen");
  if (seenText) {
    if (!receipt) {
      receipt = document.createElement("span");
      receipt.className = "seen";
      time.insertAdjacentElement("afterend", receipt);
    }
    if (receipt.textContent !== seenText) receipt.textContent = seenText;
  } else if (receipt) {
    receipt.remove();
  }

  const shouldScroll = created && (replayingHistory || isMine || isNearBottom());
  if (created) {
    messages.append(item);
    trimRenderedMessages(!shouldScroll);
  }
  refreshGroupingAround(item);
  applyFilterToMessage(item);
  if (!replayingHistory) {
    refreshSearchSummary();
  }
  if (created) {
    if (!replayingHistory && kind === "chat") {
      roomSeenSeq.set(currentRoom, (roomSeenSeq.get(currentRoom) || 0) + 1);
    }
    updateEmptyRoomCard();
    if (shouldScroll && !item.hidden) {
      scrollToBottom();
    } else if (!replayingHistory && !item.hidden) {
      unreadBelowCount += 1;
      showNewMessagesPill();
    }
    if (!replayingHistory && !isMine && !data.deleted) {
      if (document.hidden || !document.hasFocus()) {
        unreadTabCount += 1;
        updateDocumentTitle();
      }
      if (kind === "pm" || isMention) {
        notifyIncomingAlert(data, kind === "pm");
      }
    }
  }
  return item;
}

function renderFormattedBody(parent, text) {
  const fencePattern = /```(?:[A-Za-z0-9_+-]+)?[ \t]*\n?([\s\S]*?)```/g;
  let last = 0;
  for (const match of text.matchAll(fencePattern)) {
    if (match.index > last) {
      appendInlineMarkdown(parent, text.slice(last, match.index));
    }
    const pre = document.createElement("pre");
    const code = document.createElement("code");
    code.textContent = match[1].replace(/\n$/, "");
    pre.append(code);
    parent.append(pre);
    last = match.index + match[0].length;
  }
  if (last < text.length) {
    appendInlineMarkdown(parent, text.slice(last));
  }
}

function appendInlineMarkdown(parent, text) {
  const codePattern = /`([^`\n]+)`/g;
  let last = 0;
  for (const match of text.matchAll(codePattern)) {
    if (match.index > last) {
      appendStyledText(parent, text.slice(last, match.index), 0);
    }
    const code = document.createElement("code");
    code.textContent = match[1];
    parent.append(code);
    last = match.index + match[0].length;
  }
  if (last < text.length) {
    appendStyledText(parent, text.slice(last), 0);
  }
}

function appendMention(parent, token) {
  const username = token.slice(1);
  const btn = document.createElement("button");
  btn.type = "button";
  btn.className = "mention" + (sameName(username, me) ? " self" : "");
  btn.dataset.user = username;
  btn.textContent = token;
  btn.addEventListener("click", (event) => {
    event.stopPropagation();
    if (sameName(username, me)) return;
    const online = onlineUsers.find((name) => sameName(name, username));
    if (online) {
      setTarget(online);
    } else {
      showToast(`${username} is not online in #${currentRoom}.`, "info");
    }
  });
  parent.append(btn);
}

function appendStyledText(parent, text, depth) {
  if (depth > 2) {
    appendTextWithLinks(parent, text);
    return;
  }
  const tokenPattern = /(https?:\/\/[^\s<]+)|(\*\*[^*\n]+?\*\*)|(\*[^\s*\n](?:[^*\n]*?[^\s*\n])?\*)|((?:^|(?<=[^A-Za-z0-9_]))@[A-Za-z0-9_]{1,20}(?=$|[^A-Za-z0-9_]))/gi;
  let last = 0;
  for (const match of text.matchAll(tokenPattern)) {
    if (match.index > last) {
      parent.append(document.createTextNode(text.slice(last, match.index)));
    }
    if (match[1]) {
      appendSingleUrl(parent, match[1]);
    } else if (match[2]) {
      const strong = document.createElement("strong");
      appendStyledText(strong, match[2].slice(2, -2), depth + 1);
      parent.append(strong);
    } else if (match[3]) {
      const em = document.createElement("em");
      appendStyledText(em, match[3].slice(1, -1), depth + 1);
      parent.append(em);
    } else if (match[4]) {
      appendMention(parent, match[4]);
    }
    last = match.index + match[0].length;
  }
  if (last < text.length) {
    parent.append(document.createTextNode(text.slice(last)));
  }
}

function trimTrailingUrlPunctuation(rawUrl) {
  let end = rawUrl.length;
  let openParens = 0;
  let closeParens = 0;
  for (let i = 0; i < end; i++) {
    const ch = rawUrl[i];
    if (ch === "(") openParens += 1;
    else if (ch === ")") closeParens += 1;
  }
  while (end > 0) {
    const last = rawUrl[end - 1];
    if (last === ")" && closeParens > openParens) {
      closeParens -= 1;
      end -= 1;
    } else if (last === "." || last === "," || last === "!" || last === "?" || last === ";" || last === ":") {
      end -= 1;
    } else {
      break;
    }
  }
  return rawUrl.slice(0, end);
}

function appendSingleUrl(parent, rawUrl) {
  const url = trimTrailingUrlPunctuation(rawUrl);
  const trailing = rawUrl.slice(url.length);
  if (/^https?:\/\//i.test(url)) {
    const link = document.createElement("a");
    link.href = url;
    link.textContent = url;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    parent.append(link);
    if (trailing) {
      parent.append(document.createTextNode(trailing));
    }
  } else {
    parent.append(document.createTextNode(rawUrl));
  }
}

function appendTextWithLinks(parent, text) {
  const pattern = /(https?:\/\/[^\s<]+)|((?:^|(?<=[^A-Za-z0-9_]))@[A-Za-z0-9_]{1,20}(?=$|[^A-Za-z0-9_]))/gi;
  let last = 0;
  for (const match of text.matchAll(pattern)) {
    if (match.index > last) {
      parent.append(document.createTextNode(text.slice(last, match.index)));
    }
    if (match[1]) {
      appendSingleUrl(parent, match[1]);
    } else if (match[2]) {
      appendMention(parent, match[2]);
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

function parsePollInput(raw) {
  const input = String(raw || "").trim();
  if (!input) return null;
  const splitPipe = () => input.split("|").map((s) => s.trim()).filter(Boolean);
  let tokens;
  if (!input.startsWith('"') && !input.startsWith("'") && input.includes("|")) {
    tokens = splitPipe();
  } else {
    tokens = [];
    let i = 0;
    while (i < input.length) {
      while (i < input.length && /\s/.test(input[i])) i += 1;
      if (i >= input.length) break;
      const first = input[i];
      let current = "";
      if (first === '"' || first === "'") {
        i += 1;
        while (i < input.length) {
          const ch = input[i++];
          if (ch === "\\" && i < input.length) {
            current += input[i++];
          } else if (ch === first) {
            break;
          } else {
            current += ch;
          }
        }
      } else {
        while (i < input.length && !/\s/.test(input[i])) {
          current += input[i++];
        }
      }
      const cleaned = current.trim();
      if (cleaned) tokens.push(cleaned);
    }
    if (tokens.length < 1 + MIN_POLL_OPTIONS && input.includes("|")) {
      tokens = splitPipe();
    }
  }
  if (tokens.length < 1 + MIN_POLL_OPTIONS) return null;
  const question = tokens[0].replace(/[\r\n]+/g, " ").trim();
  if (!question || question.length > MAX_POLL_QUESTION) return null;
  const options = [];
  const seen = new Set();
  for (const rawOpt of tokens.slice(1)) {
    const opt = rawOpt.replace(/[\r\n]+/g, " ").trim();
    if (!opt || opt.length > MAX_POLL_OPTION || seen.has(opt.toLowerCase())) return null;
    seen.add(opt.toLowerCase());
    options.push(opt);
  }
  if (options.length < MIN_POLL_OPTIONS || options.length > MAX_POLL_OPTIONS) return null;
  return { question, options };
}

function pollCard(data) {
  const poll = data.poll || {};
  const options = Array.isArray(poll.options) ? poll.options : [];
  const totalVotes = options.reduce((sum, opt) => sum + (Array.isArray(opt.votes) ? opt.votes.length : 0), 0);

  const card = document.createElement("div");
  card.className = "poll-card";
  card.setAttribute("role", "group");
  card.setAttribute("aria-label", `Poll: ${poll.question || data.text || ""}`);

  const list = document.createElement("div");
  list.className = "poll-options";
  options.forEach((opt, idx) => {
    const votes = Array.isArray(opt.votes) ? opt.votes : [];
    const count = votes.length;
    const pct = totalVotes > 0 ? Math.round((count * 100) / totalVotes) : 0;
    const mine = votes.some((name) => sameName(name, me));

    const button = document.createElement("button");
    button.type = "button";
    button.className = "poll-option";
    button.classList.toggle("voted", mine);
    button.setAttribute("aria-pressed", String(mine));
    button.title = votes.length ? votes.join(", ") : "Click to vote";
    button.addEventListener("click", (event) => {
      event.stopPropagation();
      send({ type: "vote", id: data.id, option: idx });
    });

    const fill = document.createElement("span");
    fill.className = "poll-fill";
    fill.style.width = `${pct}%`;

    const row = document.createElement("span");
    row.className = "poll-option-row";
    const label = document.createElement("span");
    label.className = "poll-option-label";
    label.textContent = `${idx + 1}. ${opt.text}`;
    const meta = document.createElement("span");
    meta.className = "poll-option-meta";
    meta.textContent = `${count} (${pct}%)`;

    row.append(label, meta);
    button.append(fill, row);
    list.append(button);
  });

  const footer = document.createElement("div");
  footer.className = "poll-footer";
  footer.textContent = `${totalVotes} ${totalVotes === 1 ? "vote" : "votes"} · Click an option to vote`;
  card.append(list, footer);
  return card;
}

function formatByteSize(bytes) {
  const num = Number(bytes || 0);
  if (num < 1024) return `${num} B`;
  if (num < 1024 * 1024) return `${(num / 1024).toFixed(1)} KB`;
  return `${(num / (1024 * 1024)).toFixed(1)} MB`;
}

function attachmentHeaders(extra = {}) {
  return {
    "X-Wisp-Room": encodeURIComponent(currentRoom),
    "X-Wisp-User": encodeURIComponent(me),
    "X-Wisp-Token": deviceToken(),
    ...extra
  };
}

function attachmentFetchUrl(attId) {
  return `/attachments/${encodeURIComponent(attId)}?room=${encodeURIComponent(currentRoom)}`;
}

function revokeAttachmentUrlsForMessage(messageId) {
  if (!messageId) return;
  for (const [key, url] of attachmentObjectUrls.entries()) {
    if (key.startsWith(`${messageId}:`)) {
      URL.revokeObjectURL(url);
      attachmentObjectUrls.delete(key);
    }
  }
}

function revokeAllAttachmentUrls() {
  for (const url of attachmentObjectUrls.values()) {
    URL.revokeObjectURL(url);
  }
  attachmentObjectUrls.clear();
}

async function fetchAttachmentResponse(attId) {
  const res = await fetch(attachmentFetchUrl(attId), { headers: attachmentHeaders() });
  if (!res.ok) {
    let message = `Could not load attachment (${res.status}).`;
    try {
      const payload = await res.json();
      if (payload?.error) message = payload.error;
    } catch {
      // ignore
    }
    throw new Error(message);
  }
  return res;
}

async function downloadAttachment(att) {
  if (!att?.id) return;
  try {
    const res = await fetchAttachmentResponse(att.id);
    const blob = typeof res.blob === "function"
      ? await res.blob()
      : new Blob([typeof res.text === "function" ? await res.text() : ""], { type: att.mimeType || "application/octet-stream" });
    downloadBlobFile(att.name || "attachment.bin", blob);
  } catch (err) {
    showToast(err.message || "Could not download attachment.", "error");
  }
}

function attachmentCard(data, item) {
  const att = data.attachment;
  const card = document.createElement("div");
  card.className = "attachment-card";

  const header = document.createElement("div");
  header.className = "attachment-header";

  const titleWrap = document.createElement("div");
  const titleStrong = document.createElement("strong");
  titleStrong.textContent = att.name || "attachment";
  const metaSpan = document.createElement("span");
  metaSpan.className = "attachment-meta";
  const parts = [];
  if (att.kind === "snippet" && att.lineCount) {
    parts.push(`${att.lineCount} ${att.lineCount === 1 ? "line" : "lines"}`);
  }
  if (att.language) parts.push(att.language);
  parts.push(formatByteSize(att.sizeBytes));
  metaSpan.textContent = ` · ${parts.join(" · ")}`;
  titleWrap.append(titleStrong, metaSpan);

  const actions = document.createElement("div");
  actions.className = "attachment-actions";

  let codeEl = null;
  if (att.kind === "snippet") {
    const copyBtn = document.createElement("button");
    copyBtn.type = "button";
    copyBtn.className = "snippet-copy-btn";
    copyBtn.textContent = "Copy";
    copyBtn.addEventListener("click", async (event) => {
      event.stopPropagation();
      try {
        const text = item._fullSnippetText != null
          ? item._fullSnippetText
          : await (await fetchAttachmentResponse(att.id)).text();
        item._fullSnippetText = text;
        await navigator.clipboard.writeText(text);
        showToast("Snippet copied.", "success");
      } catch (err) {
        showToast(err.message || "Could not copy snippet.", "error");
      }
    });

    const expandBtn = document.createElement("button");
    expandBtn.type = "button";
    expandBtn.className = "snippet-expand-btn";
    expandBtn.textContent = "Expand";
    expandBtn.setAttribute("aria-expanded", "false");
    expandBtn.addEventListener("click", async (event) => {
      event.stopPropagation();
      if (!codeEl) return;
      const expanded = expandBtn.getAttribute("aria-expanded") === "true";
      if (expanded) {
        codeEl.textContent = att.preview || "";
        expandBtn.textContent = "Expand";
        expandBtn.setAttribute("aria-expanded", "false");
        return;
      }
      try {
        const fullText = item._fullSnippetText != null
          ? item._fullSnippetText
          : await (await fetchAttachmentResponse(att.id)).text();
        item._fullSnippetText = fullText;
        codeEl.textContent = fullText;
        expandBtn.textContent = "Collapse";
        expandBtn.setAttribute("aria-expanded", "true");
      } catch (err) {
        showToast(err.message || "Could not load snippet.", "error");
      }
    });
    actions.append(copyBtn, expandBtn);
  }

  const downloadBtn = document.createElement("button");
  downloadBtn.type = "button";
  downloadBtn.className = "attachment-download-btn";
  downloadBtn.textContent = "Download";
  downloadBtn.addEventListener("click", (event) => {
    event.stopPropagation();
    downloadAttachment(att);
  });
  actions.append(downloadBtn);
  header.append(titleWrap, actions);
  card.append(header);

  if (att.kind === "image") {
    const img = document.createElement("img");
    img.className = "attachment-img";
    img.alt = att.name || "Shared image";
    card.append(img);
    fetchAttachmentResponse(att.id)
      .then((res) => res.blob())
      .then((blob) => {
        if (!joined || (data.room && data.room !== currentRoom)) return;
        const url = URL.createObjectURL(blob);
        const key = `${data.id || att.id}:${att.id}`;
        if (attachmentObjectUrls.has(key)) {
          URL.revokeObjectURL(attachmentObjectUrls.get(key));
        }
        attachmentObjectUrls.set(key, url);
        img.src = url;
      })
      .catch(() => {
        img.hidden = true;
      });
  } else if (att.kind === "snippet") {
    const pre = document.createElement("pre");
    pre.className = "snippet-code";
    codeEl = document.createElement("code");
    codeEl.textContent = att.preview || "";
    pre.append(codeEl);
    card.append(pre);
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

function messageToolbar(data, item, shortId = null) {
  const bar = document.createElement("div");
  bar.className = "msg-toolbar";
  bar.setAttribute("role", "toolbar");
  bar.setAttribute("aria-label", "Message actions");

  if (shortId != null) {
    const idBadge = document.createElement("span");
    idBadge.className = "toolbar-id";
    idBadge.textContent = `#${shortId}`;
    bar.append(idBadge);
  }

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
    if (opening) syncModerationAction(item);
    item.classList.toggle("picker-open", opening);
    item.classList.toggle("toolbar-open", opening);
    if (!opening) item.classList.remove("picker-expanded");
  });
  bar.append(reactBtn);

  const picker = document.createElement("div");
  picker.className = "react-picker";
  const reactions = data.reactions || {};
  const appendEmojiButton = (container, emoji) => {
    const people = reactions[emoji] || [];
    const btn = document.createElement("button");
    btn.type = "button";
    btn.dataset.emoji = emoji;
    btn.textContent = emoji;
    btn.setAttribute("aria-label", `React with ${emoji}`);
    if (people.some((name) => sameName(name, me))) btn.classList.add("mine");
    btn.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      send({ type: "react", id: data.id, emoji });
    });
    container.append(btn);
  };

  const quickRow = document.createElement("div");
  quickRow.className = "react-quick-row";
  for (const emoji of REACTIONS) {
    appendEmojiButton(quickRow, emoji);
  }
  const moreToggle = document.createElement("button");
  moreToggle.type = "button";
  moreToggle.className = "react-more-toggle";
  moreToggle.textContent = "+";
  moreToggle.setAttribute("aria-label", "More emojis");
  moreToggle.title = "More emojis";
  moreToggle.addEventListener("click", (event) => {
    event.stopPropagation();
    const expanded = item.classList.toggle("picker-expanded");
    moreToggle.textContent = expanded ? "−" : "+";
    moreToggle.setAttribute("aria-label", expanded ? "Fewer emojis" : "More emojis");
  });
  quickRow.append(moreToggle);
  picker.append(quickRow);

  const moreTray = document.createElement("div");
  moreTray.className = "react-more";
  const moreGrid = document.createElement("div");
  moreGrid.className = "react-more-grid";
  for (const emoji of EXTRA_REACTIONS) {
    appendEmojiButton(moreGrid, emoji);
  }
  moreTray.append(moreGrid);

  const customRow = document.createElement("div");
  customRow.className = "react-custom-row";
  const customInput = document.createElement("input");
  customInput.type = "text";
  customInput.className = "react-custom-input";
  customInput.maxLength = 16;
  customInput.placeholder = "Any emoji…";
  customInput.setAttribute("aria-label", "Custom emoji reaction");
  const submitCustomEmoji = () => {
    const emoji = customInput.value.trim();
    if (!emoji || !/[^\x00-\x7F]/.test(emoji) || emoji.length > 16) {
      showToast("Enter or paste an emoji to react.", "error");
      return;
    }
    customInput.value = "";
    closeMessageToolbars();
    send({ type: "react", id: data.id, emoji });
  };
  customInput.addEventListener("click", (event) => event.stopPropagation());
  customInput.addEventListener("keydown", (event) => {
    if (event.key === "Enter") {
      event.preventDefault();
      event.stopPropagation();
      submitCustomEmoji();
    }
  });
  const customAdd = document.createElement("button");
  customAdd.type = "button";
  customAdd.className = "react-custom-add";
  customAdd.textContent = "Add";
  customAdd.addEventListener("click", (event) => {
    event.stopPropagation();
    submitCustomEmoji();
  });
  customRow.append(customInput, customAdd);
  moreTray.append(customRow);
  picker.append(moreTray);
  bar.append(picker);

  const reply = document.createElement("button");
  reply.type = "button";
  reply.className = "toolbar-btn";
  reply.textContent = "Reply";
  reply.addEventListener("click", (event) => {
    event.stopPropagation();
    closeMessageToolbars();
    startReply(item._msgData || data);
  });
  bar.append(reply);

  const copy = document.createElement("button");
  copy.type = "button";
  copy.className = "toolbar-btn";
  copy.textContent = "Copy";
  copy.addEventListener("click", async (event) => {
    event.stopPropagation();
    closeMessageToolbars();
    const text = (item._msgData || data).text || "";
    try {
      await navigator.clipboard.writeText(text);
      showToast("Message copied.", "success");
    } catch {
      await promptModal({
        title: "Copy message",
        message: "Copy this message text:",
        label: "Message",
        value: text,
        readOnly: true,
        confirmLabel: "Done",
        cancelLabel: ""
      });
    }
  });
  bar.append(copy);

  if (sameName(data.from, me)) {
    if (!data.poll) {
      const edit = document.createElement("button");
      edit.type = "button";
      edit.className = "toolbar-btn";
      edit.textContent = "Edit";
      edit.addEventListener("click", (event) => {
        event.stopPropagation();
        closeMessageToolbars();
        startEdit(item._msgData || data);
      });
      bar.append(edit);
    }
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
    bar.append(remove);
  }
  return bar;
}

function syncModerationAction(item) {
  const data = item._msgData;
  const bar = item.querySelector(":scope > .msg-toolbar");
  if (!bar) return;

  const existingPin = bar.querySelector(".pin-toggle");
  const canPinMsg = !data.deleted && messageKind(data) === "chat" && canManagePins() && Boolean(data.id);
  if (!canPinMsg) {
    existingPin?.remove();
  } else {
    const pinned = isMessagePinned(data.id);
    const pinBtn = existingPin || document.createElement("button");
    if (!existingPin) {
      pinBtn.type = "button";
      pinBtn.className = "toolbar-btn pin-toggle";
      pinBtn.addEventListener("click", (event) => {
        event.stopPropagation();
        closeMessageToolbars();
        send({ type: isMessagePinned(data.id) ? "unpin" : "pin", id: data.id });
      });
      bar.append(pinBtn);
    }
    pinBtn.textContent = pinned ? "Unpin" : "Pin";
  }

  if (data.deleted || messageKind(data) !== "chat" || sameName(data.from, me)) return;
  const existing = bar.querySelector(".mod-delete");
  const allowed = canDeleteMessage(data);
  if (!allowed) {
    existing?.remove();
    return;
  }
  if (existing) return;
  const remove = document.createElement("button");
  remove.type = "button";
  remove.className = "toolbar-btn danger mod-delete";
  remove.textContent = "Mod delete";
  remove.addEventListener("click", (event) => {
    event.stopPropagation();
    closeMessageToolbars();
    send({ type: "delete", id: data.id });
  });
  bar.append(remove);
}

function startReply(data) {
  const kind = messageKind(data);
  let peer = null;
  if (kind === "pm") {
    const rawPeer = sameName(data.from, me) ? data.to : data.from;
    if (!rawPeer) {
      showToast("Could not determine the recipient for this whisper.", "error");
      return;
    }
    peer = onlineUsers.find((name) => sameName(name, rawPeer)) || rawPeer;
    setTarget(peer);
  }
  editingId = null;
  replyTo = { id: data.id, from: data.from, text: data.text || "", kind, peer };
  composeContext.hidden = false;
  composeLabel.textContent = kind === "pm"
    ? `Replying privately to @${peer}`
    : `Replying to ${data.from}`;
  if (sendButton) {
    sendButton.textContent = (whisperTo || kind === "pm") ? "Whisper" : "Send";
    sendButton.disabled = Boolean(whisperTo && whisperRecipientOffline);
  }
  textInput.focus();
}

function resizeComposer() {
  if (!textInput) return;
  textInput.style.height = "auto";
  textInput.style.height = `${Math.min(textInput.scrollHeight, 144)}px`;
}

function startEdit(data) {
  if (!data.id) {
    addSystem("This message cannot be edited.");
    return;
  }
  if (data._encryptedLocked) {
    showToast("Unlock the E2EE room key before editing this message.", "error");
    return;
  }
  replyTo = null;
  editingId = data.id;
  textInput.value = data.text || "";
  resizeComposer();
  composeContext.hidden = false;
  composeLabel.textContent = "Editing your message. Change it, then press Save.";
  sendButton.textContent = "Save";
  sendButton.disabled = false;
  textInput.focus();
  textInput.select();
  document.getElementById("composer").scrollIntoView({ block: "end" });
}

function clearComposeContext() {
  replyTo = null;
  editingId = null;
  composeContext.hidden = true;
  composeLabel.textContent = "";
  if (sendButton) {
    sendButton.textContent = whisperTo ? "Whisper" : "Send";
    sendButton.disabled = Boolean(whisperTo && whisperRecipientOffline);
  }
}

function applySeenEvent(user, ids) {
  if (!user || !Array.isArray(ids)) return;
  for (const id of ids) {
    const item = id ? messages.querySelector(`[data-id="${CSS.escape(id)}"]`) : null;
    if (!item || !item._msgData) continue;
    const data = item._msgData;
    if (sameName(data.from, user)) continue;
    const seenList = Array.isArray(data.seen) ? data.seen : (data.seen = []);
    if (!seenList.some((name) => sameName(name, user))) {
      seenList.push(user);
    }
    const visibleSeen = seenList.filter((name) => !sameName(name, data.from));
    const seenText = visibleSeen.length ? `Seen by ${visibleSeen.join(", ")}` : "";
    let receipt = item.querySelector(":scope > .seen");
    if (seenText) {
      if (!receipt) {
        receipt = document.createElement("span");
        receipt.className = "seen";
        const time = item.querySelector(":scope > .time");
        if (time) {
          time.insertAdjacentElement("afterend", receipt);
        } else {
          item.append(receipt);
        }
      }
      if (receipt.textContent !== seenText) receipt.textContent = seenText;
    }
    if (sameName(user, me)) {
      sentSeenIds.add(id);
      delete item.dataset.unseen;
      visibleMessageEls.delete(item);
      if (seenObserver) {
        seenObserver.unobserve(item);
      }
    }
  }
}

function pruneMessageElementTracking(el) {
  if (!el) return;
  visibleMessageEls.delete(el);
  if (seenObserver) {
    seenObserver.unobserve(el);
  }
  const id = el.dataset?.id;
  if (id) {
    pendingSeen.delete(id);
    sentSeenIds.delete(id);
    const shortId = idToShort.get(id);
    if (shortId !== undefined) {
      idToShort.delete(id);
      shortToId.delete(shortId);
    }
  }
}

function trimRenderedMessages(preserveScroll = false) {
  const excess = messages.children.length - maxRenderedMessages;
  if (excess <= 0) return;
  const beforeHeight = preserveScroll ? messages.scrollHeight : 0;
  for (let i = 0; i < excess; i += 1) {
    const oldest = messages.firstElementChild;
    if (!oldest) break;
    pruneMessageElementTracking(oldest);
    oldest.remove();
  }
  if (!pendingSeen.size && seenTimer) {
    clearTimeout(seenTimer);
    seenTimer = undefined;
  }
  const first = messages.firstElementChild;
  if (first) {
    refreshGroupingAround(first);
  }
  if (preserveScroll && Number.isFinite(beforeHeight) && Number.isFinite(messages.scrollHeight)) {
    const removedHeight = Math.max(0, beforeHeight - messages.scrollHeight);
    if (removedHeight > 0) {
      messages.scrollTop = Math.max(0, messages.scrollTop - removedHeight);
    }
  }
}

function resetSeenTracking() {
  clearTimeout(seenTimer);
  seenTimer = undefined;
  pendingSeen.clear();
  sentSeenIds.clear();
  visibleMessageEls.clear();
  if (seenObserver) {
    seenObserver.disconnect();
  }
}

function flushPendingSeen() {
  clearTimeout(seenTimer);
  seenTimer = undefined;
  if (!joined || document.hidden || !pendingSeen.size) return;
  const ids = [];
  for (const id of pendingSeen) {
    ids.push(id);
    if (ids.length >= 30) break;
  }
  for (const id of ids) {
    pendingSeen.delete(id);
    sentSeenIds.add(id);
  }
  if (ids.length) {
    send({ type: "seen", ids });
  }
  if (pendingSeen.size) {
    seenTimer = setTimeout(flushPendingSeen, 400);
  }
}

function markMessageElementSeen(el) {
  if (!el || el.hidden || !el.isConnected || !joined || document.hidden) return;
  const id = el.dataset.id;
  if (!id || el.dataset.unseen !== "true" || sentSeenIds.has(id)) return;
  delete el.dataset.unseen;
  visibleMessageEls.delete(el);
  if (seenObserver) {
    seenObserver.unobserve(el);
  }
  pendingSeen.add(id);
  clearTimeout(seenTimer);
  seenTimer = setTimeout(flushPendingSeen, 400);
}

function isElementVisibleInMessages(el) {
  if (!el || el.hidden || !el.isConnected) return false;
  const rootRect = messages.getBoundingClientRect();
  const rect = el.getBoundingClientRect();
  return rect.bottom > rootRect.top && rect.top < rootRect.bottom;
}

function scanVisibleSeen() {
  if (!joined || document.hidden) return;
  if (seenObserver) {
    for (const el of [...visibleMessageEls]) {
      markMessageElementSeen(el);
    }
  } else {
    for (const el of messages.querySelectorAll("li.msg[data-unseen='true']")) {
      if (isElementVisibleInMessages(el)) {
        markMessageElementSeen(el);
      }
    }
  }
  if (pendingSeen.size && !seenTimer) {
    seenTimer = setTimeout(flushPendingSeen, 400);
  }
}

function noteSeen(data, item) {
  if (!item) return;
  const id = data && data.id;
  const unseen = Boolean(
    id
    && !data.deleted
    && !sameName(data.from, me)
    && !sentSeenIds.has(id)
    && !(data.seen || []).some((name) => sameName(name, me))
  );
  if (!unseen) {
    delete item.dataset.unseen;
    visibleMessageEls.delete(item);
    if (seenObserver) {
      seenObserver.unobserve(item);
    }
    if (id && data.deleted) {
      pendingSeen.delete(id);
    }
    return;
  }
  item.dataset.unseen = "true";
  if (seenObserver) {
    seenObserver.observe(item);
  } else if (joined && !document.hidden && isElementVisibleInMessages(item)) {
    markMessageElementSeen(item);
  }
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
  clearTimeout(typingTimer);
  typingTimer = undefined;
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
  typingTimer = setTimeout(renderTyping, 1000);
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
  if (joinPasswordWrap) {
    joinPasswordWrap.hidden = !makePrivateInput.checked;
  }
  if (joinE2eeWrap) {
    joinE2eeWrap.hidden = !makePrivateInput.checked;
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
  syncEndedExportControls();
  if (!connection.isOpen()) {
    refreshActiveRooms();
  }
  startRoomOffer();
}

function selectedLifetime() {
  const picked = document.querySelector("input[name=lifetime]:checked");
  return picked ? picked.value : "1h";
}

function startRoomOffer() {
  stopRoomOffer();
  if (joined || document.hidden) {
    return;
  }
  roomOfferTimer = setInterval(() => {
    if (joined || document.hidden) {
      stopRoomOffer();
      return;
    }
    refreshRoomOffer();
    if (!connection.isOpen()) {
      refreshActiveRooms();
    }
  }, 5000);
}

function stopRoomOffer() {
  clearInterval(roomOfferTimer);
  roomOfferTimer = undefined;
  roomOfferSeq += 1;
  if (roomOfferController) {
    const controller = roomOfferController;
    roomOfferController = null;
    controller.abort();
  }
}

async function refreshRoomOffer() {
  roomOfferSeq += 1;
  const seq = roomOfferSeq;
  const targetRoom = currentRoom;
  if (roomOfferController) {
    roomOfferController.abort();
  }
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  roomOfferController = controller;
  let room;
  try {
    const resp = await fetch(
      `/room?name=${encodeURIComponent(targetRoom)}`,
      controller ? { signal: controller.signal } : undefined
    );
    if (!resp.ok || seq !== roomOfferSeq || joined || targetRoom !== currentRoom) return;
    room = await resp.json();
  } catch (error) {
    return;
  } finally {
    if (roomOfferController === controller) {
      roomOfferController = null;
    }
  }
  if (seq !== roomOfferSeq || joined || targetRoom !== currentRoom) {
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
    if (joinE2eeWrap) joinE2eeWrap.hidden = true;
    if (makeE2eeInput) makeE2eeInput.checked = false;
    roomStatus.hidden = false;
    const inviteNeedsFallback = invitePresent && !joinError.hidden;
    const showPasswordField = room.private && room.hasPassword && (!invitePresent || inviteNeedsFallback);
    joinPasswordWrap.hidden = !showPasswordField;
    if (joinPasswordWrap.hidden) {
      joinPasswordInput.value = "";
    }
    if (room.private) {
      if (invitePresent && !inviteNeedsFallback) {
        roomStatus.textContent = `Room #${currentRoom} is private. You have an invite link ready to join.`;
      } else if (room.hasPassword) {
        roomStatus.textContent = `Room #${currentRoom} is private. Enter the room password below or use an invite link.`;
      } else {
        roomStatus.textContent = `Room #${currentRoom} is invite-only. Join with an invite link from the owner.`;
      }
    } else {
      const lifetimeText = room.lifetime === "last"
        ? "Messages disappear when the last person leaves."
        : `It ends in ${formatRemaining(Date.parse(room.expiresAt) - Date.now())}.`;
      roomStatus.textContent = room.topic
        ? `Room #${currentRoom} is open. ${lifetimeText} Topic: ${room.topic}`
        : `Room #${currentRoom} is open. ${lifetimeText}`;
    }
    joinSubmit.textContent = saved ? `Continue as ${saved}` : "Join the room";
  } else {
    joinSubmit.disabled = invitePresent;
    lifetimePicker.hidden = invitePresent;
    if (joinE2eeWrap) {
      joinE2eeWrap.hidden = invitePresent || !makePrivateInput.checked;
      if (joinE2eeWrap.hidden && makeE2eeInput) makeE2eeInput.checked = false;
    }
    joinPasswordWrap.hidden = invitePresent || !makePrivateInput.checked;
    if (joinPasswordWrap.hidden) {
      joinPasswordInput.value = "";
    }
    if (invitePresent) {
      roomStatus.hidden = false;
      roomStatus.textContent = "This invite link is invalid or the room has ended.";
    } else if (!roomStatus.textContent.startsWith("This room ended")
        && !roomStatus.textContent.startsWith("This room has ended")) {
      roomStatus.hidden = true;
    }
    joinSubmit.textContent = saved ? `Start #${currentRoom} as ${saved}` : `Start #${currentRoom}`;
  }
}

function renderJoinActiveRooms(list) {
  if (!joinRoomsWrap || !joinRoomsList) return;
  const openRooms = (list || []).filter((r) => r.open);
  joinRoomsList.replaceChildren();
  if (!openRooms.length) {
    joinRoomsWrap.hidden = true;
    return;
  }
  joinRoomsWrap.hidden = false;
  for (const r of openRooms) {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = "join-room-chip" + (r.room === currentRoom ? " active" : "");
    const nameSpan = document.createElement("span");
    nameSpan.textContent = `#${r.room}`;
    const badge = document.createElement("span");
    badge.className = "room-user-badge";
    badge.textContent = `${r.users || 0}`;
    chip.append(nameSpan, badge);
    chip.addEventListener("click", () => {
      switchRoom(r.room);
      if (nameFields && !nameFields.hidden && usernameInput) {
        usernameInput.focus();
      }
    });
    joinRoomsList.append(chip);
  }
}

function updateEmptyRoomCard() {
  if (!emptyRoomCard) return;
  const hasMessages = Boolean(messages.querySelector("li.msg"));
  if (!joined || hasMessages) {
    emptyRoomCard.hidden = true;
    return;
  }
  emptyRoomCard.hidden = false;
  const othersOnline = Math.max(0, onlineUsers.length - 1);
  if (emptyRoomEyebrow) {
    emptyRoomEyebrow.textContent = roomPrivate
      ? (roomHasPassword ? "Private room · password" : "Private room · invite-only")
      : "Public room";
  }
  if (emptyRoomTitle) {
    emptyRoomTitle.textContent = othersOnline === 0
      ? `You're the first one in #${currentRoom}`
      : `No messages in #${currentRoom} yet`;
  }
  if (emptyRoomCopy) {
    const expiryText = roomExpiresAt
      ? `Ends in ${formatRemaining(roomExpiresAt - Date.now())}.`
      : "Ends when the last person leaves.";
    emptyRoomCopy.textContent = othersOnline === 0
      ? `${expiryText} Share the link below or connect from a terminal to talk both ways.`
      : `${expiryText} ${onlineUsers.length} people are here — say hello below or copy the link.`;
  }
  if (emptyCopyLink) {
    emptyCopyLink.textContent = roomPrivate && !roomHasPassword && myRole === "owner"
      ? "Create invite link"
      : "Copy invite link";
    emptyCopyLink.hidden = roomPrivate && !roomHasPassword && myRole !== "owner";
  }
  if (emptyCliCmd) {
    const cliHost = location.hostname === "localhost" && (location.port === "8080" || !location.port)
      ? `java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient ${currentRoom}`
      : `java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient ${wsUrl()} ${currentRoom}`;
    emptyCliCmd.textContent = cliHost;
  }
}

function handleBackgroundRoomMessage(targetRoom, data) {
  if (!joined || !targetRoom || !joinedRooms.has(targetRoom)) return;
  const kind = messageKind(data);
  if (kind !== "chat" && kind !== "pm") return;
  const entry = joinedRooms.get(targetRoom);
  if (!entry || data.deleted || sameName(data.from, entry.username || me)) return;

  if (kind === "pm") {
    entry.whisperUnread = (entry.whisperUnread || 0) + 1;
  } else {
    entry.publicUnread = (entry.publicUnread || 0) + 1;
  }
  const isWhisper = kind === "pm";
  const isMention = isWhisper || mentionsMe(data.text || "");
  if (isMention) {
    entry.mentions = (entry.mentions || 0) + 1;
    const snippet = String(data.text || "").replace(/\s+/g, " ").trim().slice(0, 60);
    const preview = snippet ? `: ${snippet}` : "";
    showToast(
      isWhisper
        ? `Whisper from ${data.from} in #${targetRoom}${preview}`
        : `${data.from} mentioned you in #${targetRoom}${preview}`,
      "info"
    );
    if (document.hidden || !document.hasFocus()) {
      unreadTabCount += 1;
      updateDocumentTitle();
    }
    notifyIncomingAlert(data, isWhisper, targetRoom);
  }
  renderActiveRooms(latestRooms);
}

function updateRoomSequence(roomName, rawSeq) {
  if (!joined || !roomName || roomName === currentRoom) return;
  const seq = Number(rawSeq || 0);
  if (!Number.isFinite(seq)) return;
  const entry = latestRooms.find((r) => r.room === roomName);
  if (!entry) return;
  if (seq <= Number(entry.messageSeq || 0)) return;
  entry.messageSeq = seq;
  renderActiveRooms(latestRooms);
}

function renderActiveRooms(list) {
  latestRooms = Array.isArray(list) ? list : [];
  renderJoinActiveRooms(latestRooms);
  if (!activeRoomsList) return;
  const openSet = new Set(latestRooms.filter((r) => r.open).map((r) => r.room));
  for (const knownRoom of roomSeenSeq.keys()) {
    if (knownRoom !== currentRoom && !joinedRooms.has(knownRoom) && !openSet.has(knownRoom)) {
      roomSeenSeq.delete(knownRoom);
    }
  }
  const rooms = latestRooms.filter((r) => r.open || r.room === currentRoom || (joined && joinedRooms.has(r.room)));
  if (joined) {
    const missingJoined = [];
    if (!rooms.some((r) => r.room === currentRoom)) {
      const currentEntry = joinedRooms.get(currentRoom);
      missingJoined.push({
        room: currentRoom,
        users: onlineUsers.length,
        open: true,
        private: Boolean(currentEntry?.private),
        messageSeq: roomSeenSeq.get(currentRoom) || 0
      });
    }
    for (const [joinedRoom, entry] of joinedRooms.entries()) {
      if (joinedRoom === currentRoom) continue;
      if (!rooms.some((r) => r.room === joinedRoom)) {
        missingJoined.push({
          room: joinedRoom,
          users: entry.usersCount || 1,
          open: true,
          private: Boolean(entry.private),
          messageSeq: roomSeenSeq.get(joinedRoom) || 0
        });
      }
    }
    if (missingJoined.length) {
      rooms.unshift(...missingJoined);
    }
  }

  const existingByRoom = new Map();
  for (const child of activeRoomsList.children) {
    const roomName = child.dataset?.room;
    if (roomName) existingByRoom.set(roomName, child);
  }
  const activeEl = document.activeElement;
  const focusedRoom = activeEl?.classList?.contains("room-item") && activeEl.dataset?.room
    ? activeEl.dataset.room
    : null;
  const focusedOriginalBtn = focusedRoom
    && existingByRoom.get(focusedRoom)?.querySelector("button.room-item") === activeEl
    ? activeEl
    : null;
  const keptRooms = new Set();

  for (let i = 0; i < rooms.length; i += 1) {
    const r = rooms[i];
    const roomName = r.room;
    const seq = Number(r.messageSeq || 0);
    if (roomName === currentRoom) {
      roomSeenSeq.set(roomName, Math.max(roomSeenSeq.get(roomName) || 0, seq));
    } else if (!roomSeenSeq.has(roomName)) {
      roomSeenSeq.set(roomName, seq);
    }
    const joinedEntry = joined ? joinedRooms.get(roomName) : null;
    const isJoined = Boolean(joinedEntry);
    const seqUnread = roomName === currentRoom ? 0 : Math.max(0, seq - (roomSeenSeq.get(roomName) || 0));
    const unread = roomName === currentRoom
      ? 0
      : Math.max(seqUnread, joinedEntry?.publicUnread || 0) + (joinedEntry?.whisperUnread || 0);
    const hasMention = Boolean(joinedEntry && joinedEntry.mentions > 0);
    keptRooms.add(roomName);

    let li = existingByRoom.get(roomName);
    if (!li) {
      li = document.createElement("li");
      li.dataset.room = roomName;
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "room-item";
      btn.dataset.room = roomName;
      const nameSpan = document.createElement("span");
      nameSpan.className = "room-name";
      nameSpan.textContent = `#${roomName}`;
      const badges = document.createElement("span");
      badges.className = "room-badges";
      const userBadge = document.createElement("span");
      userBadge.className = "room-user-badge";
      badges.append(userBadge);
      btn.append(nameSpan, badges);
      btn.addEventListener("click", () => {
        if (roomName !== currentRoom) {
          switchRoom(roomName);
        }
      });
      li.append(btn);
    }

    const isCurrent = roomName === currentRoom;
    const classes = [];
    if (isCurrent) classes.push("active");
    if (isJoined) classes.push("joined");
    if (unread > 0) classes.push("has-unread");
    if (hasMention) classes.push("has-mention");
    li.className = classes.join(" ");
    const btn = li.querySelector("button.room-item");
    if (btn) {
      if (isCurrent) {
        btn.setAttribute("aria-current", "true");
      } else {
        btn.removeAttribute("aria-current");
      }
    }

    const badges = li.querySelector(".room-badges");
    const userBadge = li.querySelector(".room-user-badge");
    let joinedDot = li.querySelector(".room-joined-dot");
    if (isJoined) {
      if (!joinedDot) {
        joinedDot = document.createElement("span");
        joinedDot.className = "room-joined-dot";
        joinedDot.setAttribute("aria-hidden", "true");
        joinedDot.title = "Joined";
        badges.insertBefore(joinedDot, userBadge);
      }
    } else if (joinedDot) {
      joinedDot.remove();
    }

    let unreadBadge = li.querySelector(".room-unread-badge");
    if (unread > 0) {
      if (!unreadBadge) {
        unreadBadge = document.createElement("span");
        badges.insertBefore(unreadBadge, userBadge);
      }
      unreadBadge.className = hasMention ? "room-unread-badge mention" : "room-unread-badge";
      const nextText = unread > 99 ? "99+" : String(unread);
      const nextTitle = hasMention
        ? `${unread} unread (${joinedEntry.mentions} mention or whisper)`
        : (unread === 1 ? "1 unread message" : `${unread} unread messages`);
      if (unreadBadge.textContent !== nextText) unreadBadge.textContent = nextText;
      if (unreadBadge.title !== nextTitle) {
        unreadBadge.title = nextTitle;
        unreadBadge.setAttribute("aria-label", nextTitle);
      }
    } else if (unreadBadge) {
      unreadBadge.remove();
    }

    const nextUsers = `${r.users || 0}`;
    if (userBadge && userBadge.textContent !== nextUsers) {
      userBadge.textContent = nextUsers;
    }

    let leaveBtn = li.querySelector("button.room-leave-btn");
    if (isJoined) {
      if (!leaveBtn) {
        leaveBtn = document.createElement("button");
        leaveBtn.type = "button";
        leaveBtn.className = "room-leave-btn";
        leaveBtn.dataset.room = roomName;
        leaveBtn.textContent = "×";
        leaveBtn.title = `Leave #${roomName}`;
        leaveBtn.setAttribute("aria-label", `Leave #${roomName}`);
        leaveBtn.addEventListener("click", (event) => {
          event.stopPropagation();
          leaveRoom(roomName);
        });
        li.append(leaveBtn);
      }
    } else if (leaveBtn) {
      leaveBtn.remove();
    }

    if (activeRoomsList.children[i] !== li) {
      activeRoomsList.insertBefore(li, activeRoomsList.children[i] || null);
    }
  }

  for (const [roomName, li] of existingByRoom.entries()) {
    if (!keptRooms.has(roomName)) {
      li.remove();
    }
  }

  if (focusedOriginalBtn && keptRooms.has(focusedRoom) && document.activeElement !== focusedOriginalBtn) {
    focusedOriginalBtn.focus();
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

function resetToJoinScreen(clearText = false) {
  joined = false;
  joinOnOpen = false;
  stayInRoom = false;
  joinedRooms.clear();
  cancelPendingRoomSwitch();
  pendingSwitchRoom = null;
  unreadTabCount = 0;
  unreadBelowCount = 0;
  if (newMessagesBtn) newMessagesBtn.hidden = true;
  if (emptyRoomCard) emptyRoomCard.hidden = true;
  if (activeModalCleanup) activeModalCleanup(null);
  closeSuggestions();
  closeSearchBar({ clear: true, restoreFocus: false });
  closePeople();
  stopClock();
  connection.stopTimers();
  resetSeenTracking();
  idToShort.clear();
  shortToId.clear();
  nextShortId = 1;
  typingUntil.clear();
  renderTyping();
  clearComposeContext();
  clearPendingAttachment();
  revokeAllAttachmentUrls();
  if (clearText) {
    textInput.value = "";
    resizeComposer();
  }
  whisperTo = null;
  whisperRecipientOffline = false;
  roomTopic = "";
  roomSlowModeSeconds = 0;
  roomLocked = false;
  roomE2ee = false;
  pendingE2eeRoom = false;
  pendingJoinE2eePasswords.clear();
  rawPinsByRoom.clear();
  activeSessionGen += 1;
  bannedUsersList = [];
  pendingBansSystemLog = false;
  pinnedMessages = [];
  pinsExpanded = false;
  renderRoomTopic();
  renderPins();
  syncRoomModeUi();
  if (sendButton) sendButton.disabled = false;
  messages.replaceChildren();
}

function handleRoomMembershipEnded(data) {
  const type = data.type;
  const targetRoom = data.room || currentRoom;
  const wasActive = targetRoom === currentRoom;
  if (!joinedRooms.has(targetRoom) && !wasActive) return;

  const snapshot = wasActive && (type === "ended" || type === "banned")
    ? collectTranscriptMessages(false)
    : [];
  joinedRooms.delete(targetRoom);
  roomSeenSeq.delete(targetRoom);
  roomE2eeKeys.delete(targetRoom);
  rawPinsByRoom.delete(targetRoom);
  pendingJoinE2eePasswords.delete(targetRoom);
  if (pendingSwitchRoom === targetRoom) {
    cancelPendingRoomSwitch();
    pendingSwitchRoom = null;
  }

  const nextRoom = joinedRooms.size ? joinedRooms.keys().next().value : null;
  if (nextRoom) {
    if (data.text) {
      showToast(data.text, type === "left" || type === "ended" ? "info" : "error");
    }
    if (wasActive) {
      pendingSwitchRoom = nextRoom;
      send({ type: "focus", room: nextRoom });
    } else {
      renderActiveRooms(latestRooms);
    }
    return;
  }

  endedTranscript = snapshot.length ? { room: targetRoom, items: snapshot } : null;
  resetToJoinScreen(true);
  if (type === "replaced") {
    connection.close();
  }
  showJoinScreen();
  updateDocumentTitle();
  if (type === "ended" || type === "left") {
    if (data.text) {
      roomStatus.hidden = false;
      roomStatus.textContent = data.text;
    }
    return;
  }
  const fallback = type === "banned"
    ? "You were banned from this room."
    : (type === "replaced"
      ? "You connected from another tab or window."
      : "You were removed from this room.");
  showJoinError(data.text || fallback);
}

function leaveRoom(rawTarget) {
  if (!joined) return false;
  const target = rawTarget ? normalizeRoom(rawTarget) : currentRoom;
  if (!target) {
    showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
    return false;
  }
  if (!joinedRooms.has(target)) {
    showToast(`You are not in #${target}.`, "error");
    return false;
  }
  if (joinedRooms.size <= 1) {
    exitRoom();
    return true;
  }
  if (!connection.isOpen()) {
    showToast("Connection lost. Reconnecting…", "error");
    return false;
  }
  send({ type: "leave", room: target });
  return true;
}

async function exitRoom() {
  endedTranscript = null;
  resetToJoinScreen(true);
  if (connection.isOpen()) {
    send({ type: "leave" });
    connection.close();
  }
  showJoinScreen();
  updateDocumentTitle();
}

makePrivateInput.addEventListener("change", () => {
  joinPasswordWrap.hidden = !makePrivateInput.checked;
  if (joinE2eeWrap) {
    joinE2eeWrap.hidden = !makePrivateInput.checked;
    if (!makePrivateInput.checked && makeE2eeInput) {
      makeE2eeInput.checked = false;
    }
  }
});

let activeModalCleanup = null;

function showToast(message, tone = "info") {
  if (!toastRegion || !message) return;
  while (toastRegion.children.length >= 3) {
    toastRegion.firstElementChild.remove();
  }
  const toast = document.createElement("div");
  toast.className = `toast ${tone}`;
  toast.textContent = message;
  toastRegion.append(toast);
  setTimeout(() => {
    toast.classList.add("leaving");
    setTimeout(() => toast.remove(), 200);
  }, 3200);
}

function validateRoomPassword(password) {
  if (!password) return "";
  if (password.length < 8 || password.length > 128) {
    return "Room passwords must be 8–128 characters.";
  }
  return "";
}

function selectedModalLifetime() {
  const picked = document.querySelector("input[name=modal-lifetime]:checked");
  return picked ? picked.value : "1h";
}

function resetModalRoomPasswordField() {
  if (!modalRoomPassword || !modalToggleRoomPw) return;
  modalRoomPassword.value = "";
  modalRoomPassword.type = "password";
  modalToggleRoomPw.textContent = "Show";
  modalToggleRoomPw.setAttribute("aria-label", "Show password");
}

function openDialog(options) {
  if (activeModalCleanup) {
    activeModalCleanup(null);
  }
  const returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  const inputCfg = options.input || null;
  const hasRoomOptions = Boolean(options.roomOptions && modalRoomOptions);
  const defaultConfirmLabel = options.confirmLabel || "Confirm";

  modalTitle.textContent = options.title || "";
  modalMessage.hidden = !options.message;
  modalMessage.textContent = options.message || "";
  modalError.hidden = true;
  modalError.textContent = "";

  modalConfirm.textContent = defaultConfirmLabel;
  modalConfirm.classList.toggle("danger", Boolean(options.danger));
  const hasCancel = options.cancelLabel !== "";
  modalCancel.hidden = !hasCancel;
  modalCancel.textContent = options.cancelLabel || "Cancel";

  modalFieldWrap.hidden = !inputCfg;
  modalInputWrap.classList.remove("has-prefix", "has-toggle");
  modalPrefix.hidden = true;
  modalTogglePw.hidden = true;

  if (inputCfg) {
    modalFieldLabel.textContent = inputCfg.label || "";
    modalInput.type = inputCfg.type || "text";
    modalInput.value = inputCfg.value || "";
    modalInput.placeholder = inputCfg.placeholder || "";
    modalInput.readOnly = Boolean(inputCfg.readOnly);
    if (inputCfg.maxLength) {
      modalInput.maxLength = inputCfg.maxLength;
    } else {
      modalInput.removeAttribute("maxlength");
    }
    if (inputCfg.prefix) {
      modalPrefix.textContent = inputCfg.prefix;
      modalPrefix.hidden = false;
      modalInputWrap.classList.add("has-prefix");
    }
    if (inputCfg.type === "password") {
      modalTogglePw.hidden = false;
      modalTogglePw.textContent = "Show";
      modalTogglePw.setAttribute("aria-label", "Show password");
      modalInputWrap.classList.add("has-toggle");
    }
  }

  if (modalRoomOptions) {
    modalRoomOptions.hidden = !hasRoomOptions;
    if (hasRoomOptions) {
      modalRoomStatus.hidden = true;
      modalRoomStatus.textContent = "";
      modalRoomCreate.hidden = false;
      const defaultRadio = modalRoomCreate.querySelector("input[name=modal-lifetime][value='1h']");
      if (defaultRadio) defaultRadio.checked = true;
      modalMakePrivate.checked = false;
      modalRoomPasswordWrap.hidden = true;
      resetModalRoomPasswordField();
    }
  }

  modalBackdrop.hidden = false;

  return new Promise((resolve) => {
    let roomLookupTimer = null;
    let roomLookupSeq = 0;

    const finish = (result) => {
      if (!activeModalCleanup) return;
      activeModalCleanup = null;
      clearTimeout(roomLookupTimer);
      roomLookupSeq += 1;
      modalBackdrop.hidden = true;
      if (modalRoomOptions) {
        modalRoomOptions.hidden = true;
        resetModalRoomPasswordField();
      }
      modalForm.removeEventListener("submit", onSubmit);
      modalCancel.removeEventListener("click", onCancel);
      modalBackdrop.removeEventListener("click", onBackdrop);
      modalTogglePw.removeEventListener("click", onTogglePw);
      modalInput.removeEventListener("input", onInput);
      if (hasRoomOptions) {
        modalMakePrivate.removeEventListener("change", onMakePrivateChange);
        modalToggleRoomPw.removeEventListener("click", onToggleRoomPw);
        modalRoomPassword.removeEventListener("input", onRoomPasswordInput);
      }
      document.removeEventListener("keydown", onKeyDown, true);
      if (returnFocus && returnFocus.isConnected) {
        returnFocus.focus();
      }
      resolve(result);
    };

    const setCreateMode = (slug) => {
      modalRoomCreate.hidden = false;
      modalRoomPasswordWrap.hidden = !modalMakePrivate.checked;
      if (modalE2eeWrap) modalE2eeWrap.hidden = !modalMakePrivate.checked;
      modalRoomStatus.hidden = true;
      modalRoomStatus.textContent = "";
      modalConfirm.textContent = slug ? `Create #${slug}` : defaultConfirmLabel;
    };

    const refreshModalRoomOffer = () => {
      if (!hasRoomOptions) return;
      clearTimeout(roomLookupTimer);
      roomLookupSeq += 1;
      const seq = roomLookupSeq;
      const slug = modalInput.value.replace(/^#/, "").trim().toLowerCase();
      if (!ROOM_PATTERN.test(slug)) {
        setCreateMode("");
        return;
      }
      roomLookupTimer = setTimeout(async () => {
        try {
          const resp = await fetch(`/room?name=${encodeURIComponent(slug)}`);
          if (!resp.ok || !activeModalCleanup || seq !== roomLookupSeq) return;
          const room = await resp.json();
          if (!activeModalCleanup || seq !== roomLookupSeq) return;
          if (room.open) {
            modalRoomCreate.hidden = true;
            modalRoomPasswordWrap.hidden = true;
            if (modalE2eeWrap) modalE2eeWrap.hidden = true;
            modalRoomStatus.hidden = false;
            if (slug === currentRoom) {
              modalRoomStatus.textContent = `You are already in #${slug}.`;
            } else if (room.private && room.hasPassword) {
              modalRoomStatus.textContent = `#${slug} is already open and private. You'll be asked for its password.`;
            } else if (room.private) {
              modalRoomStatus.textContent = `#${slug} is already open and invite-only. You'll be asked for an invite link or token.`;
            } else {
              modalRoomStatus.textContent = `#${slug} is already open. Joining will switch you into it.`;
            }
            modalConfirm.textContent = `Join #${slug}`;
          } else {
            setCreateMode(slug);
          }
        } catch {
          if (activeModalCleanup && seq === roomLookupSeq) {
            setCreateMode(slug);
          }
        }
      }, 150);
    };

    const onCancel = () => finish(null);
    const onBackdrop = (event) => {
      if (event.target === modalBackdrop) finish(null);
    };
    const onKeyDown = (event) => {
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        finish(null);
      }
    };
    const onInput = () => {
      modalError.hidden = true;
      modalError.textContent = "";
      refreshModalRoomOffer();
    };
    const onRoomPasswordInput = () => {
      modalError.hidden = true;
      modalError.textContent = "";
    };
    const onMakePrivateChange = () => {
      modalError.hidden = true;
      modalError.textContent = "";
      modalRoomPasswordWrap.hidden = !modalMakePrivate.checked;
      if (modalE2eeWrap) {
        modalE2eeWrap.hidden = !modalMakePrivate.checked;
        if (!modalMakePrivate.checked && modalMakeE2ee) modalMakeE2ee.checked = false;
      }
      if (modalMakePrivate.checked) {
        modalRoomPassword.focus();
      } else {
        resetModalRoomPasswordField();
      }
    };
    const onTogglePw = () => {
      const reveal = modalInput.type === "password";
      modalInput.type = reveal ? "text" : "password";
      modalTogglePw.textContent = reveal ? "Hide" : "Show";
      modalTogglePw.setAttribute("aria-label", reveal ? "Hide password" : "Show password");
      modalInput.focus();
    };
    const onToggleRoomPw = () => {
      const reveal = modalRoomPassword.type === "password";
      modalRoomPassword.type = reveal ? "text" : "password";
      modalToggleRoomPw.textContent = reveal ? "Hide" : "Show";
      modalToggleRoomPw.setAttribute("aria-label", reveal ? "Hide password" : "Show password");
      modalRoomPassword.focus();
    };
    const onSubmit = (event) => {
      event.preventDefault();
      if (!inputCfg) {
        finish(true);
        return;
      }
      if (inputCfg.validate) {
        const message = inputCfg.validate(modalInput.value);
        if (message) {
          modalError.hidden = false;
          modalError.textContent = message;
          modalInput.focus();
          return;
        }
      }
      if (hasRoomOptions) {
        const creating = !modalRoomCreate.hidden;
        const privateRoom = creating && modalMakePrivate.checked;
        const e2ee = Boolean(privateRoom && modalMakeE2ee?.checked);
        const password = privateRoom ? modalRoomPassword.value : "";
        if (privateRoom) {
          const pwError = validateRoomPassword(password);
          if (pwError) {
            modalError.hidden = false;
            modalError.textContent = pwError;
            modalRoomPassword.focus();
            return;
          }
        }
        finish({
          room: modalInput.value.replace(/^#/, "").trim().toLowerCase(),
          lifetime: selectedModalLifetime(),
          privateRoom,
          e2ee,
          password
        });
        return;
      }
      finish(modalInput.value);
    };

    activeModalCleanup = finish;
    modalForm.addEventListener("submit", onSubmit);
    modalCancel.addEventListener("click", onCancel);
    modalBackdrop.addEventListener("click", onBackdrop);
    modalTogglePw.addEventListener("click", onTogglePw);
    modalInput.addEventListener("input", onInput);
    if (hasRoomOptions) {
      modalMakePrivate.addEventListener("change", onMakePrivateChange);
      modalToggleRoomPw.addEventListener("click", onToggleRoomPw);
      modalRoomPassword.addEventListener("input", onRoomPasswordInput);
    }
    document.addEventListener("keydown", onKeyDown, true);

    requestAnimationFrame(() => {
      if (inputCfg) {
        modalInput.focus();
        if (inputCfg.readOnly) modalInput.select();
      } else {
        modalConfirm.focus();
      }
    });
  });
}

async function confirmModal(options) {
  return (await openDialog(options)) === true;
}

function promptModal(options) {
  return openDialog({
    title: options.title,
    message: options.message,
    confirmLabel: options.confirmLabel || "Save",
    cancelLabel: options.cancelLabel,
    danger: options.danger,
    input: {
      label: options.label,
      type: options.type || "text",
      value: options.value || "",
      placeholder: options.placeholder || "",
      prefix: options.prefix || "",
      maxLength: options.maxLength,
      readOnly: options.readOnly,
      validate: options.validate
    }
  });
}

privacyToggle.addEventListener("click", async () => {
  if (roomPrivate) {
    const ok = await confirmModal({
      title: `Make #${currentRoom} public?`,
      message: "Anyone will be able to join and the room will appear in active channels.",
      confirmLabel: "Make public"
    });
    if (ok) {
      send({ type: "privacy", private: false });
      showToast(`#${currentRoom} is now public.`, "success");
    }
    return;
  }
  const password = await promptModal({
    title: `Make #${currentRoom} private`,
    message: "Current members will keep access. New members will need an invite link or this optional password.",
    label: "Room password (optional)",
    type: "password",
    placeholder: "8–128 characters, or leave blank for invite-only",
    maxLength: 128,
    confirmLabel: "Make private",
    validate: validateRoomPassword
  });
  if (password === null) return;
  send({ type: "privacy", private: true, password });
  showToast(`#${currentRoom} is now private.`, "success");
});

if (e2eeToggleButton) {
  e2eeToggleButton.addEventListener("click", async () => {
    if (myRole !== "owner" || !roomPrivate) return;
    if (roomE2ee) {
      const ok = await confirmModal({
        title: `Disable E2EE in #${currentRoom}?`,
        message: "New messages will be sent without end-to-end encryption.",
        confirmLabel: "Disable E2EE",
        danger: true
      });
      if (ok) {
        send({ type: "privacy", private: true, e2ee: false });
      }
      return;
    }
    await enableOwnerE2ee();
  });
}

if (roomE2eeBtn) {
  roomE2eeBtn.addEventListener("click", () => openE2eeModal());
}
if (roomE2eeBadge) {
  roomE2eeBadge.addEventListener("click", () => openE2eeModal());
}

changePasswordButton.addEventListener("click", async () => {
  const password = await promptModal({
    title: roomHasPassword ? "Change room password" : "Set room password",
    message: roomHasPassword
      ? "Enter a new password, or leave blank to switch to invite-only."
      : "Set an optional room password, or leave blank for invite-only.",
    label: "Room password",
    type: "password",
    placeholder: "8–128 characters (optional)",
    maxLength: 128,
    confirmLabel: "Save password",
    validate: validateRoomPassword
  });
  if (password === null) return;
  send({ type: "privacy", private: true, password });
  showToast(password ? "Room password updated." : "Room password removed.", "success");
});

createInviteButton.addEventListener("click", () => send({ type: "create-invite" }));
refreshInvitesButton.addEventListener("click", () => send({ type: "list-invites" }));

if (endRoomButton) {
  endRoomButton.addEventListener("click", async () => {
    const ok = await confirmModal({
      title: `End #${currentRoom} now?`,
      message: "All messages, invite links, and active sessions in this room will be permanently wiped for everyone.",
      confirmLabel: "End room",
      danger: true
    });
    if (ok) {
      send({ type: "end-room" });
    }
  });
}

if (roomLockBtn) {
  roomLockBtn.addEventListener("click", () => {
    if (myRole !== "owner" && myRole !== "moderator") return;
    send({ type: roomLocked ? "unlock" : "lock" });
  });
}

if (roomSlowBtn) {
  roomSlowBtn.addEventListener("click", () => {
    openSlowModeModal();
  });
}

peopleToggle.addEventListener("click", openPeople);
onlinePill.addEventListener("click", openPeople);
sidebarClose.addEventListener("click", closePeople);
scrim.addEventListener("click", closePeople);

if (copyLinkBtn) {
  copyLinkBtn.addEventListener("click", async () => {
    const url = `${location.origin}/#${formatRoomHash(currentRoom)}`;
    try {
      await navigator.clipboard.writeText(url);
      const orig = copyLinkBtn.textContent;
      copyLinkBtn.textContent = "Copied!";
      showToast("Room link copied to clipboard.", "success");
      setTimeout(() => { copyLinkBtn.textContent = orig; }, 2000);
    } catch (err) {
      await promptModal({
        title: "Copy room link",
        message: "Copy this link to invite others to the channel:",
        label: "Room URL",
        value: url,
        readOnly: true,
        confirmLabel: "Done",
        cancelLabel: ""
      });
    }
  });
}

if (newRoomBtn) {
  newRoomBtn.addEventListener("click", async () => {
    const result = await openDialog({
      title: "Join or create channel",
      message: "Switch to an active channel or start a new one.",
      confirmLabel: "Open channel",
      roomOptions: true,
      input: {
        label: "Channel name",
        type: "text",
        placeholder: "engineering",
        prefix: "#",
        maxLength: 30,
        validate: (raw) => {
          const slug = raw.replace(/^#/, "").trim().toLowerCase();
          return ROOM_PATTERN.test(slug) ? "" : "Use 1–30 letters, digits, dashes, or underscores.";
        }
      }
    });
    if (!result) return;
    switchRoom(result.room, {
      lifetime: result.lifetime,
      privateRoom: result.privateRoom,
      e2ee: result.e2ee,
      password: result.password
    });
  });
}

if (roomInput) {
  roomInput.addEventListener("input", () => {
    const val = normalizeRoom(roomInput.value);
    if (!val) {
      showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
      return;
    }
    joinError.hidden = true;
    if (val !== currentRoom) {
      currentRoom = val;
      makePrivateInput.checked = false;
      if (makeE2eeInput) makeE2eeInput.checked = false;
      if (joinE2eeWrap) joinE2eeWrap.hidden = true;
      joinPasswordInput.value = "";
      syncLocationHash(currentRoom);
      refreshRoomOffer();
    }
  });
}

window.addEventListener("hashchange", () => {
  const frag = parseRoomHash(location.hash);
  const target = normalizeRoom(frag.room);
  if (!target) {
    if (joined) {
      showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
      syncLocationHash(currentRoom);
    } else {
      showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
    }
    return;
  }
  if (target !== currentRoom || frag.key) {
    switchRoom(target, { e2eeKey: frag.key });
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
  syncLocationHash(currentRoom);
  if (saved && pendingUsername !== saved) {
    pendingUsername = saved;
  }
  pendingLifetime = selectedLifetime();
  pendingPrivateRoom = !lifetimePicker.hidden && makePrivateInput.checked;
  pendingE2eeRoom = Boolean(pendingPrivateRoom && makeE2eeInput?.checked);
  pendingRoomPassword = joinPasswordWrap.hidden ? "" : joinPasswordInput.value;
  me = pendingUsername;
  joinError.hidden = true;
  if (connection.isOpen()) {
    joinOnOpen = false;
    send(joinPayload(currentRoom, pendingUsername));
  } else {
    joinOnOpen = true;
    connection.connect();
  }
});

const SLASH_COMMANDS = [
  { name: "/msg", usage: "/msg <user> <text>", desc: "Send private whisper", roles: ["owner", "moderator", "member"] },
  { name: "/reply", usage: "/reply <#num|id> [text]", desc: "Reply to a message", roles: ["owner", "moderator", "member"] },
  { name: "/edit", usage: "/edit <#num|id> [text]", desc: "Edit your message", roles: ["owner", "moderator", "member"] },
  { name: "/delete", usage: "/delete <#num|id>", desc: "Delete a message", roles: ["owner", "moderator", "member"] },
  { name: "/react", usage: "/react <#num|id> <emoji>", desc: "Toggle a reaction", roles: ["owner", "moderator", "member"] },
  { name: "/poll", usage: "/poll \"Q?\" \"A\" \"B\"", desc: "Create a live poll", roles: ["owner", "moderator", "member"] },
  { name: "/vote", usage: "/vote <#num|id> <option>", desc: "Vote in a live poll", roles: ["owner", "moderator", "member"] },
  { name: "/attach", usage: "/attach", desc: "Attach an image or file", roles: ["owner", "moderator", "member"] },
  { name: "/snippet", usage: "/snippet [text]", desc: "Share an expandable code or log snippet", roles: ["owner", "moderator", "member"] },
  { name: "/view", usage: "/view <#num|id>", desc: "Expand a shared snippet", roles: ["owner", "moderator", "member"] },
  { name: "/download", usage: "/download <#num|id>", desc: "Download an attached file", roles: ["owner", "moderator", "member"] },
  { name: "/join", usage: "/join <room> [access]", desc: "Switch or create room", roles: ["owner", "moderator", "member"] },
  { name: "/room", usage: "/room", desc: "Show current room", roles: ["owner", "moderator", "member"] },
  { name: "/rooms", usage: "/rooms", desc: "List open public rooms", roles: ["owner", "moderator", "member"] },
  { name: "/kick", usage: "/kick <user>", desc: "Remove user from room", roles: ["owner", "moderator"] },
  { name: "/ban", usage: "/ban <user>", desc: "Ban user from room", roles: ["owner", "moderator"] },
  { name: "/unban", usage: "/unban <user>", desc: "Unban a user", roles: ["owner", "moderator"] },
  { name: "/bans", usage: "/bans", desc: "List banned users", roles: ["owner", "moderator"] },
  { name: "/mute", usage: "/mute <user>", desc: "Mute user in room", roles: ["owner", "moderator"] },
  { name: "/unmute", usage: "/unmute <user>", desc: "Unmute user in room", roles: ["owner", "moderator"] },
  { name: "/slow", usage: "/slow [sec|off]", desc: "Set or check slow mode", roles: ["owner", "moderator", "member"] },
  { name: "/lock", usage: "/lock", desc: "Lock room for members", roles: ["owner", "moderator"] },
  { name: "/unlock", usage: "/unlock", desc: "Unlock room for everyone", roles: ["owner", "moderator"] },
  { name: "/promote", usage: "/promote <user>", desc: "Make user a moderator", roles: ["owner"] },
  { name: "/demote", usage: "/demote <user>", desc: "Remove moderator role", roles: ["owner"] },
  { name: "/transfer", usage: "/transfer <user>", desc: "Transfer room ownership", roles: ["owner"] },
  { name: "/private", usage: "/private [password]", desc: "Make room private", roles: ["owner"] },
  { name: "/public", usage: "/public", desc: "Make room public", roles: ["owner"] },
  { name: "/e2ee", usage: "/e2ee [on|off|key [k]|pass <p>]", desc: "Manage end-to-end encryption", roles: ["owner", "moderator", "member"] },
  { name: "/topic", usage: "/topic [text|clear]", desc: "View or set room topic", roles: ["owner", "moderator", "member"] },
  { name: "/pin", usage: "/pin <#num|id>", desc: "Pin a public message", roles: ["owner", "moderator"] },
  { name: "/unpin", usage: "/unpin <#num|id>", desc: "Unpin a message", roles: ["owner", "moderator"] },
  { name: "/pins", usage: "/pins", desc: "Toggle pinned messages", roles: ["owner", "moderator", "member"] },
  { name: "/invite", usage: "/invite", desc: "Create private invite link", roles: ["owner"] },
  { name: "/invites", usage: "/invites", desc: "List active invite links", roles: ["owner"] },
  { name: "/revokeinvite", usage: "/revokeinvite <token>", desc: "Revoke a private invite link", roles: ["owner"] },
  { name: "/endroom", usage: "/endroom", desc: "End and wipe room now", roles: ["owner"] },
  { name: "/users", usage: "/users", desc: "Show online users", roles: ["owner", "moderator", "member"] },
  { name: "/export", usage: "/export [md|json] [filtered]", desc: "Download room transcript", roles: ["owner", "moderator", "member"] },
  { name: "/leave", usage: "/leave [room]", desc: "Leave current or named room", roles: ["owner", "moderator", "member"] },
  { name: "/help", usage: "/help", desc: "List slash commands", roles: ["owner", "moderator", "member"] }
];

function closeSuggestions() {
  suggestions = [];
  suggestionIndex = 0;
  waitingForMentionMatch = false;
  if (suggestionMenu) {
    textInput.removeAttribute("aria-activedescendant");
    suggestionMenu.hidden = true;
    suggestionMenu.replaceChildren();
  }
}

function mentionAtCaret() {
  const value = textInput.value;
  const caret = textInput.selectionStart;
  if (caret !== textInput.selectionEnd || caret == null) return null;
  const match = value.slice(0, caret).match(/(?:^|[^A-Za-z0-9_])@([A-Za-z0-9_]{0,20})$/);
  if (!match) return null;
  const suffix = value.slice(caret).match(/^[A-Za-z0-9_]*/)[0];
  return { prefix: match[1].toLowerCase(), start: caret - match[1].length - 1, end: caret + suffix.length };
}

function messageTargetSuggestions(cmd, rawPrefix) {
  const needle = rawPrefix.replace(/^#/, "").toLowerCase();
  const candidates = [];
  const pushCandidate = (data, shortId, trailingSpace) => {
    const token = shortId != null && shortId !== "" ? `#${shortId}` : (data.id || "");
    if (!token) return;
    const text = String(data.text || "").replace(/\s+/g, " ").trim();
    if (needle) {
      const hay = `${shortId ?? ""} ${data.id || ""} ${data.from || ""} ${text}`.toLowerCase();
      if (!hay.includes(needle)) return;
    }
    const snippet = text.length > 44 ? `${text.slice(0, 41)}…` : text;
    candidates.push({
      name: `${cmd} ${token}`,
      usage: `${token} · ${data.from || "unknown"}`,
      desc: snippet,
      insertText: `${cmd} ${token}${trailingSpace ? " " : ""}`
    });
  };
  if (cmd === "/unpin") {
    for (let i = pinnedMessages.length - 1; i >= 0; i -= 1) {
      const data = pinnedMessages[i];
      pushCandidate(data, data.id ? idToShort.get(data.id) : null, false);
      if (candidates.length >= 8) break;
    }
    return candidates;
  }
  const trailingSpace = cmd !== "/delete" && cmd !== "/pin";
  for (let i = messages.children.length - 1; i >= 0; i -= 1) {
    const el = messages.children[i];
    if (!el.classList.contains("msg") || !el._msgData) continue;
    const data = el._msgData;
    if (data.deleted) continue;
    if (cmd === "/edit" && (!sameName(data.from, me) || data.poll)) continue;
    if (cmd === "/delete" && !canDeleteMessage(data)) continue;
    if (cmd === "/pin" && (messageKind(data) !== "chat" || isMessagePinned(data.id))) continue;
    if (cmd === "/vote" && !data.poll) continue;
    pushCandidate(data, el.dataset.shortId, trailingSpace);
    if (candidates.length >= 8) break;
  }
  return candidates;
}

function updateSuggestions() {
  const value = textInput.value;
  if (!editingId && value.startsWith("/") && !/\s/.test(value)) {
    suggestions = SLASH_COMMANDS.filter(cmd => cmd.roles.includes(myRole) && cmd.name.startsWith(value.toLowerCase()));
  } else if (!editingId && /^\/(?:reply|edit|delete|react|pin|unpin|vote)\s+[^\s]*$/i.test(value)) {
    const space = value.indexOf(" ");
    const cmd = value.slice(0, space).toLowerCase();
    const rawPrefix = value.slice(space + 1);
    suggestions = messageTargetSuggestions(cmd, rawPrefix);
  } else {
    const mention = mentionAtCaret();
    if (!mention) {
      closeSuggestions();
      return;
    }
    suggestions = onlineUsers
      .filter(name => name.toLowerCase().startsWith(mention.prefix))
      .map(name => ({ name: `@${name}` }));
    if (!suggestions.length) {
      closeSuggestions();
      waitingForMentionMatch = true;
      return;
    }
  }
  if (!suggestions.length) {
    closeSuggestions();
    return;
  }
  if (suggestionIndex >= suggestions.length) suggestionIndex = 0;
  waitingForMentionMatch = false;
  suggestionMenu.replaceChildren();
  suggestions.forEach((option, index) => {
    const li = document.createElement("li");
    li.id = `composer-option-${index}`;
    li.setAttribute("role", "option");
    const active = index === suggestionIndex;
    li.classList.toggle("active", active);
    li.setAttribute("aria-selected", String(active));
    if (active) textInput.setAttribute("aria-activedescendant", li.id);
    const strong = document.createElement("strong");
    strong.textContent = option.usage || option.name;
    li.append(strong);
    if (option.desc) {
      const span = document.createElement("span");
      span.textContent = option.desc;
      li.append(span);
    }
    li.addEventListener("mousedown", event => event.preventDefault());
    li.addEventListener("click", () => applySuggestion(option));
    suggestionMenu.append(li);
  });
  suggestionMenu.hidden = false;
}

function applySuggestion(option) {
  if (option.insertText !== undefined) {
    textInput.value = option.insertText;
  } else if (option.name.startsWith("@")) {
    const mention = mentionAtCaret();
    if (mention && option.name.slice(1).toLowerCase().startsWith(mention.prefix)) {
      const suffix = textInput.value.slice(mention.end);
      const insert = option.name + (suffix ? "" : " ");
      if (textInput.value.length - (mention.end - mention.start) + insert.length <= MAX_TEXT) {
        textInput.setRangeText(insert, mention.start, mention.end, "end");
      } else {
        showToast(`That mention would exceed the ${MAX_TEXT}-character message limit.`, "info");
      }
    }
  } else {
    textInput.value = option.usage.includes(" ") ? `${option.name} ` : option.name;
  }
  resizeComposer();
  closeSuggestions();
  textInput.focus();
}

async function runSlashCommand(raw) {
  const parts = raw.trim().split(/\s+/);
  const cmd = parts[0].toLowerCase();
  const rest = raw.trim().slice(parts[0].length).trim();

  switch (cmd) {
    case "/help": {
      const available = SLASH_COMMANDS
        .filter((c) => c.roles.includes(myRole))
        .map((c) => `${c.usage} — ${c.desc}`)
        .join(" · ");
      addSystem(`Commands: ${available}`);
      return true;
    }
    case "/msg":
    case "/pm":
    case "/w": {
      const spaceIdx = rest.indexOf(" ");
      if (spaceIdx <= 0) {
        showToast("Usage: /msg <user> <text>", "error");
        return false;
      }
      const target = rest.slice(0, spaceIdx).trim();
      const body = rest.slice(spaceIdx + 1).trim();
      if (!body) {
        showToast("Usage: /msg <user> <text>", "error");
        return false;
      }
      if (body.length > MAX_TEXT) {
        showToast(`Messages can be at most ${MAX_TEXT} characters.`, "error");
        return false;
      }
      const cipherText = roomE2ee ? await prepareOutgoingPayloadText(body, "pm", target) : body;
      if (cipherText === null) return false;
      const payload = { type: "pm", to: target, text: cipherText };
      if (replyTo) payload.replyTo = replyTo.id;
      send(payload);
      return true;
    }
    case "/reply": {
      const spaceIdx = rest.indexOf(" ");
      const idToken = (spaceIdx > 0 ? rest.slice(0, spaceIdx) : rest).trim();
      const body = spaceIdx > 0 ? rest.slice(spaceIdx + 1).trim() : "";
      if (!idToken) {
        showToast("Usage: /reply <#num|id> <text>", "error");
        return false;
      }
      const target = resolveMessageTarget(idToken);
      if (!target || target.data.deleted) {
        showToast("Message not found. Use #num or ID from a recent message.", "error");
        return false;
      }
      if (!body) {
        startReply(target.data);
        textInput.value = "";
        resizeComposer();
        return "keep-context";
      }
      if (body.length > MAX_TEXT) {
        showToast(`Messages can be at most ${MAX_TEXT} characters.`, "error");
        return false;
      }
      if (messageKind(target.data) === "pm") {
        const recipient = sameName(target.data.from, me) ? target.data.to : target.data.from;
        if (!recipient) {
          showToast("Could not determine the recipient for this whisper.", "error");
          return false;
        }
        const cipherText = roomE2ee ? await prepareOutgoingPayloadText(body, "pm", recipient) : body;
        if (cipherText === null) return false;
        send({ type: "pm", to: recipient, text: cipherText, replyTo: target.id });
      } else {
        const cipherText = roomE2ee ? await prepareOutgoingPayloadText(body, "chat", "") : body;
        if (cipherText === null) return false;
        send({ type: "chat", text: cipherText, replyTo: target.id });
      }
      return true;
    }
    case "/edit": {
      const spaceIdx = rest.indexOf(" ");
      const idToken = (spaceIdx > 0 ? rest.slice(0, spaceIdx) : rest).trim();
      const body = spaceIdx > 0 ? rest.slice(spaceIdx + 1).trim() : "";
      if (!idToken) {
        showToast("Usage: /edit <#num|id> <text>", "error");
        return false;
      }
      const target = resolveMessageTarget(idToken);
      if (!target || target.data.deleted) {
        showToast("Message not found. Use #num or ID from a recent message.", "error");
        return false;
      }
      if (!sameName(target.data.from, me)) {
        showToast("You can only edit your own messages.", "error");
        return false;
      }
      if (!body) {
        startEdit(target.data);
        return "keep-context";
      }
      if (body.length > MAX_TEXT) {
        showToast(`Messages can be at most ${MAX_TEXT} characters.`, "error");
        return false;
      }
      const editKind = messageKind(target.data);
      const editTo = editKind === "pm" ? (target.data.to || "") : "";
      const cipherText = roomE2ee ? await prepareOutgoingPayloadText(body, editKind, editTo) : body;
      if (cipherText === null) return false;
      send({ type: "edit", id: target.id, text: cipherText });
      return true;
    }
    case "/delete": {
      if (!parts[1]) {
        showToast("Usage: /delete <#num|id>", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      if (!target || target.data.deleted) {
        showToast("Message not found. Use #num or ID from a recent message.", "error");
        return false;
      }
      if (!canDeleteMessage(target.data)) {
        showToast("You can only delete your own messages or messages from users you moderate.", "error");
        return false;
      }
      send({ type: "delete", id: target.id });
      return true;
    }
    case "/react": {
      const spaceIdx = rest.indexOf(" ");
      if (spaceIdx <= 0) {
        showToast("Usage: /react <#num|id> <emoji>", "error");
        return false;
      }
      const idToken = rest.slice(0, spaceIdx).trim();
      const emoji = rest.slice(spaceIdx + 1).trim();
      if (!idToken || !emoji) {
        showToast("Usage: /react <#num|id> <emoji>", "error");
        return false;
      }
      const target = resolveMessageTarget(idToken);
      if (!target || target.data.deleted) {
        showToast("Message not found. Use #num or ID from a recent message.", "error");
        return false;
      }
      if (emoji.length > 16 || !/[^\x00-\x7F]/.test(emoji)) {
        showToast("Enter a valid emoji to react.", "error");
        return false;
      }
      send({ type: "react", id: target.id, emoji });
      return true;
    }
    case "/poll": {
      let pollSpec = rest;
      if (!pollSpec) {
        const entered = await promptModal({
          title: "Create live poll",
          message: "Use quotes around the question and 2–6 options (or separate with |).",
          label: "Poll question and options",
          placeholder: "\"Lunch spot?\" \"Tacos\" \"Sushi\"",
          confirmLabel: "Post poll",
          validate: (val) => parsePollInput(val)
            ? ""
            : `Enter a question (up to ${MAX_POLL_QUESTION} chars) and ${MIN_POLL_OPTIONS}–${MAX_POLL_OPTIONS} unique options.`
        });
        if (!entered) return false;
        pollSpec = entered;
      }
      const poll = parsePollInput(pollSpec);
      if (!poll) {
        showToast("Usage: /poll \"Question?\" \"Option A\" \"Option B\" (2–6 options)", "error");
        return false;
      }
      send({ type: "poll", question: poll.question, options: poll.options });
      return true;
    }
    case "/vote": {
      if (!parts[1] || !parts[2]) {
        showToast("Usage: /vote <#num|id> <option>", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      if (!target || target.data.deleted) {
        showToast("Poll not found. Use #num or ID from a recent poll.", "error");
        return false;
      }
      if (!target.data.poll || !Array.isArray(target.data.poll.options)) {
        showToast("That message is not an active poll.", "error");
        return false;
      }
      const optionNum = /^\d+$/.test(parts[2]) ? Number.parseInt(parts[2], 10) : -1;
      if (optionNum < 1 || optionNum > target.data.poll.options.length) {
        showToast(`Choose a poll option between 1 and ${target.data.poll.options.length}.`, "error");
        return false;
      }
      send({ type: "vote", id: target.id, option: optionNum - 1 });
      return true;
    }
    case "/attach":
      if (attachInput) attachInput.click();
      return true;
    case "/snippet": {
      let snippetText = rest;
      if (!snippetText) {
        const entered = await promptModal({
          title: "Share code or log snippet",
          message: "Paste a code block or log (up to 256 KB). Long pastes (>2000 chars) also stage automatically.",
          label: "Snippet text",
          placeholder: "Paste text or log snippet…",
          confirmLabel: "Send snippet",
          validate: (val) => val && val.trim() ? "" : "Enter some text for the snippet."
        });
        if (!entered) return false;
        snippetText = entered;
      }
      const blob = new Blob([snippetText], { type: "text/plain" });
      return uploadAttachmentPayload({
        kind: "snippet",
        name: "snippet.txt",
        mime: "text/plain",
        language: "text",
        body: blob,
        sizeBytes: snippetText.length,
        caption: ""
      });
    }
    case "/view": {
      if (!parts[1]) {
        showToast("Usage: /view <#num|id>", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      const expandBtn = target?.el?.querySelector(".snippet-expand-btn");
      if (!expandBtn) {
        showToast("Snippet not found for that message.", "error");
        return false;
      }
      expandBtn.click();
      return true;
    }
    case "/download": {
      if (!parts[1]) {
        showToast("Usage: /download <#num|id>", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      if (!target || target.data.deleted || !target.data.attachment) {
        showToast("Attachment not found for that message.", "error");
        return false;
      }
      await downloadAttachment(target.data.attachment);
      return true;
    }
    case "/room": {
      const privacy = roomPrivate ? (roomHasPassword ? "private · password" : "private · invite-only") : "public";
      const expiry = roomExpiresAt
        ? (roomExpiresAt <= Date.now() ? "ending" : `ends in ${formatRemaining(roomExpiresAt - Date.now())}`)
        : "ends when the last person leaves";
      const joinedList = joinedRooms.size > 1
        ? ` · Joined (${joinedRooms.size}): ${[...joinedRooms.keys()].map((r) => `#${r}`).join(", ")}`
        : "";
      addSystem(`Current room: #${currentRoom} (${privacy} · ${expiry})${joinedList}`);
      return true;
    }
    case "/rooms": {
      let open = latestRooms.filter((r) => r.open);
      if (!open.length) {
        await refreshActiveRooms();
        open = latestRooms.filter((r) => r.open);
      }
      addSystem(open.length
        ? `Active public rooms: ${open.map((r) => `#${r.room} (${r.users})`).join(", ")}`
        : "No active public rooms right now.");
      return true;
    }
    case "/join":
    case "/switch": {
      if (!parts[1]) {
        showToast("Usage: /join <room> [password-or-invite]", "error");
        return false;
      }
      const target = normalizeRoom(parts[1]);
      if (!target) {
        showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
        return false;
      }
      const access = parts.length > 2 ? parts.slice(2).join(" ") : "";
      switchRoom(target, access);
      return true;
    }
    case "/kick":
    case "/ban":
    case "/unban":
    case "/mute":
    case "/unmute":
    case "/promote":
    case "/demote":
    case "/transfer": {
      if (!parts[1]) {
        showToast(`Usage: ${cmd} <user>`, "error");
        return false;
      }
      send({ type: cmd.slice(1), to: parts[1] });
      return true;
    }
    case "/bans": {
      if (myRole !== "owner" && myRole !== "moderator") {
        showToast("Only the room owner or moderators can view banned users.", "error");
        return false;
      }
      pendingBansSystemLog = true;
      send({ type: "bans" });
      return true;
    }
    case "/slow": {
      if (!rest) {
        addSystem(`Slow mode in #${currentRoom}: ${roomSlowModeSeconds > 0 ? `${roomSlowModeSeconds}s` : "off"}.`);
        return true;
      }
      if (myRole !== "owner" && myRole !== "moderator") {
        showToast("Only the room owner or a moderator can change slow mode.", "error");
        return false;
      }
      const seconds = parseSlowModeInput(parts[1]);
      if (seconds === null) {
        showToast(`Usage: /slow <seconds|off> (0–${MAX_SLOW_MODE_SECONDS}s)`, "error");
        return false;
      }
      send({ type: "slow", seconds });
      return true;
    }
    case "/lock":
    case "/unlock": {
      if (myRole !== "owner" && myRole !== "moderator") {
        showToast("Only the room owner or a moderator can lock or unlock this room.", "error");
        return false;
      }
      send({ type: cmd.slice(1) });
      return true;
    }
    case "/private": {
      if (rest && (rest.length < 8 || rest.length > 128)) {
        showToast("Room passwords must be 8–128 characters.", "error");
        return false;
      }
      send({ type: "privacy", private: true, password: rest });
      return true;
    }
    case "/public":
      send({ type: "privacy", private: false });
      return true;
    case "/e2ee": {
      const arg = rest.trim();
      if (!arg) {
        openE2eeModal();
        return true;
      }
      const lower = arg.toLowerCase();
      if (lower === "status") {
        const hasKey = Boolean(roomE2eeKeys.get(currentRoom)?.cryptoKey || roomE2eeKeys.get(currentRoom)?.keyBytes);
        addSystem(`E2EE in #${currentRoom}: ${roomE2ee ? "enabled" : "off"} (${hasKey ? "key loaded" : "no key loaded"}).`);
        return true;
      }
      if (lower === "on") {
        if (myRole !== "owner") {
          showToast("Only the room owner can enable or disable E2EE.", "error");
          return false;
        }
        if (!roomPrivate) {
          showToast("Make this room private first (/private), then enable E2EE.", "error");
          return false;
        }
        await enableOwnerE2ee();
        return true;
      }
      if (lower === "off") {
        if (myRole !== "owner") {
          showToast("Only the room owner can enable or disable E2EE.", "error");
          return false;
        }
        send({ type: "privacy", private: roomPrivate, e2ee: false });
        return true;
      }
      if (lower === "key") {
        const entry = roomE2eeKeys.get(currentRoom);
        if (!entry?.keyB64) {
          addSystem(`No E2EE key loaded for #${currentRoom}. Set one with /e2ee key <base64url> or /e2ee pass <passphrase>.`);
        } else {
          addSystem(`E2EE fragment for #${currentRoom}: #${formatRoomHash(currentRoom, entry.keyB64)}`);
        }
        return true;
      }
      if (lower.startsWith("key ")) {
        const keyStr = arg.slice(4).trim();
        if (!keyStr) {
          showToast("Usage: /e2ee key <base64url-key>", "error");
          return false;
        }
        try {
          await setRoomE2eeKey(currentRoom, keyStr, "manual");
          if (roomE2ee) syncLocationHash(currentRoom);
          const count = await reDecryptActiveRoom();
          syncRoomModeUi();
          showToast(count > 0 ? `Room key set (${count} messages decrypted).` : "E2EE room key updated.", "success");
          return true;
        } catch {
          showToast("Invalid 256-bit base64url room key.", "error");
          return false;
        }
      }
      if (lower.startsWith("pass ")) {
        const pass = arg.slice(5).trim();
        if (!pass) {
          showToast("Usage: /e2ee pass <passphrase>", "error");
          return false;
        }
        await deriveAndStoreE2eeKey(currentRoom, pass, "password");
        const count = await reDecryptActiveRoom();
        syncRoomModeUi();
        showToast(count > 0 ? `Derived room key (${count} messages decrypted).` : "E2EE room key derived via PBKDF2.", "success");
        return true;
      }
      showToast("Usage: /e2ee [on|off|key [base64url]|pass <passphrase>|status]", "error");
      return false;
    }
    case "/topic": {
      if (!rest) {
        if (myRole === "owner" || myRole === "moderator") {
          openTopicModal();
        } else {
          addSystem(roomTopic
            ? `Topic for #${currentRoom}: ${roomTopic}`
            : `No topic set for #${currentRoom}.`);
        }
        return true;
      }
      if (rest.toLowerCase() === "clear") {
        send({ type: "topic", text: "" });
        return true;
      }
      const normalized = rest.replace(/[\r\n]+/g, " ").trim();
      if (normalized.length > MAX_TOPIC) {
        showToast(`Room topics can be at most ${MAX_TOPIC} characters.`, "error");
        return false;
      }
      send({ type: "topic", text: normalized });
      return true;
    }
    case "/pin": {
      if (!parts[1]) {
        showToast("Usage: /pin <#num|id>", "error");
        return false;
      }
      if (!canManagePins()) {
        showToast("Only the room owner or a moderator can pin messages.", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      if (!target || target.data.deleted) {
        showToast("Message not found. Use #num or ID from a recent message.", "error");
        return false;
      }
      if (messageKind(target.data) !== "chat") {
        showToast("Private whispers cannot be pinned.", "error");
        return false;
      }
      send({ type: "pin", id: target.id });
      return true;
    }
    case "/unpin": {
      if (!parts[1]) {
        showToast("Usage: /unpin <#num|id>", "error");
        return false;
      }
      if (!canManagePins()) {
        showToast("Only the room owner or a moderator can unpin messages.", "error");
        return false;
      }
      const target = resolveMessageTarget(parts[1]);
      if (!target) {
        showToast("Pinned message not found.", "error");
        return false;
      }
      send({ type: "unpin", id: target.id });
      return true;
    }
    case "/pins": {
      if (!pinnedMessages.length) {
        addSystem(`No pinned messages in #${currentRoom}.`);
        return true;
      }
      pinsExpanded = !pinsExpanded;
      renderPins();
      return true;
    }
    case "/invite":
      send({ type: "create-invite" });
      return true;
    case "/invites":
      send({ type: "list-invites" });
      return true;
    case "/revokeinvite":
      if (!parts[1]) {
        showToast("Usage: /revokeinvite <token>", "error");
        return false;
      }
      send({ type: "revoke-invite", invite: parts[1] });
      return true;
    case "/endroom":
      if (myRole !== "owner") {
        showToast("Only the room owner can end this room.", "error");
        return false;
      }
      if (await confirmModal({
        title: `End #${currentRoom} now?`,
        message: "All messages, invite links, and active sessions in this room will be permanently wiped for everyone.",
        confirmLabel: "End room",
        danger: true
      })) {
        send({ type: "end-room" });
      }
      return true;
    case "/users":
      send({ type: "users" });
      addSystem(`Online in #${currentRoom}: ${onlineUsers.join(", ") || "(none)"}`);
      return true;
    case "/export": {
      const args = rest.toLowerCase().split(/\s+/).filter(Boolean);
      let format = "md";
      let filteredOnly = false;
      for (const arg of args) {
        if (arg === "json") format = "json";
        else if (arg === "md" || arg === "markdown") format = "md";
        else if (arg === "filtered" || arg === "matches") filteredOnly = true;
        else {
          showToast("Usage: /export [md|json] [filtered]", "error");
          return false;
        }
      }
      exportRoomTranscript({ format, filteredOnly });
      return true;
    }
    case "/leave":
    case "/part":
      return leaveRoom(parts[1] || currentRoom);
    case "/quit":
      exitRoom();
      return true;
    default:
      showToast(`Unknown command ${cmd}. Type /help for available commands.`, "error");
      return false;
  }
}

function clearPendingAttachment() {
  pendingAttachment = null;
  if (attachInput) {
    attachInput.value = "";
  }
  syncPendingAttachmentUi();
}

function syncPendingAttachmentUi() {
  if (!attachmentBanner || !attachmentChipLabel) return;
  if (!pendingAttachment) {
    attachmentBanner.hidden = true;
    attachmentChipLabel.textContent = "";
    return;
  }
  attachmentBanner.hidden = false;
  const label = pendingAttachment.kind === "snippet" ? "Snippet" : (pendingAttachment.kind === "image" ? "Image" : "File");
  attachmentChipLabel.textContent = `${label}: ${pendingAttachment.name} (${formatByteSize(pendingAttachment.sizeBytes)})`;
}

function stagePendingFile(file) {
  if (!file) return false;
  const size = typeof file.size === "number" ? file.size : 0;
  if (size <= 0) {
    showToast("Attachment is empty.", "error");
    return false;
  }
  if (size > MAX_ATTACHMENT_BYTES) {
    showToast(`Files can be at most ${MAX_ATTACHMENT_BYTES / (1024 * 1024)} MB.`, "error");
    return false;
  }
  const mime = file.type || "application/octet-stream";
  const isImage = mime === "image/png" || mime === "image/jpeg" || mime === "image/gif" || mime === "image/webp";
  pendingAttachment = {
    kind: isImage ? "image" : "file",
    name: file.name || (isImage ? "screenshot.png" : "attachment.bin"),
    mime,
    language: null,
    body: file,
    sizeBytes: size
  };
  syncPendingAttachmentUi();
  return true;
}

function stagePendingSnippet(rawText, name = "pasted-snippet.txt") {
  const clean = String(rawText || "");
  if (!clean) return false;
  const blob = new Blob([clean], { type: "text/plain" });
  const byteSize = typeof blob.size === "number" ? blob.size : clean.length;
  if (byteSize > MAX_SNIPPET_BYTES) {
    showToast(`Snippets can be at most ${MAX_SNIPPET_BYTES / 1024} KB.`, "error");
    return false;
  }
  pendingAttachment = {
    kind: "snippet",
    name,
    mime: "text/plain",
    language: "text",
    body: blob,
    sizeBytes: byteSize
  };
  syncPendingAttachmentUi();
  return true;
}

async function prepareOutgoingPayloadText(plaintext, kind, to = "") {
  if (!roomE2ee) return plaintext;
  if (!isE2eeSupported()) {
    showToast("End-to-end encryption requires HTTPS or localhost (WebCrypto unavailable).", "error");
    return null;
  }
  const existing = roomE2eeKeys.get(currentRoom);
  if (!existing) {
    showToast("Set or unlock the E2EE room key before sending messages.", "error");
    openE2eeModal();
    return null;
  }
  try {
    if (!existing.cryptoKey && existing.keyBytes) {
      roomE2eeKeys.set(currentRoom, await importRawE2eeKey(existing.keyBytes, existing.source));
    }
    return await encryptE2eeText(currentRoom, kind, me, to, plaintext);
  } catch {
    showToast("Could not encrypt message.", "error");
    return null;
  }
}

async function reDecryptActiveRoom() {
  const gen = activeSessionGen;
  const targetRoom = currentRoom;
  let unlockedCount = 0;
  await enqueueE2eeTask(async () => {
    if (gen !== activeSessionGen || currentRoom !== targetRoom) return;
    const rawPins = rawPinsByRoom.get(targetRoom);
    if (Array.isArray(rawPins)) {
      const decPins = [];
      for (const pin of rawPins) {
        decPins.push(await decryptMessagePayload(pin, targetRoom));
      }
      if (gen === activeSessionGen && currentRoom === targetRoom) {
        pinnedMessages = decPins;
        renderPins();
      }
    }
    const items = [...messages.children].filter((el) => el.classList?.contains("msg") && el._msgData?._rawServerMsg);
    for (const item of items) {
      const raw = item._msgData._rawServerMsg;
      const dec = await decryptMessagePayload(raw, targetRoom);
      if (gen !== activeSessionGen || currentRoom !== targetRoom) return;
      if (item._msgData._encryptedLocked && !dec._encryptedLocked) {
        unlockedCount += 1;
      }
      renderMessage(dec);
    }
    refreshSearchSummary();
    updateEmptyRoomCard();
  });
  return unlockedCount;
}

async function enableOwnerE2ee() {
  if (!isE2eeSupported()) {
    showToast("End-to-end encryption requires HTTPS or localhost (WebCrypto unavailable).", "error");
    return;
  }
  const entry = await ensureRandomE2eeKey(currentRoom, "generated");
  if (!entry) return;
  syncLocationHash(currentRoom);
  send({ type: "privacy", private: true, e2ee: true });
  showToast("End-to-end encryption enabled for new messages.", "success");
}

async function openE2eeModal() {
  const entry = roomE2eeKeys.get(currentRoom);
  const entered = await promptModal({
    title: roomE2ee ? `E2EE key for #${currentRoom}` : `Unlock E2EE in #${currentRoom}`,
    message: entry?.keyB64
      ? `Key active. Copy the #room&key fragment link, or paste a new 256-bit key or passphrase. Link fragment: #${formatRoomHash(currentRoom, entry.keyB64)}`
      : "Paste the room's base64url #key=... or passphrase (derived locally with PBKDF2-SHA256) to decrypt and send messages.",
    label: "Key or passphrase",
    type: "password",
    value: entry?.keyB64 || "",
    placeholder: "Paste #key or enter passphrase",
    confirmLabel: "Apply key"
  });
  if (entered === null || !entered.trim()) return;
  const val = entered.trim();
  const frag = val.includes("#") ? parseRoomHash(val.slice(val.indexOf("#"))).key : "";
  const candidate = frag || val;
  try {
    await setRoomE2eeKey(currentRoom, candidate, "manual");
  } catch {
    await deriveAndStoreE2eeKey(currentRoom, val, "password");
  }
  if (roomE2ee) syncLocationHash(currentRoom);
  const count = await reDecryptActiveRoom();
  syncRoomModeUi();
  showToast(count > 0 ? `Unlocked (${count} messages decrypted).` : "E2EE room key applied.", "success");
}

async function uploadAttachmentPayload({ kind, name, mime, language, body, sizeBytes, caption }) {
  if (!connection.isOpen() || !joined) return false;
  const target = replyTo && replyTo.kind === "pm" ? (replyTo.peer || whisperTo) : whisperTo;
  let effectiveCaption = caption;
  if (effectiveCaption) {
    effectiveCaption = await prepareOutgoingPayloadText(effectiveCaption, target ? "pm" : "chat", target || "");
    if (effectiveCaption === null) return false;
  }
  const headers = attachmentHeaders({
    "Content-Type": mime || "application/octet-stream",
    "X-Wisp-Kind": encodeURIComponent(kind || "file"),
    "X-Wisp-Filename": encodeURIComponent(name || "attachment.bin"),
    "X-Wisp-Mime": encodeURIComponent(mime || "application/octet-stream")
  });
  if (language) headers["X-Wisp-Language"] = encodeURIComponent(language);
  if (effectiveCaption) headers["X-Wisp-Caption"] = encodeURIComponent(effectiveCaption);
  if (target) headers["X-Wisp-To"] = encodeURIComponent(target);

  try {
    const res = await fetch("/attachments", {
      method: "POST",
      headers,
      body
    });
    if (!res.ok) {
      let msg = `Upload failed (${res.status}).`;
      try {
        const errBody = await res.json();
        if (errBody?.error) msg = errBody.error;
      } catch {
        // ignore
      }
      showToast(msg, "error");
      return false;
    }
    return true;
  } catch {
    showToast("Upload failed. Check your connection and try again.", "error");
    return false;
  }
}

if (attachBtn && attachInput) {
  attachBtn.addEventListener("click", () => {
    if (isReadOnlyLocked()) return;
    attachInput.click();
  });
  attachInput.addEventListener("change", () => {
    const file = attachInput.files?.[0];
    if (file) stagePendingFile(file);
  });
}

if (attachmentClear) {
  attachmentClear.addEventListener("click", () => {
    clearPendingAttachment();
    textInput.focus();
  });
}

textInput.addEventListener("paste", (event) => {
  if (editingId || isReadOnlyLocked()) return;
  const clip = event.clipboardData;
  if (!clip) return;
  const files = [...(clip.files || [])];
  if (!files.length && clip.items) {
    for (const item of clip.items) {
      if (item.kind === "file") {
        const f = item.getAsFile?.();
        if (f) files.push(f);
      }
    }
  }
  const imageFile = files.find((f) => String(f.type || "").startsWith("image/")) || files[0];
  if (imageFile) {
    event.preventDefault();
    stagePendingFile(imageFile);
    return;
  }
  const pastedText = clip.getData?.("text/plain") || "";
  if (pastedText.length > MAX_TEXT) {
    event.preventDefault();
    stagePendingSnippet(pastedText);
  }
});

composer.addEventListener("dragover", (event) => {
  if (editingId || isReadOnlyLocked()) return;
  event.preventDefault();
  composer.classList.add("drag-active");
});
composer.addEventListener("dragleave", () => composer.classList.remove("drag-active"));
composer.addEventListener("drop", (event) => {
  composer.classList.remove("drag-active");
  if (editingId || isReadOnlyLocked()) return;
  event.preventDefault();
  const file = event.dataTransfer?.files?.[0];
  if (file) stagePendingFile(file);
});

composer.addEventListener("submit", async (event) => {
  event.preventDefault();
  const raw = textInput.value;
  const text = raw.trim();
  const hasAttachment = Boolean(pendingAttachment);
  if (!connection.isOpen()) return;
  if (editingId && !text) {
    composeLabel.textContent = "Type the new text, then press Save. Delete removes the message.";
    return;
  }
  if (!text && !hasAttachment) return;
  if (isReadOnlyLocked() && !(text.startsWith("/") && /^\/(leave|room|rooms|export|pins|topic|help|users|slow)\b/i.test(text))) {
    showToast("This room is locked. Only the owner and moderators can send messages.", "error");
    return;
  }
  if (!editingId && !hasAttachment && text.startsWith("/")) {
    closeSuggestions();
    const ok = await runSlashCommand(text);
    if (ok) {
      if (ok !== "keep-context") {
        textInput.value = "";
        resizeComposer();
        clearComposeContext();
      }
    }
    return;
  }
  if (text.length > MAX_TEXT) {
    addSystem("Messages can be at most " + MAX_TEXT + " characters.");
    return;
  }
  if (!editingId && whisperTo && whisperRecipientOffline) {
    showToast(`${whisperTo} is no longer in #${currentRoom}. Choose a new audience to send.`, "info");
    return;
  }
  if (!editingId && hasAttachment) {
    const ok = await uploadAttachmentPayload({ ...pendingAttachment, caption: text });
    if (!ok) return;
    clearPendingAttachment();
    textInput.value = "";
    resizeComposer();
    clearComposeContext();
    closeSuggestions();
    return;
  }
  if (editingId) {
    const existingItem = messages.querySelector(`[data-id="${CSS.escape(editingId)}"]`);
    const editKind = existingItem?._msgData ? messageKind(existingItem._msgData) : "chat";
    const editTo = editKind === "pm" ? (existingItem?._msgData?.to || "") : "";
    const cipherText = roomE2ee ? await prepareOutgoingPayloadText(text, editKind, editTo) : text;
    if (cipherText === null) return;
    send({ type: "edit", id: editingId, text: cipherText });
  } else if (replyTo && replyTo.kind === "pm") {
    const target = replyTo.peer || whisperTo;
    if (!target) {
      showToast("Replies to private messages must stay in that conversation.", "error");
      return;
    }
    const cipherText = roomE2ee ? await prepareOutgoingPayloadText(text, "pm", target) : text;
    if (cipherText === null) return;
    send({ type: "pm", to: target, text: cipherText, replyTo: replyTo.id });
  } else if (whisperTo) {
    const cipherText = roomE2ee ? await prepareOutgoingPayloadText(text, "pm", whisperTo) : text;
    if (cipherText === null) return;
    const payload = { type: "pm", to: whisperTo, text: cipherText };
    if (replyTo) payload.replyTo = replyTo.id;
    send(payload);
  } else {
    const cipherText = roomE2ee ? await prepareOutgoingPayloadText(text, "chat", "") : text;
    if (cipherText === null) return;
    const payload = { type: "chat", text: cipherText };
    if (replyTo) payload.replyTo = replyTo.id;
    send(payload);
  }
  textInput.value = "";
  resizeComposer();
  clearComposeContext();
  closeSuggestions();
});

textInput.addEventListener("keydown", (event) => {
  if (event.isComposing) return;
  if (event.key === "Escape" && (waitingForMentionMatch || !suggestionMenu.hidden)) {
    event.preventDefault();
    closeSuggestions();
    return;
  }
  if (!suggestionMenu.hidden && suggestions.length) {
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const step = event.key === "ArrowDown" ? 1 : -1;
      suggestionIndex = (suggestionIndex + step + suggestions.length) % suggestions.length;
      updateSuggestions();
      suggestionMenu.children[suggestionIndex]?.scrollIntoView({ block: "nearest" });
      return;
    }
    const selected = suggestions[suggestionIndex];
    const acceptMention = event.key === "Enter" && selected.name.startsWith("@");
    if (!event.shiftKey && (event.key === "Tab" || acceptMention)) {
      event.preventDefault();
      applySuggestion(selected);
      return;
    }
  }
  if (event.key === "Enter" && !event.shiftKey) {
    event.preventDefault();
    composer.requestSubmit();
  }
});

textInput.addEventListener("click", updateSuggestions);
textInput.addEventListener("blur", closeSuggestions);
textInput.addEventListener("keyup", (event) => {
  if (["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) updateSuggestions();
});

textInput.addEventListener("input", () => {
  suggestionIndex = 0;
  resizeComposer();
  updateSuggestions();
  if (editingId || !connection.isOpen()) return;
  if (whisperTo && whisperRecipientOffline) return;
  if (textInput.value.trimStart().startsWith("/")) return;
  const now = Date.now();
  if (now - lastTypingSent < 1500) return;
  lastTypingSent = now;
  const payload = { type: "typing" };
  if (whisperTo) payload.to = whisperTo;
  send(payload);
});

composeCancel.addEventListener("click", () => {
  textInput.value = "";
  resizeComposer();
  clearComposeContext();
  closeSuggestions();
});

if (whisperClear) {
  whisperClear.addEventListener("click", () => {
    setTarget(null);
  });
}

if (newMessagesBtn) {
  newMessagesBtn.addEventListener("click", () => scrollToBottom(true));
}

messages.addEventListener("scroll", () => {
  if (isNearBottom()) {
    unreadBelowCount = 0;
    if (newMessagesBtn) newMessagesBtn.hidden = true;
  }
  if (!seenObserver) {
    scanVisibleSeen();
  }
});

if (emptyCopyLink) {
  emptyCopyLink.addEventListener("click", () => {
    if (roomPrivate && !roomHasPassword && myRole === "owner") {
      send({ type: "create-invite" });
    } else if (copyLinkBtn) {
      copyLinkBtn.click();
    }
  });
}

if (emptyCopyCli && emptyCliCmd) {
  emptyCopyCli.addEventListener("click", async () => {
    const cmd = emptyCliCmd.textContent;
    if (!cmd) return;
    try {
      await navigator.clipboard.writeText(cmd);
      showToast("CLI command copied to clipboard.", "success");
    } catch {
      await promptModal({
        title: "Copy CLI command",
        message: "Run this in a terminal from the project folder:",
        label: "Command",
        value: cmd,
        readOnly: true,
        confirmLabel: "Done",
        cancelLabel: ""
      });
    }
  });
}

document.addEventListener("visibilitychange", () => {
  if (document.hidden) {
    stopRoomOffer();
    return;
  }
  if (document.visibilityState === "visible") {
    unreadTabCount = 0;
    updateDocumentTitle();
    if (stayInRoom && connection.isClosed()) {
      connection.connect();
    }
    if (joined) {
      scanVisibleSeen();
    } else {
      refreshRoomOffer();
      if (!connection.isOpen()) {
        refreshActiveRooms();
      }
      startRoomOffer();
    }
  }
});

window.addEventListener("focus", () => {
  if (unreadTabCount > 0) {
    unreadTabCount = 0;
    updateDocumentTitle();
  }
});

function resetSavedUsername(prefill = "") {
  localStorage.removeItem(NAME_KEY);
  me = "";
  pendingUsername = "";
  meLabel.textContent = "";
  if (joined) {
    exitRoom();
  } else {
    showJoinScreen();
  }
  usernameInput.value = prefill;
  usernameInput.focus();
  usernameInput.select();
}

leaveButton.addEventListener("click", () => leaveRoom(currentRoom));

if (changeNameJoin) {
  changeNameJoin.addEventListener("click", () => {
    const previous = lockedName() || pendingUsername || me;
    resetSavedUsername(previous);
  });
}

if (changeNameSidebar) {
  changeNameSidebar.addEventListener("click", async () => {
    const ok = await confirmModal({
      title: "Change username?",
      message: roomPrivate && !roomHasPassword
        ? `You will leave #${currentRoom} to pick a new username. Invite-only rooms require an invite link to rejoin.`
        : `You will leave #${currentRoom} and return to the join screen to pick a new username.`,
      confirmLabel: "Change username"
    });
    if (!ok) return;
    const previous = me || lockedName();
    resetSavedUsername(previous);
  });
}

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
  if (willOpen) syncModerationAction(item);
  item.classList.toggle("toolbar-open", willOpen);
  if (!willOpen) item.classList.remove("picker-open", "picker-expanded");
});

document.addEventListener("click", (event) => {
  if (!event.target.closest("#messages li.msg")) {
    closeMessageToolbars();
  }
  if (!event.target.closest("#composer")) {
    closeSuggestions();
  }
});

document.addEventListener("keydown", (event) => {
  if (joined && (!modalBackdrop || modalBackdrop.hidden) && !activeModalCleanup
      && (event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey
      && String(event.key || "").toLowerCase() === "k") {
    event.preventDefault();
    openSearchBar();
    return;
  }
  if (event.key === "Escape") {
    const insideSearch = Boolean(
      searchOpen
      && (document.activeElement === searchInput || event.target?.closest?.("#message-search-bar"))
    );
    if (insideSearch) {
      event.preventDefault();
      if (searchInput && searchInput.value.trim()) {
        searchInput.value = "";
        setSearchQuery("");
      } else {
        closeSearchBar({ clear: true, restoreFocus: true });
      }
      return;
    }
    closeMessageToolbars();
  }
});

function isFilteringMessages() {
  return activeMessageFilter !== "all" || searchQuery.trim().length > 0;
}

function hasMessageLink(data) {
  if (!data || data.deleted) return false;
  if (data.preview && /^https?:\/\//i.test(data.preview.url || "")) return true;
  return /https?:\/\/[^\s<]+/i.test(data.text || "");
}

function matchesMessageFilter(data, filter, normalizedQuery) {
  if (!data) return false;
  const filtering = filter !== "all" || normalizedQuery.length > 0;
  if (filtering && data.deleted) return false;
  const kind = messageKind(data);
  if (filter === "whispers" && kind !== "pm") return false;
  if (filter === "mentions" && (sameName(data.from, me) || !mentionsMe(data.text || ""))) return false;
  if (filter === "links" && !hasMessageLink(data)) return false;
  if (!normalizedQuery) return true;
  const haystack = [
    data.text || "",
    data.from || "",
    kind === "pm" ? (data.to || "") : "",
    data.reply ? `${data.reply.from || ""} ${data.reply.text || ""}` : "",
    data.poll && Array.isArray(data.poll.options)
      ? data.poll.options.map((opt) => opt.text || "").join(" ")
      : "",
    data.attachment
      ? `${data.attachment.name || ""} ${data.attachment.language || ""} ${data.attachment.preview || ""}`
      : "",
    data.preview ? `${data.preview.title || ""} ${data.preview.site || ""} ${data.preview.url || ""}` : ""
  ].join("\n").toLowerCase();
  return haystack.includes(normalizedQuery);
}

function highlightTextNodes(parent, query) {
  const needle = query.toLowerCase();
  if (!needle) return;
  for (const child of [...parent.childNodes]) {
    if (child.nodeType === 3) {
      const value = child.textContent;
      const lower = value.toLowerCase();
      let idx = lower.indexOf(needle);
      if (idx === -1) continue;
      const replacement = [];
      let last = 0;
      while (idx !== -1) {
        if (idx > last) {
          replacement.push(document.createTextNode(value.slice(last, idx)));
        }
        const mark = document.createElement("mark");
        mark.className = "search-hit";
        mark.textContent = value.slice(idx, idx + needle.length);
        replacement.push(mark);
        last = idx + needle.length;
        idx = lower.indexOf(needle, last);
      }
      if (last < value.length) {
        replacement.push(document.createTextNode(value.slice(last)));
      }
      const siblings = [...parent.childNodes];
      const pos = siblings.indexOf(child);
      if (pos >= 0) {
        siblings.splice(pos, 1, ...replacement);
        parent.replaceChildren(...siblings);
      }
    } else if (child.nodeType === 1) {
      highlightTextNodes(child, query);
    }
  }
}

function applyFilterToMessage(item) {
  if (!item || !item.classList?.contains("msg")) return;
  const query = searchQuery.trim();
  const normalizedQuery = query.toLowerCase();
  const data = item._msgData;
  const matched = matchesMessageFilter(data, activeMessageFilter, normalizedQuery);
  item.hidden = !matched;

  const body = item.querySelector(":scope > .body");
  if (body && data && !data.deleted) {
    const targetQuery = matched ? query : "";
    if ((item.dataset.highlightQuery || "") !== targetQuery) {
      body.replaceChildren();
      renderFormattedBody(body, data.text || "");
      if (targetQuery) {
        highlightTextNodes(body, targetQuery);
      }
      item.dataset.highlightQuery = targetQuery;
    }
  }
}

function refreshSearchSummary() {
  if (!messages) return;
  const filtering = isFilteringMessages();
  messages.classList.toggle("is-filtering", filtering);
  let total = 0;
  let matched = 0;
  for (const child of messages.children) {
    if (child.classList.contains("msg")) {
      total += 1;
      if (!child.hidden) matched += 1;
    }
  }
  if (searchClearBtn) {
    searchClearBtn.hidden = searchQuery.trim().length === 0;
  }
  if (searchExportBtn) {
    searchExportBtn.hidden = !filtering || matched === 0;
  }
  if (searchCountEl) {
    if (filtering) {
      searchCountEl.textContent = matched === 0
        ? "No matches"
        : (matched === 1 ? "1 match" : `${matched} matches`);
    } else {
      searchCountEl.textContent = total === 0
        ? ""
        : (total === 1 ? "1 message" : `${total} messages`);
    }
  }
  if (filterEmptyState) {
    const showEmpty = Boolean(joined && filtering && total > 0 && matched === 0);
    filterEmptyState.hidden = !showEmpty;
    if (showEmpty && filterEmptyCopy) {
      const q = searchQuery.trim();
      const filterNames = { whispers: "whispers", mentions: "mentions", links: "links" };
      if (q && activeMessageFilter !== "all") {
        filterEmptyCopy.textContent = `No ${filterNames[activeMessageFilter]} matched "${q}" in #${currentRoom}.`;
      } else if (q) {
        filterEmptyCopy.textContent = `Nothing in #${currentRoom} matched "${q}".`;
      } else {
        filterEmptyCopy.textContent = `No ${filterNames[activeMessageFilter] || "matching"} messages in #${currentRoom} yet.`;
      }
    }
  }
}

function applyAllMessageFilters() {
  const filtering = isFilteringMessages();
  for (const child of messages.children) {
    if (child.classList.contains("system")) {
      child.hidden = filtering;
    } else if (child.classList.contains("msg")) {
      applyFilterToMessage(child);
    }
  }
  refreshSearchSummary();
  if (!filtering && isNearBottom()) {
    scrollToBottom();
  }
  if (!seenObserver) {
    scanVisibleSeen();
  }
}

function setSearchQuery(nextQuery) {
  searchQuery = String(nextQuery || "");
  applyAllMessageFilters();
}

function setMessageFilter(filter) {
  const valid = ["all", "whispers", "mentions", "links"].includes(filter) ? filter : "all";
  activeMessageFilter = valid;
  for (const btn of filterChips) {
    btn.setAttribute("aria-pressed", String(btn.dataset.filter === valid));
  }
  applyAllMessageFilters();
}

function resetMessageFilters() {
  searchQuery = "";
  activeMessageFilter = "all";
  if (searchInput) searchInput.value = "";
  for (const btn of filterChips) {
    btn.setAttribute("aria-pressed", String(btn.dataset.filter === "all"));
  }
  applyAllMessageFilters();
}

function openSearchBar() {
  if (!joined || !messageSearchBar) return;
  searchOpen = true;
  messageSearchBar.hidden = false;
  if (searchToggleBtn) searchToggleBtn.setAttribute("aria-expanded", "true");
  refreshSearchSummary();
  if (searchInput) {
    searchInput.focus();
    searchInput.select();
  }
}

function closeSearchBar({ clear = true, restoreFocus = false } = {}) {
  searchOpen = false;
  if (messageSearchBar) messageSearchBar.hidden = true;
  if (searchToggleBtn) searchToggleBtn.setAttribute("aria-expanded", "false");
  if (clear) {
    resetMessageFilters();
  } else {
    refreshSearchSummary();
  }
  if (restoreFocus && joined && textInput) {
    textInput.focus();
  }
}

if (searchToggleBtn) {
  searchToggleBtn.addEventListener("click", () => {
    if (searchOpen) {
      closeSearchBar({ clear: true, restoreFocus: true });
    } else {
      openSearchBar();
    }
  });
}

if (searchInput) {
  searchInput.addEventListener("input", () => {
    setSearchQuery(searchInput.value);
  });
  searchInput.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      event.preventDefault();
      if (searchInput.value.trim()) {
        searchInput.value = "";
        setSearchQuery("");
      } else {
        closeSearchBar({ clear: true, restoreFocus: true });
      }
    }
  });
}

if (searchClearBtn) {
  searchClearBtn.addEventListener("click", () => {
    if (searchInput) {
      searchInput.value = "";
      searchInput.focus();
    }
    setSearchQuery("");
  });
}

if (searchCloseBtn) {
  searchCloseBtn.addEventListener("click", () => {
    closeSearchBar({ clear: true, restoreFocus: true });
  });
}

for (const chip of filterChips) {
  chip.addEventListener("click", () => {
    setMessageFilter(chip.dataset.filter || "all");
  });
}

if (filterClearBtn) {
  filterClearBtn.addEventListener("click", () => {
    resetMessageFilters();
    if (searchOpen && searchInput) {
      searchInput.focus();
    }
  });
}

function collectTranscriptMessages(filteredOnly) {
  const items = [];
  for (const child of messages.children) {
    if (!child.classList.contains("msg") || !child._msgData) continue;
    if (filteredOnly && child.hidden) continue;
    items.push(child._msgData);
  }
  return items;
}

function formatTranscriptTimestamp(iso) {
  const date = iso ? new Date(iso) : null;
  if (!date || Number.isNaN(date.getTime())) return iso || "";
  return date.toISOString();
}

function buildMarkdownTranscript(roomName, exportedAt, items, filteredOnly) {
  const lines = [
    `# #${roomName} transcript`,
    "",
    `- **Exported:** ${exportedAt}`,
    `- **Messages:** ${items.length}${filteredOnly ? " (filtered)" : ""}`,
    "",
    "---",
    ""
  ];
  for (const data of items) {
    const kind = messageKind(data);
    const stamp = formatTranscriptTimestamp(data.time);
    const audience = kind === "pm"
      ? (sameName(data.from, me) ? ` *(whisper to ${data.to})*` : ` *(whisper from ${data.from})*`)
      : "";
    const edited = data.edited && !data.deleted ? " *(edited)*" : "";
    lines.push(`### ${data.from || "unknown"}${audience}${edited}${stamp ? ` — \`${stamp}\`` : ""}`);
    if (data.reply) {
      const quoteText = String(data.reply.text || "").replace(/\r?\n/g, "\n> ");
      lines.push(`> ${data.reply.from}: ${quoteText}`);
      lines.push("");
    }
    if (data.deleted) {
      lines.push("_[This message was deleted]_");
    } else if (data.poll) {
      lines.push(`**Poll:** ${data.poll.question || data.text || ""}`);
      const opts = Array.isArray(data.poll.options) ? data.poll.options : [];
      if (opts.length) {
        lines.push("");
        opts.forEach((opt, idx) => {
          const voters = Array.isArray(opt.votes) ? opt.votes : [];
          const voterNote = voters.length ? ` [${voters.join(", ")}]` : "";
          lines.push(`- ${idx + 1}. ${opt.text} — ${voters.length} ${voters.length === 1 ? "vote" : "votes"}${voterNote}`);
        });
      }
    } else {
      lines.push(data.text || "");
    }
    if (!data.deleted && data.attachment) {
      const att = data.attachment;
      lines.push("", `- Attachment (${att.kind}): \`${att.name}\` (${formatByteSize(att.sizeBytes)})`);
    }
    if (!data.deleted && data.preview?.url) {
      const label = data.preview.title || data.preview.site || data.preview.url;
      lines.push("", `- Link: [${label}](${data.preview.url})`);
    }
    if (!data.deleted && data.reactions && Object.keys(data.reactions).length) {
      const rx = Object.entries(data.reactions)
        .filter(([, users]) => Array.isArray(users) && users.length)
        .map(([emoji, users]) => `${emoji} (${users.join(", ")})`)
        .join(", ");
      if (rx) lines.push("", `- Reactions: ${rx}`);
    }
    lines.push("");
  }
  return lines.join("\n");
}

function buildJsonTranscript(roomName, exportedAt, items) {
  return JSON.stringify({
    room: roomName,
    exportedAt,
    count: items.length,
    messages: items.map((data) => ({
      id: data.id || null,
      type: messageKind(data),
      from: data.from || null,
      to: data.to || null,
      text: data.text || "",
      time: data.time || null,
      edited: Boolean(data.edited && !data.deleted),
      deleted: Boolean(data.deleted),
      reply: data.reply || null,
      preview: data.preview || null,
      reactions: data.reactions || null,
      seen: data.seen || null,
      poll: !data.deleted && data.poll ? data.poll : null,
      attachment: !data.deleted && data.attachment ? data.attachment : null
    }))
  }, null, 2);
}

function downloadBlobFile(filename, blob) {
  const link = document.createElement("a");
  let objectUrl = "";
  if (typeof Blob !== "undefined" && typeof URL.createObjectURL === "function") {
    objectUrl = URL.createObjectURL(blob);
    link.href = objectUrl;
  } else {
    link.href = `data:${blob.type || "application/octet-stream"};charset=utf-8,`;
  }
  link.download = filename;
  link.hidden = true;
  const host = document.body || document.documentElement;
  host?.append(link);
  link.click();
  link.remove();
  if (objectUrl && typeof URL.revokeObjectURL === "function") {
    setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
  }
}

function downloadTranscriptFile(filename, content, mimeType) {
  if (typeof Blob !== "undefined" && typeof URL.createObjectURL === "function") {
    downloadBlobFile(filename, new Blob([content], { type: mimeType }));
    return;
  }
  const link = document.createElement("a");
  link.href = `data:${mimeType};charset=utf-8,${encodeURIComponent(content)}`;
  link.download = filename;
  link.hidden = true;
  const host = document.body || document.documentElement;
  host?.append(link);
  link.click();
  link.remove();
}

function syncEndedExportControls() {
  if (!endedExportWrap) return;
  if (!endedTranscript || !endedTranscript.items.length) {
    endedExportWrap.hidden = true;
    if (endedExportLabel) endedExportLabel.textContent = "";
    return;
  }
  endedExportWrap.hidden = false;
  if (endedExportLabel) {
    const count = endedTranscript.items.length;
    const countLabel = count === 1 ? "1 message" : `${count} messages`;
    endedExportLabel.textContent = `Save transcript from #${endedTranscript.room} (${countLabel}) before joining another room:`;
  }
}

function downloadTranscriptSnapshot(roomName, items, format = "md", filteredOnly = false) {
  if (!items.length) {
    showToast(filteredOnly ? "No matching messages to export." : "No messages to export yet.", "info");
    return;
  }
  const now = new Date();
  const exportedAt = now.toISOString();
  const stamp = exportedAt.replace(/[:.]/g, "-").slice(0, 19);
  const ext = format === "json" ? "json" : "md";
  const mimeType = format === "json" ? "application/json" : "text/markdown";
  const content = format === "json"
    ? buildJsonTranscript(roomName, exportedAt, items)
    : buildMarkdownTranscript(roomName, exportedAt, items, filteredOnly);
  const filename = `wisp-${roomName}-${stamp}.${ext}`;
  downloadTranscriptFile(filename, content, mimeType);
  const label = items.length === 1 ? "1 message" : `${items.length} messages`;
  showToast(`Exported ${label} to ${filename}.`, "success");
}

function exportRoomTranscript({ format = "md", filteredOnly = false } = {}) {
  if (!joined) return;
  downloadTranscriptSnapshot(currentRoom, collectTranscriptMessages(filteredOnly), format, filteredOnly);
}

if (exportChatBtn) {
  exportChatBtn.addEventListener("click", () => {
    exportRoomTranscript({ format: "md", filteredOnly: false });
  });
}

if (exportJsonBtn) {
  exportJsonBtn.addEventListener("click", () => {
    exportRoomTranscript({ format: "json", filteredOnly: false });
  });
}

if (endedExportMdBtn) {
  endedExportMdBtn.addEventListener("click", () => {
    if (!endedTranscript) return;
    downloadTranscriptSnapshot(endedTranscript.room, endedTranscript.items, "md", false);
  });
}

if (endedExportJsonBtn) {
  endedExportJsonBtn.addEventListener("click", () => {
    if (!endedTranscript) return;
    downloadTranscriptSnapshot(endedTranscript.room, endedTranscript.items, "json", false);
  });
}

if (searchExportBtn) {
  searchExportBtn.addEventListener("click", () => {
    exportRoomTranscript({ format: "md", filteredOnly: true });
  });
}

if (modalBackdrop) {
  modalBackdrop.hidden = true;
}
if (roomTopicBtn) {
  roomTopicBtn.addEventListener("click", openTopicModal);
}
if (editTopicBtn) {
  editTopicBtn.addEventListener("click", openTopicModal);
}
if (pinsToggleBtn) {
  pinsToggleBtn.addEventListener("click", () => {
    if (!pinnedMessages.length) return;
    pinsExpanded = !pinsExpanded;
    renderPins();
  });
}
renderRoomTopic();
renderPins();
syncEndedExportControls();
closeSearchBar({ clear: true, restoreFocus: false });

window.addEventListener("storage", (event) => {
  if (event.key === THEME_KEY) {
    applyTheme(event.newValue || "midnight", false);
    return;
  }
  if (event.key !== NAME_KEY) {
    return;
  }
  if (!event.newValue) {
    if (!joined) {
      me = "";
      pendingUsername = "";
      meLabel.textContent = "";
      showJoinScreen();
    }
    return;
  }
  me = event.newValue;
  pendingUsername = event.newValue;
  meLabel.textContent = event.newValue;
});

function mentionsMe(text) {
  if (!me || !text) return false;
  const escaped = me.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const pattern = new RegExp(`(?:^|[^A-Za-z0-9_])@${escaped}(?=$|[^A-Za-z0-9_])`, "i");
  return pattern.test(text);
}

function playChime(isWhisper) {
  if (soundMuted) return;
  const AudioCtx = window.AudioContext || window.webkitAudioContext;
  if (!AudioCtx) return;
  try {
    if (!audioCtx) {
      audioCtx = new AudioCtx();
    }
    if (audioCtx.state === "suspended") {
      audioCtx.resume().catch(() => {});
    }
    const now = audioCtx.currentTime;
    const notes = isWhisper ? [587.33, 880] : [659.25, 880];
    notes.forEach((freq, idx) => {
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(freq, now + idx * 0.08);
      gain.gain.setValueAtTime(0.001, now + idx * 0.08);
      gain.gain.exponentialRampToValueAtTime(0.06, now + idx * 0.08 + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.08 + 0.22);
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start(now + idx * 0.08);
      osc.stop(now + idx * 0.08 + 0.24);
    });
  } catch {
    // ignore audio failures
  }
}

function notifyIncomingAlert(data, isWhisper, roomName = currentRoom) {
  playChime(isWhisper);
  if (!notifyEnabled || (!document.hidden && document.hasFocus())) return;
  if (typeof Notification === "undefined" || Notification.permission !== "granted") return;
  const targetRoom = roomName || currentRoom;
  try {
    const title = isWhisper
      ? `Whisper from ${data.from} in #${targetRoom}`
      : `${data.from} mentioned you in #${targetRoom}`;
    const body = String(data.text || "").slice(0, 140);
    const note = new Notification(title, {
      body,
      tag: data.id || `wisp-${targetRoom}`
    });
    note.onclick = () => {
      window.focus();
      if (joined && targetRoom && targetRoom !== currentRoom && joinedRooms.has(targetRoom)) {
        switchRoom(targetRoom);
      }
      note.close();
    };
  } catch {
    // ignore notification errors
  }
}

function updateAlertControls() {
  if (soundToggle) {
    soundToggle.setAttribute("aria-pressed", String(!soundMuted));
    soundToggle.textContent = soundMuted ? "Chime: Off" : "Chime: On";
  }
  if (headerMuteBtn) {
    headerMuteBtn.setAttribute("aria-pressed", String(soundMuted));
    headerMuteBtn.textContent = soundMuted ? "🔕" : "🔔";
    headerMuteBtn.setAttribute("aria-label", soundMuted ? "Unmute notification chime" : "Mute notification chime");
    headerMuteBtn.title = soundMuted ? "Chime muted (click to unmute)" : "Mute chime";
  }
  if (notifyToggle) {
    const active = notifyEnabled && typeof Notification !== "undefined" && Notification.permission === "granted";
    notifyToggle.setAttribute("aria-pressed", String(active));
    notifyToggle.textContent = active ? "Desktop alerts: On" : "Desktop alerts: Off";
  }
}

function toggleSoundMute() {
  soundMuted = !soundMuted;
  localStorage.setItem(SOUND_MUTED_KEY, String(soundMuted));
  updateAlertControls();
  if (!soundMuted) {
    playChime(false);
    showToast("Notification chime enabled.", "info");
  } else {
    showToast("Notification chime muted.", "info");
  }
}

if (soundToggle) {
  soundToggle.addEventListener("click", toggleSoundMute);
}
if (headerMuteBtn) {
  headerMuteBtn.addEventListener("click", toggleSoundMute);
}
if (notifyToggle) {
  notifyToggle.addEventListener("click", async () => {
    if (notifyEnabled) {
      notifyEnabled = false;
      localStorage.setItem(NOTIFY_KEY, "false");
      updateAlertControls();
      showToast("Desktop alerts turned off.", "info");
      return;
    }
    if (typeof Notification === "undefined") {
      showToast("Browser notifications are not supported in this browser.", "error");
      return;
    }
    if (Notification.permission === "denied") {
      showToast("Browser notifications are blocked in site settings.", "error");
      updateAlertControls();
      return;
    }
    const permission = Notification.permission === "granted"
      ? "granted"
      : await Notification.requestPermission();
    if (permission === "granted") {
      notifyEnabled = true;
      localStorage.setItem(NOTIFY_KEY, "true");
      showToast("Desktop alerts enabled for whispers and @mentions.", "success");
    } else {
      notifyEnabled = false;
      localStorage.setItem(NOTIFY_KEY, "false");
      showToast("Notification permission was not granted.", "info");
    }
    updateAlertControls();
  });
}

function applyTheme(rawTheme, persist = true) {
  const theme = THEMES.includes(rawTheme) ? rawTheme : "midnight";
  if (theme === "midnight") {
    delete document.documentElement.dataset.theme;
  } else {
    document.documentElement.dataset.theme = theme;
  }
  if (persist) {
    localStorage.setItem(THEME_KEY, theme);
  }
  for (const btn of document.querySelectorAll("[data-theme-choice]")) {
    btn.setAttribute("aria-pressed", String(btn.dataset.themeChoice === theme));
  }
}

for (const btn of document.querySelectorAll("[data-theme-choice]")) {
  btn.addEventListener("click", () => applyTheme(btn.dataset.themeChoice));
}

applyTheme(localStorage.getItem(THEME_KEY) || "midnight", false);
updateAlertControls();

const savedName = lockedName();
if (savedName) {
  me = savedName;
  pendingUsername = savedName;
  meLabel.textContent = savedName;
}

async function boot() {
  const frag = parseRoomHash(location.hash);
  const parsedRoom = normalizeRoom(frag.room);
  currentRoom = parsedRoom || "general";
  if (frag.key) {
    try {
      await setRoomE2eeKey(currentRoom, frag.key, "fragment");
    } catch {
      // ignore invalid fragment key on initial load
    }
  }
  syncLocationHash(currentRoom);
  if (roomInput) roomInput.value = currentRoom;
  if (sidebarRoomName) sidebarRoomName.textContent = currentRoom;
  document.title = `#${currentRoom} — Wisp`;

  let room = { open: false };
  try {
    room = await (await fetch(`/room?name=${encodeURIComponent(currentRoom)}`)).json();
  } catch (error) {
    room = { open: false };
  }
  const invitePresent = Boolean(new URLSearchParams(location.search).get("invite"));
  if (savedName && parsedRoom && room.open && (!room.private || invitePresent)) {
    stayInRoom = true;
    joinScreen.hidden = true;
    chatScreen.hidden = false;
    connection.connect();
    return;
  }
  showJoinScreen();
  if (!parsedRoom) {
    showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
  }
  connection.connect();
}

boot();
