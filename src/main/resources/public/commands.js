import {
  MAX_ATTACHMENT_BYTES,
  MAX_POLL_OPTIONS,
  MAX_POLL_QUESTION,
  MAX_SLOW_MODE_SECONDS,
  MAX_SNIPPET_BYTES,
  MAX_TEXT,
  MAX_TOPIC,
  MIN_POLL_OPTIONS,
  appActions,
  attachmentFetchUrl,
  attachmentHeaders,
  canDeleteMessage,
  canManagePins,
  dom,
  formatByteSize,
  formatRemaining,
  formatRoomHash,
  isMessagePinned,
  isReadOnlyLocked,
  messageKind,
  normalizeRoom,
  parsePollInput,
  parseSlowModeInput,
  resolveMessageTarget,
  sameName,
  state,
  syncLocationHash
} from "./state.js";

import {
  decryptMessagePayload,
  deriveAndStoreE2eeKey,
  encryptE2eeText,
  enqueueE2eeTask,
  ensureRandomE2eeKey,
  importRawE2eeKey,
  isE2eeSupported,
  setRoomE2eeKey
} from "./e2ee.js";

import {
  confirmModal,
  openE2eeModal,
  openTopicModal,
  promptModal,
  showToast
} from "./modals.js";

import {
  addSystem,
  closeMessageToolbars,
  closeSearchBar,
  downloadBlobFile,
  exportRoomTranscript,
  openSearchBar,
  refreshSearchSummary,
  renderMessage,
  renderPins,
  setSearchQuery,
  syncRoomModeUi,
  updateEmptyRoomCard
} from "./render.js";

export async function fetchAttachmentResponse(attId) {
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

export async function downloadAttachment(att) {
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

export function startReply(data) {
  const kind = messageKind(data);
  let peer = null;
  if (kind === "pm") {
    const rawPeer = sameName(data.from, state.me) ? data.to : data.from;
    if (!rawPeer) {
      showToast("Could not determine the recipient for this whisper.", "error");
      return;
    }
    peer = state.onlineUsers.find((name) => sameName(name, rawPeer)) || rawPeer;
    appActions.setTarget(peer);
  }
  state.editingId = null;
  state.replyTo = { id: data.id, from: data.from, text: data.text || "", kind, peer };
  dom.composeContext.hidden = false;
  dom.composeLabel.textContent = kind === "pm"
    ? `Replying privately to @${peer}`
    : `Replying to ${data.from}`;
  if (dom.sendButton) {
    dom.sendButton.textContent = (state.whisperTo || kind === "pm") ? "Whisper" : "Send";
    dom.sendButton.disabled = Boolean(state.whisperTo && state.whisperRecipientOffline);
  }
  dom.textInput.focus();
}

export function resizeComposer() {
  if (!dom.textInput) return;
  dom.textInput.style.height = "auto";
  dom.textInput.style.height = `${Math.min(dom.textInput.scrollHeight, 144)}px`;
}

export function startEdit(data) {
  if (!data.id) {
    addSystem("This message cannot be edited.");
    return;
  }
  if (data._encryptedLocked) {
    showToast("Unlock the E2EE room key before editing this message.", "error");
    return;
  }
  state.replyTo = null;
  state.editingId = data.id;
  dom.textInput.value = data.text || "";
  resizeComposer();
  dom.composeContext.hidden = false;
  dom.composeLabel.textContent = "Editing your message. Change it, then press Save.";
  dom.sendButton.textContent = "Save";
  dom.sendButton.disabled = false;
  dom.textInput.focus();
  dom.textInput.select();
  document.getElementById("composer").scrollIntoView({ block: "end" });
}

export function clearComposeContext() {
  state.replyTo = null;
  state.editingId = null;
  dom.composeContext.hidden = true;
  dom.composeLabel.textContent = "";
  if (dom.sendButton) {
    dom.sendButton.textContent = state.whisperTo ? "Whisper" : "Send";
    dom.sendButton.disabled = Boolean(state.whisperTo && state.whisperRecipientOffline);
  }
}

export const SLASH_COMMANDS = [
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

export function closeSuggestions() {
  state.suggestions = [];
  state.suggestionIndex = 0;
  state.waitingForMentionMatch = false;
  if (dom.suggestionMenu) {
    dom.textInput.removeAttribute("aria-activedescendant");
    dom.suggestionMenu.hidden = true;
    dom.suggestionMenu.replaceChildren();
  }
}

export function mentionAtCaret() {
  const value = dom.textInput.value;
  const caret = dom.textInput.selectionStart;
  if (caret !== dom.textInput.selectionEnd || caret == null) return null;
  const match = value.slice(0, caret).match(/(?:^|[^A-Za-z0-9_])@([A-Za-z0-9_]{0,20})$/);
  if (!match) return null;
  const suffix = value.slice(caret).match(/^[A-Za-z0-9_]*/)[0];
  return { prefix: match[1].toLowerCase(), start: caret - match[1].length - 1, end: caret + suffix.length };
}

export function messageTargetSuggestions(cmd, rawPrefix) {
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
    for (let i = state.pinnedMessages.length - 1; i >= 0; i -= 1) {
      const data = state.pinnedMessages[i];
      pushCandidate(data, data.id ? state.idToShort.get(data.id) : null, false);
      if (candidates.length >= 8) break;
    }
    return candidates;
  }
  const trailingSpace = cmd !== "/delete" && cmd !== "/pin";
  for (let i = dom.messages.children.length - 1; i >= 0; i -= 1) {
    const el = dom.messages.children[i];
    if (!el.classList.contains("msg") || !el._msgData) continue;
    const data = el._msgData;
    if (data.deleted) continue;
    if (cmd === "/edit" && (!sameName(data.from, state.me) || data.poll)) continue;
    if (cmd === "/delete" && !canDeleteMessage(data)) continue;
    if (cmd === "/pin" && (messageKind(data) !== "chat" || isMessagePinned(data.id))) continue;
    if (cmd === "/vote" && !data.poll) continue;
    pushCandidate(data, el.dataset.shortId, trailingSpace);
    if (candidates.length >= 8) break;
  }
  return candidates;
}

export function updateSuggestions() {
  const value = dom.textInput.value;
  if (!state.editingId && value.startsWith("/") && !/\s/.test(value)) {
    state.suggestions = SLASH_COMMANDS.filter(cmd => cmd.roles.includes(state.myRole) && cmd.name.startsWith(value.toLowerCase()));
  } else if (!state.editingId && /^\/(?:reply|edit|delete|react|pin|unpin|vote)\s+[^\s]*$/i.test(value)) {
    const space = value.indexOf(" ");
    const cmd = value.slice(0, space).toLowerCase();
    const rawPrefix = value.slice(space + 1);
    state.suggestions = messageTargetSuggestions(cmd, rawPrefix);
  } else {
    const mention = mentionAtCaret();
    if (!mention) {
      closeSuggestions();
      return;
    }
    state.suggestions = state.onlineUsers
      .filter(name => name.toLowerCase().startsWith(mention.prefix))
      .map(name => ({ name: `@${name}` }));
    if (!state.suggestions.length) {
      closeSuggestions();
      state.waitingForMentionMatch = true;
      return;
    }
  }
  if (!state.suggestions.length) {
    closeSuggestions();
    return;
  }
  if (state.suggestionIndex >= state.suggestions.length) state.suggestionIndex = 0;
  state.waitingForMentionMatch = false;
  dom.suggestionMenu.replaceChildren();
  state.suggestions.forEach((option, index) => {
    const li = document.createElement("li");
    li.id = `composer-option-${index}`;
    li.setAttribute("role", "option");
    const active = index === state.suggestionIndex;
    li.classList.toggle("active", active);
    li.setAttribute("aria-selected", String(active));
    if (active) dom.textInput.setAttribute("aria-activedescendant", li.id);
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
    dom.suggestionMenu.append(li);
  });
  dom.suggestionMenu.hidden = false;
}

export function applySuggestion(option) {
  if (option.insertText !== undefined) {
    dom.textInput.value = option.insertText;
  } else if (option.name.startsWith("@")) {
    const mention = mentionAtCaret();
    if (mention && option.name.slice(1).toLowerCase().startsWith(mention.prefix)) {
      const suffix = dom.textInput.value.slice(mention.end);
      const insert = option.name + (suffix ? "" : " ");
      if (dom.textInput.value.length - (mention.end - mention.start) + insert.length <= MAX_TEXT) {
        dom.textInput.setRangeText(insert, mention.start, mention.end, "end");
      } else {
        showToast(`That mention would exceed the ${MAX_TEXT}-character message limit.`, "info");
      }
    }
  } else {
    dom.textInput.value = option.usage.includes(" ") ? `${option.name} ` : option.name;
  }
  resizeComposer();
  closeSuggestions();
  dom.textInput.focus();
}

export async function runSlashCommand(raw) {
  const parts = raw.trim().split(/\s+/);
  const cmd = parts[0].toLowerCase();
  const rest = raw.trim().slice(parts[0].length).trim();

  switch (cmd) {
    case "/help": {
      const available = SLASH_COMMANDS
        .filter((c) => c.roles.includes(state.myRole))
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
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(body, "pm", target) : body;
      if (cipherText === null) return false;
      const payload = { type: "pm", to: target, text: cipherText };
      if (state.replyTo) payload.replyTo = state.replyTo.id;
      appActions.send(payload);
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
        dom.textInput.value = "";
        resizeComposer();
        return "keep-context";
      }
      if (body.length > MAX_TEXT) {
        showToast(`Messages can be at most ${MAX_TEXT} characters.`, "error");
        return false;
      }
      if (messageKind(target.data) === "pm") {
        const recipient = sameName(target.data.from, state.me) ? target.data.to : target.data.from;
        if (!recipient) {
          showToast("Could not determine the recipient for this whisper.", "error");
          return false;
        }
        const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(body, "pm", recipient) : body;
        if (cipherText === null) return false;
        appActions.send({ type: "pm", to: recipient, text: cipherText, replyTo: target.id });
      } else {
        const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(body, "chat", "") : body;
        if (cipherText === null) return false;
        appActions.send({ type: "chat", text: cipherText, replyTo: target.id });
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
      if (!sameName(target.data.from, state.me)) {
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
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(body, editKind, editTo) : body;
      if (cipherText === null) return false;
      appActions.send({ type: "edit", id: target.id, text: cipherText });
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
      appActions.send({ type: "delete", id: target.id });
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
      appActions.send({ type: "react", id: target.id, emoji });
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
      appActions.send({ type: "poll", question: poll.question, options: poll.options });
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
      appActions.send({ type: "vote", id: target.id, option: optionNum - 1 });
      return true;
    }
    case "/attach":
      if (dom.attachInput) dom.attachInput.click();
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
      const privacy = state.roomPrivate ? (state.roomHasPassword ? "private · password" : "private · invite-only") : "public";
      const expiry = state.roomExpiresAt
        ? (state.roomExpiresAt <= Date.now() ? "ending" : `ends in ${formatRemaining(state.roomExpiresAt - Date.now())}`)
        : "ends when the last person leaves";
      const joinedList = state.joinedRooms.size > 1
        ? ` · Joined (${state.joinedRooms.size}): ${[...state.joinedRooms.keys()].map((r) => `#${r}`).join(", ")}`
        : "";
      addSystem(`Current room: #${state.currentRoom} (${privacy} · ${expiry})${joinedList}`);
      return true;
    }
    case "/rooms": {
      let open = state.latestRooms.filter((r) => r.open);
      if (!open.length) {
        await appActions.refreshActiveRooms();
        open = state.latestRooms.filter((r) => r.open);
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
      appActions.switchRoom(target, access);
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
      appActions.send({ type: cmd.slice(1), to: parts[1] });
      return true;
    }
    case "/bans": {
      if (state.myRole !== "owner" && state.myRole !== "moderator") {
        showToast("Only the room owner or moderators can view banned users.", "error");
        return false;
      }
      state.pendingBansSystemLog = true;
      appActions.send({ type: "bans" });
      return true;
    }
    case "/slow": {
      if (!rest) {
        addSystem(`Slow mode in #${state.currentRoom}: ${state.roomSlowModeSeconds > 0 ? `${state.roomSlowModeSeconds}s` : "off"}.`);
        return true;
      }
      if (state.myRole !== "owner" && state.myRole !== "moderator") {
        showToast("Only the room owner or a moderator can change slow mode.", "error");
        return false;
      }
      const seconds = parseSlowModeInput(parts[1]);
      if (seconds === null) {
        showToast(`Usage: /slow <seconds|off> (0–${MAX_SLOW_MODE_SECONDS}s)`, "error");
        return false;
      }
      appActions.send({ type: "slow", seconds });
      return true;
    }
    case "/lock":
    case "/unlock": {
      if (state.myRole !== "owner" && state.myRole !== "moderator") {
        showToast("Only the room owner or a moderator can lock or unlock this room.", "error");
        return false;
      }
      appActions.send({ type: cmd.slice(1) });
      return true;
    }
    case "/private": {
      if (rest && (rest.length < 8 || rest.length > 128)) {
        showToast("Room passwords must be 8–128 characters.", "error");
        return false;
      }
      appActions.send({ type: "privacy", private: true, password: rest });
      return true;
    }
    case "/public":
      appActions.send({ type: "privacy", private: false });
      return true;
    case "/e2ee": {
      const arg = rest.trim();
      if (!arg) {
        openE2eeModal();
        return true;
      }
      const lower = arg.toLowerCase();
      if (lower === "status") {
        const hasKey = Boolean(state.roomE2eeKeys.get(state.currentRoom)?.cryptoKey || state.roomE2eeKeys.get(state.currentRoom)?.keyBytes);
        addSystem(`E2EE in #${state.currentRoom}: ${state.roomE2ee ? "enabled" : "off"} (${hasKey ? "key loaded" : "no key loaded"}).`);
        return true;
      }
      if (lower === "on") {
        if (state.myRole !== "owner") {
          showToast("Only the room owner can enable or disable E2EE.", "error");
          return false;
        }
        if (!state.roomPrivate) {
          showToast("Make this room private first (/private), then enable E2EE.", "error");
          return false;
        }
        await enableOwnerE2ee();
        return true;
      }
      if (lower === "off") {
        if (state.myRole !== "owner") {
          showToast("Only the room owner can enable or disable E2EE.", "error");
          return false;
        }
        appActions.send({ type: "privacy", private: state.roomPrivate, e2ee: false });
        return true;
      }
      if (lower === "key") {
        const entry = state.roomE2eeKeys.get(state.currentRoom);
        if (!entry?.keyB64) {
          addSystem(`No E2EE key loaded for #${state.currentRoom}. Set one with /e2ee key <base64url> or /e2ee pass <passphrase>.`);
        } else {
          addSystem(`E2EE fragment for #${state.currentRoom}: #${formatRoomHash(state.currentRoom, entry.keyB64)}`);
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
          await setRoomE2eeKey(state.currentRoom, keyStr, "manual");
          if (state.roomE2ee) syncLocationHash(state.currentRoom);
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
        await deriveAndStoreE2eeKey(state.currentRoom, pass, "password");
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
        if (state.myRole === "owner" || state.myRole === "moderator") {
          openTopicModal();
        } else {
          addSystem(state.roomTopic
            ? `Topic for #${state.currentRoom}: ${state.roomTopic}`
            : `No topic set for #${state.currentRoom}.`);
        }
        return true;
      }
      if (rest.toLowerCase() === "clear") {
        appActions.send({ type: "topic", text: "" });
        return true;
      }
      const normalized = rest.replace(/[\r\n]+/g, " ").trim();
      if (normalized.length > MAX_TOPIC) {
        showToast(`Room topics can be at most ${MAX_TOPIC} characters.`, "error");
        return false;
      }
      appActions.send({ type: "topic", text: normalized });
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
      appActions.send({ type: "pin", id: target.id });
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
      appActions.send({ type: "unpin", id: target.id });
      return true;
    }
    case "/pins": {
      if (!state.pinnedMessages.length) {
        addSystem(`No pinned messages in #${state.currentRoom}.`);
        return true;
      }
      state.pinsExpanded = !state.pinsExpanded;
      renderPins();
      return true;
    }
    case "/invite":
      appActions.send({ type: "create-invite" });
      return true;
    case "/invites":
      appActions.send({ type: "list-invites" });
      return true;
    case "/revokeinvite":
      if (!parts[1]) {
        showToast("Usage: /revokeinvite <token>", "error");
        return false;
      }
      appActions.send({ type: "revoke-invite", invite: parts[1] });
      return true;
    case "/endroom":
      if (state.myRole !== "owner") {
        showToast("Only the room owner can end this room.", "error");
        return false;
      }
      if (await confirmModal({
        title: `End #${state.currentRoom} now?`,
        message: "All messages, invite links, and active sessions in this room will be permanently wiped for everyone.",
        confirmLabel: "End room",
        danger: true
      })) {
        appActions.send({ type: "end-room" });
      }
      return true;
    case "/users":
      appActions.send({ type: "users" });
      addSystem(`Online in #${state.currentRoom}: ${state.onlineUsers.join(", ") || "(none)"}`);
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
      return appActions.leaveRoom(parts[1] || state.currentRoom);
    case "/quit":
      appActions.exitRoom();
      return true;
    default:
      showToast(`Unknown command ${cmd}. Type /help for available commands.`, "error");
      return false;
  }
}

export function clearPendingAttachment() {
  state.pendingAttachment = null;
  if (dom.attachInput) {
    dom.attachInput.value = "";
  }
  syncPendingAttachmentUi();
}

export function syncPendingAttachmentUi() {
  if (!dom.attachmentBanner || !dom.attachmentChipLabel) return;
  if (!state.pendingAttachment) {
    dom.attachmentBanner.hidden = true;
    dom.attachmentChipLabel.textContent = "";
    return;
  }
  dom.attachmentBanner.hidden = false;
  const label = state.pendingAttachment.kind === "snippet" ? "Snippet" : (state.pendingAttachment.kind === "image" ? "Image" : "File");
  dom.attachmentChipLabel.textContent = `${label}: ${state.pendingAttachment.name} (${formatByteSize(state.pendingAttachment.sizeBytes)})`;
}

export function stagePendingFile(file) {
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
  state.pendingAttachment = {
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

export function stagePendingSnippet(rawText, name = "pasted-snippet.txt") {
  const clean = String(rawText || "");
  if (!clean) return false;
  const blob = new Blob([clean], { type: "text/plain" });
  const byteSize = typeof blob.size === "number" ? blob.size : clean.length;
  if (byteSize > MAX_SNIPPET_BYTES) {
    showToast(`Snippets can be at most ${MAX_SNIPPET_BYTES / 1024} KB.`, "error");
    return false;
  }
  state.pendingAttachment = {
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

export async function prepareOutgoingPayloadText(plaintext, kind, to = "") {
  if (!state.roomE2ee) return plaintext;
  if (!isE2eeSupported()) {
    showToast("End-to-end encryption requires HTTPS or localhost (WebCrypto unavailable).", "error");
    return null;
  }
  const existing = state.roomE2eeKeys.get(state.currentRoom);
  if (!existing) {
    showToast("Set or unlock the E2EE room key before sending messages.", "error");
    openE2eeModal();
    return null;
  }
  try {
    if (!existing.cryptoKey && existing.keyBytes) {
      state.roomE2eeKeys.set(state.currentRoom, await importRawE2eeKey(existing.keyBytes, existing.source));
    }
    return await encryptE2eeText(state.currentRoom, kind, state.me, to, plaintext);
  } catch {
    showToast("Could not encrypt message.", "error");
    return null;
  }
}

export async function reDecryptActiveRoom() {
  const gen = state.activeSessionGen;
  const targetRoom = state.currentRoom;
  let unlockedCount = 0;
  await enqueueE2eeTask(async () => {
    if (gen !== state.activeSessionGen || state.currentRoom !== targetRoom) return;
    const rawPins = state.rawPinsByRoom.get(targetRoom);
    if (Array.isArray(rawPins)) {
      const decPins = [];
      for (const pin of rawPins) {
        decPins.push(await decryptMessagePayload(pin, targetRoom));
      }
      if (gen === state.activeSessionGen && state.currentRoom === targetRoom) {
        state.pinnedMessages = decPins;
        renderPins();
      }
    }
    const items = [...dom.messages.children].filter((el) => el.classList?.contains("msg") && el._msgData?._rawServerMsg);
    for (const item of items) {
      const raw = item._msgData._rawServerMsg;
      const dec = await decryptMessagePayload(raw, targetRoom);
      if (gen !== state.activeSessionGen || state.currentRoom !== targetRoom) return;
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

export async function enableOwnerE2ee() {
  if (!isE2eeSupported()) {
    showToast("End-to-end encryption requires HTTPS or localhost (WebCrypto unavailable).", "error");
    return;
  }
  const entry = await ensureRandomE2eeKey(state.currentRoom, "generated");
  if (!entry) return;
  syncLocationHash(state.currentRoom);
  appActions.send({ type: "privacy", private: true, e2ee: true });
  showToast("End-to-end encryption enabled for new messages.", "success");
}

export async function uploadAttachmentPayload({ kind, name, mime, language, body, sizeBytes, caption }) {
  if (!appActions.isConnectionOpen() || !state.joined) return false;
  const target = state.replyTo && state.replyTo.kind === "pm" ? (state.replyTo.peer || state.whisperTo) : state.whisperTo;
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

export function bindComposerListeners() {
  if (dom.attachBtn && dom.attachInput) {
    dom.attachBtn.addEventListener("click", () => {
      if (isReadOnlyLocked()) return;
      dom.attachInput.click();
    });
    dom.attachInput.addEventListener("change", () => {
      const file = dom.attachInput.files?.[0];
      if (file) stagePendingFile(file);
    });
  }

  if (dom.attachmentClear) {
    dom.attachmentClear.addEventListener("click", () => {
      clearPendingAttachment();
      dom.textInput.focus();
    });
  }

  dom.textInput.addEventListener("paste", (event) => {
    if (state.editingId || isReadOnlyLocked()) return;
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

  dom.composer.addEventListener("dragover", (event) => {
    if (state.editingId || isReadOnlyLocked()) return;
    event.preventDefault();
    dom.composer.classList.add("drag-active");
  });
  dom.composer.addEventListener("dragleave", () => dom.composer.classList.remove("drag-active"));
  dom.composer.addEventListener("drop", (event) => {
    dom.composer.classList.remove("drag-active");
    if (state.editingId || isReadOnlyLocked()) return;
    event.preventDefault();
    const file = event.dataTransfer?.files?.[0];
    if (file) stagePendingFile(file);
  });

  dom.composer.addEventListener("submit", async (event) => {
    event.preventDefault();
    const raw = dom.textInput.value;
    const text = raw.trim();
    const hasAttachment = Boolean(state.pendingAttachment);
    if (!appActions.isConnectionOpen()) return;
    if (state.editingId && !text) {
      dom.composeLabel.textContent = "Type the new text, then press Save. Delete removes the message.";
      return;
    }
    if (!text && !hasAttachment) return;
    if (isReadOnlyLocked() && !(text.startsWith("/") && /^\/(leave|room|rooms|export|pins|topic|help|users|slow)\b/i.test(text))) {
      showToast("This room is locked. Only the owner and moderators can send messages.", "error");
      return;
    }
    if (!state.editingId && !hasAttachment && text.startsWith("/")) {
      closeSuggestions();
      const ok = await runSlashCommand(text);
      if (ok) {
        if (ok !== "keep-context") {
          dom.textInput.value = "";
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
    if (!state.editingId && state.whisperTo && state.whisperRecipientOffline) {
      showToast(`${state.whisperTo} is no longer in #${state.currentRoom}. Choose a new audience to send.`, "info");
      return;
    }
    if (!state.editingId && hasAttachment) {
      const ok = await uploadAttachmentPayload({ ...state.pendingAttachment, caption: text });
      if (!ok) return;
      clearPendingAttachment();
      dom.textInput.value = "";
      resizeComposer();
      clearComposeContext();
      closeSuggestions();
      return;
    }
    if (state.editingId) {
      const existingItem = dom.messages.querySelector(`[data-id="${CSS.escape(state.editingId)}"]`);
      const editKind = existingItem?._msgData ? messageKind(existingItem._msgData) : "chat";
      const editTo = editKind === "pm" ? (existingItem?._msgData?.to || "") : "";
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(text, editKind, editTo) : text;
      if (cipherText === null) return;
      appActions.send({ type: "edit", id: state.editingId, text: cipherText });
    } else if (state.replyTo && state.replyTo.kind === "pm") {
      const target = state.replyTo.peer || state.whisperTo;
      if (!target) {
        showToast("Replies to private messages must stay in that conversation.", "error");
        return;
      }
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(text, "pm", target) : text;
      if (cipherText === null) return;
      appActions.send({ type: "pm", to: target, text: cipherText, replyTo: state.replyTo.id });
    } else if (state.whisperTo) {
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(text, "pm", state.whisperTo) : text;
      if (cipherText === null) return;
      const payload = { type: "pm", to: state.whisperTo, text: cipherText };
      if (state.replyTo) payload.replyTo = state.replyTo.id;
      appActions.send(payload);
    } else {
      const cipherText = state.roomE2ee ? await prepareOutgoingPayloadText(text, "chat", "") : text;
      if (cipherText === null) return;
      const payload = { type: "chat", text: cipherText };
      if (state.replyTo) payload.replyTo = state.replyTo.id;
      appActions.send(payload);
    }
    dom.textInput.value = "";
    resizeComposer();
    clearComposeContext();
    closeSuggestions();
  });

  dom.textInput.addEventListener("keydown", (event) => {
    if (event.isComposing) return;
    if (event.key === "Escape" && (state.waitingForMentionMatch || !dom.suggestionMenu.hidden)) {
      event.preventDefault();
      closeSuggestions();
      return;
    }
    if (!dom.suggestionMenu.hidden && state.suggestions.length) {
      if (event.key === "ArrowDown" || event.key === "ArrowUp") {
        event.preventDefault();
        const step = event.key === "ArrowDown" ? 1 : -1;
        state.suggestionIndex = (state.suggestionIndex + step + state.suggestions.length) % state.suggestions.length;
        updateSuggestions();
        dom.suggestionMenu.children[state.suggestionIndex]?.scrollIntoView({ block: "nearest" });
        return;
      }
      const selected = state.suggestions[state.suggestionIndex];
      const acceptMention = event.key === "Enter" && selected.name.startsWith("@");
      if (!event.shiftKey && (event.key === "Tab" || acceptMention)) {
        event.preventDefault();
        applySuggestion(selected);
        return;
      }
    }
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      dom.composer.requestSubmit();
    }
  });

  dom.textInput.addEventListener("click", updateSuggestions);
  dom.textInput.addEventListener("blur", closeSuggestions);
  dom.textInput.addEventListener("keyup", (event) => {
    if (["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) updateSuggestions();
  });

  dom.textInput.addEventListener("input", () => {
    state.suggestionIndex = 0;
    resizeComposer();
    updateSuggestions();
    if (state.editingId || !appActions.isConnectionOpen()) return;
    if (state.whisperTo && state.whisperRecipientOffline) return;
    if (dom.textInput.value.trimStart().startsWith("/")) return;
    const now = Date.now();
    if (now - state.lastTypingSent < 1500) return;
    state.lastTypingSent = now;
    const payload = { type: "typing" };
    if (state.whisperTo) payload.to = state.whisperTo;
    appActions.send(payload);
  });

  dom.composeCancel.addEventListener("click", () => {
    dom.textInput.value = "";
    resizeComposer();
    clearComposeContext();
    closeSuggestions();
  });

  if (dom.whisperClear) {
    dom.whisperClear.addEventListener("click", () => {
      appActions.setTarget(null);
    });
  }

  document.addEventListener("keydown", (event) => {
    if (state.joined && (!dom.modalBackdrop || dom.modalBackdrop.hidden) && !state.activeModalCleanup
        && (event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey
        && String(event.key || "").toLowerCase() === "k") {
      event.preventDefault();
      openSearchBar();
      return;
    }
    if (event.key === "Escape") {
      const insideSearch = Boolean(
        state.searchOpen
        && (document.activeElement === dom.searchInput || event.target?.closest?.("#message-search-bar"))
      );
      if (insideSearch) {
        event.preventDefault();
        if (dom.searchInput && dom.searchInput.value.trim()) {
          dom.searchInput.value = "";
          setSearchQuery("");
        } else {
          closeSearchBar({ clear: true, restoreFocus: true });
        }
        return;
      }
      closeMessageToolbars();
    }
  });
}
