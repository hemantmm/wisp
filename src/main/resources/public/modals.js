import {
  MAX_SLOW_MODE_SECONDS,
  MAX_TOPIC,
  NOTIFY_KEY,
  ROOM_PATTERN,
  SOUND_MUTED_KEY,
  THEMES,
  THEME_KEY,
  appActions,
  dom,
  formatRoomHash,
  parseRoomHash,
  parseSlowModeInput,
  state,
  syncLocationHash,
  validateRoomPassword
} from "./state.js";

import {
  deriveAndStoreE2eeKey,
  setRoomE2eeKey
} from "./e2ee.js";

export async function openTopicModal() {
  if (!state.joined || (state.myRole !== "owner" && state.myRole !== "moderator")) {
    showToast("Only the room owner or a moderator can change the room topic.", "error");
    return;
  }
  const next = await promptModal({
    title: `Topic for #${state.currentRoom}`,
    message: "Set an agenda, link, or room rule (leave blank to clear).",
    label: "Room topic",
    value: state.roomTopic,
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
  appActions.send({ type: "topic", text: normalized });
}

export async function openSlowModeModal() {
  if (state.myRole !== "owner" && state.myRole !== "moderator") return;
  const raw = await promptModal({
    title: "Slow mode",
    message: `Set a cooldown between messages (1–${MAX_SLOW_MODE_SECONDS} seconds) or "off" to disable. Moderators are exempt.`,
    label: "Cooldown (seconds or off)",
    value: state.roomSlowModeSeconds > 0 ? String(state.roomSlowModeSeconds) : "0",
    placeholder: "e.g. 15 or off",
    confirmLabel: "Save",
    validate: (val) => parseSlowModeInput(val) === null
      ? `Enter "off" or 0–${MAX_SLOW_MODE_SECONDS} seconds.`
      : ""
  });
  if (raw === null) return;
  const seconds = parseSlowModeInput(raw);
  if (seconds !== null) {
    appActions.send({ type: "slow", seconds });
  }
}

export function inviteUrl(token) {
  const url = new URL(location.origin);
  url.searchParams.set("invite", token);
  const keyEntry = state.roomE2ee ? state.roomE2eeKeys.get(state.currentRoom) : null;
  url.hash = keyEntry?.keyB64 ? formatRoomHash(state.currentRoom, keyEntry.keyB64) : state.currentRoom;
  return url.toString();
}

export async function copyInviteLink(token) {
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

export function showToast(message, tone = "info") {
  if (!dom.toastRegion || !message) return;
  while (dom.toastRegion.children.length >= 3) {
    dom.toastRegion.firstElementChild.remove();
  }
  const toast = document.createElement("div");
  toast.className = `toast ${tone}`;
  toast.textContent = message;
  dom.toastRegion.append(toast);
  setTimeout(() => {
    toast.classList.add("leaving");
    setTimeout(() => toast.remove(), 200);
  }, 3200);
}

export function selectedModalLifetime() {
  const picked = document.querySelector("input[name=modal-lifetime]:checked");
  return picked ? picked.value : "1h";
}

export function resetModalRoomPasswordField() {
  if (!dom.modalRoomPassword || !dom.modalToggleRoomPw) return;
  dom.modalRoomPassword.value = "";
  dom.modalRoomPassword.type = "password";
  dom.modalToggleRoomPw.textContent = "Show";
  dom.modalToggleRoomPw.setAttribute("aria-label", "Show password");
}

function containsModalNode(container, target) {
  if (!container || !target) return false;
  if (typeof container.contains === "function") return container.contains(target);
  for (let cur = target; cur; cur = cur.parentElement) {
    if (cur === container) return true;
  }
  return false;
}

function isModalNodeHidden(el, boundary) {
  for (let cur = el; cur; cur = cur.parentElement) {
    if (cur.hidden || (typeof cur.hasAttribute === "function" && cur.hasAttribute("hidden"))) {
      return true;
    }
    if (typeof window !== "undefined" && typeof window.getComputedStyle === "function") {
      const style = window.getComputedStyle(cur);
      if (style.display === "none" || style.visibility === "hidden") {
        return true;
      }
    }
    if (cur === boundary) break;
  }
  return false;
}

function isModalNodeDisabled(el, boundary) {
  if (el.disabled || (typeof el.hasAttribute === "function" && el.hasAttribute("disabled"))) {
    return true;
  }
  for (let cur = el.parentElement; cur && cur !== boundary; cur = cur.parentElement) {
    if (cur.tagName === "FIELDSET" && (cur.disabled || (typeof cur.hasAttribute === "function" && cur.hasAttribute("disabled")))) {
      return true;
    }
  }
  return false;
}

function isModalNodeTabbable(el, boundary) {
  if (isModalNodeHidden(el, boundary) || isModalNodeDisabled(el, boundary)) {
    return false;
  }
  if (el.tagName === "INPUT" && String(el.type || "").toLowerCase() === "hidden") {
    return false;
  }
  const rawTabIndex = typeof el.getAttribute === "function" ? el.getAttribute("tabindex") : null;
  if (rawTabIndex !== null) {
    const parsed = Number.parseInt(rawTabIndex, 10);
    if (Number.isNaN(parsed) || parsed < 0) return false;
  } else if (typeof el.tabIndex === "number" && el.tabIndex < 0) {
    return false;
  }
  return true;
}

function getModalFocusables(dialog) {
  if (!dialog || typeof dialog.querySelectorAll !== "function") return [];
  const candidates = [...dialog.querySelectorAll("a[href], button, input, select, textarea, [tabindex]")];
  const tabbable = candidates.filter((el) => isModalNodeTabbable(el, dialog));
  const checkedRadiosByName = new Map();
  const activeRadiosByName = new Map();
  for (const el of tabbable) {
    if (el.tagName === "INPUT" && String(el.type || "").toLowerCase() === "radio" && el.name) {
      if (el.checked && !checkedRadiosByName.has(el.name)) {
        checkedRadiosByName.set(el.name, el);
      }
      if (el === document.activeElement) {
        activeRadiosByName.set(el.name, el);
      }
    }
  }
  const seenUncheckedRadioNames = new Set();
  return tabbable.filter((el) => {
    if (el.tagName !== "INPUT" || String(el.type || "").toLowerCase() !== "radio" || !el.name) {
      return true;
    }
    if (checkedRadiosByName.has(el.name)) {
      return checkedRadiosByName.get(el.name) === el;
    }
    if (activeRadiosByName.has(el.name)) {
      return activeRadiosByName.get(el.name) === el;
    }
    if (seenUncheckedRadioNames.has(el.name)) {
      return false;
    }
    seenUncheckedRadioNames.add(el.name);
    return true;
  });
}

export function openDialog(options) {
  if (state.activeModalCleanup) {
    state.activeModalCleanup(null);
  }
  const returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  const inputCfg = options.input || null;
  const hasRoomOptions = Boolean(options.roomOptions && dom.modalRoomOptions);
  const defaultConfirmLabel = options.confirmLabel || "Confirm";

  dom.modalTitle.textContent = options.title || "";
  dom.modalMessage.hidden = !options.message;
  dom.modalMessage.textContent = options.message || "";
  dom.modalError.hidden = true;
  dom.modalError.textContent = "";

  dom.modalConfirm.textContent = defaultConfirmLabel;
  dom.modalConfirm.classList.toggle("danger", Boolean(options.danger));
  const hasCancel = options.cancelLabel !== "";
  dom.modalCancel.hidden = !hasCancel;
  dom.modalCancel.textContent = options.cancelLabel || "Cancel";

  dom.modalFieldWrap.hidden = !inputCfg;
  dom.modalInputWrap.classList.remove("has-prefix", "has-toggle");
  dom.modalPrefix.hidden = true;
  dom.modalTogglePw.hidden = true;

  if (inputCfg) {
    dom.modalFieldLabel.textContent = inputCfg.label || "";
    dom.modalInput.type = inputCfg.type || "text";
    dom.modalInput.value = inputCfg.value || "";
    dom.modalInput.placeholder = inputCfg.placeholder || "";
    dom.modalInput.readOnly = Boolean(inputCfg.readOnly);
    if (inputCfg.maxLength) {
      dom.modalInput.maxLength = inputCfg.maxLength;
    } else {
      dom.modalInput.removeAttribute("maxlength");
    }
    if (inputCfg.prefix) {
      dom.modalPrefix.textContent = inputCfg.prefix;
      dom.modalPrefix.hidden = false;
      dom.modalInputWrap.classList.add("has-prefix");
    }
    if (inputCfg.type === "password") {
      dom.modalTogglePw.hidden = false;
      dom.modalTogglePw.textContent = "Show";
      dom.modalTogglePw.setAttribute("aria-label", "Show password");
      dom.modalInputWrap.classList.add("has-toggle");
    }
  }

  if (dom.modalRoomOptions) {
    dom.modalRoomOptions.hidden = !hasRoomOptions;
    if (hasRoomOptions) {
      dom.modalRoomStatus.hidden = true;
      dom.modalRoomStatus.textContent = "";
      dom.modalRoomCreate.hidden = false;
      const defaultRadio = dom.modalRoomCreate.querySelector("input[name=modal-lifetime][value='1h']");
      if (defaultRadio) defaultRadio.checked = true;
      dom.modalMakePrivate.checked = false;
      dom.modalRoomPasswordWrap.hidden = true;
      resetModalRoomPasswordField();
    }
  }

  dom.modalBackdrop.hidden = false;

  return new Promise((resolve) => {
    let roomLookupTimer = null;
    let roomLookupSeq = 0;

    const finish = (result) => {
      if (!state.activeModalCleanup) return;
      state.activeModalCleanup = null;
      clearTimeout(roomLookupTimer);
      roomLookupSeq += 1;
      dom.modalBackdrop.hidden = true;
      if (dom.modalRoomOptions) {
        dom.modalRoomOptions.hidden = true;
        resetModalRoomPasswordField();
      }
      dom.modalForm.removeEventListener("submit", onSubmit);
      dom.modalCancel.removeEventListener("click", onCancel);
      dom.modalBackdrop.removeEventListener("click", onBackdrop);
      dom.modalTogglePw.removeEventListener("click", onTogglePw);
      dom.modalInput.removeEventListener("input", onInput);
      if (hasRoomOptions) {
        dom.modalMakePrivate.removeEventListener("change", onMakePrivateChange);
        dom.modalToggleRoomPw.removeEventListener("click", onToggleRoomPw);
        dom.modalRoomPassword.removeEventListener("input", onRoomPasswordInput);
      }
      document.removeEventListener("keydown", onKeyDown, true);
      if (returnFocus && returnFocus.isConnected) {
        returnFocus.focus();
      }
      resolve(result);
    };

    const setCreateMode = (slug) => {
      dom.modalRoomCreate.hidden = false;
      dom.modalRoomPasswordWrap.hidden = !dom.modalMakePrivate.checked;
      if (dom.modalE2eeWrap) dom.modalE2eeWrap.hidden = !dom.modalMakePrivate.checked;
      dom.modalRoomStatus.hidden = true;
      dom.modalRoomStatus.textContent = "";
      dom.modalConfirm.textContent = slug ? `Create #${slug}` : defaultConfirmLabel;
    };

    const refreshModalRoomOffer = () => {
      if (!hasRoomOptions) return;
      clearTimeout(roomLookupTimer);
      roomLookupSeq += 1;
      const seq = roomLookupSeq;
      const slug = dom.modalInput.value.replace(/^#/, "").trim().toLowerCase();
      if (!ROOM_PATTERN.test(slug)) {
        setCreateMode("");
        return;
      }
      roomLookupTimer = setTimeout(async () => {
        try {
          const resp = await fetch(`/room?name=${encodeURIComponent(slug)}`);
          if (!resp.ok || !state.activeModalCleanup || seq !== roomLookupSeq) return;
          const room = await resp.json();
          if (!state.activeModalCleanup || seq !== roomLookupSeq) return;
          if (room.open) {
            dom.modalRoomCreate.hidden = true;
            dom.modalRoomPasswordWrap.hidden = true;
            if (dom.modalE2eeWrap) dom.modalE2eeWrap.hidden = true;
            dom.modalRoomStatus.hidden = false;
            if (slug === state.currentRoom) {
              dom.modalRoomStatus.textContent = `You are already in #${slug}.`;
            } else if (room.private && room.hasPassword) {
              dom.modalRoomStatus.textContent = `#${slug} is already open and private. You'll be asked for its password.`;
            } else if (room.private) {
              dom.modalRoomStatus.textContent = `#${slug} is already open and invite-only. You'll be asked for an invite link or token.`;
            } else {
              dom.modalRoomStatus.textContent = `#${slug} is already open. Joining will switch you into it.`;
            }
            dom.modalConfirm.textContent = `Join #${slug}`;
          } else {
            setCreateMode(slug);
          }
        } catch {
          if (state.activeModalCleanup && seq === roomLookupSeq) {
            setCreateMode(slug);
          }
        }
      }, 150);
    };

    const onCancel = () => finish(null);
    const onBackdrop = (event) => {
      if (event.target === dom.modalBackdrop) finish(null);
    };
    const onKeyDown = (event) => {
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        finish(null);
        return;
      }
      if (event.key === "Tab" && !event.ctrlKey && !event.metaKey && !event.altKey) {
        const dialog = dom.modalDialog || dom.modalBackdrop;
        const focusables = getModalFocusables(dialog);
        if (focusables.length === 0) {
          event.preventDefault();
          event.stopPropagation();
          return;
        }
        const first = focusables[0];
        const last = focusables[focusables.length - 1];
        const active = document.activeElement;
        if (!containsModalNode(dialog, active) || !focusables.includes(active)) {
          event.preventDefault();
          event.stopPropagation();
          (event.shiftKey ? last : first).focus();
          return;
        }
        if (focusables.length === 1) {
          event.preventDefault();
          event.stopPropagation();
          first.focus();
          return;
        }
        if (event.shiftKey && active === first) {
          event.preventDefault();
          event.stopPropagation();
          last.focus();
        } else if (!event.shiftKey && active === last) {
          event.preventDefault();
          event.stopPropagation();
          first.focus();
        }
      }
    };
    const onInput = () => {
      dom.modalError.hidden = true;
      dom.modalError.textContent = "";
      refreshModalRoomOffer();
    };
    const onRoomPasswordInput = () => {
      dom.modalError.hidden = true;
      dom.modalError.textContent = "";
    };
    const onMakePrivateChange = () => {
      dom.modalError.hidden = true;
      dom.modalError.textContent = "";
      dom.modalRoomPasswordWrap.hidden = !dom.modalMakePrivate.checked;
      if (dom.modalE2eeWrap) {
        dom.modalE2eeWrap.hidden = !dom.modalMakePrivate.checked;
        if (!dom.modalMakePrivate.checked && dom.modalMakeE2ee) dom.modalMakeE2ee.checked = false;
      }
      if (dom.modalMakePrivate.checked) {
        dom.modalRoomPassword.focus();
      } else {
        resetModalRoomPasswordField();
      }
    };
    const onTogglePw = () => {
      const reveal = dom.modalInput.type === "password";
      dom.modalInput.type = reveal ? "text" : "password";
      dom.modalTogglePw.textContent = reveal ? "Hide" : "Show";
      dom.modalTogglePw.setAttribute("aria-label", reveal ? "Hide password" : "Show password");
      dom.modalInput.focus();
    };
    const onToggleRoomPw = () => {
      const reveal = dom.modalRoomPassword.type === "password";
      dom.modalRoomPassword.type = reveal ? "text" : "password";
      dom.modalToggleRoomPw.textContent = reveal ? "Hide" : "Show";
      dom.modalToggleRoomPw.setAttribute("aria-label", reveal ? "Hide password" : "Show password");
      dom.modalRoomPassword.focus();
    };
    const onSubmit = (event) => {
      event.preventDefault();
      if (!inputCfg) {
        finish(true);
        return;
      }
      if (inputCfg.validate) {
        const message = inputCfg.validate(dom.modalInput.value);
        if (message) {
          dom.modalError.hidden = false;
          dom.modalError.textContent = message;
          dom.modalInput.focus();
          return;
        }
      }
      if (hasRoomOptions) {
        const creating = !dom.modalRoomCreate.hidden;
        const privateRoom = creating && dom.modalMakePrivate.checked;
        const e2ee = Boolean(privateRoom && dom.modalMakeE2ee?.checked);
        const password = privateRoom ? dom.modalRoomPassword.value : "";
        if (privateRoom) {
          const pwError = validateRoomPassword(password);
          if (pwError) {
            dom.modalError.hidden = false;
            dom.modalError.textContent = pwError;
            dom.modalRoomPassword.focus();
            return;
          }
        }
        finish({
          room: dom.modalInput.value.replace(/^#/, "").trim().toLowerCase(),
          lifetime: selectedModalLifetime(),
          privateRoom,
          e2ee,
          password
        });
        return;
      }
      finish(dom.modalInput.value);
    };

    state.activeModalCleanup = finish;
    dom.modalForm.addEventListener("submit", onSubmit);
    dom.modalCancel.addEventListener("click", onCancel);
    dom.modalBackdrop.addEventListener("click", onBackdrop);
    dom.modalTogglePw.addEventListener("click", onTogglePw);
    dom.modalInput.addEventListener("input", onInput);
    if (hasRoomOptions) {
      dom.modalMakePrivate.addEventListener("change", onMakePrivateChange);
      dom.modalToggleRoomPw.addEventListener("click", onToggleRoomPw);
      dom.modalRoomPassword.addEventListener("input", onRoomPasswordInput);
    }
    document.addEventListener("keydown", onKeyDown, true);

    requestAnimationFrame(() => {
      if (inputCfg) {
        dom.modalInput.focus();
        if (inputCfg.readOnly) dom.modalInput.select();
      } else {
        dom.modalConfirm.focus();
      }
    });
  });
}

export async function confirmModal(options) {
  return (await openDialog(options)) === true;
}

export function promptModal(options) {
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

export async function openE2eeModal() {
  const entry = state.roomE2eeKeys.get(state.currentRoom);
  const entered = await promptModal({
    title: state.roomE2ee ? `E2EE key for #${state.currentRoom}` : `Unlock E2EE in #${state.currentRoom}`,
    message: entry?.keyB64
      ? `Key active. Copy the #room&key fragment link, or paste a new 256-bit key or passphrase. Link fragment: #${formatRoomHash(state.currentRoom, entry.keyB64)}`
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
    await setRoomE2eeKey(state.currentRoom, candidate, "manual");
  } catch {
    await deriveAndStoreE2eeKey(state.currentRoom, val, "password");
  }
  if (state.roomE2ee) syncLocationHash(state.currentRoom);
  const count = await appActions.reDecryptActiveRoom();
  appActions.syncRoomModeUi();
  showToast(count > 0 ? `Unlocked (${count} messages decrypted).` : "E2EE room key applied.", "success");
}

export function playChime(isWhisper) {
  if (state.soundMuted) return;
  const AudioCtx = window.AudioContext || window.webkitAudioContext;
  if (!AudioCtx) return;
  try {
    if (!state.audioCtx) {
      state.audioCtx = new AudioCtx();
    }
    if (state.audioCtx.state === "suspended") {
      state.audioCtx.resume().catch(() => {});
    }
    const now = state.audioCtx.currentTime;
    const notes = isWhisper ? [587.33, 880] : [659.25, 880];
    notes.forEach((freq, idx) => {
      const osc = state.audioCtx.createOscillator();
      const gain = state.audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(freq, now + idx * 0.08);
      gain.gain.setValueAtTime(0.001, now + idx * 0.08);
      gain.gain.exponentialRampToValueAtTime(0.06, now + idx * 0.08 + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.08 + 0.22);
      osc.connect(gain);
      gain.connect(state.audioCtx.destination);
      osc.start(now + idx * 0.08);
      osc.stop(now + idx * 0.08 + 0.24);
    });
  } catch {
    // ignore audio failures
  }
}

export function notifyIncomingAlert(data, isWhisper, roomName = state.currentRoom) {
  playChime(isWhisper);
  if (!state.notifyEnabled || (!document.hidden && document.hasFocus())) return;
  if (typeof Notification === "undefined" || Notification.permission !== "granted") return;
  const targetRoom = roomName || state.currentRoom;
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
      if (state.joined && targetRoom && targetRoom !== state.currentRoom && state.joinedRooms.has(targetRoom)) {
        appActions.switchRoom(targetRoom);
      }
      note.close();
    };
  } catch {
    // ignore notification errors
  }
}

export function updateAlertControls() {
  if (dom.soundToggle) {
    dom.soundToggle.setAttribute("aria-pressed", String(!state.soundMuted));
    dom.soundToggle.textContent = state.soundMuted ? "Chime: Off" : "Chime: On";
  }
  if (dom.headerMuteBtn) {
    dom.headerMuteBtn.setAttribute("aria-pressed", String(state.soundMuted));
    dom.headerMuteBtn.textContent = state.soundMuted ? "🔕" : "🔔";
    dom.headerMuteBtn.setAttribute("aria-label", state.soundMuted ? "Unmute notification chime" : "Mute notification chime");
    dom.headerMuteBtn.title = state.soundMuted ? "Chime muted (click to unmute)" : "Mute chime";
  }
  if (dom.notifyToggle) {
    const active = state.notifyEnabled && typeof Notification !== "undefined" && Notification.permission === "granted";
    dom.notifyToggle.setAttribute("aria-pressed", String(active));
    dom.notifyToggle.textContent = active ? "Desktop alerts: On" : "Desktop alerts: Off";
  }
}

export function toggleSoundMute() {
  state.soundMuted = !state.soundMuted;
  localStorage.setItem(SOUND_MUTED_KEY, String(state.soundMuted));
  updateAlertControls();
  if (!state.soundMuted) {
    playChime(false);
    showToast("Notification chime enabled.", "info");
  } else {
    showToast("Notification chime muted.", "info");
  }
}

export function applyTheme(rawTheme, persist = true) {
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

export function bindModalListeners() {
  dom.privacyToggle.addEventListener("click", async () => {
    if (state.roomPrivate) {
      const ok = await confirmModal({
        title: `Make #${state.currentRoom} public?`,
        message: "Anyone will be able to join and the room will appear in active channels.",
        confirmLabel: "Make public"
      });
      if (ok) {
        appActions.send({ type: "privacy", private: false });
        showToast(`#${state.currentRoom} is now public.`, "success");
      }
      return;
    }
    const password = await promptModal({
      title: `Make #${state.currentRoom} private`,
      message: "Current members will keep access. New members will need an invite link or this optional password.",
      label: "Room password (optional)",
      type: "password",
      placeholder: "8–128 characters, or leave blank for invite-only",
      maxLength: 128,
      confirmLabel: "Make private",
      validate: validateRoomPassword
    });
    if (password === null) return;
    appActions.send({ type: "privacy", private: true, password });
    showToast(`#${state.currentRoom} is now private.`, "success");
  });

  if (dom.e2eeToggleButton) {
    dom.e2eeToggleButton.addEventListener("click", async () => {
      if (state.myRole !== "owner" || !state.roomPrivate) return;
      if (state.roomE2ee) {
        const ok = await confirmModal({
          title: `Disable E2EE in #${state.currentRoom}?`,
          message: "New messages will be sent without end-to-end encryption.",
          confirmLabel: "Disable E2EE",
          danger: true
        });
        if (ok) {
          appActions.send({ type: "privacy", private: true, e2ee: false });
        }
        return;
      }
      await appActions.enableOwnerE2ee();
    });
  }

  if (dom.roomE2eeBtn) {
    dom.roomE2eeBtn.addEventListener("click", () => openE2eeModal());
  }
  if (dom.roomE2eeBadge) {
    dom.roomE2eeBadge.addEventListener("click", () => openE2eeModal());
  }

  dom.changePasswordButton.addEventListener("click", async () => {
    const password = await promptModal({
      title: state.roomHasPassword ? "Change room password" : "Set room password",
      message: state.roomHasPassword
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
    appActions.send({ type: "privacy", private: true, password });
    showToast(password ? "Room password updated." : "Room password removed.", "success");
  });

  dom.createInviteButton.addEventListener("click", () => appActions.send({ type: "create-invite" }));
  dom.refreshInvitesButton.addEventListener("click", () => appActions.send({ type: "list-invites" }));

  if (dom.endRoomButton) {
    dom.endRoomButton.addEventListener("click", async () => {
      const ok = await confirmModal({
        title: `End #${state.currentRoom} now?`,
        message: "All messages, invite links, and active sessions in this room will be permanently wiped for everyone.",
        confirmLabel: "End room",
        danger: true
      });
      if (ok) {
        appActions.send({ type: "end-room" });
      }
    });
  }

  if (dom.roomLockBtn) {
    dom.roomLockBtn.addEventListener("click", () => {
      if (state.myRole !== "owner" && state.myRole !== "moderator") return;
      appActions.send({ type: state.roomLocked ? "unlock" : "lock" });
    });
  }

  if (dom.roomSlowBtn) {
    dom.roomSlowBtn.addEventListener("click", () => {
      openSlowModeModal();
    });
  }

  if (dom.modalBackdrop) {
    dom.modalBackdrop.hidden = true;
  }
  if (dom.roomTopicBtn) {
    dom.roomTopicBtn.addEventListener("click", openTopicModal);
  }
  if (dom.editTopicBtn) {
    dom.editTopicBtn.addEventListener("click", openTopicModal);
  }

  if (dom.soundToggle) {
    dom.soundToggle.addEventListener("click", toggleSoundMute);
  }
  if (dom.headerMuteBtn) {
    dom.headerMuteBtn.addEventListener("click", toggleSoundMute);
  }
  if (dom.notifyToggle) {
    dom.notifyToggle.addEventListener("click", async () => {
      if (state.notifyEnabled) {
        state.notifyEnabled = false;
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
        state.notifyEnabled = true;
        localStorage.setItem(NOTIFY_KEY, "true");
        showToast("Desktop alerts enabled for whispers and @mentions.", "success");
      } else {
        state.notifyEnabled = false;
        localStorage.setItem(NOTIFY_KEY, "false");
        showToast("Notification permission was not granted.", "info");
      }
      updateAlertControls();
    });
  }

  for (const btn of document.querySelectorAll("[data-theme-choice]")) {
    btn.addEventListener("click", () => applyTheme(btn.dataset.themeChoice));
  }
}
