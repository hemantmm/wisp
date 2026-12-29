import {
  AVATAR_PALETTE,
  EXTRA_REACTIONS,
  GROUP_WINDOW_MS,
  REACTIONS,
  USERNAME_PATTERN,
  appActions,
  canDeleteMessage,
  canManagePins,
  dom,
  formatByteSize,
  formatRemaining,
  formatTime,
  isMessagePinned,
  isNearBottom,
  isReadOnlyLocked,
  mentionsMe,
  messageKind,
  parseTimeMs,
  roleFor,
  sameName,
  shortIdForMessage,
  state,
  updateDocumentTitle,
  wsUrl
} from "./state.js";

import {
  confirmModal,
  copyInviteLink,
  notifyIncomingAlert,
  promptModal,
  showToast
} from "./modals.js";

export function scrollToBottom(smooth = false) {
  state.unreadBelowCount = 0;
  if (dom.newMessagesBtn) dom.newMessagesBtn.hidden = true;
  dom.messages.scrollTo({
    top: dom.messages.scrollHeight,
    behavior: smooth ? "smooth" : "auto"
  });
  if (!state.seenObserver) {
    scanVisibleSeen();
  }
}

export function showNewMessagesPill() {
  if (!dom.newMessagesBtn) return;
  dom.newMessagesBtn.hidden = false;
  dom.newMessagesBtn.textContent = state.unreadBelowCount === 1
    ? "↓ 1 new message"
    : `↓ ${state.unreadBelowCount} new messages`;
}

export function showJoinError(text) {
  dom.joinError.hidden = false;
  dom.joinError.textContent = text;
}

export function openPeople() {
  dom.chatScreen.classList.add("people-open");
  dom.scrim.hidden = false;
}

export function closePeople() {
  dom.chatScreen.classList.remove("people-open");
  dom.scrim.hidden = true;
}

export function initial(name) {
  const letter = [...String(name || "?")][0] || "?";
  return letter.toUpperCase();
}

export function avatarStyle(name) {
  const key = String(name || "").toLowerCase();
  let hash = 2166136261;
  for (let i = 0; i < key.length; i++) {
    hash ^= key.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return AVATAR_PALETTE[(hash >>> 0) % AVATAR_PALETTE.length];
}

export function addPerson(target, avatarText, label, className) {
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
  dom.userList.append(item);
  return item;
}

export function renderUsers(users, roles = {}, muted = []) {
  const safeUsers = (users || []).filter((name) => USERNAME_PATTERN.test(name));
  state.onlineUsers = safeUsers;
  if (document.activeElement === dom.textInput && (!dom.suggestionMenu.hidden || state.waitingForMentionMatch)) {
    appActions.updateSuggestions();
  }
  state.userRoles = roles && typeof roles === "object" ? roles : {};
  state.mutedUsers = new Set((muted || []).map((name) => String(name).toLowerCase()));
  state.myRole = roleFor(state.me);
  for (const item of dom.messages.querySelectorAll("li.msg.toolbar-open, li.msg:hover, li.msg:focus-within")) {
    syncModerationAction(item);
  }
  if (state.whisperTo && !safeUsers.some((name) => sameName(name, state.whisperTo))) {
    const hasDraft = Boolean(dom.textInput && dom.textInput.value.trim()) || Boolean(state.replyTo && state.replyTo.kind === "pm");
    if (hasDraft) {
      const wasOnline = !state.whisperRecipientOffline;
      state.whisperRecipientOffline = true;
      syncComposerTarget();
      if (wasOnline) {
        showToast(`${state.whisperTo} left #${state.currentRoom}. Your draft is still private — choose a new audience to send.`, "info");
      }
    } else {
      const leftUser = state.whisperTo;
      appActions.setTarget(null);
      showToast(`${leftUser} is no longer in #${state.currentRoom}. Switched to room chat.`, "info");
    }
  } else if (state.whisperTo && state.whisperRecipientOffline) {
    state.whisperRecipientOffline = false;
    syncComposerTarget();
  }
  dom.onlineCount.textContent = String(safeUsers.length);
  dom.userList.replaceChildren();

  const everyone = addPerson("", "All", `Everyone (#${state.currentRoom})`, state.whisperTo ? "" : "active");
  everyone.addEventListener("click", () => appActions.setTarget(null));

  for (const name of safeUsers) {
    const classes = [];
    if (sameName(name, state.me)) classes.push("you");
    if (sameName(state.whisperTo, name)) classes.push("active");
    const userRole = roleFor(name);
    const isMuted = state.mutedUsers.has(name.toLowerCase());
    const caption = sameName(name, state.me) ? `${name} (you)` : name;
    const item = addPerson(name, initial(name), caption, classes.join(" "));
    if (userRole !== "member" || isMuted) {
      const badge = document.createElement("small");
      badge.className = "user-role";
      badge.textContent = [userRole === "owner" ? "Owner" : userRole === "moderator" ? "Mod" : "", isMuted ? "Muted" : ""]
        .filter(Boolean).join(" · ");
      item.append(badge);
    }
    if (!sameName(name, state.me)) {
      item.addEventListener("click", () => appActions.setTarget(name));
    }
    addModerationControls(item, name, userRole, isMuted);
  }
}

export function syncTopicControls() {
  const canEdit = Boolean(state.joined && (state.myRole === "owner" || state.myRole === "moderator"));
  if (dom.roomTopicBtn) {
    dom.roomTopicBtn.hidden = !canEdit;
    dom.roomTopicBtn.textContent = state.roomTopic ? "Edit topic" : "Set topic";
  }
  if (dom.editTopicBtn) {
    dom.editTopicBtn.hidden = !canEdit;
  }
}

export function renderRoomTopic() {
  const clean = String(state.roomTopic || "").trim();
  if (dom.roomTopicBar && dom.roomTopicText) {
    dom.roomTopicBar.hidden = !state.joined || !clean;
    dom.roomTopicText.replaceChildren();
    if (clean) {
      appendTextWithLinks(dom.roomTopicText, clean);
    }
  }
  syncTopicControls();
}

export function syncMessagePinState(item) {
  if (!item || !item._msgData) return;
  const data = item._msgData;
  const pinned = !data.deleted && isMessagePinned(data.id);
  item.classList.toggle("pinned", pinned);
  syncModerationAction(item);
}

export function renderPins() {
  const count = state.pinnedMessages.length;
  if (dom.roomPinsBar) {
    dom.roomPinsBar.hidden = !state.joined || count === 0;
  }
  if (!count) {
    state.pinsExpanded = false;
  }
  if (dom.pinsToggleBtn) {
    dom.pinsToggleBtn.textContent = `📌 Pinned (${count})`;
    dom.pinsToggleBtn.setAttribute("aria-expanded", String(Boolean(count && state.pinsExpanded)));
  }
  if (dom.roomPinsPreview) {
    if (count > 0) {
      const latest = state.pinnedMessages[count - 1];
      const snippet = String(latest.text || "").replace(/\s+/g, " ").trim();
      dom.roomPinsPreview.textContent = `${latest.from || "unknown"}: ${snippet}`;
    } else {
      dom.roomPinsPreview.textContent = "";
    }
  }
  if (dom.roomPinsList) {
    dom.roomPinsList.hidden = !count || !state.pinsExpanded;
    dom.roomPinsList.replaceChildren();
    if (count > 0 && state.pinsExpanded) {
      const canUnpin = canManagePins();
      for (const pin of state.pinnedMessages) {
        const li = document.createElement("li");
        li.className = "pin-item";
        li.dataset.id = pin.id || "";
        const copy = document.createElement("div");
        copy.className = "pin-item-copy";
        const meta = document.createElement("span");
        meta.className = "pin-item-meta";
        const shortId = pin.id ? state.idToShort.get(pin.id) : null;
        const idLabel = shortId != null ? `#${shortId} · ` : "";
        meta.textContent = `${idLabel}${pin.from || "unknown"} · ${formatTime(pin.time)}`;
        const textEl = document.createElement("span");
        textEl.className = "pin-item-text";
        appendTextWithLinks(textEl, pin.text || "");
        copy.append(meta, textEl);
        li.append(copy);

        const actions = document.createElement("div");
        actions.className = "pin-item-actions";
        if (pin.id && dom.messages.querySelector(`[data-id="${CSS.escape(pin.id)}"]`)) {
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
          unpinBtn.addEventListener("click", () => appActions.send({ type: "unpin", id: pin.id }));
          actions.append(unpinBtn);
        }
        if (actions.children.length) {
          li.append(actions);
        }
        dom.roomPinsList.append(li);
      }
    }
  }
  for (const item of dom.messages.children) {
    if (item.classList?.contains("msg")) {
      syncMessagePinState(item);
    }
  }
}

export function updateRoomAccessControls() {
  dom.roomAccess.hidden = state.myRole !== "owner";
  dom.privacyToggle.textContent = state.roomPrivate ? "Make public" : "Make private";
  dom.changePasswordButton.hidden = !state.roomPrivate;
  if (dom.e2eeToggleButton) {
    dom.e2eeToggleButton.hidden = !state.roomPrivate;
    dom.e2eeToggleButton.textContent = state.roomE2ee ? "Disable E2EE" : "Enable E2EE";
  }
  if (dom.roomE2eeBtn) {
    dom.roomE2eeBtn.hidden = !state.joined || !state.roomE2ee;
  }
  dom.createInviteButton.hidden = !state.roomPrivate;
  dom.refreshInvitesButton.hidden = !state.roomPrivate;
  if (dom.endRoomButton) dom.endRoomButton.hidden = state.myRole !== "owner";
  dom.copyLinkBtn.hidden = state.roomPrivate && !state.roomHasPassword;
  if (!state.roomPrivate) dom.inviteList.replaceChildren();
  syncTopicControls();
  renderPins();
  syncRoomModeUi();
}

export function renderBannedUsers() {
  const canView = Boolean(state.joined && (state.myRole === "owner" || state.myRole === "moderator"));
  if (!dom.bannedUsersWrap || !dom.bannedListEl || !dom.bannedCountEl) return;
  dom.bannedListEl.replaceChildren();
  if (!canView || !state.bannedUsersList.length) {
    dom.bannedUsersWrap.hidden = true;
    dom.bannedCountEl.textContent = "0";
    return;
  }
  dom.bannedCountEl.textContent = String(state.bannedUsersList.length);
  dom.bannedUsersWrap.hidden = false;
  for (const name of state.bannedUsersList) {
    const li = document.createElement("li");
    const label = document.createElement("span");
    label.textContent = name;
    const btn = document.createElement("button");
    btn.type = "button";
    btn.textContent = "Unban";
    btn.addEventListener("click", () => appActions.send({ type: "unban", to: name }));
    li.append(label, btn);
    dom.bannedListEl.append(li);
  }
}

export function syncRoomModeUi() {
  const canModerate = Boolean(state.joined && (state.myRole === "owner" || state.myRole === "moderator"));
  if (dom.roomModerationSection) {
    dom.roomModerationSection.hidden = !canModerate;
  }
  if (dom.roomLockBtn) {
    dom.roomLockBtn.textContent = state.roomLocked ? "Unlock room" : "Lock room";
    dom.roomLockBtn.setAttribute("aria-pressed", String(state.roomLocked));
  }
  if (dom.roomSlowBtn) {
    dom.roomSlowBtn.textContent = state.roomSlowModeSeconds > 0
      ? `Slow mode: ${state.roomSlowModeSeconds}s`
      : "Slow mode: Off";
    dom.roomSlowBtn.setAttribute("aria-pressed", String(state.roomSlowModeSeconds > 0));
  }
  if (dom.roomE2eeBadge) {
    const hasKey = Boolean(state.roomE2eeKeys.get(state.currentRoom)?.cryptoKey || state.roomE2eeKeys.get(state.currentRoom)?.keyBytes);
    dom.roomE2eeBadge.hidden = !state.joined || !state.roomE2ee;
    dom.roomE2eeBadge.classList.toggle("locked", Boolean(state.joined && state.roomE2ee && !hasKey));
    dom.roomE2eeBadge.textContent = hasKey ? "🔒 E2EE" : "🔒 E2EE · Unlock";
    dom.roomE2eeBadge.title = hasKey
      ? "End-to-end encrypted room (click to view or manage key)"
      : "End-to-end encrypted room — click to enter room key or passphrase";
  }
  if (dom.roomLockBadge) {
    dom.roomLockBadge.hidden = !state.joined || !state.roomLocked;
  }
  if (dom.roomSlowBadge) {
    dom.roomSlowBadge.hidden = !state.joined || state.roomSlowModeSeconds <= 0;
    if (state.roomSlowModeSeconds > 0) {
      dom.roomSlowBadge.textContent = `${state.roomSlowModeSeconds}s slow`;
    }
  }
  if (dom.roomModeBadges) {
    dom.roomModeBadges.hidden = !state.joined || (!state.roomE2ee && !state.roomLocked && state.roomSlowModeSeconds <= 0);
  }
  if (!canModerate) {
    state.bannedUsersList = [];
  }
  renderBannedUsers();
  syncComposerTarget();
}

export function renderInvites(tokens) {
  dom.inviteList.replaceChildren();
  for (const token of tokens) {
    const item = document.createElement("li");
    const copy = document.createElement("button");
    copy.type = "button";
    copy.textContent = "Copy invite link";
    copy.addEventListener("click", () => copyInviteLink(token));
    const revoke = document.createElement("button");
    revoke.type = "button";
    revoke.textContent = "Revoke";
    revoke.addEventListener("click", () => appActions.send({ type: "revoke-invite", invite: token }));
    item.append(copy, revoke);
    dom.inviteList.append(item);
  }
}

export function addModerationControls(item, name, userRole, isMuted) {
  if (state.myRole !== "owner" && state.myRole !== "moderator") return;
  if (sameName(name, state.me)) return;
  if (state.myRole === "moderator" && userRole !== "member") return;

  const controls = document.createElement("span");
  controls.className = "user-moderation";
  const addControl = (label, type, confirmOptions) => {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = label;
    button.addEventListener("click", async (event) => {
      event.stopPropagation();
      if (confirmOptions && !(await confirmModal(confirmOptions))) return;
      appActions.send({ type, to: name });
    });
    controls.append(button);
  };
  addControl("Kick", "kick", {
    title: `Remove ${name}?`,
    message: `Remove ${name} from #${state.currentRoom}? They can rejoin.`,
    confirmLabel: "Kick",
    danger: true
  });
  addControl("Ban", "ban", {
    title: `Ban ${name}?`,
    message: `Ban ${name} from #${state.currentRoom}? They will be removed and blocked from rejoining until unbanned.`,
    confirmLabel: "Ban",
    danger: true
  });
  addControl(isMuted ? "Unmute" : "Mute", isMuted ? "unmute" : "mute");
  if (state.myRole === "owner") {
    addControl(userRole === "moderator" ? "Demote" : "Promote", userRole === "moderator" ? "demote" : "promote");
    addControl("Make owner", "transfer", {
      title: `Transfer ownership to ${name}?`,
      message: `${name} will become the owner of #${state.currentRoom} and you will become a member.`,
      confirmLabel: "Transfer ownership",
      danger: true
    });
  }
  item.append(controls);
}

export function syncComposerTarget() {
  const offline = Boolean(state.whisperTo && state.whisperRecipientOffline);
  const locked = isReadOnlyLocked();
  if (dom.composer) {
    dom.composer.classList.toggle("whispering", Boolean(state.whisperTo));
    dom.composer.classList.toggle("whisper-offline", offline);
    dom.composer.classList.toggle("room-locked", locked);
  }
  if (dom.whisperBanner && dom.whisperChipLabel) {
    dom.whisperBanner.hidden = !state.whisperTo;
    if (!state.whisperTo) {
      dom.whisperChipLabel.textContent = "";
    } else if (offline) {
      dom.whisperChipLabel.textContent = `@${state.whisperTo} left — whisper paused`;
    } else {
      dom.whisperChipLabel.textContent = `Whispering to @${state.whisperTo}`;
    }
  }
  if (state.whisperTo) {
    dom.roomTitle.textContent = state.whisperTo;
    dom.roomHint.textContent = locked
      ? "This room is locked. Only the owner and moderators can send messages."
      : (offline
        ? `${state.whisperTo} is no longer in #${state.currentRoom} · sending paused.`
        : `Private · only ${state.whisperTo} will see this.`);
    dom.textInput.placeholder = locked
      ? "Room is locked · read-only"
      : (offline ? `${state.whisperTo} left — choose a new audience` : `Whisper to @${state.whisperTo}`);
  } else {
    dom.roomTitle.textContent = `#${state.currentRoom}`;
    dom.roomHint.textContent = locked
      ? "This room is locked. Only the owner and moderators can send messages."
      : (state.roomSlowModeSeconds > 0
        ? `Slow mode active (${state.roomSlowModeSeconds}s between messages in #${state.currentRoom}).`
        : `Messages go to everyone in #${state.currentRoom}.`);
    dom.textInput.placeholder = locked
      ? "Room is locked · only owner and moderators can send messages"
      : `Message #${state.currentRoom}`;
  }
  dom.textInput.disabled = locked;
  if (dom.attachBtn) {
    dom.attachBtn.disabled = locked || offline;
  }
  if (dom.sendButton && !state.editingId) {
    dom.sendButton.textContent = state.whisperTo ? "Whisper" : "Send";
    dom.sendButton.disabled = offline || locked;
  }
}

export function addSystem(text) {
  if (text === state.lastSystem) return;
  state.lastSystem = text;
  const shouldScroll = isNearBottom();
  const item = document.createElement("li");
  item.className = "system";
  item.textContent = text;
  item.hidden = isFilteringMessages();
  dom.messages.append(item);
  trimRenderedMessages(!shouldScroll);
  if (shouldScroll && !item.hidden) scrollToBottom();
}

export function jumpToMessage(id) {
  let target = dom.messages.querySelector(`[data-id="${CSS.escape(id)}"]`);
  if (!target) {
    showToast("The original message is no longer in the displayed history.", "info");
    return;
  }
  if (target.hidden && isFilteringMessages()) {
    resetMessageFilters();
    target = dom.messages.querySelector(`[data-id="${CSS.escape(id)}"]`) || target;
  }
  clearTimeout(state.highlightTimer);
  dom.messages.querySelector(".reply-highlight")?.classList.remove("reply-highlight");
  target.classList.add("reply-highlight");
  target.tabIndex = -1;
  target.focus({ preventScroll: true });
  target.scrollIntoView({ block: "center" });
  state.highlightTimer = setTimeout(() => target.classList.remove("reply-highlight"), 1800);
}

export function closeMessageToolbars(except = null) {
  for (const open of dom.messages.querySelectorAll("li.msg.toolbar-open, li.msg.picker-open, li.msg.picker-expanded")) {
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

export function shouldGroupMessages(prev, curr) {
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

export function refreshGroupingAround(item) {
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

export function syncPickerReactions(item, data) {
  const reactions = data.reactions || {};
  for (const btn of item.querySelectorAll(".react-picker button[data-emoji]")) {
    const people = reactions[btn.dataset.emoji] || [];
    btn.classList.toggle("mine", people.some((name) => sameName(name, state.me)));
  }
}

export function renderMessage(data) {
  state.lastSystem = "";
  const kind = messageKind(data);
  let item = data.id ? dom.messages.querySelector(`[data-id="${CSS.escape(data.id)}"]`) : null;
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

  const isMine = sameName(data.from, state.me);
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

  const shouldScroll = created && (state.replayingHistory || isMine || isNearBottom());
  if (created) {
    dom.messages.append(item);
    trimRenderedMessages(!shouldScroll);
  }
  refreshGroupingAround(item);
  applyFilterToMessage(item);
  if (!state.replayingHistory) {
    refreshSearchSummary();
  }
  if (created) {
    if (!state.replayingHistory && kind === "chat") {
      state.roomSeenSeq.set(state.currentRoom, (state.roomSeenSeq.get(state.currentRoom) || 0) + 1);
    }
    updateEmptyRoomCard();
    if (shouldScroll && !item.hidden) {
      scrollToBottom();
    } else if (!state.replayingHistory && !item.hidden) {
      state.unreadBelowCount += 1;
      showNewMessagesPill();
    }
    if (!state.replayingHistory && !isMine && !data.deleted) {
      if (document.hidden || !document.hasFocus()) {
        state.unreadTabCount += 1;
        updateDocumentTitle();
      }
      if (kind === "pm" || isMention) {
        notifyIncomingAlert(data, kind === "pm");
      }
    }
  }
  return item;
}

export function renderFormattedBody(parent, text) {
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

export function appendInlineMarkdown(parent, text) {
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

export function appendMention(parent, token) {
  const username = token.slice(1);
  const btn = document.createElement("button");
  btn.type = "button";
  btn.className = "mention" + (sameName(username, state.me) ? " self" : "");
  btn.dataset.user = username;
  btn.textContent = token;
  btn.addEventListener("click", (event) => {
    event.stopPropagation();
    if (sameName(username, state.me)) return;
    const online = state.onlineUsers.find((name) => sameName(name, username));
    if (online) {
      appActions.setTarget(online);
    } else {
      showToast(`${username} is not online in #${state.currentRoom}.`, "info");
    }
  });
  parent.append(btn);
}

export function appendStyledText(parent, text, depth) {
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

export function trimTrailingUrlPunctuation(rawUrl) {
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

export function appendSingleUrl(parent, rawUrl) {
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

export function appendTextWithLinks(parent, text) {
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

export function previewCard(preview) {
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

export function pollCard(data) {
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
    const mine = votes.some((name) => sameName(name, state.me));

    const button = document.createElement("button");
    button.type = "button";
    button.className = "poll-option";
    button.classList.toggle("voted", mine);
    button.setAttribute("aria-pressed", String(mine));
    button.title = votes.length ? votes.join(", ") : "Click to vote";
    button.addEventListener("click", (event) => {
      event.stopPropagation();
      appActions.send({ type: "vote", id: data.id, option: idx });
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

export function revokeAttachmentUrlsForMessage(messageId) {
  if (!messageId) return;
  for (const [key, url] of state.attachmentObjectUrls.entries()) {
    if (key.startsWith(`${messageId}:`)) {
      URL.revokeObjectURL(url);
      state.attachmentObjectUrls.delete(key);
    }
  }
}

export function revokeAllAttachmentUrls() {
  for (const url of state.attachmentObjectUrls.values()) {
    URL.revokeObjectURL(url);
  }
  state.attachmentObjectUrls.clear();
}

export function attachmentCard(data, item) {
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
          : await (await appActions.fetchAttachmentResponse(att.id)).text();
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
          : await (await appActions.fetchAttachmentResponse(att.id)).text();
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
    appActions.downloadAttachment(att);
  });
  actions.append(downloadBtn);
  header.append(titleWrap, actions);
  card.append(header);

  if (att.kind === "image") {
    const img = document.createElement("img");
    img.className = "attachment-img";
    img.alt = att.name || "Shared image";
    card.append(img);
    appActions.fetchAttachmentResponse(att.id)
      .then((res) => res.blob())
      .then((blob) => {
        if (!state.joined || (data.room && data.room !== state.currentRoom)) return;
        const url = URL.createObjectURL(blob);
        const key = `${data.id || att.id}:${att.id}`;
        if (state.attachmentObjectUrls.has(key)) {
          URL.revokeObjectURL(state.attachmentObjectUrls.get(key));
        }
        state.attachmentObjectUrls.set(key, url);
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

export function reactionRow(data) {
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
    if (people.some((name) => sameName(name, state.me))) button.classList.add("mine");
    button.addEventListener("click", () => appActions.send({ type: "react", id: data.id, emoji }));
    row.append(button);
  }
  return row;
}

export function messageToolbar(data, item, shortId = null) {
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
    if (people.some((name) => sameName(name, state.me))) btn.classList.add("mine");
    btn.addEventListener("click", (event) => {
      event.stopPropagation();
      closeMessageToolbars();
      appActions.send({ type: "react", id: data.id, emoji });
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
    appActions.send({ type: "react", id: data.id, emoji });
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
    appActions.startReply(item._msgData || data);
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

  if (sameName(data.from, state.me)) {
    if (!data.poll) {
      const edit = document.createElement("button");
      edit.type = "button";
      edit.className = "toolbar-btn";
      edit.textContent = "Edit";
      edit.addEventListener("click", (event) => {
        event.stopPropagation();
        closeMessageToolbars();
        appActions.startEdit(item._msgData || data);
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
      appActions.send({ type: "delete", id: data.id });
    });
    bar.append(remove);
  }
  return bar;
}

export function syncModerationAction(item) {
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
        appActions.send({ type: isMessagePinned(data.id) ? "unpin" : "pin", id: data.id });
      });
      bar.append(pinBtn);
    }
    pinBtn.textContent = pinned ? "Unpin" : "Pin";
  }

  if (data.deleted || messageKind(data) !== "chat" || sameName(data.from, state.me)) return;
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
    appActions.send({ type: "delete", id: data.id });
  });
  bar.append(remove);
}

export function applySeenEvent(user, ids) {
  if (!user || !Array.isArray(ids)) return;
  for (const id of ids) {
    const item = id ? dom.messages.querySelector(`[data-id="${CSS.escape(id)}"]`) : null;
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
    if (sameName(user, state.me)) {
      state.sentSeenIds.add(id);
      delete item.dataset.unseen;
      state.visibleMessageEls.delete(item);
      if (state.seenObserver) {
        state.seenObserver.unobserve(item);
      }
    }
  }
}

export function pruneMessageElementTracking(el) {
  if (!el) return;
  state.visibleMessageEls.delete(el);
  if (state.seenObserver) {
    state.seenObserver.unobserve(el);
  }
  const id = el.dataset?.id;
  if (id) {
    state.pendingSeen.delete(id);
    state.sentSeenIds.delete(id);
    const shortId = state.idToShort.get(id);
    if (shortId !== undefined) {
      state.idToShort.delete(id);
      state.shortToId.delete(shortId);
    }
  }
}

export function trimRenderedMessages(preserveScroll = false) {
  const excess = dom.messages.children.length - state.maxRenderedMessages;
  if (excess <= 0) return;
  const beforeHeight = preserveScroll ? dom.messages.scrollHeight : 0;
  for (let i = 0; i < excess; i += 1) {
    const oldest = dom.messages.firstElementChild;
    if (!oldest) break;
    pruneMessageElementTracking(oldest);
    oldest.remove();
  }
  if (!state.pendingSeen.size && state.seenTimer) {
    clearTimeout(state.seenTimer);
    state.seenTimer = undefined;
  }
  const first = dom.messages.firstElementChild;
  if (first) {
    refreshGroupingAround(first);
  }
  if (preserveScroll && Number.isFinite(beforeHeight) && Number.isFinite(dom.messages.scrollHeight)) {
    const removedHeight = Math.max(0, beforeHeight - dom.messages.scrollHeight);
    if (removedHeight > 0) {
      dom.messages.scrollTop = Math.max(0, dom.messages.scrollTop - removedHeight);
    }
  }
}

export function resetSeenTracking() {
  clearTimeout(state.seenTimer);
  state.seenTimer = undefined;
  state.pendingSeen.clear();
  state.sentSeenIds.clear();
  state.visibleMessageEls.clear();
  if (state.seenObserver) {
    state.seenObserver.disconnect();
  }
}

export function flushPendingSeen() {
  clearTimeout(state.seenTimer);
  state.seenTimer = undefined;
  if (!state.joined || document.hidden || !state.pendingSeen.size) return;
  const ids = [];
  for (const id of state.pendingSeen) {
    ids.push(id);
    if (ids.length >= 30) break;
  }
  for (const id of ids) {
    state.pendingSeen.delete(id);
    state.sentSeenIds.add(id);
  }
  if (ids.length) {
    appActions.send({ type: "seen", ids });
  }
  if (state.pendingSeen.size) {
    state.seenTimer = setTimeout(flushPendingSeen, 400);
  }
}

export function markMessageElementSeen(el) {
  if (!el || el.hidden || !el.isConnected || !state.joined || document.hidden) return;
  const id = el.dataset.id;
  if (!id || el.dataset.unseen !== "true" || state.sentSeenIds.has(id)) return;
  delete el.dataset.unseen;
  state.visibleMessageEls.delete(el);
  if (state.seenObserver) {
    state.seenObserver.unobserve(el);
  }
  state.pendingSeen.add(id);
  clearTimeout(state.seenTimer);
  state.seenTimer = setTimeout(flushPendingSeen, 400);
}

export function isElementVisibleInMessages(el) {
  if (!el || el.hidden || !el.isConnected) return false;
  const rootRect = dom.messages.getBoundingClientRect();
  const rect = el.getBoundingClientRect();
  return rect.bottom > rootRect.top && rect.top < rootRect.bottom;
}

export function scanVisibleSeen() {
  if (!state.joined || document.hidden) return;
  if (state.seenObserver) {
    for (const el of [...state.visibleMessageEls]) {
      markMessageElementSeen(el);
    }
  } else {
    for (const el of dom.messages.querySelectorAll("li.msg[data-unseen='true']")) {
      if (isElementVisibleInMessages(el)) {
        markMessageElementSeen(el);
      }
    }
  }
  if (state.pendingSeen.size && !state.seenTimer) {
    state.seenTimer = setTimeout(flushPendingSeen, 400);
  }
}

export function noteSeen(data, item) {
  if (!item) return;
  const id = data && data.id;
  const unseen = Boolean(
    id
    && !data.deleted
    && !sameName(data.from, state.me)
    && !state.sentSeenIds.has(id)
    && !(data.seen || []).some((name) => sameName(name, state.me))
  );
  if (!unseen) {
    delete item.dataset.unseen;
    state.visibleMessageEls.delete(item);
    if (state.seenObserver) {
      state.seenObserver.unobserve(item);
    }
    if (id && data.deleted) {
      state.pendingSeen.delete(id);
    }
    return;
  }
  item.dataset.unseen = "true";
  if (state.seenObserver) {
    state.seenObserver.observe(item);
  } else if (state.joined && !document.hidden && isElementVisibleInMessages(item)) {
    markMessageElementSeen(item);
  }
}

export function showTyping(from, to) {
  if (!from || sameName(from, state.me)) return;
  if (state.whisperTo) {
    if (!sameName(from, state.whisperTo)) return;
  } else if (to) {
    return;
  }
  state.typingUntil.set(from, Date.now() + 3000);
  renderTyping();
}

export function renderTyping() {
  clearTimeout(state.typingTimer);
  state.typingTimer = undefined;
  const now = Date.now();
  const names = [...state.typingUntil.entries()].filter(([, until]) => until > now).map(([name]) => name);
  for (const [name, until] of state.typingUntil) {
    if (until <= now) state.typingUntil.delete(name);
  }
  if (!names.length) {
    dom.typingLine.hidden = true;
    dom.typingLine.textContent = "";
    return;
  }
  dom.typingLine.hidden = false;
  dom.typingLine.textContent = names.length === 1 ? `${names[0]} is typing…` : `${names.join(", ")} are typing…`;
  state.typingTimer = setTimeout(renderTyping, 1000);
}

export function renderJoinActiveRooms(list) {
  if (!dom.joinRoomsWrap || !dom.joinRoomsList) return;
  const openRooms = (list || []).filter((r) => r.open);
  dom.joinRoomsList.replaceChildren();
  if (!openRooms.length) {
    dom.joinRoomsWrap.hidden = true;
    return;
  }
  dom.joinRoomsWrap.hidden = false;
  for (const r of openRooms) {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = "join-room-chip" + (r.room === state.currentRoom ? " active" : "");
    const nameSpan = document.createElement("span");
    nameSpan.textContent = `#${r.room}`;
    const badge = document.createElement("span");
    badge.className = "room-user-badge";
    badge.textContent = `${r.users || 0}`;
    chip.append(nameSpan, badge);
    chip.addEventListener("click", () => {
      appActions.switchRoom(r.room);
      if (dom.nameFields && !dom.nameFields.hidden && dom.usernameInput) {
        dom.usernameInput.focus();
      }
    });
    dom.joinRoomsList.append(chip);
  }
}

export function updateEmptyRoomCard() {
  if (!dom.emptyRoomCard) return;
  const hasMessages = Boolean(dom.messages.querySelector("li.msg"));
  if (!state.joined || hasMessages) {
    dom.emptyRoomCard.hidden = true;
    return;
  }
  dom.emptyRoomCard.hidden = false;
  const othersOnline = Math.max(0, state.onlineUsers.length - 1);
  if (dom.emptyRoomEyebrow) {
    dom.emptyRoomEyebrow.textContent = state.roomPrivate
      ? (state.roomHasPassword ? "Private room · password" : "Private room · invite-only")
      : "Public room";
  }
  if (dom.emptyRoomTitle) {
    dom.emptyRoomTitle.textContent = othersOnline === 0
      ? `You're the first one in #${state.currentRoom}`
      : `No messages in #${state.currentRoom} yet`;
  }
  if (dom.emptyRoomCopy) {
    const expiryText = state.roomExpiresAt
      ? `Ends in ${formatRemaining(state.roomExpiresAt - Date.now())}.`
      : "Ends when the last person leaves.";
    dom.emptyRoomCopy.textContent = othersOnline === 0
      ? `${expiryText} Share the link below or connect from a terminal to talk both ways.`
      : `${expiryText} ${state.onlineUsers.length} people are here — say hello below or copy the link.`;
  }
  if (dom.emptyCopyLink) {
    dom.emptyCopyLink.textContent = state.roomPrivate && !state.roomHasPassword && state.myRole === "owner"
      ? "Create invite link"
      : "Copy invite link";
    dom.emptyCopyLink.hidden = state.roomPrivate && !state.roomHasPassword && state.myRole !== "owner";
  }
  if (dom.emptyCliCmd) {
    const cliHost = location.hostname === "localhost" && (location.port === "8080" || !location.port)
      ? `java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient ${state.currentRoom}`
      : `java -cp target/tcpchat-1.0.0.jar com.tcpchat.ChatClient ${wsUrl()} ${state.currentRoom}`;
    dom.emptyCliCmd.textContent = cliHost;
  }
}

export function renderActiveRooms(list) {
  state.latestRooms = Array.isArray(list) ? list : [];
  renderJoinActiveRooms(state.latestRooms);
  if (!dom.activeRoomsList) return;
  const openSet = new Set(state.latestRooms.filter((r) => r.open).map((r) => r.room));
  for (const knownRoom of state.roomSeenSeq.keys()) {
    if (knownRoom !== state.currentRoom && !state.joinedRooms.has(knownRoom) && !openSet.has(knownRoom)) {
      state.roomSeenSeq.delete(knownRoom);
    }
  }
  const rooms = state.latestRooms.filter((r) => r.open || r.room === state.currentRoom || (state.joined && state.joinedRooms.has(r.room)));
  if (state.joined) {
    const missingJoined = [];
    if (!rooms.some((r) => r.room === state.currentRoom)) {
      const currentEntry = state.joinedRooms.get(state.currentRoom);
      missingJoined.push({
        room: state.currentRoom,
        users: state.onlineUsers.length,
        open: true,
        private: Boolean(currentEntry?.private),
        messageSeq: state.roomSeenSeq.get(state.currentRoom) || 0
      });
    }
    for (const [joinedRoom, entry] of state.joinedRooms.entries()) {
      if (joinedRoom === state.currentRoom) continue;
      if (!rooms.some((r) => r.room === joinedRoom)) {
        missingJoined.push({
          room: joinedRoom,
          users: entry.usersCount || 1,
          open: true,
          private: Boolean(entry.private),
          messageSeq: state.roomSeenSeq.get(joinedRoom) || 0
        });
      }
    }
    if (missingJoined.length) {
      rooms.unshift(...missingJoined);
    }
  }

  const existingByRoom = new Map();
  for (const child of dom.activeRoomsList.children) {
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
    if (roomName === state.currentRoom) {
      state.roomSeenSeq.set(roomName, Math.max(state.roomSeenSeq.get(roomName) || 0, seq));
    } else if (!state.roomSeenSeq.has(roomName)) {
      state.roomSeenSeq.set(roomName, seq);
    }
    const joinedEntry = state.joined ? state.joinedRooms.get(roomName) : null;
    const isJoined = Boolean(joinedEntry);
    const seqUnread = roomName === state.currentRoom ? 0 : Math.max(0, seq - (state.roomSeenSeq.get(roomName) || 0));
    const unread = roomName === state.currentRoom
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
        if (roomName !== state.currentRoom) {
          appActions.switchRoom(roomName);
        }
      });
      li.append(btn);
    }

    const isCurrent = roomName === state.currentRoom;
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
          appActions.leaveRoom(roomName);
        });
        li.append(leaveBtn);
      }
    } else if (leaveBtn) {
      leaveBtn.remove();
    }

    if (dom.activeRoomsList.children[i] !== li) {
      dom.activeRoomsList.insertBefore(li, dom.activeRoomsList.children[i] || null);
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

export function applyRoom(data) {
  state.roomExpiresAt = data.expiresAt ? Date.parse(data.expiresAt) : null;
  startClock();
}

export function startClock() {
  stopClock();
  renderClock();
  if (state.roomExpiresAt) {
    state.clockTimer = setInterval(renderClock, 1000);
  }
}

export function stopClock() {
  clearInterval(state.clockTimer);
  state.clockTimer = undefined;
}

export function renderClock() {
  if (!state.roomExpiresAt) {
    dom.roomClock.textContent = "Ends when the last person leaves";
    return;
  }
  const left = state.roomExpiresAt - Date.now();
  dom.roomClock.textContent = left <= 0 ? "This room is ending" : "Ends in " + formatRemaining(left);
}

export function isFilteringMessages() {
  return state.activeMessageFilter !== "all" || state.searchQuery.trim().length > 0;
}

export function hasMessageLink(data) {
  if (!data || data.deleted) return false;
  if (data.preview && /^https?:\/\//i.test(data.preview.url || "")) return true;
  return /https?:\/\/[^\s<]+/i.test(data.text || "");
}

export function matchesMessageFilter(data, filter, normalizedQuery) {
  if (!data) return false;
  const filtering = filter !== "all" || normalizedQuery.length > 0;
  if (filtering && data.deleted) return false;
  const kind = messageKind(data);
  if (filter === "whispers" && kind !== "pm") return false;
  if (filter === "mentions" && (sameName(data.from, state.me) || !mentionsMe(data.text || ""))) return false;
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

export function highlightTextNodes(parent, query) {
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

export function applyFilterToMessage(item) {
  if (!item || !item.classList?.contains("msg")) return;
  const query = state.searchQuery.trim();
  const normalizedQuery = query.toLowerCase();
  const data = item._msgData;
  const matched = matchesMessageFilter(data, state.activeMessageFilter, normalizedQuery);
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

export function refreshSearchSummary() {
  if (!dom.messages) return;
  const filtering = isFilteringMessages();
  dom.messages.classList.toggle("is-filtering", filtering);
  let total = 0;
  let matched = 0;
  for (const child of dom.messages.children) {
    if (child.classList.contains("msg")) {
      total += 1;
      if (!child.hidden) matched += 1;
    }
  }
  if (dom.searchClearBtn) {
    dom.searchClearBtn.hidden = state.searchQuery.trim().length === 0;
  }
  if (dom.searchExportBtn) {
    dom.searchExportBtn.hidden = !filtering || matched === 0;
  }
  if (dom.searchCountEl) {
    if (filtering) {
      dom.searchCountEl.textContent = matched === 0
        ? "No matches"
        : (matched === 1 ? "1 match" : `${matched} matches`);
    } else {
      dom.searchCountEl.textContent = total === 0
        ? ""
        : (total === 1 ? "1 message" : `${total} messages`);
    }
  }
  if (dom.filterEmptyState) {
    const showEmpty = Boolean(state.joined && filtering && total > 0 && matched === 0);
    dom.filterEmptyState.hidden = !showEmpty;
    if (showEmpty && dom.filterEmptyCopy) {
      const q = state.searchQuery.trim();
      const filterNames = { whispers: "whispers", mentions: "mentions", links: "links" };
      if (q && state.activeMessageFilter !== "all") {
        dom.filterEmptyCopy.textContent = `No ${filterNames[state.activeMessageFilter]} matched "${q}" in #${state.currentRoom}.`;
      } else if (q) {
        dom.filterEmptyCopy.textContent = `Nothing in #${state.currentRoom} matched "${q}".`;
      } else {
        dom.filterEmptyCopy.textContent = `No ${filterNames[state.activeMessageFilter] || "matching"} messages in #${state.currentRoom} yet.`;
      }
    }
  }
}

export function applyAllMessageFilters() {
  const filtering = isFilteringMessages();
  for (const child of dom.messages.children) {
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
  if (!state.seenObserver) {
    scanVisibleSeen();
  }
}

export function setSearchQuery(nextQuery) {
  state.searchQuery = String(nextQuery || "");
  applyAllMessageFilters();
}

export function setMessageFilter(filter) {
  const valid = ["all", "whispers", "mentions", "links"].includes(filter) ? filter : "all";
  state.activeMessageFilter = valid;
  for (const btn of dom.filterChips) {
    btn.setAttribute("aria-pressed", String(btn.dataset.filter === valid));
  }
  applyAllMessageFilters();
}

export function resetMessageFilters() {
  state.searchQuery = "";
  state.activeMessageFilter = "all";
  if (dom.searchInput) dom.searchInput.value = "";
  for (const btn of dom.filterChips) {
    btn.setAttribute("aria-pressed", String(btn.dataset.filter === "all"));
  }
  applyAllMessageFilters();
}

export function openSearchBar() {
  if (!state.joined || !dom.messageSearchBar) return;
  state.searchOpen = true;
  dom.messageSearchBar.hidden = false;
  if (dom.searchToggleBtn) dom.searchToggleBtn.setAttribute("aria-expanded", "true");
  refreshSearchSummary();
  if (dom.searchInput) {
    dom.searchInput.focus();
    dom.searchInput.select();
  }
}

export function closeSearchBar({ clear = true, restoreFocus = false } = {}) {
  state.searchOpen = false;
  if (dom.messageSearchBar) dom.messageSearchBar.hidden = true;
  if (dom.searchToggleBtn) dom.searchToggleBtn.setAttribute("aria-expanded", "false");
  if (clear) {
    resetMessageFilters();
  } else {
    refreshSearchSummary();
  }
  if (restoreFocus && state.joined && dom.textInput) {
    dom.textInput.focus();
  }
}

export function collectTranscriptMessages(filteredOnly) {
  const items = [];
  for (const child of dom.messages.children) {
    if (!child.classList.contains("msg") || !child._msgData) continue;
    if (filteredOnly && child.hidden) continue;
    items.push(child._msgData);
  }
  return items;
}

export function formatTranscriptTimestamp(iso) {
  const date = iso ? new Date(iso) : null;
  if (!date || Number.isNaN(date.getTime())) return iso || "";
  return date.toISOString();
}

export function buildMarkdownTranscript(roomName, exportedAt, items, filteredOnly) {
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
      ? (sameName(data.from, state.me) ? ` *(whisper to ${data.to})*` : ` *(whisper from ${data.from})*`)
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

export function buildJsonTranscript(roomName, exportedAt, items) {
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

export function downloadBlobFile(filename, blob) {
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

export function downloadTranscriptFile(filename, content, mimeType) {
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

export function syncEndedExportControls() {
  if (!dom.endedExportWrap) return;
  if (!state.endedTranscript || !state.endedTranscript.items.length) {
    dom.endedExportWrap.hidden = true;
    if (dom.endedExportLabel) dom.endedExportLabel.textContent = "";
    return;
  }
  dom.endedExportWrap.hidden = false;
  if (dom.endedExportLabel) {
    const count = state.endedTranscript.items.length;
    const countLabel = count === 1 ? "1 message" : `${count} messages`;
    dom.endedExportLabel.textContent = `Save transcript from #${state.endedTranscript.room} (${countLabel}) before joining another room:`;
  }
}

export function downloadTranscriptSnapshot(roomName, items, format = "md", filteredOnly = false) {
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

export function exportRoomTranscript({ format = "md", filteredOnly = false } = {}) {
  if (!state.joined) return;
  downloadTranscriptSnapshot(state.currentRoom, collectTranscriptMessages(filteredOnly), format, filteredOnly);
}

export function bindRenderListeners() {
  dom.peopleToggle.addEventListener("click", openPeople);
  dom.onlinePill.addEventListener("click", openPeople);
  dom.sidebarClose.addEventListener("click", closePeople);
  dom.scrim.addEventListener("click", closePeople);

  if (dom.newMessagesBtn) {
    dom.newMessagesBtn.addEventListener("click", () => scrollToBottom(true));
  }

  dom.messages.addEventListener("scroll", () => {
    if (isNearBottom()) {
      state.unreadBelowCount = 0;
      if (dom.newMessagesBtn) dom.newMessagesBtn.hidden = true;
    }
    if (!state.seenObserver) {
      scanVisibleSeen();
    }
  });

  dom.messages.addEventListener("click", (event) => {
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
      appActions.closeSuggestions();
    }
  });

  if (dom.searchToggleBtn) {
    dom.searchToggleBtn.addEventListener("click", () => {
      if (state.searchOpen) {
        closeSearchBar({ clear: true, restoreFocus: true });
      } else {
        openSearchBar();
      }
    });
  }

  if (dom.searchInput) {
    dom.searchInput.addEventListener("input", () => {
      setSearchQuery(dom.searchInput.value);
    });
    dom.searchInput.addEventListener("keydown", (event) => {
      if (event.key === "Escape") {
        event.preventDefault();
        if (dom.searchInput.value.trim()) {
          dom.searchInput.value = "";
          setSearchQuery("");
        } else {
          closeSearchBar({ clear: true, restoreFocus: true });
        }
      }
    });
  }

  if (dom.searchClearBtn) {
    dom.searchClearBtn.addEventListener("click", () => {
      if (dom.searchInput) {
        dom.searchInput.value = "";
        dom.searchInput.focus();
      }
      setSearchQuery("");
    });
  }

  if (dom.searchCloseBtn) {
    dom.searchCloseBtn.addEventListener("click", () => {
      closeSearchBar({ clear: true, restoreFocus: true });
    });
  }

  for (const chip of dom.filterChips) {
    chip.addEventListener("click", () => {
      setMessageFilter(chip.dataset.filter || "all");
    });
  }

  if (dom.filterClearBtn) {
    dom.filterClearBtn.addEventListener("click", () => {
      resetMessageFilters();
      if (state.searchOpen && dom.searchInput) {
        dom.searchInput.focus();
      }
    });
  }

  if (dom.exportChatBtn) {
    dom.exportChatBtn.addEventListener("click", () => {
      exportRoomTranscript({ format: "md", filteredOnly: false });
    });
  }

  if (dom.exportJsonBtn) {
    dom.exportJsonBtn.addEventListener("click", () => {
      exportRoomTranscript({ format: "json", filteredOnly: false });
    });
  }

  if (dom.endedExportMdBtn) {
    dom.endedExportMdBtn.addEventListener("click", () => {
      if (!state.endedTranscript) return;
      downloadTranscriptSnapshot(state.endedTranscript.room, state.endedTranscript.items, "md", false);
    });
  }

  if (dom.endedExportJsonBtn) {
    dom.endedExportJsonBtn.addEventListener("click", () => {
      if (!state.endedTranscript) return;
      downloadTranscriptSnapshot(state.endedTranscript.room, state.endedTranscript.items, "json", false);
    });
  }

  if (dom.searchExportBtn) {
    dom.searchExportBtn.addEventListener("click", () => {
      exportRoomTranscript({ format: "md", filteredOnly: true });
    });
  }

  if (dom.pinsToggleBtn) {
    dom.pinsToggleBtn.addEventListener("click", () => {
      if (!state.pinnedMessages.length) return;
      state.pinsExpanded = !state.pinsExpanded;
      renderPins();
    });
  }
}
