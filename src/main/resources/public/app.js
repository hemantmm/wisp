import {
  createChatConnection
} from "./connection.js";

import {
  E2EE_KEY_BYTES,
  NAME_KEY,
  THEME_KEY,
  appActions,
  deviceToken,
  dom,
  formatRoomHash,
  lockedName,
  normalizeRoom,
  parseRoomHash,
  state,
  syncLocationHash,
  updateDocumentTitle,
  wsUrl
} from "./state.js";

import {
  bytesToB64u,
  decryptMessagePayload,
  deriveAndStoreE2eeKey,
  enqueueE2eeTask,
  hasE2eeContent,
  importRawE2eeKey,
  isE2eeSupported,
  setRoomE2eeKey
} from "./e2ee.js";

import {
  applyTheme,
  bindModalListeners,
  copyInviteLink,
  openE2eeModal,
  openSlowModeModal,
  openTopicModal,
  showToast,
  updateAlertControls
} from "./modals.js";

import {
  addSystem,
  applyRoom,
  applySeenEvent,
  bindRenderListeners,
  closeSearchBar,
  markMessageElementSeen,
  noteSeen,
  refreshSearchSummary,
  renderActiveRooms,
  renderBannedUsers,
  renderInvites,
  renderMessage,
  renderPins,
  renderRoomTopic,
  renderTyping,
  renderUsers,
  resetSeenTracking,
  revokeAllAttachmentUrls,
  scrollToBottom,
  showJoinError,
  showTyping,
  syncEndedExportControls,
  syncRoomModeUi,
  updateEmptyRoomCard,
  updateRoomAccessControls
} from "./render.js";

import {
  applySuggestion,
  bindComposerListeners,
  clearComposeContext,
  clearPendingAttachment,
  closeSuggestions,
  downloadAttachment,
  enableOwnerE2ee,
  fetchAttachmentResponse,
  reDecryptActiveRoom,
  resizeComposer,
  runSlashCommand,
  startEdit,
  startReply,
  updateSuggestions
} from "./commands.js";

import {
  bindRoomListeners,
  cancelPendingRoomSwitch,
  exitRoom,
  handleBackgroundRoomMessage,
  handleRoomMembershipEnded,
  leaveRoom,
  refreshActiveRooms,
  resetToJoinScreen,
  setTarget,
  showJoinScreen,
  stopRoomOffer,
  switchRoom,
  updateRoomSequence
} from "./rooms.js";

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
    if (invite && !state.pendingRoomPassword) payload.invite = invite;
    return payload;
  }
  payload.lifetime = state.pendingLifetime;
  if (invite && !state.pendingRoomPassword) payload.invite = invite;
  if (state.pendingRoomPassword) {
    payload.password = state.pendingRoomPassword;
    state.pendingJoinE2eePasswords.set(room, state.pendingRoomPassword);
  }
  if (state.pendingPrivateRoom) {
    payload.privateRoom = true;
    if (state.pendingE2eeRoom) payload.e2ee = true;
  }
  return payload;
}

const connection = createChatConnection({
  url: wsUrl(),
  onOpen() {
    const name = lockedName() || state.me || state.pendingUsername;
    if (name && (state.stayInRoom || state.joinOnOpen)) {
      const isResume = !state.joinOnOpen && state.stayInRoom;
      state.joinOnOpen = false;
      if (isResume) {
        for (const r of [...state.joinedRooms.keys()]) {
          if (r !== state.currentRoom) state.joinedRooms.delete(r);
        }
      }
      send(joinPayload(state.currentRoom, name, { resume: isResume }));
    }
  },
  onMessage: handle,
  onClose() {
    cancelPendingRoomSwitch();
    state.pendingSwitchRoom = null;
    if (state.joined) {
      syncLocationHash(state.currentRoom);
    }
  },
  shouldReconnect: () => state.stayInRoom,
  onReconnectScheduled: () => addSystem("Connection lost. Reconnecting…")
});
const { send } = connection;

function handle(data) {
  switch (data.type) {
    case "pong":
      break;
    case "error":
      if (!state.joined) {
        state.stayInRoom = false;
        showJoinScreen();
        showJoinError(data.text);
      } else if (state.pendingSwitchRoom) {
        state.pendingSwitchRoom = null;
        syncLocationHash(state.currentRoom);
        showToast(data.text, "error");
      } else {
        addSystem(data.text);
        showToast(data.text, "error");
      }
      break;
    case "welcome":
      state.joined = true;
      state.joinOnOpen = false;
      cancelPendingRoomSwitch();
      state.pendingSwitchRoom = null;
      state.me = data.username;
      state.myRole = data.role || "member";
      state.roomPrivate = Boolean(data.private);
      state.roomHasPassword = Boolean(data.hasPassword);
      state.roomE2ee = Boolean(data.e2ee);
      state.currentRoom = data.room || state.currentRoom;
      state.activeSessionGen += 1;
      const welcomeGen = state.activeSessionGen;
      const joinPassword = state.pendingJoinE2eePasswords.get(state.currentRoom) || "";
      state.pendingJoinE2eePasswords.delete(state.currentRoom);
      const needsInviteKeyGen = state.roomE2ee && !state.roomE2eeKeys.has(state.currentRoom) && state.myRole === "owner" && !state.roomHasPassword && !joinPassword;
      if (needsInviteKeyGen && isE2eeSupported()) {
        const freshBytes = crypto.getRandomValues(new Uint8Array(E2EE_KEY_BYTES));
        state.roomE2eeKeys.set(state.currentRoom, { keyBytes: freshBytes, keyB64: bytesToB64u(freshBytes), cryptoKey: null, source: "generated" });
      }
      syncLocationHash(state.currentRoom);
      const currentUrl = new URL(location.href);
      if (currentUrl.searchParams.has("invite")) {
        currentUrl.searchParams.delete("invite");
        currentUrl.hash = formatRoomHash(state.currentRoom);
        history.replaceState(null, "", currentUrl);
      }
      state.stayInRoom = true;
      state.pendingUsername = data.username;
      state.pendingPrivateRoom = false;
      state.pendingE2eeRoom = false;
      state.pendingRoomPassword = "";
      dom.joinPasswordInput.value = "";
      if (dom.makeE2eeInput) dom.makeE2eeInput.checked = false;
      localStorage.setItem(NAME_KEY, state.me);
      stopRoomOffer();
      dom.joinScreen.hidden = true;
      dom.chatScreen.hidden = false;
      dom.meLabel.textContent = state.me;
      if (dom.sidebarRoomName) dom.sidebarRoomName.textContent = state.currentRoom;
      state.roomSeenSeq.set(state.currentRoom, Number(data.messageSeq || 0));
      state.joinedRooms.set(state.currentRoom, {
        role: state.myRole,
        username: state.me,
        private: state.roomPrivate,
        usersCount: Array.isArray(data.users) ? data.users.length : 1,
        publicUnread: 0,
        whisperUnread: 0,
        mentions: 0
      });
      state.unreadTabCount = 0;
      state.unreadBelowCount = 0;
      if (dom.newMessagesBtn) dom.newMessagesBtn.hidden = true;
      updateDocumentTitle();
      if (state.editingId) {
        dom.textInput.value = "";
        resizeComposer();
      }
      clearComposeContext();
      clearPendingAttachment();
      revokeAllAttachmentUrls();
      closeSuggestions();
      state.typingUntil.clear();
      renderTyping();
      resetSeenTracking();
      setTarget(null);
      state.endedTranscript = null;
      syncEndedExportControls();
      state.idToShort.clear();
      state.shortToId.clear();
      state.nextShortId = 1;
      closeSearchBar({ clear: true, restoreFocus: false });
      renderUsers(data.users || [], data.roles || {}, data.mutedUsers || []);
      state.roomTopic = data.topic || "";
      state.roomSlowModeSeconds = Math.max(0, Number(data.slowModeSeconds || 0));
      state.roomLocked = Boolean(data.locked);
      state.bannedUsersList = Array.isArray(data.bannedUsers) ? data.bannedUsers : [];
      state.pendingBansSystemLog = false;
      const rawPins = Array.isArray(data.pins) ? data.pins : [];
      state.rawPinsByRoom.set(state.currentRoom, rawPins);
      state.pinnedMessages = rawPins;
      state.pinsExpanded = false;
      renderRoomTopic();
      renderPins();
      dom.messages.replaceChildren();
      applyRoom(data);
      updateRoomAccessControls();
      if (!data.reconnected) {
        addSystem(`Welcome, ${state.me} to #${state.currentRoom}.`);
      }
      const rawHistory = Array.isArray(data.history) ? data.history : [];
      const keyPendingEntry = state.roomE2eeKeys.get(state.currentRoom);
      const needsAsyncKeyInit = state.roomE2ee && (
        (keyPendingEntry && !keyPendingEntry.cryptoKey)
        || (!keyPendingEntry && state.roomHasPassword && Boolean(joinPassword))
      );
      const needsAsyncHistoryDecrypt = needsAsyncKeyInit
        || rawHistory.some(hasE2eeContent)
        || rawPins.some(hasE2eeContent);

      if (!needsAsyncHistoryDecrypt) {
        state.replayingHistory = true;
        for (const item of rawHistory) {
          const el = renderMessage(item);
          noteSeen(item, el);
        }
        state.replayingHistory = false;
        refreshSearchSummary();
        scrollToBottom();
        updateEmptyRoomCard();
        dom.textInput.focus();
        renderActiveRooms(state.latestRooms);
      } else {
        const welcomeRoom = state.currentRoom;
        dom.textInput.focus();
        renderActiveRooms(state.latestRooms);
        enqueueE2eeTask(async () => {
          if (welcomeGen !== state.activeSessionGen || state.currentRoom !== welcomeRoom) return;
          try {
            const existing = state.roomE2eeKeys.get(welcomeRoom);
            if (existing && !existing.cryptoKey && existing.keyBytes) {
              await importRawE2eeKey(existing.keyBytes, existing.source).then((imp) => state.roomE2eeKeys.set(welcomeRoom, imp));
            } else if (!existing && state.roomHasPassword && joinPassword) {
              await deriveAndStoreE2eeKey(welcomeRoom, joinPassword, "password");
            }
          } catch {
            // keep locked if WebCrypto failed
          }
          if (welcomeGen !== state.activeSessionGen || state.currentRoom !== welcomeRoom) return;
          syncRoomModeUi();
          const decPins = [];
          for (const pin of rawPins) {
            decPins.push(await decryptMessagePayload(pin, welcomeRoom));
          }
          if (welcomeGen !== state.activeSessionGen || state.currentRoom !== welcomeRoom) return;
          state.pinnedMessages = decPins;
          renderPins();
          state.replayingHistory = true;
          dom.messages.replaceChildren();
          for (const item of rawHistory) {
            const dec = await decryptMessagePayload(item, welcomeRoom);
            if (welcomeGen !== state.activeSessionGen || state.currentRoom !== welcomeRoom) {
              state.replayingHistory = false;
              return;
            }
            const el = renderMessage(dec);
            noteSeen(dec, el);
          }
          state.replayingHistory = false;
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
      if (data.room && data.room !== state.currentRoom) {
        const bgEntry = state.joinedRooms.get(data.room);
        if (bgEntry && Array.isArray(data.users)) {
          bgEntry.usersCount = data.users.length;
          renderActiveRooms(state.latestRooms);
        }
        break;
      }
      const activeEntry = state.joinedRooms.get(state.currentRoom);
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
      if (data.room && data.room !== state.currentRoom) break;
      addSystem(data.text);
      break;
    case "privacy":
      if (data.room && data.room !== state.currentRoom) {
        if (data.e2ee === false || !data.private) {
          state.roomE2eeKeys.delete(data.room);
        }
        break;
      }
      state.roomPrivate = Boolean(data.private);
      state.roomHasPassword = Boolean(data.hasPassword);
      if (typeof data.e2ee === "boolean") {
        state.roomE2ee = Boolean(data.e2ee);
      } else if (!state.roomPrivate) {
        state.roomE2ee = false;
      }
      if (!state.roomE2ee) {
        state.roomE2eeKeys.delete(state.currentRoom);
      }
      syncLocationHash(state.currentRoom);
      updateRoomAccessControls();
      updateEmptyRoomCard();
      break;
    case "invite-created":
      if (data.room === state.currentRoom && data.invite) copyInviteLink(data.invite);
      break;
    case "invites":
      if (data.room === state.currentRoom) renderInvites(data.invites || []);
      break;
    case "invite-revoked":
      if (data.room === state.currentRoom) send({ type: "list-invites" });
      break;
    case "topic":
      if (data.room && data.room !== state.currentRoom) break;
      state.roomTopic = data.topic || "";
      renderRoomTopic();
      break;
    case "pins": {
      if (data.room && data.room !== state.currentRoom) break;
      const rawPins = Array.isArray(data.pins) ? data.pins : [];
      state.rawPinsByRoom.set(state.currentRoom, rawPins);
      if (!rawPins.some(hasE2eeContent)) {
        state.pinnedMessages = rawPins;
        renderPins();
      } else {
        const pinsGen = state.activeSessionGen;
        const pinsRoom = state.currentRoom;
        enqueueE2eeTask(async () => {
          const decPins = [];
          for (const pin of rawPins) {
            decPins.push(await decryptMessagePayload(pin, pinsRoom));
          }
          if (pinsGen === state.activeSessionGen && state.currentRoom === pinsRoom) {
            state.pinnedMessages = decPins;
            renderPins();
          }
        });
      }
      break;
    }
    case "room-settings":
      if (data.room && data.room !== state.currentRoom) break;
      state.roomSlowModeSeconds = Math.max(0, Number(data.slowModeSeconds || 0));
      state.roomLocked = Boolean(data.locked);
      syncRoomModeUi();
      break;
    case "bans":
      if (data.room && data.room !== state.currentRoom) break;
      state.bannedUsersList = Array.isArray(data.bannedUsers) ? data.bannedUsers : [];
      renderBannedUsers();
      if (state.pendingBansSystemLog) {
        state.pendingBansSystemLog = false;
        addSystem(state.bannedUsersList.length
          ? `Banned users in #${state.currentRoom}: ${state.bannedUsersList.join(", ")}`
          : `No banned users in #${state.currentRoom}.`);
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
      const targetRoom = data.room || state.currentRoom;
      if (!hasE2eeContent(data)) {
        if (targetRoom !== state.currentRoom) {
          handleBackgroundRoomMessage(targetRoom, data);
          break;
        }
        const el = renderMessage(data);
        noteSeen(data, el);
        break;
      }
      const msgGen = state.activeSessionGen;
      enqueueE2eeTask(async () => {
        const dec = await decryptMessagePayload(data, targetRoom);
        if (targetRoom !== state.currentRoom) {
          handleBackgroundRoomMessage(targetRoom, dec);
          return;
        }
        if (msgGen !== state.activeSessionGen) return;
        const el = renderMessage(dec);
        noteSeen(dec, el);
      });
      break;
    }
    case "seen":
      if (data.room && data.room !== state.currentRoom) break;
      applySeenEvent(data.user, data.ids);
      break;
    case "typing":
      if (data.room && data.room !== state.currentRoom) break;
      showTyping(data.from, data.to);
      break;
    default:
      break;
  }
}

async function boot() {
  const frag = parseRoomHash(location.hash);
  const parsedRoom = normalizeRoom(frag.room);
  state.currentRoom = parsedRoom || "general";
  if (frag.key) {
    try {
      await setRoomE2eeKey(state.currentRoom, frag.key, "fragment");
    } catch {
      // ignore invalid fragment key on initial load
    }
  }
  syncLocationHash(state.currentRoom);
  if (dom.roomInput) dom.roomInput.value = state.currentRoom;
  if (dom.sidebarRoomName) dom.sidebarRoomName.textContent = state.currentRoom;
  document.title = `#${state.currentRoom} — Wisp`;

  let room = { open: false };
  try {
    room = await (await fetch(`/room?name=${encodeURIComponent(state.currentRoom)}`)).json();
  } catch (error) {
    room = { open: false };
  }
  const invitePresent = Boolean(new URLSearchParams(location.search).get("invite"));
  if (savedName && parsedRoom && room.open && (!room.private || invitePresent)) {
    state.stayInRoom = true;
    dom.joinScreen.hidden = true;
    dom.chatScreen.hidden = false;
    connection.connect();
    return;
  }
  showJoinScreen();
  if (!parsedRoom) {
    showJoinError("Room names must be 1–30 letters, digits, dashes, or underscores.");
  }
  connection.connect();
}

Object.assign(appActions, {
  connection,
  joinPayload,
  send,
  isConnectionOpen: () => connection.isOpen(),
  switchRoom,
  leaveRoom,
  exitRoom,
  setTarget,
  refreshActiveRooms,
  handleBackgroundRoomMessage,
  openTopicModal,
  openSlowModeModal,
  openE2eeModal,
  reDecryptActiveRoom,
  enableOwnerE2ee,
  startReply,
  startEdit,
  fetchAttachmentResponse,
  downloadAttachment,
  updateSuggestions,
  applySuggestion,
  closeSuggestions,
  syncRoomModeUi,
  markMessageElementSeen
});

bindModalListeners();
bindRenderListeners();
bindComposerListeners();
bindRoomListeners();

renderRoomTopic();
renderPins();
syncEndedExportControls();
closeSearchBar({ clear: true, restoreFocus: false });

applyTheme(localStorage.getItem(THEME_KEY) || "midnight", false);
updateAlertControls();

const savedName = lockedName();
if (savedName) {
  state.me = savedName;
  state.pendingUsername = savedName;
  dom.meLabel.textContent = savedName;
}

boot();

export {
  switchRoom,
  resetToJoinScreen,
  updateSuggestions,
  runSlashCommand,
  setTarget
};
