const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const crypto = require("node:crypto");

const PUBLIC_DIR = path.resolve(__dirname, "../../main/resources/public");
const INDEX_HTML_PATH = path.join(PUBLIC_DIR, "index.html");
const INDEX_HTML = fs.readFileSync(INDEX_HTML_PATH, "utf8");

function transformEsModuleSource(source) {
  const exported = [];
  const registerExport = (localName, exportedName = localName) => {
    exported.push([localName, exportedName]);
  };

  let transformed = source.replace(
    /^[ \t]*import\s*\*?\s*(?:as\s+([A-Za-z_$][\w$]*)\s*)?from\s*["']([^"']+)["'];?/gm,
    (_m, ns, spec) => `const ${ns} = __import(${JSON.stringify(spec)});`
  );

  transformed = transformed.replace(
    /^[ \t]*import\s*\{([^}]+)\}\s*from\s*["']([^"']+)["'];?/gm,
    (_m, specList, spec) => {
      const destructured = specList
        .split(",")
        .map((part) => part.trim())
        .filter(Boolean)
        .map((part) => {
          const aliasMatch = part.match(/^([A-Za-z_$][\w$]*)\s+as\s+([A-Za-z_$][\w$]*)$/);
          return aliasMatch ? `${aliasMatch[1]}: ${aliasMatch[2]}` : part;
        })
        .join(", ");
      return `const { ${destructured} } = __import(${JSON.stringify(spec)});`;
    }
  );

  transformed = transformed.replace(
    /^[ \t]*export\s+(async\s+)?function\s+([A-Za-z_$][\w$]*)\s*\(/gm,
    (_m, asyncKw, name) => {
      registerExport(name);
      return `${asyncKw || ""}function ${name}(`;
    }
  );

  transformed = transformed.replace(
    /^[ \t]*export\s+(const|let|var)\s+([A-Za-z_$][\w$]*)\b/gm,
    (_m, decl, name) => {
      registerExport(name);
      return `${decl} ${name}`;
    }
  );

  transformed = transformed.replace(
    /^[ \t]*export\s*\{([^}]+)\}\s*;?/gm,
    (_m, specList) => {
      for (const rawPart of specList.split(",")) {
        const part = rawPart.trim();
        if (!part) continue;
        const aliasMatch = part.match(/^([A-Za-z_$][\w$]*)\s+as\s+([A-Za-z_$][\w$]*)$/);
        if (aliasMatch) {
          registerExport(aliasMatch[1], aliasMatch[2]);
        } else {
          registerExport(part, part);
        }
      }
      return "";
    }
  );

  const exportDescriptors = exported
    .map(
      ([localName, exportedName]) =>
        `Object.defineProperty(__exports, ${JSON.stringify(exportedName)}, { enumerable: true, get: () => ${localName} });`
    )
    .join("\n");

  return `${transformed}\n${exportDescriptors}`;
}

function loadEsModule(relPath, sandbox, cache = new Map(), stack = []) {
  const normalized = path.posix.normalize(relPath.replace(/^\/+/, ""));
  if (cache.has(normalized)) {
    return cache.get(normalized);
  }
  if (stack.includes(normalized)) {
    throw new Error(`Circular ES module import detected: ${[...stack, normalized].join(" -> ")}`);
  }
  const fullPath = path.join(PUBLIC_DIR, normalized);
  const raw = fs.readFileSync(fullPath, "utf8");
  const exportsObj = {};
  cache.set(normalized, exportsObj);

  const localImport = (specifier) => {
    if (!specifier.startsWith("./") && !specifier.startsWith("../")) {
      throw new Error(`Unsupported bare module specifier in ${normalized}: ${specifier}`);
    }
    const dir = path.posix.dirname(normalized);
    const target = dir === "." ? specifier : path.posix.join(dir, specifier);
    return loadEsModule(target, sandbox, cache, [...stack, normalized]);
  };

  const wrapped = `(function(__import, __exports) {\n"use strict";\n${transformEsModuleSource(raw)}\n})`;
  const factory = vm.runInContext(wrapped, sandbox, { filename: normalized });
  factory(localImport, exportsObj);
  return exportsObj;
}

function toAttrName(prop) {
  return "data-" + prop.replace(/[A-Z]/g, (m) => "-" + m.toLowerCase());
}

function toPropName(attr) {
  return attr.slice(5).replace(/-([a-z])/g, (_, ch) => ch.toUpperCase());
}

function matchSelector(el, selector) {
  const parts = selector.trim().split(/\s+/);
  if (parts.length > 1) {
    const last = parts[parts.length - 1];
    if (!matchSimple(el, last)) return false;
    let cur = el.parentElement;
    for (let i = parts.length - 2; i >= 0; i--) {
      if (parts[i] === ">") continue;
      while (cur && !matchSimple(cur, parts[i])) {
        cur = cur.parentElement;
      }
      if (!cur) return false;
      cur = cur.parentElement;
    }
    return true;
  }
  return matchSimple(el, selector.trim());
}

function matchSimple(el, sel) {
  if (!el || el.nodeType !== 1) return false;
  if (sel.endsWith(":hover") && !el.hovered) return false;
  if (sel.endsWith(":focus-within")) {
    let focused = el.ownerDocument.activeElement;
    while (focused && focused !== el) focused = focused.parentElement;
    if (!focused) return false;
  }
  let rest = sel;
  if (rest.startsWith(":scope")) {
    rest = rest.slice(":scope".length).trim();
  }
  const tagMatch = rest.match(/^[a-zA-Z0-9]+/);
  if (tagMatch) {
    if (el.tagName.toLowerCase() !== tagMatch[0].toLowerCase()) return false;
    rest = rest.slice(tagMatch[0].length);
  }
  const idMatch = rest.match(/#([A-Za-z0-9_-]+)/);
  if (idMatch) {
    if (el.id !== idMatch[1]) return false;
    rest = rest.replace(idMatch[0], "");
  }
  const attrMatches = [...rest.matchAll(/\[([^\]=~]+)(?:=(?:"([^"]*)"|'([^']*)'|([^\]]*)))?\]/g)];
  for (const m of attrMatches) {
    const attrName = m[1];
    const expected = m[2] ?? m[3] ?? m[4];
    if (attrName === "checked") {
      if (!el.checked) return false;
    } else {
      const actual = el.getAttribute(attrName);
      if (actual === null || actual === undefined) return false;
      if (expected !== undefined && actual !== expected) return false;
    }
    rest = rest.replace(m[0], "");
  }
  const classMatches = [...rest.matchAll(/\.([A-Za-z0-9_-]+)/g)];
  for (const m of classMatches) {
    if (!el.classList.contains(m[1])) return false;
  }
  return true;
}

class MockNode {
  constructor(nodeType, text = "") {
    this.nodeType = nodeType;
    this._text = text;
    this.parentElement = null;
    this.childNodes = [];
  }

  get textContent() {
    if (this.nodeType === 3) return this._text;
    return this.childNodes.map((c) => c.textContent).join("");
  }

  set textContent(val) {
    this._text = String(val ?? "");
    if (this.nodeType === 1) {
      this.childNodes = this._text ? [new MockNode(3, this._text)] : [];
      if (this.childNodes[0]) this.childNodes[0].parentElement = this;
    }
  }

  get isConnected() {
    let cur = this;
    while (cur) {
      if (cur._isRoot) return true;
      cur = cur.parentElement;
    }
    return false;
  }

  remove() {
    if (!this.parentElement) return;
    const siblings = this.parentElement.childNodes;
    const idx = siblings.indexOf(this);
    if (idx >= 0) siblings.splice(idx, 1);
    this.parentElement = null;
  }
}

class MockElement extends MockNode {
  constructor(tagName, ownerDoc) {
    super(1);
    this.tagName = tagName.toUpperCase();
    this.ownerDocument = ownerDoc;
    this.attributes = new Map();
    this.listeners = new Map();
    this.hidden = false;
    this.disabled = false;
    this.checked = false;
    this.readOnly = false;
    this.value = "";
    this.type = "";
    this.title = "";
    this.scrollTop = 0;
    this.scrollHeight = 500;
    this.clientHeight = 500;
    this._classes = new Set();
    const styleBacking = {};
    this.style = new Proxy(styleBacking, {
      get(target, prop) {
        if (prop === "setProperty") return (k, v) => { target[k] = v; };
        if (prop === "removeProperty") return (k) => { delete target[k]; };
        return target[prop] || "";
      },
      set(target, prop, val) {
        target[prop] = val;
        return true;
      }
    });
    const el = this;
    this.classList = {
      add(...names) { names.filter(Boolean).forEach((n) => el._classes.add(n)); },
      remove(...names) { names.forEach((n) => el._classes.delete(n)); },
      contains(name) { return el._classes.has(name); },
      toggle(name, force) {
        const next = force === undefined ? !el._classes.has(name) : Boolean(force);
        if (next) el._classes.add(name);
        else el._classes.delete(name);
        return next;
      }
    };
    this.dataset = new Proxy({}, {
      get(_, prop) {
        return el.attributes.get(toAttrName(String(prop)));
      },
      set(_, prop, val) {
        el.attributes.set(toAttrName(String(prop)), String(val));
        return true;
      },
      deleteProperty(_, prop) {
        el.attributes.delete(toAttrName(String(prop)));
        return true;
      }
    });
  }

  get id() { return this.attributes.get("id") || ""; }
  set id(v) { this.setAttribute("id", v); }

  get className() { return [...this._classes].join(" "); }
  set className(v) {
    this._classes = new Set(String(v || "").split(/\s+/).filter(Boolean));
  }

  get children() { return this.childNodes.filter((n) => n.nodeType === 1); }
  get firstChild() { return this.childNodes[0] || null; }
  get firstElementChild() { return this.children[0] || null; }
  get nextSibling() {
    if (!this.parentElement) return null;
    const list = this.parentElement.childNodes;
    const idx = list.indexOf(this);
    return idx >= 0 ? (list[idx + 1] || null) : null;
  }
  get previousElementSibling() {
    if (!this.parentElement) return null;
    const list = this.parentElement.children;
    const idx = list.indexOf(this);
    return idx > 0 ? list[idx - 1] : null;
  }
  get nextElementSibling() {
    if (!this.parentElement) return null;
    const list = this.parentElement.children;
    const idx = list.indexOf(this);
    return idx >= 0 ? (list[idx + 1] || null) : null;
  }

  setAttribute(name, value) {
    this.attributes.set(name, String(value));
    if (name === "id") this.ownerDocument._byId.set(String(value), this);
    if (name === "class") this.className = value;
  }

  getAttribute(name) {
    if (name === "class") return this.className;
    if (name === "type" && this.type) return this.type;
    if (name === "name" && this.name) return this.name;
    return this.attributes.has(name) ? this.attributes.get(name) : null;
  }

  removeAttribute(name) {
    this.attributes.delete(name);
  }

  _adopt(node) {
    const child = typeof node === "string" ? new MockNode(3, node) : node;
    if (child.parentElement) child.remove();
    child.parentElement = this;
    return child;
  }

  append(...nodes) {
    for (const n of nodes) this.childNodes.push(this._adopt(n));
  }

  prepend(...nodes) {
    const adopted = nodes.map((n) => this._adopt(n));
    this.childNodes.unshift(...adopted);
  }

  insertBefore(newNode, refNode) {
    if (!refNode) {
      this.append(newNode);
      return newNode;
    }
    const idx = this.childNodes.indexOf(refNode);
    if (idx < 0) {
      this.append(newNode);
      return newNode;
    }
    this.childNodes.splice(idx, 0, this._adopt(newNode));
    return newNode;
  }

  insertAdjacentElement(pos, el) {
    if (!this.parentElement) return el;
    const list = this.parentElement.childNodes;
    const idx = list.indexOf(this);
    if (pos === "afterend" && idx >= 0) {
      list.splice(idx + 1, 0, this.parentElement._adopt(el));
    }
    return el;
  }

  replaceChildren(...nodes) {
    for (const c of this.childNodes) c.parentElement = null;
    this.childNodes = [];
    this.append(...nodes);
  }

  replaceWith(other) {
    if (!this.parentElement) return;
    const list = this.parentElement.childNodes;
    const idx = list.indexOf(this);
    if (idx >= 0) {
      list[idx] = this.parentElement._adopt(other);
      this.parentElement = null;
    }
  }

  querySelectorAll(selector) {
    const subs = selector.split(",").map((s) => s.trim()).filter(Boolean);
    const directSubs = subs.filter((s) => s.startsWith(":scope >")).map((s) => s.slice(":scope >".length).trim());
    const deepSubs = subs.filter((s) => !s.startsWith(":scope >"));
    const results = [];
    const walk = (node) => {
      for (const child of node.children) {
        const matchedDirect = node === this && directSubs.some((target) => matchSimple(child, target));
        const matchedDeep = deepSubs.some((target) => matchSelector(child, target));
        if ((matchedDirect || matchedDeep) && !results.includes(child)) {
          results.push(child);
        }
        walk(child);
      }
    };
    walk(this);
    return results;
  }

  querySelector(selector) {
    return this.querySelectorAll(selector)[0] || null;
  }

  closest(selector) {
    const subs = selector.split(",").map((s) => s.trim());
    let cur = this;
    while (cur && cur.nodeType === 1) {
      if (subs.some((s) => matchSelector(cur, s))) return cur;
      cur = cur.parentElement;
    }
    return null;
  }

  contains(target) {
    for (let cur = target; cur; cur = cur.parentElement) {
      if (cur === this) return true;
    }
    return false;
  }

  addEventListener(type, fn) {
    if (!this.listeners.has(type)) this.listeners.set(type, []);
    this.listeners.get(type).push(fn);
  }

  removeEventListener(type, fn) {
    const list = this.listeners.get(type);
    if (!list) return;
    const idx = list.indexOf(fn);
    if (idx >= 0) list.splice(idx, 1);
  }

  dispatchEvent(event) {
    if (event.type === "mouseenter") this.hovered = true;
    if (event.type === "mouseleave") this.hovered = false;
    event.target = event.target || this;
    event.preventDefault = event.preventDefault || (() => {});
    event.stopPropagation = event.stopPropagation || (() => {});
    for (const fn of [...(this.listeners.get(event.type) || [])]) {
      fn(event);
    }
  }

  click() { this.dispatchEvent({ type: "click" }); }
  focus() { this.ownerDocument.activeElement = this; }
  select() {}
  scrollIntoView(options) { this.lastScrollOptions = options; }
  setRangeText(text, start, end) {
    this.value = this.value.slice(0, start) + text + this.value.slice(end);
    this.selectionStart = this.selectionEnd = start + text.length;
  }
  scrollTo() {}
  requestSubmit() { this.dispatchEvent({ type: "submit" }); }
  getBoundingClientRect() { return { top: 0, bottom: 100 }; }
}

function createHarness(options = {}) {
  const doc = {
    _byId: new Map(),
    _listeners: new Map(),
    hidden: false,
    visibilityState: "visible",
    title: "",
    activeElement: null,
    hasFocus: () => true,
    createElement(tag) { return new MockElement(tag, this); },
    createTextNode(text) { return new MockNode(3, text); },
    getElementById(id) { return this._byId.get(id) || null; },
    querySelector(sel) { return this.documentElement.querySelector(sel); },
    querySelectorAll(sel) { return this.documentElement.querySelectorAll(sel); },
    addEventListener(type, fn) {
      if (!this._listeners.has(type)) this._listeners.set(type, []);
      this._listeners.get(type).push(fn);
    },
    removeEventListener(type, fn) {
      const list = this._listeners.get(type);
      if (!list) return;
      const idx = list.indexOf(fn);
      if (idx >= 0) list.splice(idx, 1);
    },
    dispatchEvent(event) {
      event.target = event.target || this;
      event.preventDefault = event.preventDefault || (() => {});
      event.stopPropagation = event.stopPropagation || (() => {});
      for (const fn of [...(this._listeners.get(event.type) || [])]) {
        fn(event);
      }
    }
  };
  const root = new MockElement("html", doc);
  root._isRoot = true;
  doc.documentElement = root;
  const body = new MockElement("body", doc);
  doc.body = body;
  root.append(body);

  const idTags = [...INDEX_HTML.matchAll(/<([a-z0-9]+)([^>]*\sid="([^"]+)"[^>]*)>/gi)];
  for (const [, tag, attrs, id] of idTags) {
    const el = doc.createElement(tag);
    el.id = id;
    if (id === "modal-input-wrap") el.classList.add("modal-input-wrap");
    const filterMatch = attrs.match(/\sdata-filter="([^"]+)"/i);
    if (filterMatch) {
      el.dataset.filter = filterMatch[1];
      el.classList.add("filter-chip");
    }
    const pressedMatch = attrs.match(/\saria-pressed="([^"]+)"/i);
    if (pressedMatch) {
      el.setAttribute("aria-pressed", pressedMatch[1]);
    }
    if (/(?:^|\s)hidden(?:\s|$)/i.test(attrs)) {
      el.hidden = true;
    }
    const typeMatch = attrs.match(/\stype="([^"]+)"/i);
    if (typeMatch) {
      el.type = typeMatch[1];
    }
    body.append(el);
  }
  const filterChipsHost = doc.getElementById("filter-chips");
  if (filterChipsHost) {
    for (const id of ["filter-all", "filter-whispers", "filter-mentions", "filter-links"]) {
      const btn = doc.getElementById(id);
      if (btn) filterChipsHost.append(btn);
    }
  }
  const modalInputWrap = doc.createElement("div");
  modalInputWrap.className = "modal-input-wrap";
  doc.getElementById("modal-field-wrap").append(modalInputWrap);
  modalInputWrap.append(
    doc.getElementById("modal-prefix"),
    doc.getElementById("modal-input"),
    doc.getElementById("modal-toggle-pw")
  );
  const modalRoomPasswordWrap = doc.getElementById("modal-room-password-wrap");
  modalRoomPasswordWrap.append(
    doc.getElementById("modal-room-password"),
    doc.getElementById("modal-toggle-room-pw")
  );
  const modalE2eeWrap = doc.getElementById("modal-e2ee-wrap");
  modalE2eeWrap.append(doc.getElementById("modal-make-e2ee"));
  const modalRoomCreate = doc.getElementById("modal-room-create");

  const composerSendBtn = doc.createElement("button");
  composerSendBtn.type = "submit";
  doc.getElementById("composer").append(composerSendBtn);

  const modalDefaultRadio = doc.createElement("input");
  modalDefaultRadio.type = "radio";
  modalDefaultRadio.name = "modal-lifetime";
  modalDefaultRadio.value = "1h";
  modalDefaultRadio.checked = true;
  modalRoomCreate.append(modalDefaultRadio);
  const modalDayRadio = doc.createElement("input");
  modalDayRadio.type = "radio";
  modalDayRadio.name = "modal-lifetime";
  modalDayRadio.value = "24h";
  const modalLastRadio = doc.createElement("input");
  modalLastRadio.type = "radio";
  modalLastRadio.name = "modal-lifetime";
  modalLastRadio.value = "last";
  modalRoomCreate.append(
    modalDayRadio,
    modalLastRadio,
    doc.getElementById("modal-make-private"),
    modalE2eeWrap
  );
  doc.getElementById("modal-room-options").append(
    doc.getElementById("modal-room-status"),
    modalRoomCreate,
    modalRoomPasswordWrap
  );
  doc.getElementById("modal-form").append(
    doc.getElementById("modal-field-wrap"),
    doc.getElementById("modal-room-options"),
    doc.getElementById("modal-error"),
    doc.getElementById("modal-cancel"),
    doc.getElementById("modal-confirm")
  );
  doc.getElementById("modal-dialog").append(
    doc.getElementById("modal-title"),
    doc.getElementById("modal-message"),
    doc.getElementById("modal-form")
  );
  doc.getElementById("modal-backdrop").append(doc.getElementById("modal-dialog"));

  const joinDefaultRadio = doc.createElement("input");
  joinDefaultRadio.type = "radio";
  joinDefaultRadio.name = "lifetime";
  joinDefaultRadio.value = "1h";
  joinDefaultRadio.checked = true;
  doc.getElementById("lifetime").append(joinDefaultRadio);

  const sockets = [];
  class MockWebSocket {
    static CONNECTING = 0;
    static OPEN = 1;
    static CLOSING = 2;
    static CLOSED = 3;
    constructor(url) {
      this.url = url;
      this.readyState = MockWebSocket.CONNECTING;
      this.sent = [];
      this.listeners = new Map();
      sockets.push(this);
    }
    addEventListener(type, fn) {
      if (!this.listeners.has(type)) this.listeners.set(type, []);
      this.listeners.get(type).push(fn);
    }
    send(raw) {
      this.sent.push(JSON.parse(raw));
    }
    close() {
      this.readyState = MockWebSocket.CLOSED;
      this._emit("close", {});
    }
    _open() {
      this.readyState = MockWebSocket.OPEN;
      this._emit("open", {});
    }
    _receive(obj) {
      this._emit("message", { data: JSON.stringify(obj) });
    }
    _emit(type, event) {
      for (const fn of [...(this.listeners.get(type) || [])]) fn(event);
    }
  }

  const observers = [];
  class MockIntersectionObserver {
    constructor(cb) {
      this.cb = cb;
      this.observed = new Set();
      observers.push(this);
    }
    observe(el) { this.observed.add(el); }
    unobserve(el) { this.observed.delete(el); }
    disconnect() { this.observed.clear(); }
    trigger(elements) {
      this.cb(elements.map((target) => ({ target, isIntersecting: true })));
    }
  }

  const store = new Map(Object.entries(options.storage || {}));
  const localStorage = {
    getItem(k) { return store.has(k) ? store.get(k) : null; },
    setItem(k, v) { store.set(k, String(v)); },
    removeItem(k) { store.delete(k); }
  };

  const timers = new Set();
  const intervals = new Set();
  let cleaned = false;
  let currentHash = options.hash || "#general";
  const locationObj = {
    protocol: "http:",
    host: "localhost:8080",
    origin: "http://localhost:8080",
    href: options.href || "http://localhost:8080/#general",
    get hash() { return currentHash; },
    set hash(v) {
      const s = String(v || "");
      currentHash = !s || s.startsWith("#") ? s : `#${s}`;
    },
    search: options.search || ""
  };

  const fetchMock = options.fetch || (async (url) => {
    if (String(url).startsWith("/room?")) {
      const name = new URL(url, "http://localhost").searchParams.get("name");
      return { ok: true, json: async () => ({ room: name, open: false }) };
    }
    return { ok: true, json: async () => [] };
  });

  const downloads = [];
  const objectUrls = new Map();
  let nextBlobId = 1;
  class MockBlob {
    constructor(parts, opts = {}) {
      this.parts = parts;
      this.type = opts.type || "";
      this.text = parts.map((p) => String(p)).join("");
    }
  }
  class MockURL extends URL {
    static createObjectURL(blob) {
      const url = `blob:wisp-test-${nextBlobId++}`;
      objectUrls.set(url, blob);
      return url;
    }
    static revokeObjectURL(url) {
      objectUrls.delete(url);
    }
  }
  const origCreateElement = doc.createElement.bind(doc);
  doc.createElement = (tag) => {
    const el = origCreateElement(tag);
    if (String(tag).toLowerCase() === "a") {
      const origClick = el.click.bind(el);
      el.click = () => {
        if (el.download) {
          const blob = objectUrls.get(el.href);
          downloads.push({
            download: el.download,
            href: el.href,
            content: blob ? blob.text : null,
            type: blob ? blob.type : null
          });
        }
        origClick();
      };
    }
    return el;
  };

  const windowListeners = new Map();
  const sandbox = {
    console,
    Date,
    Math,
    Number,
    String,
    Boolean,
    Array,
    Object,
    Map,
    Set,
    RegExp,
    Error,
    Promise,
    JSON,
    Blob: MockBlob,
    URL: MockURL,
    URLSearchParams,
    AbortController,
    Uint8Array,
    TextEncoder,
    TextDecoder,
    btoa,
    atob,
    document: doc,
    localStorage,
    location: locationObj,
    history: {
      replaceState(_s, _t, url) {
        locationObj.href = String(url);
        locationObj.search = new URL(String(url)).search;
      }
    },
    CSS: { escape: (v) => String(v).replace(/[^A-Za-z0-9_-]/g, "\\$&") },
    HTMLElement: MockElement,
    WebSocket: MockWebSocket,
    IntersectionObserver: MockIntersectionObserver,
    fetch: fetchMock,
    crypto: {
      randomUUID: () => crypto.randomUUID(),
      getRandomValues: (arr) => crypto.webcrypto.getRandomValues(arr),
      subtle: crypto.webcrypto.subtle
    },
    requestAnimationFrame: (fn) => { fn(); return 1; },
    setTimeout(fn, ms) {
      if (cleaned) return 0;
      const id = global.setTimeout(() => { timers.delete(id); fn(); }, ms);
      timers.add(id);
      return id;
    },
    clearTimeout(id) { timers.delete(id); global.clearTimeout(id); },
    setInterval(fn, ms) {
      if (cleaned) return 0;
      const id = global.setInterval(fn, ms);
      intervals.add(id);
      return id;
    },
    clearInterval(id) { intervals.delete(id); global.clearInterval(id); },
    navigator: { clipboard: { writeText: async () => {} } },
    addEventListener(type, fn) {
      if (!windowListeners.has(type)) windowListeners.set(type, []);
      windowListeners.get(type).push(fn);
    }
  };
  sandbox.window = sandbox;
  sandbox.globalThis = sandbox;

  vm.createContext(sandbox);
  const moduleCache = new Map();
  for (const [tag, src] of INDEX_HTML.matchAll(/<script\b[^>]*\bsrc="\/([^"]+)"[^>]*>/g)) {
    if (/\btype=["']module["']/i.test(tag)) {
      const exportsObj = loadEsModule(src, sandbox, moduleCache);
      Object.assign(sandbox, exportsObj);
    } else {
      const script = fs.readFileSync(path.join(PUBLIC_DIR, src), "utf8");
      vm.runInContext(script, sandbox, { filename: src });
    }
  }
  const stateMod = moduleCache.get("state.js");
  if (stateMod) {
    sandbox.MAX_RENDERED_MESSAGES = stateMod.MAX_RENDERED_MESSAGES;
    sandbox.pendingSeen = stateMod.state.pendingSeen;
    sandbox.sentSeenIds = stateMod.state.sentSeenIds;
    sandbox.visibleMessageEls = stateMod.state.visibleMessageEls;
    Object.defineProperty(sandbox, "maxRenderedMessages", {
      configurable: true,
      get: () => stateMod.state.maxRenderedMessages,
      set: (value) => {
        stateMod.state.maxRenderedMessages = value;
      }
    });
  }

  return {
    sandbox,
    modules: moduleCache,
    doc,
    sockets,
    observers,
    downloads,
    location: locationObj,
    cleanup() {
      cleaned = true;
      for (const id of timers) global.clearTimeout(id);
      for (const id of intervals) global.clearInterval(id);
      timers.clear();
      intervals.clear();
    }
  };
}

test("reconnects to the current room and ignores events from the previous socket", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((resolve) => setImmediate(resolve));
    const first = env.sockets[0];
    first._open();
    const originalJoin = first.sent.find((message) => message.type === "join");
    assert.equal(originalJoin.room, "general");
    assert.equal(originalJoin.resume, true);
    assert.equal("lifetime" in originalJoin, false);

    let retry;
    const schedule = env.sandbox.setTimeout;
    env.sandbox.setTimeout = (callback, delay) => {
      if (delay !== 400) return schedule(callback, delay);
      retry = callback;
      return 1;
    };
    first.close();
    assert.equal(typeof retry, "function");
    retry();
    const second = env.sockets[1];
    second._open();
    assert.deepEqual(second.sent, [originalJoin]);

    first._receive({ type: "replaced", room: "general" });
    assert.equal(second.readyState, env.sandbox.WebSocket.OPEN);
    second._receive({ type: "replaced", room: "general" });
    assert.equal(second.readyState, env.sandbox.WebSocket.CLOSED);
  } finally {
    env.cleanup();
  }
});

test("renders markdown, escapes raw HTML, trims URLs, and handles @mentions", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "member" },
      history: []
    });

    ws._receive({
      type: "chat",
      id: "m1",
      from: "bob",
      fromRole: "member",
      text: "Hi @alice and @bob! **bold** and *italic* `code` <script>alert(1)</script> (see https://en.wikipedia.org/wiki/Java_(programming_language)).\n```js\nconst x = 1;\n```",
      time: "2026-12-17T12:00:00Z"
    });

    const msgEl = env.doc.getElementById("messages").querySelector('[data-id="m1"]');
    assert.ok(msgEl);
    assert.equal(msgEl.classList.contains("mentioned"), true);

    const body = msgEl.querySelector(":scope > .body");
    const mentions = body.querySelectorAll("button.mention");
    assert.equal(mentions.length, 2);
    assert.equal(mentions[0].textContent, "@alice");
    assert.equal(mentions[0].classList.contains("self"), true);
    assert.equal(mentions[1].textContent, "@bob");
    assert.equal(mentions[1].classList.contains("self"), false);

    // Raw HTML tags stay plain text, never instantiated as <script> elements
    assert.equal(body.querySelectorAll("script").length, 0);
    assert.ok(body.textContent.includes("<script>alert(1)</script>"));

    // Markdown elements and trimmed Wikipedia URL with balanced parentheses
    assert.equal(body.querySelectorAll("strong").length, 1);
    assert.equal(body.querySelectorAll("em").length, 1);
    assert.equal(body.querySelectorAll("pre").length, 1);
    assert.ok(body.querySelectorAll("code").length >= 2);
    const link = body.querySelector("a");
    assert.ok(link);
    assert.equal(link.href, "https://en.wikipedia.org/wiki/Java_(programming_language)");

    // Clicking @bob switches composer into whisper mode targeting bob
    mentions[1].click();
    assert.equal(env.doc.getElementById("composer").classList.contains("whispering"), true);
    assert.equal(env.doc.getElementById("whisper-chip-label").textContent, "Whispering to @bob");
  } finally {
    env.cleanup();
  }
});

test("batches seen receipts via IntersectionObserver and updates DOM receipts", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();

    const history = [];
    for (let i = 1; i <= 35; i++) {
      history.push({ id: `h-${i}`, type: "chat", from: "bob", text: `msg ${i}`, time: "2026-12-17T12:00:00Z" });
    }
    history.push({ id: "h-own", type: "chat", from: "alice", text: "mine", time: "2026-12-17T12:00:00Z" });
    history.push({ id: "h-del", type: "chat", from: "bob", text: "", deleted: true, time: "2026-12-17T12:00:00Z" });

    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "member" },
      history
    });
    ws.sent.length = 0;

    const observer = env.observers[0];
    // Only the 35 unseen messages from bob should be observed (not own or deleted)
    assert.equal(observer.observed.size, 35);
    observer.trigger([...observer.observed]);

    // Flush chunks of max 30 IDs per seen payload (400ms debounce x 2)
    await new Promise((r) => setTimeout(r, 950));

    const seenFrames = ws.sent.filter((m) => m.type === "seen");
    assert.equal(seenFrames.length, 2);
    assert.equal(seenFrames[0].ids.length, 30);
    assert.equal(seenFrames[1].ids.length, 5);

    // Incoming seen event updates the DOM receipt on matching messages
    ws._receive({ type: "seen", room: "general", user: "carol", ids: ["h-1"] });
    const firstMsg = env.doc.getElementById("messages").querySelector('[data-id="h-1"]');
    assert.equal(firstMsg.querySelector(":scope > .seen").textContent, "Seen by carol");
  } finally {
    env.cleanup();
  }
});

test("switches public and private rooms, handles cancel, and updates unread badges on room-seq", async () => {
  const roomMeta = {
    general: { room: "general", open: true, private: false },
    engineering: { room: "engineering", open: true, private: false },
    vault: { room: "vault", open: true, private: true, hasPassword: true }
  };
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async (url) => {
      const name = new URL(url, "http://localhost").searchParams.get("name");
      return { ok: true, json: async () => roomMeta[name] || { room: name, open: false } };
    }
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      messageSeq: 2,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });
    ws._receive({
      type: "rooms",
      rooms: [
        { room: "general", open: true, users: 1, private: false, messageSeq: 2 },
        { room: "engineering", open: true, users: 2, private: false, messageSeq: 5 }
      ]
    });

    // Incremental room-seq raises unread badge on inactive #engineering channel
    ws._receive({ type: "room-seq", room: "engineering", messageSeq: 8 });
    const engBadge = env.doc.getElementById("active-rooms").querySelector(".room-unread-badge");
    assert.ok(engBadge);
    assert.equal(engBadge.textContent, "3");

    // Switching to public #engineering fetches /room and sends join
    ws.sent.length = 0;
    await env.sandbox.switchRoom("engineering");
    const joinEng = ws.sent.find((m) => m.type === "join");
    assert.ok(joinEng);
    assert.equal(joinEng.room, "engineering");

    ws._receive({
      type: "welcome",
      room: "engineering",
      username: "alice",
      role: "member",
      open: true,
      messageSeq: 8,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      history: []
    });
    assert.equal(env.doc.getElementById("sidebar-room-name").textContent, "engineering");
    assert.equal(env.location.hash, "#engineering");

    // Cancelling private #vault password prompt keeps #engineering active
    ws.sent.length = 0;
    const cancelPromise = env.sandbox.switchRoom("vault");
    await new Promise((r) => setImmediate(r));
    assert.equal(env.doc.getElementById("modal-backdrop").hidden, false);
    env.doc.getElementById("modal-cancel").click();
    await cancelPromise;
    assert.equal(ws.sent.length, 0);
    assert.equal(env.location.hash, "#engineering");

    // Submitting password in modal sends join with password for #vault
    const submitPromise = env.sandbox.switchRoom("vault");
    await new Promise((r) => setImmediate(r));
    env.doc.getElementById("modal-input").value = "supersecret99";
    env.doc.getElementById("modal-form").requestSubmit();
    await submitPromise;
    const joinVault = ws.sent.find((m) => m.type === "join" && m.room === "vault");
    assert.ok(joinVault);
    assert.equal(joinVault.password, "supersecret99");
  } finally {
    env.cleanup();
  }
});

test("lists /revokeinvite in owner slash menu and dispatches revoke-invite", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });

    const textInput = env.doc.getElementById("text");
    const slashMenu = env.doc.getElementById("slash-menu");
    textInput.value = "/rev";
    env.sandbox.updateSuggestions();
    assert.equal(slashMenu.hidden, false);
    assert.ok(slashMenu.textContent.includes("/revokeinvite"));

    assert.equal(await env.sandbox.runSlashCommand("/revokeinvite"), false);
    ws.sent.length = 0;
    assert.equal(await env.sandbox.runSlashCommand("/revokeinvite tok-123"), true);
    assert.deepEqual(ws.sent, [{ type: "revoke-invite", invite: "tok-123" }]);

    // Non-owners do not see owner-only /revokeinvite in autocomplete
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      history: []
    });
    textInput.value = "/rev";
    env.sandbox.updateSuggestions();
    assert.equal(slashMenu.hidden, true);
  } finally {
    env.cleanup();
  }
});

test("renders keyboard-accessible room buttons and keeps focus across unread updates", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async (url) => {
      const name = new URL(url, "http://localhost").searchParams.get("name");
      return { ok: true, json: async () => ({ room: name, open: true, private: false }) };
    }
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      messageSeq: 1,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });
    ws._receive({
      type: "rooms",
      rooms: [
        { room: "general", open: true, users: 1, private: false, messageSeq: 1 },
        { room: "engineering", open: true, users: 2, private: false, messageSeq: 4 }
      ]
    });

    const list = env.doc.getElementById("active-rooms");
    const buttons = list.querySelectorAll("li > button.room-item");
    assert.equal(buttons.length, 2);
    const [generalBtn, engBtn] = buttons;
    assert.equal(generalBtn.getAttribute("type"), "button");
    assert.equal(generalBtn.getAttribute("aria-current"), "true");
    assert.equal(engBtn.getAttribute("type"), "button");
    assert.equal(engBtn.getAttribute("aria-current"), null);

    // Focus #engineering and ensure unread updates reuse the same button and keep focus
    engBtn.focus();
    assert.equal(env.doc.activeElement, engBtn);

    ws._receive({ type: "room-seq", room: "engineering", messageSeq: 6 });
    assert.equal(env.doc.activeElement, engBtn);
    assert.equal(engBtn.querySelector(".room-unread-badge").textContent, "2");
    assert.equal(engBtn.querySelector(".room-unread-badge").getAttribute("aria-label"), "2 unread messages");

    ws._receive({ type: "room-seq", room: "engineering", messageSeq: 7 });
    assert.equal(env.doc.activeElement, engBtn);
    assert.equal(engBtn.querySelector(".room-unread-badge").textContent, "3");

    // Full room list refresh with a new room inserted and updated order preserves focus
    ws._receive({
      type: "rooms",
      rooms: [
        { room: "design", open: true, users: 1, private: false, messageSeq: 1 },
        { room: "engineering", open: true, users: 3, private: false, messageSeq: 8 },
        { room: "general", open: true, users: 1, private: false, messageSeq: 1 }
      ]
    });
    assert.equal(env.doc.activeElement, engBtn);
    assert.equal(engBtn.querySelector(".room-unread-badge").textContent, "4");
    assert.equal(engBtn.querySelector(".room-user-badge").textContent, "3");
    assert.equal(list.querySelectorAll("li > button.room-item")[1], engBtn);

    // Clicking the native button switches to #engineering and updates aria-current
    ws.sent.length = 0;
    engBtn.click();
    await new Promise((r) => setImmediate(r));
    const joinEng = ws.sent.find((m) => m.type === "join" && m.room === "engineering");
    assert.ok(joinEng);

    ws._receive({
      type: "welcome",
      room: "engineering",
      username: "alice",
      role: "member",
      open: true,
      messageSeq: 8,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      history: []
    });
    assert.equal(engBtn.getAttribute("aria-current"), "true");
    assert.equal(generalBtn.getAttribute("aria-current"), null);
    assert.equal(engBtn.querySelector(".room-unread-badge"), null);
  } finally {
    env.cleanup();
  }
});

test("defaults rendered message window to 400 rows matching server history", () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    assert.equal(vm.runInContext("MAX_RENDERED_MESSAGES", env.sandbox), 400);
    assert.equal(vm.runInContext("maxRenderedMessages", env.sandbox), 400);
  } finally {
    env.cleanup();
  }
});

test("bounds rendered message DOM rows and prunes read-receipt tracking on eviction", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    vm.runInContext("maxRenderedMessages = 8", env.sandbox);
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      history: []
    });

    const messagesEl = env.doc.getElementById("messages");
    const observer = env.observers[0];

    // Add initial messages from bob within the same grouping window
    for (let i = 1; i <= 7; i++) {
      ws._receive({
        type: "chat",
        room: "general",
        id: `m-${i}`,
        from: "bob",
        text: `message ${i}`,
        time: "2026-12-21T12:00:00Z"
      });
    }

    const m1 = messagesEl.querySelector('[data-id="m-1"]');
    const m2 = messagesEl.querySelector('[data-id="m-2"]');
    const m3 = messagesEl.querySelector('[data-id="m-3"]');
    const m4 = messagesEl.querySelector('[data-id="m-4"]');
    assert.ok(m1 && m2 && m3 && m4);

    // m-1 enters pendingSeen (before debounce flush), m-2 stays observed/unseen,
    // m-3 enters sentSeenIds, m-4 stays in visibleMessageEls while tab is hidden
    observer.trigger([m1]);
    env.doc.hidden = true;
    observer.trigger([m4]);
    env.doc.hidden = false;
    ws._receive({ type: "seen", room: "general", user: "alice", ids: ["m-3"] });
    assert.equal(observer.observed.has(m2), true);
    assert.equal(vm.runInContext("pendingSeen.has('m-1')", env.sandbox), true);
    assert.equal(vm.runInContext("sentSeenIds.has('m-3')", env.sandbox), true);
    assert.equal(vm.runInContext("visibleMessageEls.size", env.sandbox), 1);

    // Push past the 8-row test window (welcome system + 13 chat = 14 inserted)
    for (let i = 8; i <= 13; i++) {
      ws._receive({
        type: "chat",
        room: "general",
        id: `m-${i}`,
        from: "bob",
        text: `message ${i}`,
        time: "2026-12-21T12:00:00Z"
      });
    }

    assert.equal(messagesEl.children.length, 8);
    assert.equal(messagesEl.querySelector('[data-id="m-1"]'), null);
    assert.equal(messagesEl.querySelector('[data-id="m-2"]'), null);
    assert.equal(messagesEl.querySelector('[data-id="m-3"]'), null);
    assert.equal(messagesEl.querySelector('[data-id="m-4"]'), null);
    assert.equal(messagesEl.querySelector('[data-id="m-5"]'), null);
    const newFirst = messagesEl.firstElementChild;
    assert.equal(newFirst.dataset.id, "m-6");
    assert.equal(newFirst.classList.contains("grouped"), false);

    // Read-receipt tracking for evicted rows must be pruned
    assert.equal(observer.observed.has(m2), false);
    assert.equal(observer.observed.has(m4), false);
    assert.equal(vm.runInContext("pendingSeen.has('m-1')", env.sandbox), false);
    assert.equal(vm.runInContext("sentSeenIds.has('m-3')", env.sandbox), false);
    assert.equal(vm.runInContext("visibleMessageEls.size", env.sandbox), 0);

    // Evicted m-1 must not be emitted in a later seen flush
    ws.sent.length = 0;
    await new Promise((r) => setTimeout(r, 450));
    assert.equal(ws.sent.some((m) => m.type === "seen" && m.ids.includes("m-1")), false);

    // System notices also stay bounded within the window
    ws._receive({ type: "system", room: "general", text: "bob updated topic" });
    assert.equal(messagesEl.children.length, 8);
    assert.equal(messagesEl.querySelector('[data-id="m-6"]'), null);
    assert.equal(observer.observed.has(newFirst), false);
    assert.equal(messagesEl.firstElementChild.dataset.id, "m-7");
    assert.equal(messagesEl.firstElementChild.classList.contains("grouped"), false);
  } finally {
    env.cleanup();
  }
});

test("ignores superseded room lookups when responses arrive out of order", async () => {
  const deferreds = new Map();
  const signals = new Map();
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: (url, init) => {
      const name = new URL(url, "http://localhost").searchParams.get("name");
      if (name === "general") {
        return Promise.resolve({
          ok: true,
          json: async () => ({ room: "general", open: true, private: false })
        });
      }
      if (init && init.signal) signals.set(name, init.signal);
      let resolve;
      let reject;
      const promise = new Promise((res, rej) => {
        resolve = res;
        reject = rej;
      });
      deferreds.set(name, { resolve, reject });
      return promise;
    }
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });

    // Overlap two room switches: alpha (slow) then beta (fast)
    ws.sent.length = 0;
    const alphaPromise = env.sandbox.switchRoom("alpha");
    const alphaSignal = signals.get("alpha");
    assert.ok(alphaSignal);
    assert.equal(alphaSignal.aborted, false);

    const betaPromise = env.sandbox.switchRoom("beta");
    assert.equal(alphaSignal.aborted, true);

    // Beta resolves first and user enters #beta
    deferreds.get("beta").resolve({
      ok: true,
      json: async () => ({ room: "beta", open: true, private: false })
    });
    await betaPromise;
    const joinsAfterBeta = ws.sent.filter((m) => m.type === "join");
    assert.equal(joinsAfterBeta.length, 1);
    assert.equal(joinsAfterBeta[0].room, "beta");

    ws._receive({
      type: "welcome",
      room: "beta",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice"],
      roles: { alice: "member" },
      history: []
    });

    // Stale alpha response arrives after entering #beta (even if fetch ignored abort)
    env.doc.getElementById("modal-backdrop").hidden = true;
    deferreds.get("alpha").resolve({
      ok: true,
      json: async () => ({ room: "alpha", open: true, private: true, hasPassword: true })
    });
    await alphaPromise;

    const joinsAfterAlpha = ws.sent.filter((m) => m.type === "join");
    assert.equal(joinsAfterAlpha.length, 1);
    assert.equal(joinsAfterAlpha[0].room, "beta");
    assert.equal(env.doc.getElementById("sidebar-room-name").textContent, "beta");
    assert.equal(env.location.hash, "#beta");
    assert.equal(env.doc.getElementById("modal-backdrop").hidden, true);

    // Selecting the current room cancels an in-flight switch and suppresses stale failures
    const gammaPromise = env.sandbox.switchRoom("gamma");
    const gammaSignal = signals.get("gamma");
    assert.equal(gammaSignal.aborted, false);
    await env.sandbox.switchRoom("beta");
    assert.equal(gammaSignal.aborted, true);
    deferreds.get("gamma").reject(new Error("aborted"));
    await gammaPromise;

    assert.equal(env.doc.getElementById("toast-region").children.length, 0);
    assert.equal(env.location.hash, "#beta");

    // Pre-join room offer lookups also let the latest selection win
    env.sandbox.resetToJoinScreen(true);
    await env.sandbox.switchRoom("room-one");
    const roomOneOffer = deferreds.get("room-one");
    const roomOneSignal = signals.get("room-one");
    await env.sandbox.switchRoom("room-two");
    const roomTwoOffer = deferreds.get("room-two");
    assert.equal(roomOneSignal.aborted, true);

    roomTwoOffer.resolve({
      ok: true,
      json: async () => ({ room: "room-two", open: true, private: false, lifetime: "last" })
    });
    await new Promise((r) => setImmediate(r));
    assert.ok(env.doc.getElementById("room-status").textContent.includes("#room-two"));

    roomOneOffer.resolve({
      ok: true,
      json: async () => ({ room: "room-one", open: true, private: false, lifetime: "last" })
    });
    await new Promise((r) => setImmediate(r));
    assert.ok(env.doc.getElementById("room-status").textContent.includes("#room-two"));
  } finally {
    env.cleanup();
  }
});

test("updates moderation actions on existing messages when either user's role changes", async () => {
  const env = createHarness();
  try {
    await new Promise((resolve) => setImmediate(resolve));
    const ws = env.sockets[0];
    ws._open();
    const users = ["alice", "bob"];
    ws._receive({
      type: "welcome", room: "general", username: "alice", users,
      roles: { alice: "member", bob: "member" },
      history: [
        { type: "chat", id: "public", from: "bob", text: "hello" },
        { type: "pm", id: "private", from: "bob", to: "alice", text: "hi" },
        { type: "chat", id: "own", from: "alice", text: "hello" }
      ]
    });
    const messages = env.doc.getElementById("messages");
    const row = messages.querySelector('[data-id="public"]');
    const setRoles = (alice, bob) => ws._receive({ type: "users", users, roles: { alice, bob } });
    const openRow = (item) => messages.dispatchEvent({ type: "click", target: item });
    assert.equal(row.querySelector(".mod-delete"), null);

    setRoles("moderator", "member");
    openRow(row);
    const action = row.querySelector(".mod-delete");
    assert.ok(action);
    row.dispatchEvent({ type: "mouseenter" });
    assert.equal(row.querySelectorAll(".mod-delete").length, 1);
    action.click();
    assert.deepEqual(ws.sent.at(-1), { type: "delete", id: "public" });

    setRoles("moderator", "owner");
    assert.equal(row.querySelector(".mod-delete"), null);
    row.dispatchEvent({ type: "mouseleave" });
    setRoles("owner", "moderator");
    row.dispatchEvent({ type: "mouseenter" });
    assert.ok(row.querySelector(".mod-delete"));
    setRoles("member", "moderator");
    assert.equal(row.querySelector(".mod-delete"), null);

    setRoles("owner", "member");
    const whisper = messages.querySelector('[data-id="private"]');
    openRow(whisper);
    assert.equal(whisper.querySelector(".danger"), null);
    const own = messages.querySelector('[data-id="own"]');
    openRow(own);
    assert.equal(own.querySelector(".danger").textContent, "Delete");
    assert.equal(own.querySelector(".mod-delete"), null);
  } finally {
    env.cleanup();
  }
});

test("keeps whisper replies in the original conversation and clears quote on recipient change", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob", "carol"],
      roles: { alice: "member", bob: "member", carol: "member" },
      history: []
    });

    ws._receive({
      type: "pm",
      room: "general",
      id: "pm-in",
      from: "bob",
      to: "alice",
      text: "secret from bob",
      time: "2026-12-24T12:00:00Z"
    });
    ws._receive({
      type: "pm",
      room: "general",
      id: "pm-out",
      from: "alice",
      to: "bob",
      text: "my secret to bob",
      time: "2026-12-24T12:01:00Z"
    });

    const messagesEl = env.doc.getElementById("messages");
    const composer = env.doc.getElementById("composer");
    const textInput = env.doc.getElementById("text");
    const sendBtn = composer.querySelector("button[type=submit]");
    const whisperBanner = env.doc.getElementById("whisper-banner");
    const whisperLabel = env.doc.getElementById("whisper-chip-label");
    const composeLabel = env.doc.getElementById("compose-label");
    const composeContext = env.doc.getElementById("compose-context");

    // Replying to Bob's incoming whisper switches composer from public mode to @bob
    const incomingReplyBtn = messagesEl.querySelector('[data-id="pm-in"] .msg-toolbar button.toolbar-btn');
    const buttonsIn = messagesEl.querySelectorAll('[data-id="pm-in"] .msg-toolbar button');
    const replyInBtn = buttonsIn.find((b) => b.textContent === "Reply");
    assert.ok(incomingReplyBtn && replyInBtn);
    replyInBtn.click();

    assert.equal(composer.classList.contains("whispering"), true);
    assert.equal(whisperBanner.hidden, false);
    assert.equal(whisperLabel.textContent, "Whispering to @bob");
    assert.equal(composeContext.hidden, false);
    assert.equal(composeLabel.textContent, "Replying privately to @bob");
    assert.equal(sendBtn.textContent, "Whisper");

    ws.sent.length = 0;
    textInput.value = "private answer";
    composer.requestSubmit();
    assert.deepEqual(ws.sent, [
      { type: "pm", to: "bob", text: "private answer", replyTo: "pm-in" }
    ]);

    // Switching recipient to Carol then replying to own whisper to Bob targets @bob
    env.sandbox.setTarget("carol");
    const replyOutBtn = messagesEl.querySelectorAll('[data-id="pm-out"] .msg-toolbar button')
      .find((b) => b.textContent === "Reply");
    assert.ok(replyOutBtn);
    replyOutBtn.click();
    assert.equal(whisperLabel.textContent, "Whispering to @bob");
    assert.equal(composeLabel.textContent, "Replying privately to @bob");

    // Clearing whisper mode clears the private reply quote so public chat cannot leak it
    env.doc.getElementById("whisper-clear").click();
    assert.equal(composer.classList.contains("whispering"), false);
    assert.equal(composeContext.hidden, true);
    ws.sent.length = 0;
    textInput.value = "public message";
    composer.requestSubmit();
    assert.deepEqual(ws.sent, [{ type: "chat", text: "public message" }]);

    // Switching to another whisper recipient also clears the pending private reply quote
    replyOutBtn.click();
    assert.equal(composeContext.hidden, false);
    env.sandbox.setTarget("carol");
    assert.equal(composeContext.hidden, true);
    ws.sent.length = 0;
    textInput.value = "hi carol";
    composer.requestSubmit();
    assert.deepEqual(ws.sent, [{ type: "pm", to: "carol", text: "hi carol" }]);
  } finally {
    env.cleanup();
  }
});

test("reconnect sends resume-only join and keeps ended notice visible when room is gone", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    location: "http://localhost/#vault",
    fetch: async () => ({ ok: true, json: async () => ({ room: "vault", open: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const first = env.sockets[0];
    first._open();

    // User intentionally starts a new private room from the join form (not resume-only)
    env.doc.getElementById("room-input").value = "vault";
    env.doc.getElementById("lifetime").hidden = false;
    env.doc.getElementById("make-private").checked = true;
    env.doc.getElementById("join-password-wrap").hidden = false;
    env.doc.getElementById("join-password").value = "supersecret99";
    env.doc.getElementById("join-form").requestSubmit();
    await new Promise((r) => setImmediate(r));

    const initialJoin = first.sent.find((m) => m.type === "join");
    assert.ok(initialJoin);
    assert.equal(initialJoin.room, "vault");
    assert.equal(initialJoin.privateRoom, true);
    assert.equal(initialJoin.password, "supersecret99");
    assert.equal("resume" in initialJoin, false);

    first._receive({
      type: "welcome",
      room: "vault",
      username: "alice",
      role: "owner",
      open: true,
      private: true,
      hasPassword: true,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });

    // Drop socket and trigger automatic reconnect
    let retry;
    const schedule = env.sandbox.setTimeout;
    env.sandbox.setTimeout = (callback, delay) => {
      if (delay !== 400) return schedule(callback, delay);
      retry = callback;
      return 1;
    };
    first.close();
    assert.equal(typeof retry, "function");
    retry();
    const second = env.sockets[1];
    second._open();

    assert.equal(second.sent.length, 1);
    assert.equal(second.sent[0].type, "join");
    assert.equal(second.sent[0].room, "vault");
    assert.equal(second.sent[0].resume, true);
    assert.equal("lifetime" in second.sent[0], false);
    assert.equal("privateRoom" in second.sent[0], false);
    assert.equal("password" in second.sent[0], false);

    // Server reports room ended; notice stays visible even after refreshRoomOffer runs
    second._receive({ type: "ended", room: "vault", text: "This room has ended." });
    await new Promise((r) => setImmediate(r));

    assert.equal(env.doc.getElementById("join-screen").hidden, false);
    assert.equal(env.doc.getElementById("chat-screen").hidden, true);
    assert.equal(env.doc.getElementById("room-status").hidden, false);
    assert.equal(env.doc.getElementById("room-status").textContent, "This room has ended.");
  } finally {
    env.cleanup();
  }
});

test("keeps unsent whisper draft private when recipient leaves until audience is changed", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true, private: false }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob", "carol"],
      roles: { alice: "member", bob: "member", carol: "member" },
      history: []
    });

    const composer = env.doc.getElementById("composer");
    const textInput = env.doc.getElementById("text");
    const sendBtn = composer.querySelector("button[type=submit]");
    const whisperLabel = env.doc.getElementById("whisper-chip-label");

    // Start drafting a private message to Bob
    env.sandbox.setTarget("bob");
    textInput.value = "private draft for bob";
    assert.equal(sendBtn.disabled, false);

    // Bob leaves: draft stays addressed to Bob, sending is disabled, Enter/submit sends nothing
    ws._receive({
      type: "users",
      users: ["alice", "carol"],
      roles: { alice: "member", carol: "member" }
    });
    assert.equal(composer.classList.contains("whispering"), true);
    assert.equal(composer.classList.contains("whisper-offline"), true);
    assert.equal(whisperLabel.textContent, "@bob left — whisper paused");
    assert.equal(sendBtn.disabled, true);
    assert.equal(textInput.value, "private draft for bob");

    ws.sent.length = 0;
    composer.requestSubmit();
    textInput.dispatchEvent({ type: "input" });
    assert.equal(ws.sent.length, 0);
    assert.equal(textInput.value, "private draft for bob");

    // Bob rejoins: whisper resumes and sending is re-enabled
    ws._receive({
      type: "users",
      users: ["alice", "bob", "carol"],
      roles: { alice: "member", bob: "member", carol: "member" }
    });
    assert.equal(composer.classList.contains("whisper-offline"), false);
    assert.equal(whisperLabel.textContent, "Whispering to @bob");
    assert.equal(sendBtn.disabled, false);

    // Bob leaves again; user explicitly switches audience to Carol (draft stays preserved)
    ws._receive({
      type: "users",
      users: ["alice", "carol"],
      roles: { alice: "member", carol: "member" }
    });
    assert.equal(sendBtn.disabled, true);

    env.sandbox.setTarget("carol");
    assert.equal(composer.classList.contains("whisper-offline"), false);
    assert.equal(whisperLabel.textContent, "Whispering to @carol");
    assert.equal(sendBtn.disabled, false);
    assert.equal(textInput.value, "private draft for bob");

    ws.sent.length = 0;
    composer.requestSubmit();
    assert.deepEqual(ws.sent, [{ type: "pm", to: "carol", text: "private draft for bob" }]);

    // Without a draft or pending private reply, departure still switches back to room chat
    env.sandbox.setTarget("carol");
    textInput.value = "";
    ws._receive({
      type: "users",
      users: ["alice"],
      roles: { alice: "member" }
    });
    assert.equal(composer.classList.contains("whispering"), false);
    assert.equal(sendBtn.disabled, false);
  } finally {
    env.cleanup();
  }
});

test("a quote focuses, scrolls to, and highlights its original row, including after history replay", async () => {
  const env = createHarness();
  try {
    await new Promise(resolve => setImmediate(resolve));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome", room: "general", username: "alice", users: ["alice", "Bob"],
      history: [
        { type: "chat", id: "original", from: "Bob", text: "First" },
        { type: "chat", id: "reply", from: "alice", text: "Second",
          reply: { id: "original", from: "Bob", text: "First" } }
      ]
    });
    const messages = env.doc.getElementById("messages");
    const original = messages.querySelector('[data-id="original"]');
    const quote = messages.querySelector("button.quote");
    quote.click();
    assert.equal(original.lastScrollOptions.block, "center");
    assert.equal(env.doc.activeElement, original);
    assert.ok(original.classList.contains("reply-highlight"));

    original.remove();
    quote.click();
    assert.match(env.doc.getElementById("toast-region").textContent, /no longer in the displayed history/);
  } finally {
    env.cleanup();
  }
});

test("completes room mentions at the caret by keyboard or click without sending the draft", async () => {
  const env = createHarness();
  try {
    await new Promise(resolve => setImmediate(resolve));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({ type: "welcome", room: "general", username: "alice", users: ["alice", "Bob", "Bobby", "Carol"] });
    const input = env.doc.getElementById("text");
    const menu = env.doc.getElementById("slash-menu");
    function typeAt(value, caret = value.length) {
      input.value = value;
      input.selectionStart = input.selectionEnd = caret;
      input.dispatchEvent({ type: "input" });
    }
    const key = key => input.dispatchEvent({ type: "keydown", key });
    typeAt("Hello @bOxx, see you", 9);
    assert.deepEqual(menu.children.map(row => row.textContent), ["@Bob", "@Bobby"]);
    key("ArrowDown");
    key("Enter");
    assert.equal(input.value, "Hello @Bobby, see you");
    assert.equal(input.selectionStart, "Hello @Bobby".length);
    assert.equal(menu.hidden, true);
    assert.equal(ws.sent.some(frame => frame.type === "chat"), false);

    typeAt("@");
    assert.equal(menu.hidden, false);
    assert.deepEqual(menu.children.map(row => row.textContent), ["@alice", "@Bob", "@Bobby", "@Carol"]);
    ws._receive({ type: "users", users: ["alice"] });
    assert.deepEqual(menu.children.map(row => row.textContent), ["@alice"]);
    typeAt("hi @ca");
    assert.equal(menu.hidden, true);
    ws._receive({ type: "users", users: ["alice", "Carol"] });
    assert.equal(menu.hidden, false);
    assert.deepEqual(menu.children.map(row => row.textContent), ["@Carol"]);
    menu.firstElementChild.click();
    assert.equal(input.value, "hi @Carol ");
    typeAt("hey @c");
    key("Escape");
    ws._receive({ type: "users", users: ["alice", "Carol", "Cal"] });
    assert.equal(menu.hidden, true);
    assert.equal(input.value, "hey @c");
    typeAt("email@ca");
    assert.equal(menu.hidden, true);
  } finally {
    env.cleanup();
  }
});

test("filters room messages by whispers, mentions, links, and search query with Ctrl/Cmd+K", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob", "carol"],
      roles: { alice: "member", bob: "member", carol: "member" },
      history: [
        { type: "chat", id: "m1", from: "bob", text: "Deploying build v1 now", time: "2026-12-26T10:00:00Z" },
        { type: "pm", id: "m2", from: "carol", to: "alice", text: "secret deploy key rotated", time: "2026-12-26T10:01:00Z" },
        { type: "chat", id: "m3", from: "bob", text: "hey @alice check the logs", time: "2026-12-26T10:02:00Z" },
        { type: "chat", id: "m4", from: "alice", text: "pinging @bob on my side", time: "2026-12-26T10:03:00Z" },
        {
          type: "chat",
          id: "m5",
          from: "carol",
          text: "Docs at https://example.com/deploy-guide",
          time: "2026-12-26T10:04:00Z",
          preview: { url: "https://example.com/deploy-guide", site: "Example", title: "Deploy Guide" }
        },
        { type: "chat", id: "m6", from: "bob", text: "", deleted: true, time: "2026-12-26T10:05:00Z" },
        {
          type: "chat",
          id: "m7",
          from: "carol",
          text: "Done!",
          time: "2026-12-26T10:06:00Z",
          reply: { id: "m1", from: "bob", text: "Deploying build v1 now" }
        }
      ]
    });

    const messagesEl = env.doc.getElementById("messages");
    const searchBar = env.doc.getElementById("message-search-bar");
    const searchToggle = env.doc.getElementById("search-toggle");
    const searchInput = env.doc.getElementById("search-input");
    const searchCount = env.doc.getElementById("search-count");
    const emptyFilter = env.doc.getElementById("filter-empty-state");
    assert.equal(searchBar.hidden, true);
    assert.equal(emptyFilter.hidden, true);

    // Ctrl+K opens search bar and focuses input
    env.doc.dispatchEvent({ type: "keydown", key: "k", ctrlKey: true });
    assert.equal(searchBar.hidden, false);
    assert.equal(searchToggle.getAttribute("aria-expanded"), "true");
    assert.equal(env.doc.activeElement, searchInput);

    const visibleIds = () => messagesEl.children
      .filter((el) => el.classList.contains("msg") && !el.hidden)
      .map((el) => el.dataset.id);

    // Filter: Whispers
    env.doc.getElementById("filter-whispers").click();
    assert.equal(messagesEl.classList.contains("is-filtering"), true);
    assert.deepEqual(visibleIds(), ["m2"]);
    assert.equal(messagesEl.querySelector(".system").hidden, true);
    assert.equal(searchCount.textContent, "1 match");

    // Filter: Mentions (only incoming mentions of alice, not alice's @bob)
    env.doc.getElementById("filter-mentions").click();
    assert.deepEqual(visibleIds(), ["m3"]);
    assert.equal(searchCount.textContent, "1 match");

    // Filter: Links
    env.doc.getElementById("filter-links").click();
    assert.deepEqual(visibleIds(), ["m5"]);

    // Filter: All + text search matches across text, reply quote, and preview, and highlights hits
    env.doc.getElementById("filter-all").click();
    searchInput.value = "deploy";
    searchInput.dispatchEvent({ type: "input" });
    assert.deepEqual(visibleIds(), ["m1", "m2", "m5", "m7"]);
    assert.equal(searchCount.textContent, "4 matches");
    const m1Marks = messagesEl.querySelector('[data-id="m1"] .body').querySelectorAll("mark.search-hit");
    assert.equal(m1Marks.length, 1);
    assert.equal(m1Marks[0].textContent, "Deploy");

    // Live incoming message updates active filter without counting hidden items as unread below
    messagesEl.scrollTop = 0;
    messagesEl.scrollHeight = 1000;
    messagesEl.clientHeight = 500;
    ws._receive({ type: "chat", id: "m8", from: "bob", text: "unrelated chatter", time: "2026-12-26T10:07:00Z" });
    assert.equal(messagesEl.querySelector('[data-id="m8"]').hidden, true);
    assert.equal(env.doc.getElementById("new-messages-btn").hidden, true);

    ws._receive({ type: "chat", id: "m9", from: "bob", text: "deploy finished!", time: "2026-12-26T10:08:00Z" });
    assert.equal(messagesEl.querySelector('[data-id="m9"]').hidden, false);
    assert.equal(searchCount.textContent, "5 matches");

    // Jumping to a quoted original message while filtered clears filter so the target is visible
    searchInput.value = "Done!";
    searchInput.dispatchEvent({ type: "input" });
    assert.deepEqual(visibleIds(), ["m7"]);
    messagesEl.querySelector('[data-id="m7"] button.quote').click();
    assert.equal(messagesEl.querySelector('[data-id="m1"]').hidden, false);
    assert.equal(messagesEl.classList.contains("is-filtering"), false);

    // No matches shows empty state and Clear filters resets
    searchInput.value = "nonexistent-needle";
    searchInput.dispatchEvent({ type: "input" });
    assert.deepEqual(visibleIds(), []);
    assert.equal(emptyFilter.hidden, false);
    assert.equal(searchCount.textContent, "No matches");
    env.doc.getElementById("filter-clear-btn").click();
    assert.equal(emptyFilter.hidden, true);
    assert.equal(searchInput.value, "");
    assert.equal(messagesEl.querySelector('[data-id="m1"] .body').querySelectorAll("mark.search-hit").length, 0);

    // Escape clears query first, then closes search bar on second Escape
    searchInput.value = "deploy";
    searchInput.dispatchEvent({ type: "input" });
    searchInput.dispatchEvent({ type: "keydown", key: "Escape" });
    assert.equal(searchInput.value, "");
    assert.equal(searchBar.hidden, false);
    searchInput.dispatchEvent({ type: "keydown", key: "Escape" });
    assert.equal(searchBar.hidden, true);
    assert.equal(searchToggle.getAttribute("aria-expanded"), "false");
  } finally {
    env.cleanup();
  }
});

test("exports room transcript in Markdown and JSON via button and /export slash command", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      history: []
    });

    // Empty room refuses export gracefully
    env.doc.getElementById("export-chat-btn").click();
    assert.equal(env.downloads.length, 0);
    assert.match(env.doc.getElementById("toast-region").textContent, /No messages to export/);

    ws._receive({
      type: "chat",
      id: "e1",
      from: "bob",
      text: "Hello world",
      time: "2026-12-26T10:00:00Z",
      reactions: { "👍": ["alice"] }
    });
    ws._receive({
      type: "pm",
      id: "e2",
      from: "alice",
      to: "bob",
      text: "secret note",
      time: "2026-12-26T10:01:00Z",
      reply: { id: "e1", from: "bob", text: "Hello world" }
    });

    // Sidebar export produces Markdown transcript
    env.doc.getElementById("export-chat-btn").click();
    assert.equal(env.downloads.length, 1);
    assert.match(env.downloads[0].download, /^wisp-general-.*\.md$/);
    assert.match(env.downloads[0].content, /# #general transcript/);
    assert.match(env.downloads[0].content, /### bob — `2026-12-26T10:00:00\.000Z`\nHello world/);
    assert.match(env.downloads[0].content, /whisper to bob/);
    assert.match(env.downloads[0].content, /> bob: Hello world/);
    assert.match(env.downloads[0].content, /👍 \(alice\)/);

    // /export json downloads JSON transcript
    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    input.value = "/export json";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.downloads.length, 2);
    assert.match(env.downloads[1].download, /^wisp-general-.*\.json$/);
    const parsed = JSON.parse(env.downloads[1].content);
    assert.equal(parsed.room, "general");
    assert.equal(parsed.count, 2);
    assert.equal(parsed.messages.length, 2);
    assert.equal(parsed.messages[1].type, "pm");

    // /export md filtered exports only visible filtered messages
    env.doc.getElementById("filter-whispers").click();
    input.value = "/export md filtered";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.downloads.length, 3);
    assert.doesNotMatch(env.downloads[2].content, /### bob/);
    assert.match(env.downloads[2].content, /secret note/);

    // Sidebar JSON button exports full transcript as JSON
    env.doc.getElementById("export-json-btn").click();
    assert.equal(env.downloads.length, 4);
    assert.match(env.downloads[3].download, /^wisp-general-.*\.json$/);
    assert.equal(JSON.parse(env.downloads[3].content).count, 2);

    // When room expires or is ended by owner, transcript remains downloadable on the join screen
    const endedWrap = env.doc.getElementById("ended-export-wrap");
    assert.equal(endedWrap.hidden, true);
    ws._receive({ type: "ended", room: "general", text: "This room was ended by bob. Every message is gone." });
    assert.equal(env.doc.getElementById("join-screen").hidden, false);
    assert.equal(endedWrap.hidden, false);
    env.doc.getElementById("ended-export-md").click();
    assert.equal(env.downloads.length, 5);
    assert.match(env.downloads[4].content, /Hello world/);
    env.doc.getElementById("ended-export-json").click();
    assert.equal(env.downloads.length, 6);
    assert.equal(JSON.parse(env.downloads[5].content).count, 2);

    // Joining another room clears the ended-room snapshot
    ws._receive({ type: "welcome", room: "lobby", username: "alice", users: ["alice"], history: [] });
    assert.equal(endedWrap.hidden, true);
  } finally {
    env.cleanup();
  }
});

test("supports /reply, /edit, /delete, /react, /room, and /rooms slash commands with #num IDs", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "rooms",
      rooms: [
        { room: "general", open: true, users: 2 },
        { room: "engineering", open: true, users: 4 }
      ]
    });
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "member" },
      history: [
        { type: "chat", id: "msg-1", from: "bob", text: "Hello room", time: "2026-12-26T10:00:00Z" },
        { type: "chat", id: "msg-2", from: "alice", text: "Original typo", time: "2026-12-26T10:01:00Z" },
        { type: "pm", id: "msg-3", from: "bob", to: "alice", text: "Secret pm", time: "2026-12-26T10:02:00Z" }
      ]
    });

    const messagesEl = env.doc.getElementById("messages");
    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    const menu = env.doc.getElementById("slash-menu");

    // Short IDs assigned and shown in toolbar
    assert.equal(messagesEl.querySelector('[data-id="msg-1"] .toolbar-id').textContent, "#1");
    assert.equal(messagesEl.querySelector('[data-id="msg-2"] .toolbar-id').textContent, "#2");
    assert.equal(messagesEl.querySelector('[data-id="msg-3"] .toolbar-id').textContent, "#3");

    // Autocomplete suggests new commands and message targets for /edit
    input.value = "/re";
    input.selectionStart = input.selectionEnd = input.value.length;
    input.dispatchEvent({ type: "input" });
    assert.ok(menu.children.some((li) => li.textContent.includes("/reply")));
    assert.ok(menu.children.some((li) => li.textContent.includes("/react")));

    input.value = "/edit ";
    input.selectionStart = input.selectionEnd = input.value.length;
    input.dispatchEvent({ type: "input" });
    assert.equal(menu.hidden, false);
    assert.equal(menu.children.length, 1);
    assert.match(menu.children[0].textContent, /#2.*Original typo/);
    input.dispatchEvent({ type: "keydown", key: "Tab" });
    assert.equal(input.value, "/edit #2 ");

    // /reply <#num> <text> works for public and keeps whisper replies private
    ws.sent.length = 0;
    input.value = "/reply #1 Hi Bob!";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "chat", text: "Hi Bob!", replyTo: "msg-1" }]);

    ws.sent.length = 0;
    input.value = "/reply #3 Whisper back";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "pm", to: "bob", text: "Whisper back", replyTo: "msg-3" }]);

    // /reply <#num> without text opens interactive reply composer
    input.value = "/reply #1";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.doc.getElementById("compose-context").hidden, false);
    assert.equal(env.doc.getElementById("compose-label").textContent, "Replying to bob");
    env.doc.getElementById("compose-cancel").click();

    // /edit <#num> <text> and /edit <#num> without text
    ws.sent.length = 0;
    input.value = "/edit #2 Fixed text";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "edit", id: "msg-2", text: "Fixed text" }]);

    input.value = "/edit #2";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(input.value, "Original typo");
    assert.equal(env.doc.getElementById("compose-context").hidden, false);
    env.doc.getElementById("compose-cancel").click();

    // /react <#num> <emoji>
    ws.sent.length = 0;
    input.value = "/react msg-1 👍";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "react", id: "msg-1", emoji: "👍" }]);

    // /delete denies member deleting another user's message, allows own
    ws.sent.length = 0;
    input.value = "/delete #1";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(ws.sent.length, 0);

    input.value = "/delete #2";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "delete", id: "msg-2" }]);

    // /room and /rooms output system notices
    input.value = "/room";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    const systems1 = messagesEl.querySelectorAll(".system").map((el) => el.textContent);
    assert.ok(systems1.some((t) => t.includes("Current room: #general")));

    input.value = "/rooms";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    const systems2 = messagesEl.querySelectorAll(".system").map((el) => el.textContent);
    assert.ok(systems2.some((t) => t.includes("#engineering (4)")));
  } finally {
    env.cleanup();
  }
});

test("displays room topic with clickable links and supports owner/moderator /topic editing", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      topic: "Agenda at https://example.com/agenda",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      history: []
    });

    const topicBar = env.doc.getElementById("room-topic-bar");
    const topicText = env.doc.getElementById("room-topic-text");
    const sidebarTopicBtn = env.doc.getElementById("room-topic-btn");
    const editTopicBtn = env.doc.getElementById("edit-topic-btn");

    assert.equal(topicBar.hidden, false);
    assert.match(topicText.textContent, /Agenda at https:\/\/example\.com\/agenda/);
    const link = topicText.querySelector("a");
    assert.ok(link);
    assert.equal(link.href, "https://example.com/agenda");
    assert.equal(sidebarTopicBtn.hidden, true);
    assert.equal(editTopicBtn.hidden, true);

    // Promoting alice to moderator reveals topic edit controls
    ws._receive({
      type: "users",
      users: ["alice", "bob"],
      roles: { alice: "moderator", bob: "owner" }
    });
    assert.equal(sidebarTopicBtn.hidden, false);
    assert.equal(editTopicBtn.hidden, false);

    // /topic <text> dispatches topic update and live topic event updates bar
    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    ws.sent.length = 0;
    input.value = "/topic Standup at 10am";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "topic", text: "Standup at 10am" }]);

    ws._receive({ type: "topic", room: "general", topic: "Standup at 10am", by: "alice" });
    assert.equal(topicBar.hidden, false);
    assert.equal(topicText.textContent, "Standup at 10am");

    // Clicking Edit opens modal and submits updated topic
    editTopicBtn.click();
    assert.equal(env.doc.getElementById("modal-backdrop").hidden, false);
    env.doc.getElementById("modal-input").value = "New rules";
    env.doc.getElementById("modal-form").requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent[ws.sent.length - 1], { type: "topic", text: "New rules" });

    // /topic clear clears topic and hides bar on broadcast
    input.value = "/topic clear";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent[ws.sent.length - 1], { type: "topic", text: "" });
    ws._receive({ type: "topic", room: "general", topic: null, by: "alice" });
    assert.equal(topicBar.hidden, true);
  } finally {
    env.cleanup();
  }
});

test("renders pinned messages bar, supports /pin /unpin /pins, and syncs toolbar permissions", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" },
      pins: [
        { type: "chat", id: "rolled-pin", from: "bob", text: "Pinned from earlier", time: "2026-12-26T09:00:00Z" }
      ],
      history: [
        { type: "chat", id: "m1", from: "bob", text: "Current announcement", time: "2026-12-26T10:00:00Z" },
        { type: "pm", id: "pm1", from: "bob", to: "alice", text: "Secret", time: "2026-12-26T10:01:00Z" }
      ]
    });

    const pinsBar = env.doc.getElementById("room-pins-bar");
    const pinsToggle = env.doc.getElementById("pins-toggle");
    const pinsList = env.doc.getElementById("room-pins-list");
    const messagesEl = env.doc.getElementById("messages");

    assert.equal(pinsBar.hidden, false);
    assert.match(pinsToggle.textContent, /1/);
    assert.equal(pinsList.hidden, true);

    // Expanding pins list shows rolled-off pin; member sees no unpin/pin buttons
    pinsToggle.click();
    assert.equal(pinsList.hidden, false);
    assert.equal(pinsList.children.length, 1);
    assert.match(pinsList.children[0].textContent, /Pinned from earlier/);
    assert.equal(pinsList.querySelectorAll(".pin-unpin-btn").length, 0);
    assert.equal(messagesEl.querySelector('[data-id="m1"] .pin-toggle'), null);

    // Promoting alice reveals Pin button on public chat (not PM) and Unpin button in pins list
    ws._receive({
      type: "users",
      users: ["alice", "bob"],
      roles: { alice: "moderator", bob: "owner" }
    });
    const m1PinBtn = messagesEl.querySelector('[data-id="m1"] .pin-toggle');
    assert.ok(m1PinBtn);
    assert.equal(m1PinBtn.textContent, "Pin");
    assert.equal(messagesEl.querySelector('[data-id="pm1"] .pin-toggle'), null);
    assert.equal(pinsList.querySelectorAll(".pin-unpin-btn").length, 1);

    // Clicking Pin dispatches pin frame
    ws.sent.length = 0;
    m1PinBtn.click();
    assert.deepEqual(ws.sent, [{ type: "pin", id: "m1" }]);

    // Receiving pins update marks m1 as pinned and updates toolbar + pins list
    ws._receive({
      type: "pins",
      room: "general",
      pins: [
        { type: "chat", id: "rolled-pin", from: "bob", text: "Pinned from earlier", time: "2026-12-26T09:00:00Z" },
        { type: "chat", id: "m1", from: "bob", text: "Current announcement", time: "2026-12-26T10:00:00Z" }
      ]
    });
    assert.match(pinsToggle.textContent, /2/);
    assert.equal(messagesEl.querySelector('[data-id="m1"]').classList.contains("pinned"), true);
    assert.equal(m1PinBtn.textContent, "Unpin");

    // /unpin works for rolled-off pins and /pins toggles the list
    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    ws.sent.length = 0;
    input.value = "/unpin rolled-pin";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "unpin", id: "rolled-pin" }]);

    input.value = "/pins";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(pinsList.hidden, true);
  } finally {
    env.cleanup();
  }
});

test("supports room ban controls, banned users sidebar list, and /ban /unban /bans commands", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      bannedUsers: ["mallory"],
      users: ["alice", "bob"],
      roles: { alice: "owner", bob: "member" }
    });

    const modSection = env.doc.getElementById("room-moderation");
    const bannedWrap = env.doc.getElementById("banned-users-wrap");
    const bannedList = env.doc.getElementById("banned-list");
    assert.equal(modSection.hidden, false);
    assert.equal(bannedWrap.hidden, false);
    assert.equal(bannedList.children.length, 1);
    assert.match(bannedList.children[0].textContent, /mallory/);

    // Clicking Unban in sidebar sends unban frame
    ws.sent.length = 0;
    const unbanBtn = bannedList.querySelector("button");
    assert.ok(unbanBtn);
    unbanBtn.click();
    assert.deepEqual(ws.sent, [{ type: "unban", to: "mallory" }]);

    // Receiving updated empty bans list hides wrap
    ws._receive({ type: "bans", room: "general", bannedUsers: [] });
    assert.equal(bannedWrap.hidden, true);

    // Sidebar user item has Ban button that confirms via modal and sends ban
    const userList = env.doc.getElementById("user-list");
    const bobItem = [...userList.children].find((li) => li.dataset.target === "bob");
    assert.ok(bobItem);
    const banBtn = [...bobItem.querySelectorAll(".user-moderation button")].find((b) => b.textContent === "Ban");
    assert.ok(banBtn);
    banBtn.click();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.doc.getElementById("modal-backdrop").hidden, false);
    ws.sent.length = 0;
    env.doc.getElementById("modal-form").requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "ban", to: "bob" }]);

    // Slash commands /ban, /unban, /bans work and log /bans result
    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    ws.sent.length = 0;
    input.value = "/ban bob";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    input.value = "/unban bob";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    input.value = "/bans";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [
      { type: "ban", to: "bob" },
      { type: "unban", to: "bob" },
      { type: "bans" }
    ]);

    ws._receive({ type: "bans", room: "general", bannedUsers: ["mallory"] });
    const messagesEl = env.doc.getElementById("messages");
    assert.match(messagesEl.textContent, /Banned users in #general: mallory/);

    // Receiving a banned notice returns user to join screen with error
    ws._receive({ type: "banned", room: "general", text: "You were banned from #general by owner." });
    assert.equal(env.doc.getElementById("chat-screen").hidden, true);
    assert.equal(env.doc.getElementById("join-screen").hidden, false);
    assert.equal(env.doc.getElementById("join-error").hidden, false);
    assert.match(env.doc.getElementById("join-error").textContent, /banned from #general/);
  } finally {
    env.cleanup();
  }
});

test("enforces read-only lock and slow mode UI state, header badges, and staff controls", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "member",
      open: true,
      slowModeSeconds: 10,
      locked: true,
      users: ["alice", "bob"],
      roles: { alice: "member", bob: "owner" }
    });

    const modSection = env.doc.getElementById("room-moderation");
    const badges = env.doc.getElementById("room-mode-badges");
    const lockBadge = env.doc.getElementById("room-lock-badge");
    const slowBadge = env.doc.getElementById("room-slow-badge");
    const composer = env.doc.getElementById("composer");
    const textInput = env.doc.getElementById("text");
    const lockBtn = env.doc.getElementById("room-lock-btn");
    const slowBtn = env.doc.getElementById("room-slow-btn");

    // Member sees read-only composer + badges and cannot see staff moderation controls
    assert.equal(modSection.hidden, true);
    assert.equal(badges.hidden, false);
    assert.equal(lockBadge.hidden, false);
    assert.equal(slowBadge.hidden, false);
    assert.match(slowBadge.textContent, /10s/);
    assert.equal(textInput.disabled, true);
    assert.equal(composer.classList.contains("room-locked"), true);

    // Receiving unlock + slow=0 clears lock & hides badges
    ws._receive({ type: "room-settings", room: "general", slowModeSeconds: 0, locked: false, by: "bob" });
    assert.equal(textInput.disabled, false);
    assert.equal(composer.classList.contains("room-locked"), false);
    assert.equal(badges.hidden, true);

    // Promoted moderator gains access to Lock & Slow Mode sidebar controls
    ws._receive({
      type: "users",
      users: ["alice", "bob"],
      roles: { alice: "moderator", bob: "owner" }
    });
    assert.equal(modSection.hidden, false);

    ws.sent.length = 0;
    lockBtn.click();
    assert.deepEqual(ws.sent, [{ type: "lock" }]);

    // Even when locked, moderator's composer remains enabled
    ws._receive({ type: "room-settings", room: "general", slowModeSeconds: 15, locked: true, by: "alice" });
    assert.equal(textInput.disabled, false);
    assert.equal(lockBtn.getAttribute("aria-pressed"), "true");
    assert.match(slowBtn.textContent, /15s/);

    // Slow mode prompt modal sends numeric seconds
    slowBtn.click();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.doc.getElementById("modal-backdrop").hidden, false);
    env.doc.getElementById("modal-input").value = "30";
    ws.sent.length = 0;
    env.doc.getElementById("modal-form").requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "slow", seconds: 30 }]);

    // Slash commands /slow, /slow off, /lock, /unlock dispatch expected frames
    ws.sent.length = 0;
    textInput.value = "/slow 20";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    textInput.value = "/slow off";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    textInput.value = "/unlock";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    textInput.value = "/lock";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [
      { type: "slow", seconds: 20 },
      { type: "slow", seconds: 0 },
      { type: "unlock" },
      { type: "lock" }
    ]);
  } finally {
    env.cleanup();
  }
});

test("creates live polls via /poll, renders clickable vote bars on update, and supports /vote and filtering", async () => {
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async () => ({ ok: true, json: async () => ({ room: "general", open: true }) })
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      users: ["alice", "bob"]
    });

    const input = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    const messagesEl = env.doc.getElementById("messages");

    // /poll validates minimum options and sends structured poll request
    ws.sent.length = 0;
    input.value = '/poll "Only one?" "Solo"';
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(ws.sent.length, 0);

    input.value = '/poll "Lunch spot?" "Tacos" "Sushi"';
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [
      { type: "poll", question: "Lunch spot?", options: ["Tacos", "Sushi"] }
    ]);

    // Receiving poll message renders clickable vote bars and omits Edit toolbar button
    ws._receive({
      type: "chat",
      id: "poll-1",
      from: "alice",
      text: "Lunch spot?",
      time: "2026-12-26T12:00:00Z",
      poll: {
        question: "Lunch spot?",
        options: [
          { text: "Tacos", votes: [] },
          { text: "Sushi", votes: [] }
        ]
      }
    });

    const pollRow = messagesEl.querySelector('[data-id="poll-1"]');
    assert.ok(pollRow);
    assert.equal(pollRow.classList.contains("poll-message"), true);
    const toolbarBtns = [...pollRow.querySelectorAll(".msg-toolbar .toolbar-btn")].map((b) => b.textContent);
    assert.equal(toolbarBtns.includes("Edit"), false);
    assert.equal(toolbarBtns.includes("Delete"), true);

    const options = [...pollRow.querySelectorAll(".poll-option")];
    assert.equal(options.length, 2);
    assert.match(options[0].textContent, /1\. Tacos/);
    assert.match(options[1].textContent, /2\. Sushi/);

    // Clicking option 1 dispatches 0-based vote frame
    ws.sent.length = 0;
    options[0].click();
    assert.deepEqual(ws.sent, [{ type: "vote", id: "poll-1", option: 0 }]);

    // Update broadcast re-renders percentages, fill bar width, voted state, and total votes in place
    ws._receive({
      type: "update",
      messageType: "chat",
      room: "general",
      id: "poll-1",
      from: "alice",
      text: "Lunch spot?",
      time: "2026-12-26T12:00:00Z",
      poll: {
        question: "Lunch spot?",
        options: [
          { text: "Tacos", votes: ["alice", "bob"] },
          { text: "Sushi", votes: [] }
        ]
      }
    });

    assert.equal(messagesEl.querySelectorAll('[data-id="poll-1"]').length, 1);
    const updatedOptions = [...pollRow.querySelectorAll(".poll-option")];
    assert.equal(updatedOptions[0].classList.contains("voted"), true);
    assert.equal(updatedOptions[0].getAttribute("aria-pressed"), "true");
    assert.equal(updatedOptions[0].querySelector(".poll-fill").style.width, "100%");
    assert.match(updatedOptions[0].textContent, /2 \(100%\)/);
    assert.match(pollRow.querySelector(".poll-footer").textContent, /2 votes/);

    // /vote #num <1-based option> validates range and sends 0-based option index
    ws.sent.length = 0;
    input.value = "/vote #1 5";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.equal(ws.sent.length, 0);

    input.value = "/vote #1 2";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    assert.deepEqual(ws.sent, [{ type: "vote", id: "poll-1", option: 1 }]);

    // Search matches poll option text and Markdown/JSON export include poll details
    const searchInput = env.doc.getElementById("search-input");
    searchInput.value = "sushi";
    searchInput.dispatchEvent({ type: "input" });
    assert.equal(pollRow.hidden, false);

    env.downloads.length = 0;
    env.doc.getElementById("export-chat-btn").click();
    assert.equal(env.downloads.length, 1);
    assert.match(env.downloads[0].content, /Tacos — 2 votes/);
  } finally {
    env.cleanup();
  }
});

test("supports ephemeral image/file attachments, large snippet paste/expand, auth fetch, and cleanup", async () => {
  const fetchCalls = [];
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async (url, init = {}) => {
      fetchCalls.push({ url: String(url), init });
      if (String(url).startsWith("/room?")) {
        return { ok: true, json: async () => ({ room: "general", open: true }) };
      }
      if (String(url) === "/attachments" && init.method === "POST") {
        return {
          ok: true,
          status: 201,
          json: async () => ({
            messageId: "m-att-1",
            attachment: {
              id: "att-1",
              kind: init.headers["X-Wisp-Kind"] || "file",
              name: decodeURIComponent(init.headers["X-Wisp-Filename"] || "file.bin"),
              mimeType: "image/png",
              sizeBytes: 12
            }
          })
        };
      }
      if (String(url).startsWith("/attachments/att-img-1")) {
        return {
          ok: true,
          status: 200,
          blob: async () => new env.sandbox.Blob(["PNGDATA"], { type: "image/png" })
        };
      }
      if (String(url).startsWith("/attachments/att-snip-1")) {
        return {
          ok: true,
          status: 200,
          text: async () => "line 1\nline 2\nfull secret trace",
          blob: async () => new env.sandbox.Blob(["line 1\nline 2\nfull secret trace"], { type: "text/plain" })
        };
      }
      return { ok: true, json: async () => [] };
    }
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      users: ["alice", "bob"]
    });

    const attachInput = env.doc.getElementById("attach-input");
    const attachmentBanner = env.doc.getElementById("attachment-banner");
    const textInput = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    const messagesEl = env.doc.getElementById("messages");
    assert.ok(attachInput);

    // 1. Selecting an image stages banner; submitting sends POST /attachments with room auth headers
    const fakePngFile = new env.sandbox.Blob(["fake-png"], { type: "image/png" });
    fakePngFile.name = "bug.png";
    fakePngFile.size = 120;
    attachInput.files = [fakePngFile];
    attachInput.dispatchEvent({ type: "change" });
    assert.equal(attachmentBanner.hidden, false);

    fetchCalls.length = 0;
    textInput.value = "Screenshot attached";
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));

    const postCall = fetchCalls.find((c) => c.url === "/attachments" && c.init.method === "POST");
    assert.ok(postCall);
    assert.equal(postCall.init.headers["X-Wisp-Room"], "general");
    assert.equal(postCall.init.headers["X-Wisp-User"], "alice");
    assert.equal(postCall.init.headers["X-Wisp-Token"], "token-alice-1234");
    assert.equal(decodeURIComponent(postCall.init.headers["X-Wisp-Filename"]), "bug.png");
    assert.equal(decodeURIComponent(postCall.init.headers["X-Wisp-Caption"]), "Screenshot attached");
    assert.equal(attachmentBanner.hidden, true);

    // 2. Pasting >2000-char text converts into expandable snippet upload instead of failing limit
    const bigLog = "ERROR stack line\n".repeat(150);
    let defaultPrevented = false;
    textInput.dispatchEvent({
      type: "paste",
      preventDefault() { defaultPrevented = true; },
      clipboardData: {
        items: [],
        files: [],
        getData: (fmt) => (fmt === "text/plain" ? bigLog : "")
      }
    });
    assert.equal(defaultPrevented, true);
    assert.equal(attachmentBanner.hidden, false);

    fetchCalls.length = 0;
    composer.requestSubmit();
    await new Promise((r) => setImmediate(r));
    const snippetPost = fetchCalls.find((c) => c.url === "/attachments" && c.init.method === "POST");
    assert.ok(snippetPost);
    assert.equal(snippetPost.init.headers["X-Wisp-Kind"], "snippet");

    // 3. Incoming image message loads image via authenticated fetch + supports Download
    fetchCalls.length = 0;
    ws._receive({
      type: "chat",
      id: "m-img-1",
      from: "bob",
      text: "Here is the screen",
      time: "2026-12-28T10:00:00Z",
      attachment: {
        id: "att-img-1",
        kind: "image",
        name: "screen.png",
        mimeType: "image/png",
        sizeBytes: 2048
      }
    });
    await new Promise((r) => setImmediate(r));
    const imgGet = fetchCalls.find((c) => c.url.startsWith("/attachments/att-img-1"));
    assert.ok(imgGet);
    assert.equal(imgGet.init.headers["X-Wisp-Token"], "token-alice-1234");
    const imgEl = messagesEl.querySelector('[data-id="m-img-1"] .attachment-img');
    assert.ok(imgEl);
    assert.match(imgEl.src, /^blob:wisp-test-/);

    env.downloads.length = 0;
    messagesEl.querySelector('[data-id="m-img-1"] .attachment-download-btn').click();
    await new Promise((r) => setImmediate(r));
    assert.equal(env.downloads.length, 1);
    assert.equal(env.downloads[0].download, "screen.png");

    // 4. Incoming snippet shows preview, expands full snippet on click, matches search, and exports
    ws._receive({
      type: "chat",
      id: "m-snip-1",
      from: "bob",
      text: "",
      time: "2026-12-28T10:01:00Z",
      attachment: {
        id: "att-snip-1",
        kind: "snippet",
        name: "error.log",
        mimeType: "text/plain; charset=utf-8",
        sizeBytes: 4200,
        language: "log",
        lineCount: 95,
        preview: "line 1\nline 2..."
      }
    });
    const snipRow = messagesEl.querySelector('[data-id="m-snip-1"]');
    assert.match(snipRow.querySelector(".snippet-code").textContent, /line 1/);
    const expandBtn = snipRow.querySelector(".snippet-expand-btn");
    expandBtn.click();
    await new Promise((r) => setImmediate(r));
    assert.match(snipRow.querySelector(".snippet-code").textContent, /full secret trace/);
    assert.equal(expandBtn.textContent, "Collapse");

    env.doc.getElementById("search-input").value = "error.log";
    env.doc.getElementById("search-input").dispatchEvent({ type: "input" });
    assert.equal(snipRow.hidden, false);

    env.downloads.length = 0;
    env.doc.getElementById("export-chat-btn").click();
    assert.match(env.downloads[0].content, /error\.log/);
  } finally {
    env.cleanup();
  }
});

test("supports simultaneous multi-room membership with focus switching, cross-room alerts, and per-room leave", async () => {
  const fetchUrls = [];
  const env = createHarness({
    storage: { "wisp.username": "alice", "wisp.token": "token-alice-1234" },
    fetch: async (url) => {
      fetchUrls.push(String(url));
      if (String(url).includes("name=vault")) {
        return { ok: true, json: async () => ({ room: "vault", open: true, private: true, hasPassword: true }) };
      }
      if (String(url).includes("name=ops")) {
        return { ok: true, json: async () => ({ room: "ops", open: true, private: false }) };
      }
      return { ok: true, json: async () => ({ room: "general", open: true, private: false }) };
    }
  });
  try {
    await new Promise((r) => setImmediate(r));
    const ws = env.sockets[0];
    ws._open();

    // 1. Join #general as owner, then join private #vault as member (keeping both joined)
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      open: true,
      messageSeq: 2,
      users: ["alice", "bob"],
      roles: { alice: "owner", bob: "member" },
      history: []
    });

    ws.sent.length = 0;
    await env.sandbox.switchRoom("vault", "secret-pass");
    assert.ok(ws.sent.some((m) => m.type === "join" && m.room === "vault"));
    ws._receive({
      type: "welcome",
      room: "vault",
      username: "alice",
      role: "member",
      private: true,
      hasPassword: true,
      open: true,
      messageSeq: 1,
      users: ["alice", "carol"],
      roles: { alice: "member", carol: "owner" },
      history: []
    });

    // Server sends public rooms list (omitting private #vault); both #vault and #general stay visible & joined
    ws._receive({
      type: "rooms",
      rooms: [
        { room: "general", open: true, users: 2, private: false, messageSeq: 2 },
        { room: "ops", open: true, users: 1, private: false, messageSeq: 0 }
      ]
    });

    const activeRoomsEl = env.doc.getElementById("active-rooms");
    const generalLi = activeRoomsEl.querySelector('li[data-room="general"]');
    const vaultLi = activeRoomsEl.querySelector('li[data-room="vault"]');
    assert.ok(generalLi && generalLi.classList.contains("joined"));
    assert.ok(vaultLi && vaultLi.classList.contains("joined"));
    assert.ok(activeRoomsEl.querySelector('.room-leave-btn[data-room="general"]'));
    assert.ok(activeRoomsEl.querySelector('.room-leave-btn[data-room="vault"]'));
    assert.equal(activeRoomsEl.querySelector('.room-leave-btn[data-room="ops"]'), null);

    // 2. Return to already-joined #general: sends "focus" without /room fetch or password prompt
    ws.sent.length = 0;
    fetchUrls.length = 0;
    await env.sandbox.switchRoom("general");
    assert.equal(fetchUrls.length, 0);
    assert.deepEqual(ws.sent, [{ type: "focus", room: "general" }]);
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      reconnected: true,
      open: true,
      messageSeq: 2,
      users: ["alice", "bob"],
      roles: { alice: "owner", bob: "member" },
      history: []
    });
    assert.equal(env.doc.getElementById("sidebar-room-name").textContent, "general");
    assert.equal(env.doc.getElementById("room-access").hidden, false);

    // Switch back to private #vault cleanly without password prompt!
    ws.sent.length = 0;
    await env.sandbox.switchRoom("vault");
    assert.equal(fetchUrls.length, 0);
    assert.deepEqual(ws.sent, [{ type: "focus", room: "vault" }]);
    ws._receive({
      type: "welcome",
      room: "vault",
      username: "alice",
      role: "member",
      reconnected: true,
      private: true,
      hasPassword: true,
      open: true,
      messageSeq: 1,
      users: ["alice", "carol"],
      roles: { alice: "member", carol: "owner" },
      history: []
    });

    // 3. While active in #vault, background events from #general do NOT pollute #vault DOM or send "seen"
    const messagesEl = env.doc.getElementById("messages");
    const toastRegion = env.doc.getElementById("toast-region");
    toastRegion.replaceChildren();
    ws.sent.length = 0;

    ws._receive({
      type: "users",
      room: "general",
      users: ["alice", "bob", "dave"],
      roles: { alice: "owner", bob: "member", dave: "member" },
      mutedUsers: []
    });
    assert.equal(env.doc.getElementById("user-list").querySelector('[data-target="dave"]'), null);

    ws._receive({ type: "system", room: "general", text: "dave joined." });
    assert.equal(messagesEl.textContent.includes("dave joined."), false);

    ws._receive({
      type: "chat",
      room: "general",
      id: "m-bg-mention",
      from: "bob",
      text: "hey @alice check general",
      time: "2026-12-28T10:05:00Z"
    });
    assert.equal(messagesEl.querySelector('[data-id="m-bg-mention"]'), null);
    assert.equal(ws.sent.some((m) => m.type === "seen"), false);
    assert.equal(generalLi.classList.contains("has-unread"), true);
    assert.equal(generalLi.classList.contains("has-mention"), true);
    assert.equal(generalLi.querySelector(".room-unread-badge").textContent, "1");
    assert.match(toastRegion.textContent, /#general/);

    ws._receive({
      type: "pm",
      room: "general",
      id: "m-bg-pm",
      from: "bob",
      to: "alice",
      text: "whisper in general",
      time: "2026-12-28T10:06:00Z"
    });
    assert.equal(messagesEl.querySelector('[data-id="m-bg-pm"]'), null);
    assert.equal(generalLi.querySelector(".room-unread-badge").textContent, "2");

    // 4. Focusing #general clears unread and mention badges
    ws.sent.length = 0;
    await env.sandbox.switchRoom("general");
    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      reconnected: true,
      open: true,
      messageSeq: 3,
      users: ["alice", "bob", "dave"],
      roles: { alice: "owner", bob: "member", dave: "member" },
      history: []
    });
    assert.equal(generalLi.classList.contains("has-unread"), false);
    assert.equal(generalLi.querySelector(".room-unread-badge"), null);

    // 5. Clicking per-room leave button on #vault leaves ONLY #vault while keeping #general active
    ws.sent.length = 0;
    activeRoomsEl.querySelector('.room-leave-btn[data-room="vault"]').click();
    assert.deepEqual(ws.sent, [{ type: "leave", room: "vault" }]);
    ws._receive({ type: "left", room: "vault", text: "You left #vault." });
    assert.equal(env.doc.getElementById("join-screen").hidden, true);
    assert.equal(env.doc.getElementById("sidebar-room-name").textContent, "general");
    assert.equal(activeRoomsEl.querySelector('li[data-room="vault"]'), null);

    // 6. Rejoin #ops as active room, then receive "ended" on #ops -> auto-focuses remaining #general
    ws.sent.length = 0;
    await env.sandbox.switchRoom("ops");
    ws._receive({
      type: "welcome",
      room: "ops",
      username: "alice",
      role: "member",
      open: true,
      messageSeq: 0,
      users: ["alice"],
      roles: { alice: "member" },
      history: []
    });
    ws.sent.length = 0;
    ws._receive({ type: "ended", room: "ops", text: "Ops room ended." });
    assert.deepEqual(ws.sent, [{ type: "focus", room: "general" }]);
    assert.equal(env.doc.getElementById("join-screen").hidden, true);

    ws._receive({
      type: "welcome",
      room: "general",
      username: "alice",
      role: "owner",
      reconnected: true,
      open: true,
      messageSeq: 3,
      users: ["alice"],
      roles: { alice: "owner" },
      history: []
    });

    // Leaving the final remaining room returns to the join screen cleanly
    ws.sent.length = 0;
    env.doc.getElementById("text").value = "/leave";
    env.doc.getElementById("composer").dispatchEvent({ type: "submit" });
    assert.deepEqual(ws.sent, [{ type: "leave" }]);
    assert.equal(env.doc.getElementById("join-screen").hidden, false);
  } finally {
    env.cleanup();
  }
});

test("supports optional private-room E2EE via URL fragment #key and PBKDF2 password derivation with WebCrypto", async () => {
  const flushAsync = async () => {
    for (let i = 0; i < 6; i += 1) {
      await new Promise((r) => setTimeout(r, 15));
    }
  };
  const b64uToBytes = (str) => Uint8Array.from(atob(str.replace(/-/g, "+").replace(/_/g, "/") + "==".slice(0, (4 - str.length % 4) % 4)), (c) => c.charCodeAt(0));
  const bytesToB64u = (bytes) => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  const peerDeriveKey = async (room, password) => {
    const base = await crypto.webcrypto.subtle.importKey("raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]);
    const bits = await crypto.webcrypto.subtle.deriveBits(
      { name: "PBKDF2", salt: new TextEncoder().encode(`wisp-e2ee-v1:${room}`), iterations: 210000, hash: "SHA-256" },
      base,
      256
    );
    return crypto.webcrypto.subtle.importKey("raw", bits, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
  };
  const peerEncrypt = async (key, room, kind, from, to, plaintext) => {
    const iv = crypto.webcrypto.getRandomValues(new Uint8Array(12));
    const aad = new TextEncoder().encode(`wisp-e2ee:v1|${room}|${kind}|${from.toLowerCase()}|${kind === "pm" ? to.toLowerCase() : ""}`);
    const ct = await crypto.webcrypto.subtle.encrypt(
      { name: "AES-GCM", iv, additionalData: aad, tagLength: 128 },
      key,
      new TextEncoder().encode(plaintext)
    );
    return `wisp:e2ee:v1:${bytesToB64u(iv)}.${bytesToB64u(new Uint8Array(ct))}`;
  };
  const peerDecrypt = async (key, room, kind, from, to, envelope) => {
    const body = envelope.slice("wisp:e2ee:v1:".length);
    const [ivB64, ctB64] = body.split(".");
    const aad = new TextEncoder().encode(`wisp-e2ee:v1|${room}|${kind}|${from.toLowerCase()}|${kind === "pm" ? to.toLowerCase() : ""}`);
    const pt = await crypto.webcrypto.subtle.decrypt(
      { name: "AES-GCM", iv: b64uToBytes(ivB64), additionalData: aad, tagLength: 128 },
      key,
      b64uToBytes(ctB64)
    );
    return new TextDecoder().decode(pt);
  };

  // 1. Password-derived private E2EE room from Join screen
  const env = createHarness({
    href: "http://localhost:8080/#vault",
    hash: "#vault",
    fetch: async () => ({ ok: true, json: async () => ({ room: "vault", open: false }) })
  });
  try {
    await flushAsync();
    const ws = env.sockets[0];
    ws._open();

    const makePrivate = env.doc.getElementById("make-private");
    const joinE2eeWrap = env.doc.getElementById("join-e2ee-wrap");
    const makeE2ee = env.doc.getElementById("make-e2ee");
    assert.equal(joinE2eeWrap.hidden, true);
    makePrivate.checked = true;
    makePrivate.dispatchEvent({ type: "change" });
    assert.equal(joinE2eeWrap.hidden, false);
    makeE2ee.checked = true;
    env.doc.getElementById("username").value = "alice";
    env.doc.getElementById("join-password").value = "vaultsecret99";
    env.doc.getElementById("join-form").dispatchEvent({ type: "submit" });

    const joinMsg = ws.sent.find((m) => m.type === "join");
    assert.equal(joinMsg.privateRoom, true);
    assert.equal(joinMsg.e2ee, true);

    ws._receive({
      type: "welcome",
      room: "vault",
      username: "alice",
      role: "owner",
      private: true,
      hasPassword: true,
      e2ee: true,
      open: true,
      users: ["alice", "bob"],
      roles: { alice: "owner", bob: "member" },
      history: []
    });
    await flushAsync();

    assert.equal(env.doc.getElementById("room-e2ee-badge").hidden, false);

    // Outgoing chat and edit encrypt client-side; server receives ciphertext only
    const textEl = env.doc.getElementById("text");
    const composer = env.doc.getElementById("composer");
    ws.sent.length = 0;
    textEl.value = "Meet at https://internal.invalid";
    composer.dispatchEvent({ type: "submit" });
    await flushAsync();
    const sentChat = ws.sent.find((m) => m.type === "chat");
    assert.ok(sentChat && sentChat.text.startsWith("wisp:e2ee:v1:"));
    assert.equal(sentChat.text.includes("internal.invalid"), false);

    const bobPeerKey = await peerDeriveKey("vault", "vaultsecret99");
    assert.equal(
      await peerDecrypt(bobPeerKey, "vault", "chat", "alice", "", sentChat.text),
      "Meet at https://internal.invalid"
    );

    // Incoming encrypted message + encrypted edit decrypt cleanly in DOM
    const bobCipher = await peerEncrypt(bobPeerKey, "vault", "chat", "bob", "", "Hey @alice from vault");
    ws._receive({ type: "chat", room: "vault", id: "m-enc-1", from: "bob", text: bobCipher, time: "2026-12-28T10:00:00Z" });
    await flushAsync();
    const messagesEl = env.doc.getElementById("messages");
    const row = messagesEl.querySelector('[data-id="m-enc-1"]');
    assert.ok(row);
    assert.match(row.querySelector(".body").textContent, /Hey @alice from vault/);
    assert.equal(row.classList.contains("mentioned"), true);

    const bobEditCipher = await peerEncrypt(bobPeerKey, "vault", "chat", "bob", "", "Edited @alice payload");
    ws._receive({ type: "update", messageType: "chat", room: "vault", id: "m-enc-1", from: "bob", text: bobEditCipher, edited: true });
    await flushAsync();
    assert.match(row.querySelector(".body").textContent, /Edited @alice payload/);

    // Invite link for E2EE room includes #vault&key=... fragment (never server query)
    let copiedUrl = "";
    env.sandbox.navigator.clipboard.writeText = async (u) => { copiedUrl = String(u); };
    ws._receive({ type: "invite-created", room: "vault", invite: "inv-xyz" });
    assert.ok(copiedUrl.includes("?invite=inv-xyz#vault&key="));

    // Switch to invite-only E2EE room #sealed without key first, then unlock via /e2ee key <key>
    const sealedBytes = crypto.webcrypto.getRandomValues(new Uint8Array(32));
    const sealedB64 = bytesToB64u(sealedBytes);
    const sealedCryptoKey = await crypto.webcrypto.subtle.importKey("raw", sealedBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
    const sealedCipher = await peerEncrypt(sealedCryptoKey, "sealed", "chat", "carol", "", "Confidential launch plan");

    await env.sandbox.switchRoom("sealed", "tok-sealed");
    ws._receive({
      type: "welcome",
      room: "sealed",
      username: "alice",
      role: "member",
      private: true,
      hasPassword: false,
      e2ee: true,
      open: true,
      users: ["alice", "carol"],
      roles: { alice: "member", carol: "owner" },
      history: [
        { type: "chat", room: "sealed", id: "m-sealed-1", from: "carol", text: sealedCipher, time: "2026-12-28T10:02:00Z" }
      ]
    });
    await flushAsync();
    const sealedRow = messagesEl.querySelector('[data-id="m-sealed-1"]');
    assert.ok(sealedRow);
    assert.equal(sealedRow.textContent.includes("Confidential launch plan"), false);
    assert.match(sealedRow.textContent, /Encrypted message/);

    textEl.value = `/e2ee key ${sealedB64}`;
    composer.dispatchEvent({ type: "submit" });
    await flushAsync();
    assert.match(sealedRow.querySelector(".body").textContent, /Confidential launch plan/);
  } finally {
    env.cleanup();
  }
});

test("frontend uses acyclic native ES modules with focused responsibilities", async () => {
  assert.match(INDEX_HTML, /<script\s+type="module"\s+src="\/app\.js"><\/script>/);
  const expectedModules = [
    "state.js",
    "connection.js",
    "e2ee.js",
    "modals.js",
    "render.js",
    "commands.js",
    "rooms.js",
    "app.js"
  ];
  for (const mod of expectedModules) {
    const fullPath = path.join(PUBLIC_DIR, mod);
    assert.equal(fs.existsSync(fullPath), true, `Expected ES module ${mod} to exist`);
  }

  const appLines = fs.readFileSync(path.join(PUBLIC_DIR, "app.js"), "utf8").split("\n").length;
  assert.ok(appLines < 900, `Expected slim app.js under 900 lines, got ${appLines}`);

  const env = createHarness();
  try {
    await new Promise((resolve) => setImmediate(resolve));
    for (const fn of ["switchRoom", "resetToJoinScreen", "updateSuggestions", "runSlashCommand", "setTarget"]) {
      assert.equal(typeof env.sandbox[fn], "function", `Expected app.js export ${fn}`);
    }
  } finally {
    env.cleanup();
  }
});

test("openDialog traps Tab and Shift+Tab focus inside open dialogs and restores returnFocus", async () => {
  const env = createHarness();
  const dispatchTab = (shiftKey = false, extra = {}) => {
    let prevented = false;
    let stopped = false;
    env.doc.dispatchEvent({
      type: "keydown",
      key: "Tab",
      shiftKey,
      ctrlKey: false,
      metaKey: false,
      altKey: false,
      ...extra,
      preventDefault() { prevented = true; },
      stopPropagation() { stopped = true; }
    });
    return { prevented, stopped };
  };

  try {
    await new Promise((resolve) => setImmediate(resolve));
    const { openDialog } = env.modules.get("modals.js");
    const triggerBtn = env.doc.getElementById("new-room-btn");
    triggerBtn.focus();

    // 1. Confirm dialog: [modal-cancel, modal-confirm], initial focus on modal-confirm
    const confirmPromise = openDialog({
      title: "Leave room?",
      confirmLabel: "Leave"
    });
    const modalCancel = env.doc.getElementById("modal-cancel");
    const modalConfirm = env.doc.getElementById("modal-confirm");
    assert.equal(env.doc.activeElement, modalConfirm);

    // Tab from last focusable wraps to first (modal-cancel)
    let res = dispatchTab(false);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalCancel);

    // Tab from first (non-last) lets browser advance naturally without preventing default
    res = dispatchTab(false);
    assert.equal(res.prevented, false);

    // Shift+Tab from first wraps back to last (modal-confirm)
    res = dispatchTab(true);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);

    // Modifier+Tab (e.g. Ctrl+Tab / Meta+Tab) is not intercepted
    res = dispatchTab(false, { ctrlKey: true });
    assert.equal(res.prevented, false);
    res = dispatchTab(false, { metaKey: true });
    assert.equal(res.prevented, false);

    // Focus outside the dialog recovers into the dialog on Tab / Shift+Tab
    triggerBtn.focus();
    res = dispatchTab(false);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalCancel);

    triggerBtn.focus();
    res = dispatchTab(true);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);

    // Escape closes and restores returnFocus, and removes keydown trap
    env.doc.dispatchEvent({ type: "keydown", key: "Escape" });
    assert.equal(await confirmPromise, null);
    assert.equal(env.doc.activeElement, triggerBtn);
    assert.equal(dispatchTab(false).prevented, false);

    // 2. Single-button alert dialog (no input, cancelLabel: "") keeps focus pinned on Confirm
    const alertPromise = openDialog({
      title: "Notice",
      cancelLabel: ""
    });
    assert.equal(env.doc.activeElement, modalConfirm);
    res = dispatchTab(false);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);
    res = dispatchTab(true);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);
    env.doc.dispatchEvent({ type: "keydown", key: "Escape" });
    assert.equal(await alertPromise, null);

    // 3. Password prompt + roomOptions: respects hidden/shown controls and radio-group tab stops
    const roomPromise = openDialog({
      title: "New room",
      roomOptions: true,
      input: { label: "Room name", type: "text" }
    });
    const modalInput = env.doc.getElementById("modal-input");
    const makePrivate = env.doc.getElementById("modal-make-private");
    const toggleRoomPw = env.doc.getElementById("modal-toggle-room-pw");
    const radios = env.doc.getElementById("modal-room-create").querySelectorAll("input[name=modal-lifetime]");
    assert.equal(radios.length, 3);

    // When modal-make-private is unchecked, password/toggle-pw are hidden;
    // Shift+Tab from first (modalInput) wraps to last (modalConfirm)
    assert.equal(env.doc.activeElement, modalInput);
    res = dispatchTab(true);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);

    // Check 24h radio (unchecked radios 1h and last should not steal boundary)
    radios[0].checked = false;
    radios[1].checked = true;
    radios[1].focus();
    // Moving back to first and checking Shift+Tab still wraps to modalConfirm
    modalInput.focus();
    res = dispatchTab(true);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalConfirm);

    // Toggle private room on -> reveals password + toggle-room-pw, focuses modal-room-password
    makePrivate.checked = true;
    makePrivate.dispatchEvent({ type: "change" });
    const modalRoomPw = env.doc.getElementById("modal-room-password");
    assert.equal(env.doc.activeElement, modalRoomPw);

    // If focused element inside modal-room-create becomes hidden (e.g. existing room lookup),
    // Tab recovers cleanly into visible focusables
    radios[1].focus();
    env.doc.getElementById("modal-room-create").hidden = true;
    res = dispatchTab(false);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalInput);

    // Tab from modalConfirm wraps to modalInput; toggleRoomPw is reachable (not prevented as middle)
    toggleRoomPw.focus();
    assert.equal(dispatchTab(false).prevented, false);

    modalConfirm.focus();
    res = dispatchTab(false);
    assert.equal(res.prevented, true);
    assert.equal(env.doc.activeElement, modalInput);

    env.doc.dispatchEvent({ type: "keydown", key: "Escape" });
    assert.equal(await roomPromise, null);
    assert.equal(env.doc.activeElement, triggerBtn);
  } finally {
    env.cleanup();
  }
});
