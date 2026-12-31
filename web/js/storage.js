/**
 * Open Avrest AI — Unified Data Layer (Guest localStorage + Shared Firebase Auth & Firestore).
 *
 * Strictly mirrors `/firestore.rules`:
 * - Named Firestore DB: `ai-studio-android-openavre-e6153193-3995-458d-aab3-41d9797e060f`
 * - Zero `id` field inside Firestore document bodies
 * - Clients create profiles ONLY as `subscriptionTier: "free"`, `subscriptionStatus: "inactive"`
 * - Clients never mutate subscription fields
 * - Daily usage counters advance monotonically by <= +1 inside `runTransaction`
 */

import { PROJECT_METADATA, resolveFirebaseWebConfig } from "./config.js";
import {
  GUEST_USER_ID,
  QuotaLimitExceededError,
  currentUtcDateKey,
  getPlanLimits,
  hasVerifiedActivePremium,
  timestampToMillis,
} from "./models.js";

const FIREBASE_SDK_VERSION = "11.10.0";
const CDN_BASE = `https://www.gstatic.com/firebasejs/${FIREBASE_SDK_VERSION}`;

const LS_KEYS = {
  PREFS: "avrest_guest_prefs_v1",
  CONVS: "avrest_guest_conversations_v1",
  MSGS_PREFIX: "avrest_guest_msgs_v1_",
  MEMORIES: "avrest_guest_memories_v1",
  USAGE_PREFIX: "avrest_guest_usage_v1_",
  GUEST_SESSION: "avrest_guest_session_active_v1",
  APP_LANG: "avrest_app_lang_v1",
  THEME: "avrest_theme_v1",
};

function makeId(prefix = "id") {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}_${crypto.randomUUID().replace(/-/g, "").slice(0, 20)}`;
  }
  return `${prefix}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 10)}`;
}

function safeReadJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    const parsed = JSON.parse(raw);
    return parsed ?? fallback;
  } catch {
    return fallback;
  }
}

function safeWriteJson(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch (err) {
    // Handle localStorage quota overflow gracefully (e.g. large thumbnail data URLs)
    console.warn("Storage write warning:", err?.message || err);
  }
}

function emptyUsage(userId, dateKey = currentUtcDateKey()) {
  return {
    userId,
    dateKey,
    chatCount: 0,
    imageUploadCount: 0,
    pdfAnalysisCount: 0,
    imageGenCount: 0,
    tokensEstimate: 0,
    updatedAt: Date.now(),
  };
}

export function getSavedUiLang() {
  return localStorage.getItem(LS_KEYS.APP_LANG) || "en";
}

export function saveUiLang(code) {
  localStorage.setItem(LS_KEYS.APP_LANG, code);
}

export function getSavedTheme() {
  return localStorage.getItem(LS_KEYS.THEME) || "oled_black";
}

export function saveTheme(mode) {
  localStorage.setItem(LS_KEYS.THEME, mode);
}

export function isGuestSessionSaved() {
  return localStorage.getItem(LS_KEYS.GUEST_SESSION) === "1";
}

export function setGuestSessionSaved(active) {
  if (active) localStorage.setItem(LS_KEYS.GUEST_SESSION, "1");
  else localStorage.removeItem(LS_KEYS.GUEST_SESSION);
}

export function buildConversationTitle(text) {
  const cleaned = String(text || "").replace(/\s+/g, " ").trim();
  if (!cleaned) return "New Chat";
  return cleaned.length > 52 ? `${cleaned.slice(0, 52).trim()}...` : cleaned;
}

export function buildPreview(text) {
  const cleaned = String(text || "").replace(/\s+/g, " ").trim();
  return cleaned.length > 140 ? cleaned.slice(0, 140) : cleaned;
}

/* ==================== IMAGE RESIZE HELPER ==================== */

export async function fileToCompressedImage(file, maxEdge = 1024, quality = 0.82) {
  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ""));
    reader.onerror = () => reject(new Error("Failed to read image file."));
    reader.readAsDataURL(file);
  });

  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      const ratio = Math.min(1, maxEdge / Math.max(img.width, img.height, 1));
      const w = Math.max(1, Math.round(img.width * ratio));
      const h = Math.max(1, Math.round(img.height * ratio));
      const canvas = document.createElement("canvas");
      canvas.width = w;
      canvas.height = h;
      const ctx = canvas.getContext("2d");
      ctx.drawImage(img, 0, 0, w, h);
      const resizedUrl = canvas.toDataURL("image/jpeg", quality);
      const base64 = resizedUrl.split(",")[1] || "";

      // Smaller thumbnail for local preview persistence
      const thumbRatio = Math.min(1, 400 / Math.max(img.width, img.height, 1));
      const tw = Math.max(1, Math.round(img.width * thumbRatio));
      const th = Math.max(1, Math.round(img.height * thumbRatio));
      const tCanvas = document.createElement("canvas");
      tCanvas.width = tw;
      tCanvas.height = th;
      tCanvas.getContext("2d").drawImage(img, 0, 0, tw, th);
      const thumbUrl = tCanvas.toDataURL("image/jpeg", 0.7);

      resolve({
        fileName: file.name || "image.jpg",
        mimeType: "image/jpeg",
        base64,
        dataUrl: resizedUrl,
        thumbUrl,
      });
    };
    img.onerror = () => reject(new Error("Invalid or unsupported image format."));
    img.src = dataUrl;
  });
}

export async function fileToDocumentAttachment(file) {
  const MAX_BYTES = 10 * 1024 * 1024;
  if (file.size > MAX_BYTES) {
    throw new Error("Document is too large (max 10 MB).");
  }
  const lower = String(file.name || "").toLowerCase();
  const mimeType =
    file.type === "application/pdf" || lower.endsWith(".pdf")
      ? "application/pdf"
      : file.type.startsWith("text/") || lower.endsWith(".txt") || lower.endsWith(".md")
        ? "text/plain"
        : file.type || "application/pdf";

  const base64 = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = String(reader.result || "");
      const idx = result.indexOf(",");
      resolve(idx >= 0 ? result.slice(idx + 1) : result);
    };
    reader.onerror = () => reject(new Error("Failed to read document."));
    reader.readAsDataURL(file);
  });

  return {
    fileName: file.name || "document.pdf",
    mimeType,
    size: file.size,
    base64,
  };
}

/* ==================== GUEST LOCAL STORE ==================== */

export class LocalGuestStore {
  constructor() {
    this.isGuest = true;
    this.listeners = {
      profile: new Set(),
      convs: new Set(),
      memories: new Set(),
      usage: new Set(),
      msgs: new Map(),
    };
  }

  _emit(channel) {
    const data =
      channel === "profile"
        ? this.getProfile()
        : channel === "convs"
          ? this.getConversations()
          : channel === "memories"
            ? this.getMemories()
            : this.getUsage();
    this.listeners[channel].forEach((fn) => fn(data));
  }

  _emitMsgs(convId) {
    const set = this.listeners.msgs.get(convId);
    if (!set) return;
    const msgs = this.getMessages(convId);
    set.forEach((fn) => fn(msgs));
  }

  getProfile() {
    const saved = safeReadJson(LS_KEYS.PREFS, null);
    return {
      userId: GUEST_USER_ID,
      displayName: "Guest",
      email: "",
      preferredLanguage: getSavedUiLang(),
      themeMode: getSavedTheme(),
      saveHistoryEnabled: saved?.saveHistoryEnabled ?? true,
      voiceAutoReadEnabled: saved?.voiceAutoReadEnabled ?? false,
      subscriptionTier: "free",
      subscriptionStatus: "inactive",
      subscriptionAutoRenew: false,
      subscriptionExpiresAt: null,
      createdAt: saved?.createdAt || Date.now(),
      updatedAt: Date.now(),
    };
  }

  observeProfile(cb) {
    this.listeners.profile.add(cb);
    cb(this.getProfile());
    return () => this.listeners.profile.delete(cb);
  }

  async updatePreferences(patch) {
    const current = this.getProfile();
    const next = {
      saveHistoryEnabled: patch.saveHistoryEnabled ?? current.saveHistoryEnabled,
      voiceAutoReadEnabled: patch.voiceAutoReadEnabled ?? current.voiceAutoReadEnabled,
      createdAt: current.createdAt,
    };
    if (patch.preferredLanguage) saveUiLang(patch.preferredLanguage);
    if (patch.themeMode) saveTheme(patch.themeMode);
    safeWriteJson(LS_KEYS.PREFS, next);
    this._emit("profile");
  }

  getConversations() {
    const list = safeReadJson(LS_KEYS.CONVS, []);
    return list.sort((a, b) => {
      if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
      return timestampToMillis(b.updatedAt) - timestampToMillis(a.updatedAt);
    });
  }

  observeConversations(cb) {
    this.listeners.convs.add(cb);
    cb(this.getConversations());
    return () => this.listeners.convs.delete(cb);
  }

  getMessages(convId) {
    const list = safeReadJson(LS_KEYS.MSGS_PREFIX + convId, []);
    return list.sort((a, b) => timestampToMillis(a.createdAt) - timestampToMillis(b.createdAt));
  }

  observeMessages(convId, cb) {
    if (!this.listeners.msgs.has(convId)) this.listeners.msgs.set(convId, new Set());
    this.listeners.msgs.get(convId).add(cb);
    cb(this.getMessages(convId));
    return () => this.listeners.msgs.get(convId)?.delete(cb);
  }

  async createConversation(firstPrompt, languageCode) {
    const id = makeId("conv");
    const now = Date.now();
    const conv = {
      id,
      userId: GUEST_USER_ID,
      title: buildConversationTitle(firstPrompt),
      lastMessagePreview: buildPreview(firstPrompt),
      languageCode: languageCode || "auto",
      messageCount: 0,
      pinned: false,
      createdAt: now,
      updatedAt: now,
    };
    const list = safeReadJson(LS_KEYS.CONVS, []);
    list.unshift(conv);
    safeWriteJson(LS_KEYS.CONVS, list);
    this._emit("convs");
    return id;
  }

  async appendMessage({ convId, role, text, hasImage = false, imageLabel = null, imageThumbUrl = null, languageHint = "auto" }) {
    const now = Date.now();
    const msg = {
      id: makeId("msg"),
      userId: GUEST_USER_ID,
      conversationId: convId,
      role,
      text: String(text || "").slice(0, 32000),
      hasImage: Boolean(hasImage),
      ...(imageLabel ? { imageLabel: String(imageLabel).slice(0, 200) } : {}),
      ...(imageThumbUrl ? { imageThumbUrl } : {}),
      languageHint: languageHint || "auto",
      createdAt: now,
    };

    const msgs = this.getMessages(convId);
    msgs.push(msg);
    safeWriteJson(LS_KEYS.MSGS_PREFIX + convId, msgs);

    const convs = safeReadJson(LS_KEYS.CONVS, []);
    const idx = convs.findIndex((c) => c.id === convId);
    if (idx >= 0) {
      convs[idx] = {
        ...convs[idx],
        lastMessagePreview: buildPreview(msg.text || msg.imageLabel || ""),
        messageCount: msgs.length,
        updatedAt: now,
      };
      safeWriteJson(LS_KEYS.CONVS, convs);
    }

    this._emitMsgs(convId);
    this._emit("convs");
    return msg.id;
  }

  async renameConversation(convId, newTitle) {
    const clean = String(newTitle || "").trim().slice(0, 120);
    if (!clean) return;
    const convs = safeReadJson(LS_KEYS.CONVS, []);
    const idx = convs.findIndex((c) => c.id === convId);
    if (idx >= 0) {
      convs[idx] = { ...convs[idx], title: clean, updatedAt: Date.now() };
      safeWriteJson(LS_KEYS.CONVS, convs);
      this._emit("convs");
    }
  }

  async togglePin(convId, pinned) {
    const convs = safeReadJson(LS_KEYS.CONVS, []);
    const idx = convs.findIndex((c) => c.id === convId);
    if (idx >= 0) {
      convs[idx] = { ...convs[idx], pinned: Boolean(pinned), updatedAt: Date.now() };
      safeWriteJson(LS_KEYS.CONVS, convs);
      this._emit("convs");
    }
  }

  async deleteConversation(convId) {
    const convs = safeReadJson(LS_KEYS.CONVS, []).filter((c) => c.id !== convId);
    safeWriteJson(LS_KEYS.CONVS, convs);
    localStorage.removeItem(LS_KEYS.MSGS_PREFIX + convId);
    this._emit("convs");
  }

  async clearAllHistory() {
    const convs = safeReadJson(LS_KEYS.CONVS, []);
    convs.forEach((c) => localStorage.removeItem(LS_KEYS.MSGS_PREFIX + c.id));
    localStorage.removeItem(LS_KEYS.CONVS);
    this._emit("convs");
  }

  getMemories() {
    const list = safeReadJson(LS_KEYS.MEMORIES, []);
    return list.sort((a, b) => timestampToMillis(b.updatedAt) - timestampToMillis(a.updatedAt));
  }

  observeMemories(cb) {
    this.listeners.memories.add(cb);
    cb(this.getMemories());
    return () => this.listeners.memories.delete(cb);
  }

  async addMemory(content, category = "preference") {
    const clean = String(content || "").trim().slice(0, 240);
    if (!clean) throw new Error("Memory cannot be empty.");
    const list = this.getMemories();
    const limit = getPlanLimits("free").maxMemories;
    if (list.length >= limit) {
      throw new QuotaLimitExceededError("memory", limit, "free");
    }
    const now = Date.now();
    const item = {
      id: makeId("mem"),
      userId: GUEST_USER_ID,
      content: clean,
      category,
      enabled: true,
      createdAt: now,
      updatedAt: now,
    };
    list.unshift(item);
    safeWriteJson(LS_KEYS.MEMORIES, list);
    this._emit("memories");
    return item.id;
  }

  async toggleMemory(memoryId, enabled) {
    const list = this.getMemories().map((m) =>
      m.id === memoryId ? { ...m, enabled: Boolean(enabled), updatedAt: Date.now() } : m
    );
    safeWriteJson(LS_KEYS.MEMORIES, list);
    this._emit("memories");
  }

  async deleteMemory(memoryId) {
    const list = this.getMemories().filter((m) => m.id !== memoryId);
    safeWriteJson(LS_KEYS.MEMORIES, list);
    this._emit("memories");
  }

  getUsage(dateKey = currentUtcDateKey()) {
    return safeReadJson(LS_KEYS.USAGE_PREFIX + dateKey, emptyUsage(GUEST_USER_ID, dateKey));
  }

  observeUsage(cb) {
    this.listeners.usage.add(cb);
    cb(this.getUsage());
    return () => this.listeners.usage.delete(cb);
  }

  async consumeDailyQuota(quotaType) {
    const dateKey = currentUtcDateKey();
    const limits = getPlanLimits("free");
    const usage = this.getUsage(dateKey);

    if (quotaType === "chat") {
      if (usage.chatCount >= limits.maxDailyChats) {
        throw new QuotaLimitExceededError("chat", limits.maxDailyChats, "free");
      }
      usage.chatCount += 1;
    } else if (quotaType === "image") {
      if (usage.imageUploadCount >= limits.maxDailyImageUploads) {
        throw new QuotaLimitExceededError("image", limits.maxDailyImageUploads, "free");
      }
      usage.imageUploadCount += 1;
    } else if (quotaType === "pdf") {
      if (usage.pdfAnalysisCount >= limits.maxDailyPdfAnalyses) {
        throw new QuotaLimitExceededError("pdf", limits.maxDailyPdfAnalyses, "free");
      }
      usage.pdfAnalysisCount += 1;
    } else if (quotaType === "image_gen") {
      throw new QuotaLimitExceededError("image_gen", limits.maxDailyImageGenerations, "free");
    }

    usage.updatedAt = Date.now();
    safeWriteJson(LS_KEYS.USAGE_PREFIX + dateKey, usage);
    this._emit("usage");
    return usage;
  }

  async recordTokenEstimate(chars) {
    const delta = Math.max(0, Math.min(50000, Math.round(Number(chars || 0) / 4)));
    if (!delta) return;
    const dateKey = currentUtcDateKey();
    const usage = this.getUsage(dateKey);
    usage.tokensEstimate = Math.min(5000000, (usage.tokensEstimate || 0) + delta);
    usage.updatedAt = Date.now();
    safeWriteJson(LS_KEYS.USAGE_PREFIX + dateKey, usage);
    this._emit("usage");
  }
}

/* ==================== SHARED FIREBASE SINGLETON ==================== */

let firebaseContextPromise = null;
let cachedFirebaseContext = null;

export function getFirebaseContextSync() {
  return cachedFirebaseContext;
}

export async function resetFirebaseContext() {
  firebaseContextPromise = null;
  cachedFirebaseContext = null;
}

export async function initFirebaseIfConfigured() {
  if (cachedFirebaseContext) return cachedFirebaseContext;
  if (firebaseContextPromise) return firebaseContextPromise;

  firebaseContextPromise = (async () => {
    const webConfig = await resolveFirebaseWebConfig();
    if (!webConfig) {
      firebaseContextPromise = null;
      return null;
    }

    const [appMod, authMod, fsMod] = await Promise.all([
      import(`${CDN_BASE}/firebase-app.js`),
      import(`${CDN_BASE}/firebase-auth.js`),
      import(`${CDN_BASE}/firebase-firestore.js`),
    ]);

    const existing = appMod.getApps();
    const app = existing.length ? existing[0] : appMod.initializeApp(webConfig);

    // Optional App Check with reCAPTCHA Enterprise site key
    if (webConfig.recaptchaSiteKey) {
      try {
        const appCheckMod = await import(`${CDN_BASE}/firebase-app-check.js`);
        appCheckMod.initializeAppCheck(app, {
          provider: new appCheckMod.ReCaptchaEnterpriseProvider(webConfig.recaptchaSiteKey),
          isTokenAutoRefreshEnabled: true,
        });
      } catch (err) {
        console.warn("App Check initialization skipped:", err?.message || err);
      }
    }

    const auth = authMod.getAuth(app);
    const db = fsMod.getFirestore(app, PROJECT_METADATA.databaseId);

    const ctx = {
      app,
      auth,
      db,
      webConfig,
      authMod,
      fsMod,
      cdnBase: CDN_BASE,
    };
    cachedFirebaseContext = ctx;
    return ctx;
  })().catch((err) => {
    firebaseContextPromise = null;
    throw err;
  });

  return firebaseContextPromise;
}

/* ==================== FIREBASE CLOUD STORE ==================== */

export class FirebaseCloudStore {
  constructor(ctx, user) {
    this.isGuest = false;
    this.ctx = ctx;
    this.user = user;
    this.userId = user.uid;
    this.db = ctx.db;
    this.fs = ctx.fsMod;
    this.cachedProfile = null;
  }

  _userRef() {
    return this.fs.doc(this.db, "users", this.userId);
  }

  _convsCol() {
    return this.fs.collection(this.db, "users", this.userId, "conversations");
  }

  _msgsCol(convId) {
    return this.fs.collection(this.db, "users", this.userId, "conversations", convId, "messages");
  }

  _memoriesCol() {
    return this.fs.collection(this.db, "users", this.userId, "memories");
  }

  _usageRef(dateKey = currentUtcDateKey()) {
    return this.fs.doc(this.db, "users", this.userId, "usage", dateKey);
  }

  async ensureProfile() {
    const ref = this._userRef();
    const snap = await this.fs.getDoc(ref);
    if (!snap.exists()) {
      const payload = {
        userId: this.userId,
        displayName: String(this.user.displayName || "").slice(0, 120),
        email: String(this.user.email || "").slice(0, 200),
        preferredLanguage: getSavedUiLang(),
        themeMode: getSavedTheme(),
        saveHistoryEnabled: true,
        voiceAutoReadEnabled: false,
        subscriptionTier: "free",
        subscriptionStatus: "inactive",
        createdAt: this.fs.serverTimestamp(),
        updatedAt: this.fs.serverTimestamp(),
      };
      await this.fs.setDoc(ref, payload);
      this.cachedProfile = payload;
    } else {
      this.cachedProfile = snap.data();
    }
    return this.cachedProfile;
  }

  async refreshProfile() {
    const snap = await this.fs.getDocFromServer(this._userRef());
    if (snap.exists()) {
      this.cachedProfile = snap.data();
    }
    return this.cachedProfile;
  }

  observeProfile(cb) {
    return this.fs.onSnapshot(
      this._userRef(),
      (snap) => {
        if (snap.exists()) {
          this.cachedProfile = snap.data();
          cb(this.cachedProfile);
        }
      },
      (err) => console.warn("Profile listener error:", err?.message || err)
    );
  }

  async updatePreferences(patch) {
    const payload = { updatedAt: this.fs.serverTimestamp() };
    if (patch.preferredLanguage) {
      payload.preferredLanguage = patch.preferredLanguage;
      saveUiLang(patch.preferredLanguage);
    }
    if (patch.themeMode) {
      payload.themeMode = patch.themeMode;
      saveTheme(patch.themeMode);
    }
    if (typeof patch.saveHistoryEnabled === "boolean") {
      payload.saveHistoryEnabled = patch.saveHistoryEnabled;
    }
    if (typeof patch.voiceAutoReadEnabled === "boolean") {
      payload.voiceAutoReadEnabled = patch.voiceAutoReadEnabled;
    }
    await this.fs.updateDoc(this._userRef(), payload);
  }

  observeConversations(cb) {
    const q = this.fs.query(this._convsCol(), this.fs.orderBy("updatedAt", "desc"));
    return this.fs.onSnapshot(
      q,
      (snap) => {
        const list = snap.docs
          .map((d) => ({ id: d.id, ...d.data() }))
          .sort((a, b) => {
            if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
            return timestampToMillis(b.updatedAt) - timestampToMillis(a.updatedAt);
          });
        cb(list);
      },
      (err) => console.warn("Conversations listener error:", err?.message || err)
    );
  }

  observeMessages(convId, cb) {
    const q = this.fs.query(this._msgsCol(convId), this.fs.orderBy("createdAt", "asc"));
    return this.fs.onSnapshot(
      q,
      (snap) => {
        const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        cb(list);
      },
      (err) => console.warn("Messages listener error:", err?.message || err)
    );
  }

  async createConversation(firstPrompt, languageCode) {
    const ref = this.fs.doc(this._convsCol());
    await this.fs.setDoc(ref, {
      userId: this.userId,
      title: buildConversationTitle(firstPrompt),
      lastMessagePreview: buildPreview(firstPrompt),
      languageCode: languageCode || "auto",
      messageCount: 0,
      pinned: false,
      createdAt: this.fs.serverTimestamp(),
      updatedAt: this.fs.serverTimestamp(),
    });
    return ref.id;
  }

  async appendMessage({ convId, role, text, hasImage = false, imageLabel = null, languageHint = "auto" }) {
    const convRef = this.fs.doc(this._convsCol(), convId);
    const msgRef = this.fs.doc(this._msgsCol(convId));

    const cleanText = String(text || "").slice(0, 32000);
    const msgBody = {
      userId: this.userId,
      conversationId: convId,
      role,
      text: cleanText,
      hasImage: Boolean(hasImage),
      languageHint: languageHint || "auto",
      createdAt: this.fs.serverTimestamp(),
    };
    if (imageLabel) {
      msgBody.imageLabel = String(imageLabel).slice(0, 200);
    }

    const batch = this.fs.writeBatch(this.db);
    batch.set(msgRef, msgBody);
    batch.update(convRef, {
      lastMessagePreview: buildPreview(cleanText || imageLabel || ""),
      messageCount: this.fs.increment(1),
      updatedAt: this.fs.serverTimestamp(),
    });
    await batch.commit();
    return msgRef.id;
  }

  async renameConversation(convId, newTitle) {
    const clean = String(newTitle || "").trim().slice(0, 120);
    if (!clean) return;
    await this.fs.updateDoc(this.fs.doc(this._convsCol(), convId), {
      title: clean,
      updatedAt: this.fs.serverTimestamp(),
    });
  }

  async togglePin(convId, pinned) {
    await this.fs.updateDoc(this.fs.doc(this._convsCol(), convId), {
      pinned: Boolean(pinned),
      updatedAt: this.fs.serverTimestamp(),
    });
  }

  async deleteConversation(convId) {
    const msgsSnap = await this.fs.getDocs(this._msgsCol(convId));
    const batch = this.fs.writeBatch(this.db);
    msgsSnap.docs.forEach((d) => batch.delete(d.ref));
    batch.delete(this.fs.doc(this._convsCol(), convId));
    await batch.commit();
  }

  async clearAllHistory() {
    const convsSnap = await this.fs.getDocs(this._convsCol());
    for (const cDoc of convsSnap.docs) {
      await this.deleteConversation(cDoc.id);
    }
  }

  observeMemories(cb) {
    const q = this.fs.query(this._memoriesCol(), this.fs.orderBy("updatedAt", "desc"));
    return this.fs.onSnapshot(
      q,
      (snap) => {
        cb(snap.docs.map((d) => ({ id: d.id, ...d.data() })));
      },
      (err) => console.warn("Memories listener error:", err?.message || err)
    );
  }

  async addMemory(content, category = "preference") {
    const clean = String(content || "").trim().slice(0, 240);
    if (!clean) throw new Error("Memory cannot be empty.");
    const isPrem = hasVerifiedActivePremium(this.cachedProfile);
    const tier = isPrem ? "premium" : "free";
    const limit = getPlanLimits(tier).maxMemories;
    const existing = await this.fs.getDocs(this._memoriesCol());
    if (existing.size >= limit) {
      throw new QuotaLimitExceededError("memory", limit, tier);
    }
    const ref = this.fs.doc(this._memoriesCol());
    await this.fs.setDoc(ref, {
      userId: this.userId,
      content: clean,
      category,
      enabled: true,
      createdAt: this.fs.serverTimestamp(),
      updatedAt: this.fs.serverTimestamp(),
    });
    return ref.id;
  }

  async toggleMemory(memoryId, enabled) {
    await this.fs.updateDoc(this.fs.doc(this._memoriesCol(), memoryId), {
      enabled: Boolean(enabled),
      updatedAt: this.fs.serverTimestamp(),
    });
  }

  async deleteMemory(memoryId) {
    await this.fs.deleteDoc(this.fs.doc(this._memoriesCol(), memoryId));
  }

  observeUsage(cb) {
    const dateKey = currentUtcDateKey();
    return this.fs.onSnapshot(
      this._usageRef(dateKey),
      (snap) => {
        if (snap.exists()) cb(snap.data());
        else cb(emptyUsage(this.userId, dateKey));
      },
      (err) => console.warn("Usage listener error:", err?.message || err)
    );
  }

  async consumeDailyQuota(quotaType) {
    const dateKey = currentUtcDateKey();
    const ref = this._usageRef(dateKey);

    return this.fs.runTransaction(this.db, async (tx) => {
      const userSnap = await tx.get(this._userRef());
      const profile = userSnap.exists() ? userSnap.data() : this.cachedProfile;
      const tier = hasVerifiedActivePremium(profile) ? "premium" : "free";
      const limits = getPlanLimits(tier);

      const snap = await tx.get(ref);
      const current = snap.exists() ? snap.data() : emptyUsage(this.userId, dateKey);

      const next = {
        userId: this.userId,
        dateKey,
        chatCount: Number(current.chatCount || 0),
        imageUploadCount: Number(current.imageUploadCount || 0),
        pdfAnalysisCount: Number(current.pdfAnalysisCount || 0),
        imageGenCount: Number(current.imageGenCount || 0),
        tokensEstimate: Number(current.tokensEstimate || 0),
        updatedAt: this.fs.serverTimestamp(),
      };

      if (quotaType === "chat") {
        if (next.chatCount >= limits.maxDailyChats) {
          throw new QuotaLimitExceededError("chat", limits.maxDailyChats, tier);
        }
        next.chatCount += 1;
      } else if (quotaType === "image") {
        if (next.imageUploadCount >= limits.maxDailyImageUploads) {
          throw new QuotaLimitExceededError("image", limits.maxDailyImageUploads, tier);
        }
        next.imageUploadCount += 1;
      } else if (quotaType === "pdf") {
        if (next.pdfAnalysisCount >= limits.maxDailyPdfAnalyses) {
          throw new QuotaLimitExceededError("pdf", limits.maxDailyPdfAnalyses, tier);
        }
        next.pdfAnalysisCount += 1;
      } else if (quotaType === "image_gen") {
        if (next.imageGenCount >= limits.maxDailyImageGenerations) {
          throw new QuotaLimitExceededError("image_gen", limits.maxDailyImageGenerations, tier);
        }
        next.imageGenCount += 1;
      }

      tx.set(ref, next);
      return next;
    });
  }

  async recordTokenEstimate(chars) {
    const delta = Math.max(0, Math.min(50000, Math.round(Number(chars || 0) / 4)));
    if (!delta) return;
    const dateKey = currentUtcDateKey();
    const ref = this._usageRef(dateKey);

    try {
      await this.fs.runTransaction(this.db, async (tx) => {
        const snap = await tx.get(ref);
        const current = snap.exists() ? snap.data() : emptyUsage(this.userId, dateKey);
        const nextTokens = Math.min(5000000, Number(current.tokensEstimate || 0) + delta);
        tx.set(ref, {
          userId: this.userId,
          dateKey,
          chatCount: Number(current.chatCount || 0),
          imageUploadCount: Number(current.imageUploadCount || 0),
          pdfAnalysisCount: Number(current.pdfAnalysisCount || 0),
          imageGenCount: Number(current.imageGenCount || 0),
          tokensEstimate: nextTokens,
          updatedAt: this.fs.serverTimestamp(),
        });
      });
    } catch (err) {
      console.warn("Token tracking skipped:", err?.message || err);
    }
  }
}

export async function signInWithGoogle() {
  const ctx = await initFirebaseIfConfigured();
  if (!ctx) {
    throw new Error("Firebase Web App is not configured yet. Configure it in Settings → Web Firebase Connection or deploy to Firebase Hosting.");
  }
  const provider = new ctx.authMod.GoogleAuthProvider();
  provider.setCustomParameters({ prompt: "select_account" });
  try {
    const cred = await ctx.authMod.signInWithPopup(ctx.auth, provider);
    return cred.user;
  } catch (err) {
    // Popup blocked on mobile browsers -> fallback to redirect
    if (err?.code === "auth/popup-blocked") {
      await ctx.authMod.signInWithRedirect(ctx.auth, provider);
      return null;
    }
    throw err;
  }
}

export async function signOutFirebase() {
  const ctx = await initFirebaseIfConfigured();
  if (ctx?.auth) {
    await ctx.authMod.signOut(ctx.auth);
  }
}
