import {
  NAME_KEY,
  ROOM_PATTERN,
  THEME_KEY,
  USERNAME_PATTERN,
  appActions,
  deviceToken,
  dom,
  extractInviteToken,
  formatRemaining,
  formatRoomHash,
  lockedName,
  mentionsMe,
  messageKind,
  normalizeRoom,
  parseRoomHash,
  sameName,
  state,
  syncLocationHash,
  updateDocumentTitle
} from "./state.js";

import {
  setRoomE2eeKey
} from "./e2ee.js";

import {
  applyTheme,
  confirmModal,
  notifyIncomingAlert,
  openDialog,
  promptModal,
  showToast
} from "./modals.js";

import {
  closePeople,
  closeSearchBar,
  collectTranscriptMessages,
  renderActiveRooms,
  renderPins,
  renderRoomTopic,
  renderTyping,
  resetSeenTracking,
  revokeAllAttachmentUrls,
  scanVisibleSeen,
  showJoinError,
  stopClock,
  syncComposerTarget,
  syncEndedExportControls,
  syncRoomModeUi
} from "./render.js";

import {
  clearComposeContext,
  clearPendingAttachment,
  closeSuggestions,
  reDecryptActiveRoom,
  resizeComposer
} from "./commands.js";

export function setTarget(name) {
  if (state.replyTo && state.replyTo.kind === "pm" && (!name || !sameName(state.replyTo.peer, name))) {
    clearComposeContext();
  }
  state.whisperTo = name;
  state.whisperRecipientOffline = Boolean(
    name && state.joined && !state.onlineUsers.some((user) => sameName(user, name))
  );
  syncComposerTarget();
  for (const item of dom.userList.children) {
    const target = item.dataset.target || "";
    item.classList.toggle("active", name ? sameName(target, name) : target === "");
  }
  closePeople();
  dom.textInput.focus();
}

export function cancelPendingRoomSwitch() {
  state.roomSwitchSeq += 1;
  if (state.roomSwitchController) {
    const controller = state.roomSwitchController;
    state.roomSwitchController = null;
    controller.abort();
  }
}

export async function switchRoom(rawTarget, switchOptions = "") {
  const opts = typeof switchOptions === "string"
    ? { access: switchOptions }
    : (switchOptions || {});
  const parsedHash = parseRoomHash(rawTarget);
  const target = normalizeRoom(parsedHash.room || rawTarget);
  if (!target) {
    if (state.joined) {
      showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
      syncLocationHash(state.currentRoom);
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
  if (state.joined && target === state.currentRoom) {
    cancelPendingRoomSwitch();
    if (explicitKey && state.roomE2ee) {
      syncLocationHash(state.currentRoom);
      await reDecryptActiveRoom();
    }
    return;
  }

  if (state.joined && state.joinedRooms.has(target)) {
    if (!appActions.isConnectionOpen()) {
      cancelPendingRoomSwitch();
      showToast("Connection lost. Reconnecting…", "error");
      syncLocationHash(state.currentRoom);
      return;
    }
    cancelPendingRoomSwitch();
    state.pendingSwitchRoom = target;
    appActions.send({ type: "focus", room: target });
    return;
  }

  if (!state.joined) {
    cancelPendingRoomSwitch();
    state.currentRoom = target;
    syncLocationHash(state.currentRoom);
    dom.joinError.hidden = true;
    if (dom.roomInput) dom.roomInput.value = state.currentRoom;
    if (dom.sidebarRoomName) dom.sidebarRoomName.textContent = state.currentRoom;
    updateDocumentTitle();
    state.whisperTo = null;
    state.pendingPrivateRoom = false;
    state.pendingE2eeRoom = false;
    state.pendingRoomPassword = "";
    dom.joinPasswordInput.value = "";
    if (dom.makeE2eeInput) dom.makeE2eeInput.checked = false;
    if (dom.roomStatus && (dom.roomStatus.textContent.startsWith("This room ended")
        || dom.roomStatus.textContent.startsWith("This room has ended"))) {
      dom.roomStatus.textContent = "";
      dom.roomStatus.hidden = true;
    }
    refreshRoomOffer();
    if (appActions.isConnectionOpen()) {
      renderActiveRooms(state.latestRooms);
    } else {
      refreshActiveRooms();
    }
    return;
  }

  if (!appActions.isConnectionOpen()) {
    cancelPendingRoomSwitch();
    showToast("Connection lost. Reconnecting…", "error");
    syncLocationHash(state.currentRoom);
    return;
  }

  cancelPendingRoomSwitch();
  const seq = state.roomSwitchSeq;
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  state.roomSwitchController = controller;
  let roomInfo = null;
  try {
    const resp = await fetch(
      `/room?name=${encodeURIComponent(target)}`,
      controller ? { signal: controller.signal } : undefined
    );
    if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen()) return;
    if (!resp.ok) {
      showToast("Could not check room status. Try again.", "error");
      syncLocationHash(state.currentRoom);
      return;
    }
    roomInfo = await resp.json();
    if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen()) return;
  } catch {
    if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen()) return;
    showToast("Could not check room status. Try again.", "error");
    syncLocationHash(state.currentRoom);
    return;
  } finally {
    if (state.roomSwitchController === controller) {
      state.roomSwitchController = null;
    }
  }
  if (target === state.currentRoom) return;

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
      if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen() || target === state.currentRoom) return;
      if (entered === null) {
        syncLocationHash(state.currentRoom);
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
      if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen() || target === state.currentRoom) return;
      if (entered === null) {
        syncLocationHash(state.currentRoom);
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

  if (seq !== state.roomSwitchSeq || !state.joined || !appActions.isConnectionOpen() || target === state.currentRoom) return;
  state.pendingSwitchRoom = target;
  const payload = {
    type: "join",
    room: target,
    username: state.me,
    token: deviceToken(),
    lifetime: opts.lifetime || state.pendingLifetime
  };
  if (isExistingOpen) {
    if (password) {
      payload.password = password;
      state.pendingJoinE2eePasswords.set(target, password);
    }
    if (invite) payload.invite = invite;
    if (access) {
      payload.access = access;
      state.pendingJoinE2eePasswords.set(target, access);
    }
  } else {
    if (opts.privateRoom) {
      payload.privateRoom = true;
      if (opts.e2ee) payload.e2ee = true;
      if (opts.password) {
        payload.password = opts.password;
        state.pendingJoinE2eePasswords.set(target, opts.password);
      }
    }
    if (access) payload.access = access;
  }
  appActions.send(payload);
}

export function showJoinScreen() {
  const name = lockedName();
  dom.joinError.hidden = true;
  dom.joinScreen.hidden = false;
  dom.chatScreen.hidden = true;
  stopClock();
  if (dom.roomInput) {
    dom.roomInput.value = state.currentRoom;
  }
  if (dom.joinEyebrow) {
    dom.joinEyebrow.textContent = `Room #${state.currentRoom}`;
  }
  if (dom.joinPasswordWrap) {
    dom.joinPasswordWrap.hidden = !dom.makePrivateInput.checked;
  }
  if (dom.joinE2eeWrap) {
    dom.joinE2eeWrap.hidden = !dom.makePrivateInput.checked;
  }
  if (name) {
    dom.usernameInput.removeAttribute("required");
    dom.nameFields.hidden = true;
    dom.resumeCopy.hidden = false;
    dom.resumeName.textContent = name;
  } else {
    dom.usernameInput.required = true;
    dom.nameFields.hidden = false;
    dom.resumeCopy.hidden = true;
  }
  refreshRoomOffer();
  syncEndedExportControls();
  if (!appActions.isConnectionOpen()) {
    refreshActiveRooms();
  }
  startRoomOffer();
}

export function selectedLifetime() {
  const picked = document.querySelector("input[name=lifetime]:checked");
  return picked ? picked.value : "1h";
}

export function startRoomOffer() {
  stopRoomOffer();
  if (state.joined || document.hidden) {
    return;
  }
  state.roomOfferTimer = setInterval(() => {
    if (state.joined || document.hidden) {
      stopRoomOffer();
      return;
    }
    refreshRoomOffer();
    if (!appActions.isConnectionOpen()) {
      refreshActiveRooms();
    }
  }, 5000);
}

export function stopRoomOffer() {
  clearInterval(state.roomOfferTimer);
  state.roomOfferTimer = undefined;
  state.roomOfferSeq += 1;
  if (state.roomOfferController) {
    const controller = state.roomOfferController;
    state.roomOfferController = null;
    controller.abort();
  }
}

export async function refreshRoomOffer() {
  state.roomOfferSeq += 1;
  const seq = state.roomOfferSeq;
  const targetRoom = state.currentRoom;
  if (state.roomOfferController) {
    state.roomOfferController.abort();
  }
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  state.roomOfferController = controller;
  let room;
  try {
    const resp = await fetch(
      `/room?name=${encodeURIComponent(targetRoom)}`,
      controller ? { signal: controller.signal } : undefined
    );
    if (!resp.ok || seq !== state.roomOfferSeq || state.joined || targetRoom !== state.currentRoom) return;
    room = await resp.json();
  } catch (error) {
    return;
  } finally {
    if (state.roomOfferController === controller) {
      state.roomOfferController = null;
    }
  }
  if (seq !== state.roomOfferSeq || state.joined || targetRoom !== state.currentRoom) {
    return;
  }
  if (dom.joinEyebrow) {
    dom.joinEyebrow.textContent = `Room #${state.currentRoom}`;
  }
  const saved = lockedName();
  const invitePresent = Boolean(new URLSearchParams(location.search).get("invite"));
  if (room.open) {
    dom.joinSubmit.disabled = false;
    dom.lifetimePicker.hidden = true;
    if (dom.joinE2eeWrap) dom.joinE2eeWrap.hidden = true;
    if (dom.makeE2eeInput) dom.makeE2eeInput.checked = false;
    dom.roomStatus.hidden = false;
    const inviteNeedsFallback = invitePresent && !dom.joinError.hidden;
    const showPasswordField = room.private && room.hasPassword && (!invitePresent || inviteNeedsFallback);
    dom.joinPasswordWrap.hidden = !showPasswordField;
    if (dom.joinPasswordWrap.hidden) {
      dom.joinPasswordInput.value = "";
    }
    if (room.private) {
      if (invitePresent && !inviteNeedsFallback) {
        dom.roomStatus.textContent = `Room #${state.currentRoom} is private. You have an invite link ready to join.`;
      } else if (room.hasPassword) {
        dom.roomStatus.textContent = `Room #${state.currentRoom} is private. Enter the room password below or use an invite link.`;
      } else {
        dom.roomStatus.textContent = `Room #${state.currentRoom} is invite-only. Join with an invite link from the owner.`;
      }
    } else {
      const lifetimeText = room.lifetime === "last"
        ? "Messages disappear when the last person leaves."
        : `It ends in ${formatRemaining(Date.parse(room.expiresAt) - Date.now())}.`;
      dom.roomStatus.textContent = room.topic
        ? `Room #${state.currentRoom} is open. ${lifetimeText} Topic: ${room.topic}`
        : `Room #${state.currentRoom} is open. ${lifetimeText}`;
    }
    dom.joinSubmit.textContent = saved ? `Continue as ${saved}` : "Join the room";
  } else {
    dom.joinSubmit.disabled = invitePresent;
    dom.lifetimePicker.hidden = invitePresent;
    if (dom.joinE2eeWrap) {
      dom.joinE2eeWrap.hidden = invitePresent || !dom.makePrivateInput.checked;
      if (dom.joinE2eeWrap.hidden && dom.makeE2eeInput) dom.makeE2eeInput.checked = false;
    }
    dom.joinPasswordWrap.hidden = invitePresent || !dom.makePrivateInput.checked;
    if (dom.joinPasswordWrap.hidden) {
      dom.joinPasswordInput.value = "";
    }
    if (invitePresent) {
      dom.roomStatus.hidden = false;
      dom.roomStatus.textContent = "This invite link is invalid or the room has ended.";
    } else if (!dom.roomStatus.textContent.startsWith("This room ended")
        && !dom.roomStatus.textContent.startsWith("This room has ended")) {
      dom.roomStatus.hidden = true;
    }
    dom.joinSubmit.textContent = saved ? `Start #${state.currentRoom} as ${saved}` : `Start #${state.currentRoom}`;
  }
}

export function handleBackgroundRoomMessage(targetRoom, data) {
  if (!state.joined || !targetRoom || !state.joinedRooms.has(targetRoom)) return;
  const kind = messageKind(data);
  if (kind !== "chat" && kind !== "pm") return;
  const entry = state.joinedRooms.get(targetRoom);
  if (!entry || data.deleted || sameName(data.from, entry.username || state.me)) return;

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
      state.unreadTabCount += 1;
      updateDocumentTitle();
    }
    notifyIncomingAlert(data, isWhisper, targetRoom);
  }
  renderActiveRooms(state.latestRooms);
}

export function updateRoomSequence(roomName, rawSeq) {
  if (!state.joined || !roomName || roomName === state.currentRoom) return;
  const seq = Number(rawSeq || 0);
  if (!Number.isFinite(seq)) return;
  const entry = state.latestRooms.find((r) => r.room === roomName);
  if (!entry) return;
  if (seq <= Number(entry.messageSeq || 0)) return;
  entry.messageSeq = seq;
  renderActiveRooms(state.latestRooms);
}

export async function refreshActiveRooms() {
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

export function resetToJoinScreen(clearText = false) {
  state.joined = false;
  state.joinOnOpen = false;
  state.stayInRoom = false;
  state.joinedRooms.clear();
  cancelPendingRoomSwitch();
  state.pendingSwitchRoom = null;
  state.unreadTabCount = 0;
  state.unreadBelowCount = 0;
  if (dom.newMessagesBtn) dom.newMessagesBtn.hidden = true;
  if (dom.emptyRoomCard) dom.emptyRoomCard.hidden = true;
  if (state.activeModalCleanup) state.activeModalCleanup(null);
  closeSuggestions();
  closeSearchBar({ clear: true, restoreFocus: false });
  closePeople();
  stopClock();
  appActions.connection.stopTimers();
  resetSeenTracking();
  state.idToShort.clear();
  state.shortToId.clear();
  state.nextShortId = 1;
  state.typingUntil.clear();
  renderTyping();
  clearComposeContext();
  clearPendingAttachment();
  revokeAllAttachmentUrls();
  if (clearText) {
    dom.textInput.value = "";
    resizeComposer();
  }
  state.whisperTo = null;
  state.whisperRecipientOffline = false;
  state.roomTopic = "";
  state.roomSlowModeSeconds = 0;
  state.roomLocked = false;
  state.roomE2ee = false;
  state.pendingE2eeRoom = false;
  state.pendingJoinE2eePasswords.clear();
  state.rawPinsByRoom.clear();
  state.activeSessionGen += 1;
  state.bannedUsersList = [];
  state.pendingBansSystemLog = false;
  state.pinnedMessages = [];
  state.pinsExpanded = false;
  renderRoomTopic();
  renderPins();
  syncRoomModeUi();
  if (dom.sendButton) dom.sendButton.disabled = false;
  dom.messages.replaceChildren();
}

export function handleRoomMembershipEnded(data) {
  const type = data.type;
  const targetRoom = data.room || state.currentRoom;
  const wasActive = targetRoom === state.currentRoom;
  if (!state.joinedRooms.has(targetRoom) && !wasActive) return;

  const snapshot = wasActive && (type === "ended" || type === "banned")
    ? collectTranscriptMessages(false)
    : [];
  state.joinedRooms.delete(targetRoom);
  state.roomSeenSeq.delete(targetRoom);
  state.roomE2eeKeys.delete(targetRoom);
  state.rawPinsByRoom.delete(targetRoom);
  state.pendingJoinE2eePasswords.delete(targetRoom);
  if (state.pendingSwitchRoom === targetRoom) {
    cancelPendingRoomSwitch();
    state.pendingSwitchRoom = null;
  }

  const nextRoom = state.joinedRooms.size ? state.joinedRooms.keys().next().value : null;
  if (nextRoom) {
    if (data.text) {
      showToast(data.text, type === "left" || type === "ended" ? "info" : "error");
    }
    if (wasActive) {
      state.pendingSwitchRoom = nextRoom;
      appActions.send({ type: "focus", room: nextRoom });
    } else {
      renderActiveRooms(state.latestRooms);
    }
    return;
  }

  state.endedTranscript = snapshot.length ? { room: targetRoom, items: snapshot } : null;
  resetToJoinScreen(true);
  if (type === "replaced") {
    appActions.connection.close();
  }
  showJoinScreen();
  updateDocumentTitle();
  if (type === "ended" || type === "left") {
    if (data.text) {
      dom.roomStatus.hidden = false;
      dom.roomStatus.textContent = data.text;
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

export function leaveRoom(rawTarget) {
  if (!state.joined) return false;
  const target = rawTarget ? normalizeRoom(rawTarget) : state.currentRoom;
  if (!target) {
    showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
    return false;
  }
  if (!state.joinedRooms.has(target)) {
    showToast(`You are not in #${target}.`, "error");
    return false;
  }
  if (state.joinedRooms.size <= 1) {
    exitRoom();
    return true;
  }
  if (!appActions.isConnectionOpen()) {
    showToast("Connection lost. Reconnecting…", "error");
    return false;
  }
  appActions.send({ type: "leave", room: target });
  return true;
}

export async function exitRoom() {
  state.endedTranscript = null;
  resetToJoinScreen(true);
  if (appActions.isConnectionOpen()) {
    appActions.send({ type: "leave" });
    appActions.connection.close();
  }
  showJoinScreen();
  updateDocumentTitle();
}

export function resetSavedUsername(prefill = "") {
  localStorage.removeItem(NAME_KEY);
  state.me = "";
  state.pendingUsername = "";
  dom.meLabel.textContent = "";
  if (state.joined) {
    exitRoom();
  } else {
    showJoinScreen();
  }
  dom.usernameInput.value = prefill;
  dom.usernameInput.focus();
  dom.usernameInput.select();
}

export function bindRoomListeners() {
  dom.makePrivateInput.addEventListener("change", () => {
    dom.joinPasswordWrap.hidden = !dom.makePrivateInput.checked;
    if (dom.joinE2eeWrap) {
      dom.joinE2eeWrap.hidden = !dom.makePrivateInput.checked;
      if (!dom.makePrivateInput.checked && dom.makeE2eeInput) {
        dom.makeE2eeInput.checked = false;
      }
    }
  });

  if (dom.copyLinkBtn) {
    dom.copyLinkBtn.addEventListener("click", async () => {
      const url = `${location.origin}/#${formatRoomHash(state.currentRoom)}`;
      try {
        await navigator.clipboard.writeText(url);
        const orig = dom.copyLinkBtn.textContent;
        dom.copyLinkBtn.textContent = "Copied!";
        showToast("Room link copied to clipboard.", "success");
        setTimeout(() => { dom.copyLinkBtn.textContent = orig; }, 2000);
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

  if (dom.newRoomBtn) {
    dom.newRoomBtn.addEventListener("click", async () => {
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

  if (dom.roomInput) {
    dom.roomInput.addEventListener("input", () => {
      const val = normalizeRoom(dom.roomInput.value);
      if (!val) {
        showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
        return;
      }
      dom.joinError.hidden = true;
      if (val !== state.currentRoom) {
        state.currentRoom = val;
        dom.makePrivateInput.checked = false;
        if (dom.makeE2eeInput) dom.makeE2eeInput.checked = false;
        if (dom.joinE2eeWrap) dom.joinE2eeWrap.hidden = true;
        dom.joinPasswordInput.value = "";
        syncLocationHash(state.currentRoom);
        refreshRoomOffer();
      }
    });
  }

  window.addEventListener("hashchange", () => {
    const frag = parseRoomHash(location.hash);
    const target = normalizeRoom(frag.room);
    if (!target) {
      if (state.joined) {
        showToast("Room names must be 1–30 letters, digits, dashes, or underscores.", "error");
        syncLocationHash(state.currentRoom);
      } else {
        showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
      }
      return;
    }
    if (target !== state.currentRoom || frag.key) {
      switchRoom(target, { e2eeKey: frag.key });
    }
  });

  dom.joinForm.addEventListener("submit", (event) => {
    event.preventDefault();
    const saved = lockedName();
    state.pendingUsername = saved || dom.usernameInput.value.trim();
    if (!USERNAME_PATTERN.test(state.pendingUsername)) {
      showJoinError("Use 1–20 letters, digits, or underscores.");
      return;
    }
    const enteredRoom = normalizeRoom(dom.roomInput ? dom.roomInput.value : state.currentRoom);
    if (!enteredRoom) {
      showJoinError("Room name must be 1–30 letters, digits, dashes, or underscores.");
      return;
    }
    state.currentRoom = enteredRoom;
    syncLocationHash(state.currentRoom);
    if (saved && state.pendingUsername !== saved) {
      state.pendingUsername = saved;
    }
    state.pendingLifetime = selectedLifetime();
    state.pendingPrivateRoom = !dom.lifetimePicker.hidden && dom.makePrivateInput.checked;
    state.pendingE2eeRoom = Boolean(state.pendingPrivateRoom && dom.makeE2eeInput?.checked);
    state.pendingRoomPassword = dom.joinPasswordWrap.hidden ? "" : dom.joinPasswordInput.value;
    state.me = state.pendingUsername;
    dom.joinError.hidden = true;
    if (appActions.isConnectionOpen()) {
      state.joinOnOpen = false;
      appActions.send(appActions.joinPayload(state.currentRoom, state.pendingUsername));
    } else {
      state.joinOnOpen = true;
      appActions.connection.connect();
    }
  });

  if (dom.emptyCopyLink) {
    dom.emptyCopyLink.addEventListener("click", () => {
      if (state.roomPrivate && !state.roomHasPassword && state.myRole === "owner") {
        appActions.send({ type: "create-invite" });
      } else if (dom.copyLinkBtn) {
        dom.copyLinkBtn.click();
      }
    });
  }

  if (dom.emptyCopyCli && dom.emptyCliCmd) {
    dom.emptyCopyCli.addEventListener("click", async () => {
      const cmd = dom.emptyCliCmd.textContent;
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
      state.unreadTabCount = 0;
      updateDocumentTitle();
      if (state.stayInRoom && appActions.connection.isClosed()) {
        appActions.connection.connect();
      }
      if (state.joined) {
        scanVisibleSeen();
      } else {
        refreshRoomOffer();
        if (!appActions.isConnectionOpen()) {
          refreshActiveRooms();
        }
        startRoomOffer();
      }
    }
  });

  window.addEventListener("focus", () => {
    if (state.unreadTabCount > 0) {
      state.unreadTabCount = 0;
      updateDocumentTitle();
    }
  });

  dom.leaveButton.addEventListener("click", () => leaveRoom(state.currentRoom));

  if (dom.changeNameJoin) {
    dom.changeNameJoin.addEventListener("click", () => {
      const previous = lockedName() || state.pendingUsername || state.me;
      resetSavedUsername(previous);
    });
  }

  if (dom.changeNameSidebar) {
    dom.changeNameSidebar.addEventListener("click", async () => {
      const ok = await confirmModal({
        title: "Change username?",
        message: state.roomPrivate && !state.roomHasPassword
          ? `You will leave #${state.currentRoom} to pick a new username. Invite-only rooms require an invite link to rejoin.`
          : `You will leave #${state.currentRoom} and return to the join screen to pick a new username.`,
        confirmLabel: "Change username"
      });
      if (!ok) return;
      const previous = state.me || lockedName();
      resetSavedUsername(previous);
    });
  }

  window.addEventListener("storage", (event) => {
    if (event.key === THEME_KEY) {
      applyTheme(event.newValue || "midnight", false);
      return;
    }
    if (event.key !== NAME_KEY) {
      return;
    }
    if (!event.newValue) {
      if (!state.joined) {
        state.me = "";
        state.pendingUsername = "";
        dom.meLabel.textContent = "";
        showJoinScreen();
      }
      return;
    }
    state.me = event.newValue;
    state.pendingUsername = event.newValue;
    dom.meLabel.textContent = event.newValue;
  });
}
