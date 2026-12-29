export const dom = {
  joinScreen: document.getElementById("join-screen"),
  chatScreen: document.getElementById("chat-screen"),
  joinForm: document.getElementById("join-form"),
  usernameInput: document.getElementById("username"),
  roomInput: document.getElementById("room-input"),
  joinEyebrow: document.getElementById("join-eyebrow"),
  joinError: document.getElementById("join-error"),
  userList: document.getElementById("user-list"),
  messages: document.getElementById("messages"),
  composer: document.getElementById("composer"),
  textInput: document.getElementById("text"),
  meLabel: document.getElementById("me"),
  roomTitle: document.getElementById("room-title"),
  roomClock: document.getElementById("room-clock"),
  roomHint: document.getElementById("room-hint"),
  peopleToggle: document.getElementById("people-toggle"),
  sidebarClose: document.getElementById("sidebar-close"),
  scrim: document.getElementById("scrim"),
  onlineCount: document.getElementById("online-count"),
  onlinePill: document.getElementById("online-pill"),
  leaveButton: document.getElementById("leave"),
  nameFields: document.getElementById("name-fields"),
  resumeCopy: document.getElementById("resume-copy"),
  resumeName: document.getElementById("resume-name"),
  changeNameJoin: document.getElementById("change-name-join"),
  changeNameSidebar: document.getElementById("change-name-sidebar"),
  joinSubmit: document.getElementById("join-submit"),
  lifetimePicker: document.getElementById("lifetime"),
  roomStatus: document.getElementById("room-status"),
  typingLine: document.getElementById("typing"),
  composeContext: document.getElementById("compose-context"),
  composeLabel: document.getElementById("compose-label"),
  composeCancel: document.getElementById("compose-cancel"),
  whisperBanner: document.getElementById("whisper-banner"),
  whisperChipLabel: document.getElementById("whisper-chip-label"),
  whisperClear: document.getElementById("whisper-clear"),
  attachmentBanner: document.getElementById("attachment-banner"),
  attachmentChipLabel: document.getElementById("attachment-chip-label"),
  attachmentClear: document.getElementById("attachment-clear"),
  attachInput: document.getElementById("attach-input"),
  attachBtn: document.getElementById("attach-btn"),
  sendButton: document.querySelector("#composer button[type=submit]"),
  sidebarRoomName: document.getElementById("sidebar-room-name"),
  copyLinkBtn: document.getElementById("copy-link"),
  newRoomBtn: document.getElementById("new-room-btn"),
  activeRoomsList: document.getElementById("active-rooms"),
  makePrivateInput: document.getElementById("make-private"),
  joinE2eeWrap: document.getElementById("join-e2ee-wrap"),
  makeE2eeInput: document.getElementById("make-e2ee"),
  joinPasswordWrap: document.getElementById("join-password-wrap"),
  joinPasswordInput: document.getElementById("join-password"),
  roomAccess: document.getElementById("room-access"),
  roomModerationSection: document.getElementById("room-moderation"),
  roomLockBtn: document.getElementById("room-lock-btn"),
  roomSlowBtn: document.getElementById("room-slow-btn"),
  bannedUsersWrap: document.getElementById("banned-users-wrap"),
  bannedCountEl: document.getElementById("banned-count"),
  bannedListEl: document.getElementById("banned-list"),
  roomModeBadges: document.getElementById("room-mode-badges"),
  roomE2eeBadge: document.getElementById("room-e2ee-badge"),
  roomLockBadge: document.getElementById("room-lock-badge"),
  roomSlowBadge: document.getElementById("room-slow-badge"),
  privacyToggle: document.getElementById("privacy-toggle"),
  changePasswordButton: document.getElementById("change-password"),
  e2eeToggleButton: document.getElementById("e2ee-toggle"),
  roomE2eeBtn: document.getElementById("room-e2ee-btn"),
  createInviteButton: document.getElementById("create-invite"),
  refreshInvitesButton: document.getElementById("refresh-invites"),
  endRoomButton: document.getElementById("end-room-btn"),
  inviteList: document.getElementById("invite-list"),
  joinRoomsWrap: document.getElementById("join-rooms-wrap"),
  joinRoomsList: document.getElementById("join-rooms-list"),
  emptyRoomCard: document.getElementById("empty-room-card"),
  emptyRoomEyebrow: document.getElementById("empty-room-eyebrow"),
  emptyRoomTitle: document.getElementById("empty-room-title"),
  emptyRoomCopy: document.getElementById("empty-room-copy"),
  emptyCopyLink: document.getElementById("empty-copy-link"),
  emptyCopyCli: document.getElementById("empty-copy-cli"),
  emptyCliCmd: document.getElementById("empty-cli-cmd"),
  newMessagesBtn: document.getElementById("new-messages-btn"),
  suggestionMenu: document.getElementById("slash-menu"),
  modalBackdrop: document.getElementById("modal-backdrop"),
  modalDialog: document.getElementById("modal-dialog"),
  modalTitle: document.getElementById("modal-title"),
  modalMessage: document.getElementById("modal-message"),
  modalForm: document.getElementById("modal-form"),
  modalFieldWrap: document.getElementById("modal-field-wrap"),
  modalFieldLabel: document.getElementById("modal-field-label"),
  modalInputWrap: document.querySelector(".modal-input-wrap"),
  modalPrefix: document.getElementById("modal-prefix"),
  modalInput: document.getElementById("modal-input"),
  modalTogglePw: document.getElementById("modal-toggle-pw"),
  modalRoomOptions: document.getElementById("modal-room-options"),
  modalRoomStatus: document.getElementById("modal-room-status"),
  modalRoomCreate: document.getElementById("modal-room-create"),
  modalMakePrivate: document.getElementById("modal-make-private"),
  modalE2eeWrap: document.getElementById("modal-e2ee-wrap"),
  modalMakeE2ee: document.getElementById("modal-make-e2ee"),
  modalRoomPasswordWrap: document.getElementById("modal-room-password-wrap"),
  modalRoomPassword: document.getElementById("modal-room-password"),
  modalToggleRoomPw: document.getElementById("modal-toggle-room-pw"),
  modalError: document.getElementById("modal-error"),
  modalCancel: document.getElementById("modal-cancel"),
  modalConfirm: document.getElementById("modal-confirm"),
  toastRegion: document.getElementById("toast-region"),
  soundToggle: document.getElementById("sound-toggle"),
  notifyToggle: document.getElementById("notify-toggle"),
  headerMuteBtn: document.getElementById("header-mute-btn"),
  searchToggleBtn: document.getElementById("search-toggle"),
  messageSearchBar: document.getElementById("message-search-bar"),
  searchInput: document.getElementById("search-input"),
  searchClearBtn: document.getElementById("search-clear"),
  searchCloseBtn: document.getElementById("search-close"),
  searchCountEl: document.getElementById("search-count"),
  searchExportBtn: document.getElementById("search-export-btn"),
  filterChips: [...document.querySelectorAll("#filter-chips [data-filter]")],
  filterEmptyState: document.getElementById("filter-empty-state"),
  filterEmptyTitle: document.getElementById("filter-empty-title"),
  filterEmptyCopy: document.getElementById("filter-empty-copy"),
  filterClearBtn: document.getElementById("filter-clear-btn"),
  exportChatBtn: document.getElementById("export-chat-btn"),
  exportJsonBtn: document.getElementById("export-json-btn"),
  endedExportWrap: document.getElementById("ended-export-wrap"),
  endedExportLabel: document.getElementById("ended-export-label"),
  endedExportMdBtn: document.getElementById("ended-export-md"),
  endedExportJsonBtn: document.getElementById("ended-export-json"),
  roomTopicBtn: document.getElementById("room-topic-btn"),
  roomTopicBar: document.getElementById("room-topic-bar"),
  roomTopicText: document.getElementById("room-topic-text"),
  editTopicBtn: document.getElementById("edit-topic-btn"),
  roomPinsBar: document.getElementById("room-pins-bar"),
  pinsToggleBtn: document.getElementById("pins-toggle"),
  roomPinsPreview: document.getElementById("room-pins-preview"),
  roomPinsList: document.getElementById("room-pins-list")
};

export const NAME_KEY = "wisp.username";
export const TOKEN_KEY = "wisp.token";
export const SOUND_MUTED_KEY = "wisp.soundMuted";
export const NOTIFY_KEY = "wisp.notifications";
export const THEME_KEY = "wisp.theme";
export const THEMES = ["midnight", "aurora", "ember", "daylight"];
export const USERNAME_PATTERN = /^[A-Za-z0-9_]{1,20}$/;
export const ROOM_PATTERN = /^[A-Za-z0-9_-]{1,30}$/;
export const MAX_TEXT = 2000;
export const MAX_TOPIC = 200;
export const MAX_SLOW_MODE_SECONDS = 300;
export const MIN_POLL_OPTIONS = 2;
export const MAX_POLL_OPTIONS = 6;
export const MAX_POLL_QUESTION = 200;
export const MAX_POLL_OPTION = 80;
export const MAX_ATTACHMENT_BYTES = 2 * 1024 * 1024;
export const MAX_SNIPPET_BYTES = 256 * 1024;
export const MAX_RENDERED_MESSAGES = 400; // Matches RoomHistory limit (200 public + 200 private)
export const REACTIONS = ["👍", "❤️", "😂", "😮", "😢", "🎉"];
export const EXTRA_REACTIONS = [
  "🔥", "👏", "🙌", "💯", "🚀", "✨",
  "👀", "🤔", "🤯", "🥳", "😎", "🙏",
  "💪", "✅", "❌", "⚡", "💡", "🫡"
];
export const GROUP_WINDOW_MS = 2 * 60 * 1000;
export const URL_PATTERN = /https?:\/\/[^\s<]+/gi;
export const E2EE_PREFIX = "wisp:e2ee:v1:";
export const E2EE_AAD_PREFIX = "wisp-e2ee:v1";
export const E2EE_SALT_PREFIX = "wisp-e2ee-v1:";
export const E2EE_PBKDF2_ITERATIONS = 210000;
export const E2EE_KEY_BYTES = 32;
export const E2EE_IV_BYTES = 12;
export const AVATAR_PALETTE = [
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

export const appActions = {};

export const state = {
  maxRenderedMessages: MAX_RENDERED_MESSAGES,
  me: "",
  myRole: "member",
  userRoles: {},
  mutedUsers: new Set(),
  currentRoom: "general",
  whisperTo: null,
  whisperRecipientOffline: false,
  pendingUsername: "",
  onlineUsers: [],
  stayInRoom: false,
  joined: false,
  lastSystem: "",
  replyTo: null,
  editingId: null,
  lastTypingSent: 0,
  typingUntil: new Map(),
  typingTimer: undefined,
  seenTimer: undefined,
  pendingSeen: new Set(),
  sentSeenIds: new Set(),
  visibleMessageEls: new Set(),
  seenObserver: null,
  pendingLifetime: "1h",
  joinOnOpen: false,
  roomExpiresAt: null,
  roomTopic: "",
  roomSlowModeSeconds: 0,
  roomLocked: false,
  bannedUsersList: [],
  pendingBansSystemLog: false,
  pinnedMessages: [],
  pinsExpanded: false,
  roomPrivate: false,
  roomHasPassword: false,
  roomE2ee: false,
  pendingPrivateRoom: false,
  pendingE2eeRoom: false,
  pendingRoomPassword: "",
  pendingJoinE2eePasswords: new Map(),
  roomE2eeKeys: new Map(),
  rawPinsByRoom: new Map(),
  activeSessionGen: 0,
  e2eeTaskChain: Promise.resolve(),
  clockTimer: undefined,
  roomOfferTimer: undefined,
  roomOfferSeq: 0,
  roomOfferController: null,
  roomSwitchSeq: 0,
  roomSwitchController: null,
  pendingSwitchRoom: null,
  unreadTabCount: 0,
  unreadBelowCount: 0,
  replayingHistory: false,
  highlightTimer: undefined,
  suggestions: [],
  suggestionIndex: 0,
  waitingForMentionMatch: false,
  pendingAttachment: null,
  attachmentObjectUrls: new Map(),
  searchOpen: false,
  searchQuery: "",
  activeMessageFilter: "all",
  endedTranscript: null,
  soundMuted: localStorage.getItem(SOUND_MUTED_KEY) === "true",
  notifyEnabled: localStorage.getItem(NOTIFY_KEY) === "true"
    && typeof Notification !== "undefined"
    && Notification.permission === "granted",
  audioCtx: null,
  roomSeenSeq: new Map(),
  joinedRooms: new Map(),
  idToShort: new Map(),
  shortToId: new Map(),
  nextShortId: 1,
  latestRooms: [],
  activeModalCleanup: null
};

state.seenObserver = typeof IntersectionObserver !== "undefined"
  ? new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) {
          state.visibleMessageEls.add(entry.target);
          if (state.joined && !document.hidden) {
            appActions.markMessageElementSeen?.(entry.target);
          }
        } else {
          state.visibleMessageEls.delete(entry.target);
        }
      }
    }, { root: dom.messages, threshold: 0.05 })
  : null;

export function updateDocumentTitle() {
  if (!state.joined) {
    document.title = state.currentRoom ? `#${state.currentRoom} — Wisp` : "Wisp — live chat";
    return;
  }
  document.title = state.unreadTabCount > 0
    ? `(${state.unreadTabCount}) #${state.currentRoom} — Wisp`
    : `#${state.currentRoom} — Wisp`;
}

export function isNearBottom() {
  return dom.messages.scrollHeight - dom.messages.scrollTop - dom.messages.clientHeight <= 80;
}

export function parseRoomHash(rawHash) {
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

export function getRoomFromUrl() {
  return parseRoomHash(location.hash).room || "general";
}

export function formatRoomHash(roomName, explicitKey = "") {
  const room = normalizeRoom(roomName) || "general";
  let key = explicitKey || "";
  if (!key) {
    const entry = state.roomE2eeKeys.get(room);
    if (entry && entry.keyB64 && (entry.source === "fragment" || entry.source === "generated" || entry.source === "manual")) {
      key = entry.keyB64;
    }
  }
  return key ? `${room}&key=${key}` : room;
}

export function syncLocationHash(roomName = state.currentRoom) {
  const next = formatRoomHash(roomName);
  if (location.hash !== `#${next}`) {
    location.hash = next;
  }
}

export function normalizeRoom(name) {
  if (name === null || name === undefined) return "general";
  let clean = String(name).trim();
  if (clean.startsWith("#")) clean = clean.slice(1).trim();
  if (!clean) return "general";
  clean = clean.toLowerCase();
  return ROOM_PATTERN.test(clean) ? clean : null;
}

export function wsUrl() {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  return `${proto}://${location.host}/ws`;
}

export function roleFor(name) {
  const entry = Object.entries(state.userRoles).find(([username]) => sameName(username, name));
  return entry ? entry[1] : "member";
}

export function canManagePins() {
  return Boolean(state.joined && (state.myRole === "owner" || state.myRole === "moderator"));
}

export function isMessagePinned(id) {
  return Boolean(id && state.pinnedMessages.some((pin) => pin.id === id));
}

export function isReadOnlyLocked() {
  return Boolean(state.joined && state.roomLocked && state.myRole === "member");
}

export function parseSlowModeInput(raw) {
  const text = String(raw ?? "").trim().toLowerCase();
  if (!text) return null;
  if (text === "off" || text === "none" || text === "0") return 0;
  const cleaned = text.endsWith("s") ? text.slice(0, -1).trim() : text;
  if (!/^\d+$/.test(cleaned)) return null;
  const parsed = Number.parseInt(cleaned, 10);
  return parsed >= 0 && parsed <= MAX_SLOW_MODE_SECONDS ? parsed : null;
}

export function extractInviteToken(raw) {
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

export function formatTime(iso) {
  const date = iso ? new Date(iso) : new Date();
  if (Number.isNaN(date.getTime())) {
    return new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  }
  return date.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

export function messageKind(data) {
  return data.messageType || data.type;
}

export function parseTimeMs(iso) {
  const ms = iso ? Date.parse(iso) : NaN;
  return Number.isNaN(ms) ? Date.now() : ms;
}

export function shortIdForMessage(id) {
  if (!id) return null;
  if (state.idToShort.has(id)) return state.idToShort.get(id);
  const assigned = state.nextShortId++;
  state.idToShort.set(id, assigned);
  state.shortToId.set(assigned, id);
  return assigned;
}

export function resolveMessageTarget(raw) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) return null;
  const numeric = trimmed.startsWith("#") ? trimmed.slice(1) : trimmed;
  let id = trimmed;
  if (/^\d+$/.test(numeric)) {
    const mapped = state.shortToId.get(Number(numeric));
    if (mapped) id = mapped;
  }
  const item = dom.messages.querySelector(`[data-id="${CSS.escape(id)}"]`);
  if (item && item._msgData) {
    return { id, item, data: item._msgData };
  }
  const pinned = state.pinnedMessages.find((pin) => pin.id === id);
  if (pinned) {
    return { id, item: null, data: pinned };
  }
  return null;
}

export function canDeleteMessage(data) {
  if (!data || data.deleted) return false;
  if (sameName(data.from, state.me)) return true;
  return messageKind(data) === "chat"
    && (state.myRole === "owner" || (state.myRole === "moderator" && roleFor(data.from) === "member"));
}

export function parsePollInput(raw) {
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

export function formatByteSize(bytes) {
  const num = Number(bytes || 0);
  if (num < 1024) return `${num} B`;
  if (num < 1024 * 1024) return `${(num / 1024).toFixed(1)} KB`;
  return `${(num / (1024 * 1024)).toFixed(1)} MB`;
}

export function attachmentHeaders(extra = {}) {
  return {
    "X-Wisp-Room": encodeURIComponent(state.currentRoom),
    "X-Wisp-User": encodeURIComponent(state.me),
    "X-Wisp-Token": deviceToken(),
    ...extra
  };
}

export function attachmentFetchUrl(attId) {
  return `/attachments/${encodeURIComponent(attId)}?room=${encodeURIComponent(state.currentRoom)}`;
}

export function lockedName() {
  return localStorage.getItem(NAME_KEY) || "";
}

export function sameName(left, right) {
  return String(left || "").toLowerCase() === String(right || "").toLowerCase();
}

export function deviceToken() {
  let token = localStorage.getItem(TOKEN_KEY);
  if (!token) {
    token = crypto.randomUUID();
    localStorage.setItem(TOKEN_KEY, token);
  }
  return token;
}

export function formatRemaining(ms) {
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

export function validateRoomPassword(password) {
  if (!password) return "";
  if (password.length < 8 || password.length > 128) {
    return "Room passwords must be 8–128 characters.";
  }
  return "";
}

export function mentionsMe(text) {
  if (!state.me || !text) return false;
  const escaped = state.me.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const pattern = new RegExp(`(?:^|[^A-Za-z0-9_])@${escaped}(?=$|[^A-Za-z0-9_])`, "i");
  return pattern.test(text);
}
