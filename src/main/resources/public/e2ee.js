import {
  E2EE_AAD_PREFIX,
  E2EE_IV_BYTES,
  E2EE_KEY_BYTES,
  E2EE_PBKDF2_ITERATIONS,
  E2EE_PREFIX,
  E2EE_SALT_PREFIX,
  messageKind,
  normalizeRoom,
  sameName,
  state
} from "./state.js";

export function isE2eeSupported() {
  return typeof crypto !== "undefined" && Boolean(crypto.subtle) && typeof crypto.getRandomValues === "function";
}

export function bytesToB64u(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function b64uToBytes(str) {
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

export function isE2eeEnvelope(text) {
  return typeof text === "string" && text.startsWith(E2EE_PREFIX);
}

export function hasE2eeContent(data) {
  return Boolean(data && !data.deleted && (isE2eeEnvelope(data.text) || isE2eeEnvelope(data.reply?.text)));
}

export async function importRawE2eeKey(keyBytes, source = "manual") {
  if (!isE2eeSupported()) {
    throw new Error("WebCrypto is unavailable in this browser context.");
  }
  if (!(keyBytes instanceof Uint8Array) || keyBytes.length !== E2EE_KEY_BYTES) {
    throw new Error("Room key must be 256 bits.");
  }
  const cryptoKey = await crypto.subtle.importKey("raw", keyBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
  return { keyBytes, keyB64: bytesToB64u(keyBytes), cryptoKey, source };
}

export async function setRoomE2eeKey(roomName, rawKeyOrB64, source = "manual") {
  const room = normalizeRoom(roomName) || "general";
  const keyBytes = rawKeyOrB64 instanceof Uint8Array ? rawKeyOrB64 : b64uToBytes(rawKeyOrB64);
  const entry = await importRawE2eeKey(keyBytes, source);
  state.roomE2eeKeys.set(room, entry);
  return entry;
}

export async function ensureRandomE2eeKey(roomName, source = "generated") {
  const room = normalizeRoom(roomName) || "general";
  if (state.roomE2eeKeys.has(room)) return state.roomE2eeKeys.get(room);
  if (!isE2eeSupported()) return null;
  const keyBytes = crypto.getRandomValues(new Uint8Array(E2EE_KEY_BYTES));
  return setRoomE2eeKey(room, keyBytes, source);
}

export async function deriveAndStoreE2eeKey(roomName, passphrase, source = "password") {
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

export function buildE2eeAad(roomName, kind, from, to = "") {
  const room = normalizeRoom(roomName) || "general";
  const normKind = String(kind || "").toLowerCase() === "pm" ? "pm" : "chat";
  const fromLower = String(from || "").trim().toLowerCase();
  const toLower = normKind === "pm" ? String(to || "").trim().toLowerCase() : "";
  return new TextEncoder().encode(`${E2EE_AAD_PREFIX}|${room}|${normKind}|${fromLower}|${toLower}`);
}

export async function encryptE2eeText(roomName, kind, from, to, plaintext) {
  const entry = state.roomE2eeKeys.get(normalizeRoom(roomName) || "general");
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

export async function decryptE2eeEnvelope(roomName, kind, from, to, envelope) {
  const entry = state.roomE2eeKeys.get(normalizeRoom(roomName) || "general");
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

export async function decryptE2eeReply(roomName, outerKind, outerFrom, outerTo, replyFrom, replyText) {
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

export async function decryptMessagePayload(rawData, targetRoom = state.currentRoom) {
  if (!hasE2eeContent(rawData)) {
    return rawData;
  }
  const msgRoom = rawData.room || targetRoom || state.currentRoom;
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

export function enqueueE2eeTask(fn) {
  const next = state.e2eeTaskChain.then(fn, fn);
  state.e2eeTaskChain = next.catch(() => {});
  return next;
}
