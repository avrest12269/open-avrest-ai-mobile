/**
 * Open Avrest AI — Responsive Web Application Controller.
 * Shares exact branding, design palettes, Kurdish dialects, freemium quotas,
 * Gemini AI backend, and Firebase Firestore database with the Android app.
 */

import { PROJECT_METADATA, loadSavedWebConfig, saveWebConfig } from "./config.js";
import { GeminiWebService } from "./gemini.js";
import { icon } from "./icons.js";
import { escapeHtml, renderMarkdownToElement } from "./markdown.js";
import {
  AI_TOOL_MODES,
  APP_LANGUAGES,
  CHAT_LANGUAGE_MODES,
  KURDISH_DIALECTS,
  MEMORY_CATEGORIES,
  NON_KURDISH_LANGUAGES,
  PREMIUM_MONTHLY_PRICE_USD,
  QuotaLimitExceededError,
  THEME_MODES,
  containsRtlScript,
  getAppLanguage,
  getChatLanguageMode,
  getPlanLimits,
  resolveSubscriptionStatus,
} from "./models.js";
import {
  FirebaseCloudStore,
  LocalGuestStore,
  fileToCompressedImage,
  fileToDocumentAttachment,
  getSavedTheme,
  getSavedUiLang,
  initFirebaseIfConfigured,
  isGuestSessionSaved,
  resetFirebaseContext,
  saveTheme,
  saveUiLang,
  setGuestSessionSaved,
  signInWithGoogle,
  signOutFirebase,
} from "./storage.js";
import { getStrings } from "./strings.js";
import { VoiceService } from "./voice.js";

const TOOL_ICONS = {
  general: "chat",
  reasoning: "brain",
  coding: "code",
  translator: "translate",
  study: "school",
  pdf: "pdf",
  image_gen: "sparkles",
};

const appRoot = document.getElementById("app");
const modalRoot = document.getElementById("modal-root");
const toastRoot = document.getElementById("toast-root");

const voice = new VoiceService();
const gemini = new GeminiWebService();

const state = {
  booting: true,
  firebaseReady: false,
  firebaseSource: null,
  authLoading: false,
  authError: null,
  user: null,
  isGuest: false,
  store: null,
  unsubs: [],
  msgUnsub: null,

  screen: "auth", // auth | chat | settings | premium | memory
  drawerOpen: false,

  uiLang: getSavedUiLang(),
  themeMode: getSavedTheme(),
  profile: null,
  conversations: [],
  activeConvId: null,
  messages: [],
  memories: [],
  usage: {
    chatCount: 0,
    imageUploadCount: 0,
    pdfAnalysisCount: 0,
    imageGenCount: 0,
    tokensEstimate: 0,
  },
  searchQuery: "",

  draft: "",
  chatLangMode: "auto",
  toolMode: "general",
  translateTarget: "ckb",
  attachedImage: null,
  attachedDoc: null,

  isStreaming: false,
  isGeneratingImage: false,
  streamingText: "",
  streamingConvId: null,
  streamAbort: null,
  chatError: null,
  generatedImages: new Map(), // local message id -> dataUrl (in-session / guest)
  localThumbnails: new Map(), // message id -> thumbUrl

  isListening: false,
  speakingId: null,
  copiedId: null,

  memoryInput: "",
  memoryCategory: "preference",
  modal: null, // { type, payload }
};

voice.onSpeakingChange = (speaking, id) => {
  state.speakingId = speaking ? id : null;
  document.querySelectorAll("[data-speak-id]").forEach((btn) => {
    const active = speaking && btn.dataset.speakId === id;
    btn.classList.toggle("active", active);
    btn.setAttribute("aria-label", active ? t().stopReading : t().readAloud);
  });
};

function t() {
  return getStrings(state.uiLang);
}

function getLangInfo() {
  return getAppLanguage(state.uiLang);
}

function getSubStatus() {
  return resolveSubscriptionStatus(state.profile);
}

function getCurrentPlanTier() {
  return getSubStatus().isActivePremium ? "premium" : "free";
}

function getCurrentLimits() {
  return getPlanLimits(getCurrentPlanTier());
}

function applyDocumentThemeAndDir() {
  const info = getLangInfo();
  document.documentElement.setAttribute("data-theme", state.themeMode || "oled_black");
  document.documentElement.setAttribute("dir", info.isRtl ? "rtl" : "ltr");
  document.documentElement.setAttribute("lang", info.code);
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) {
    meta.setAttribute("content", state.themeMode === "electric_dark" ? "#050912" : state.themeMode === "neon_midnight" ? "#080814" : "#030307");
  }
}

function showToast(message) {
  const el = document.createElement("div");
  el.className = "toast";
  el.textContent = String(message || "");
  toastRoot.appendChild(el);
  setTimeout(() => {
    el.style.transition = "opacity 0.25s";
    el.style.opacity = "0";
    setTimeout(() => el.remove(), 260);
  }, 2800);
}

function clearStoreListeners() {
  state.unsubs.forEach((fn) => {
    try {
      fn?.();
    } catch {
      // ignore
    }
  });
  state.unsubs = [];
  if (state.msgUnsub) {
    try {
      state.msgUnsub();
    } catch {
      // ignore
    }
    state.msgUnsub = null;
  }
}

function attachStore(store, isGuest) {
  clearStoreListeners();
  state.store = store;
  state.isGuest = isGuest;
  state.activeConvId = null;
  state.messages = [];
  state.conversations = [];
  state.memories = [];
  state.chatError = null;
  state.attachedImage = null;
  state.attachedDoc = null;

  state.unsubs.push(
    store.observeProfile((profile) => {
      state.profile = profile;
      if (profile?.preferredLanguage) {
        state.uiLang = profile.preferredLanguage;
        saveUiLang(state.uiLang);
      }
      if (profile?.themeMode) {
        state.themeMode = profile.themeMode;
        saveTheme(state.themeMode);
      }
      applyDocumentThemeAndDir();
      render();
    }),
    store.observeConversations((list) => {
      state.conversations = list;
      if (state.screen === "chat") render();
    }),
    store.observeMemories((list) => {
      state.memories = list;
      if (state.screen === "memory") render();
    }),
    store.observeUsage((u) => {
      state.usage = u || state.usage;
      if (state.screen === "premium") render();
    })
  );
}

function selectConversation(convId) {
  if (state.msgUnsub) {
    state.msgUnsub();
    state.msgUnsub = null;
  }
  state.activeConvId = convId;
  state.drawerOpen = false;
  state.screen = "chat";
  state.chatError = null;

  if (!convId || !state.store) {
    state.messages = [];
    render();
    return;
  }

  state.msgUnsub = state.store.observeMessages(convId, (msgs) => {
    state.messages = msgs;
    if (state.screen === "chat") {
      render();
      scrollChatToBottom();
    }
  });
  render();
}

function startNewChat() {
  if (state.streamAbort) {
    state.streamAbort.abort();
    state.streamAbort = null;
  }
  state.isStreaming = false;
  state.isGeneratingImage = false;
  state.streamingText = "";
  state.streamingConvId = null;
  state.attachedImage = null;
  state.attachedDoc = null;
  state.chatError = null;
  selectConversation(null);
}

function scrollChatToBottom() {
  requestAnimationFrame(() => {
    const scroller = document.getElementById("chat-scroll");
    if (scroller) scroller.scrollTop = scroller.scrollHeight;
  });
}

function resolveSpeechLocale() {
  const mode = getChatLanguageMode(state.chatLangMode);
  if (mode.speechLocaleTag) return mode.speechLocaleTag;
  return getLangInfo().speechLocaleTag || "en-US";
}

function openQuotaModal(err) {
  const s = t();
  const body =
    err.quotaType === "image"
      ? s.quotaImageLimitBody
      : err.quotaType === "chat"
        ? s.quotaChatLimitBody
        : err.quotaType === "pdf"
          ? s.quotaPdfLimitBody
          : err.quotaType === "image_gen"
            ? s.quotaImageGenLockedBody
            : s.quotaMemoryLimitBody;
  state.modal = { type: "quota", title: s.quotaLimitTitle, body };
  renderModal();
}

function openBillingModal() {
  const s = t();
  state.modal = {
    type: "billing",
    title: s.billingDialogTitle,
    body: state.isGuest ? `${s.signInRequiredForBilling}\n\n${s.billingDialogBody}` : s.billingDialogBody,
  };
  renderModal();
}

/* ==================== ACTIONS ==================== */

async function handleSelectUiLanguage(code) {
  state.uiLang = code;
  saveUiLang(code);
  applyDocumentThemeAndDir();
  render();
  if (state.store) {
    try {
      await state.store.updatePreferences({ preferredLanguage: code });
    } catch {
      // Non-blocking preference save
    }
  }
}

async function handleSelectTheme(mode) {
  state.themeMode = mode;
  saveTheme(mode);
  applyDocumentThemeAndDir();
  render();
  if (state.store) {
    try {
      await state.store.updatePreferences({ themeMode: mode });
    } catch {
      // Non-blocking
    }
  }
}

async function handleEnterGuest() {
  state.authError = null;
  setGuestSessionSaved(true);
  attachStore(new LocalGuestStore(), true);
  state.screen = "chat";
  render();
}

async function handleGoogleSignIn() {
  state.authError = null;
  state.authLoading = true;
  render();
  try {
    const user = await signInWithGoogle();
    if (user) {
      setGuestSessionSaved(false);
      // onAuthStateChanged listener attaches CloudStore and moves to chat
    }
  } catch (err) {
    state.authError = err?.message || "Google Sign-In failed.";
  } finally {
    state.authLoading = false;
    render();
  }
}

async function handleSignOut() {
  voice.stopListening();
  voice.stopSpeaking();
  if (state.streamAbort) state.streamAbort.abort();
  clearStoreListeners();
  setGuestSessionSaved(false);

  if (!state.isGuest && state.user) {
    try {
      await signOutFirebase();
    } catch {
      // ignore
    }
  }

  state.user = null;
  state.isGuest = false;
  state.store = null;
  state.profile = null;
  state.conversations = [];
  state.messages = [];
  state.activeConvId = null;
  state.screen = "auth";
  state.drawerOpen = false;
  render();
}

async function handleSendPrompt(overridePrompt = null) {
  if (state.isStreaming || state.isGeneratingImage) return;
  if (!state.store) return;

  const rawPrompt = overridePrompt !== null ? overridePrompt : state.draft;
  const promptText = String(rawPrompt || "").trim();
  const image = state.attachedImage;
  const doc = state.attachedDoc;

  if (!promptText && !image && !doc) return;

  state.chatError = null;

  // Image Generation mode
  if (state.toolMode === "image_gen" && !image && !doc) {
    await handleImageGeneration(promptText);
    return;
  }

  // Enforce plan quotas BEFORE sending
  try {
    await state.store.consumeDailyQuota("chat");
    if (image) await state.store.consumeDailyQuota("image");
    if (doc) await state.store.consumeDailyQuota("pdf");
  } catch (err) {
    if (err instanceof QuotaLimitExceededError) {
      openQuotaModal(err);
      return;
    }
    state.chatError = err?.message || "Could not verify daily quota.";
    render();
    return;
  }

  const shouldSave = state.profile?.saveHistoryEnabled !== false;
  const historySnapshot = [...state.messages];

  const effectivePrompt =
    state.toolMode === "translator" && promptText
      ? `Translate the following text accurately into ${getAppLanguage(state.translateTarget).nativeLabel}:\n\n${promptText}`
      : promptText;

  if (overridePrompt === null) {
    state.draft = "";
  }
  state.attachedImage = null;
  state.attachedDoc = null;

  let convId = state.activeConvId;
  try {
    if (shouldSave) {
      if (!convId) {
        const titleSource = promptText || doc?.fileName || image?.fileName || "Image Analysis";
        convId = await state.store.createConversation(titleSource, state.chatLangMode);
        state.activeConvId = convId;
        if (state.msgUnsub) state.msgUnsub();
        state.msgUnsub = state.store.observeMessages(convId, (msgs) => {
          state.messages = msgs;
          if (state.screen === "chat") {
            render();
            scrollChatToBottom();
          }
        });
      }
      const userMsgId = await state.store.appendMessage({
        convId,
        role: "user",
        text: promptText || (doc ? doc.fileName : image ? image.fileName : ""),
        hasImage: Boolean(image),
        imageLabel: doc ? `PDF: ${doc.fileName}` : image ? image.fileName : null,
        imageThumbUrl: image?.thumbUrl || null,
        languageHint: state.chatLangMode,
      });
      if (image?.thumbUrl) {
        state.localThumbnails.set(userMsgId, image.thumbUrl);
      }
    } else {
      // Incognito local-only session message
      const localId = `inc_${Date.now()}`;
      state.messages = [
        ...state.messages,
        {
          id: localId,
          role: "user",
          text: promptText || (doc ? doc.fileName : image?.fileName || ""),
          hasImage: Boolean(image),
          imageLabel: doc ? `PDF: ${doc.fileName}` : image ? image.fileName : null,
          imageThumbUrl: image?.thumbUrl || null,
          createdAt: Date.now(),
        },
      ];
    }
  } catch (err) {
    state.chatError = err?.message || "Failed to save message.";
    render();
    return;
  }

  state.isStreaming = true;
  state.streamingText = "";
  state.streamingConvId = convId;
  const abortController = new AbortController();
  state.streamAbort = abortController;
  render();
  scrollChatToBottom();

  try {
    const activeTool = doc && state.toolMode === "general" ? "pdf" : state.toolMode;
    const reply = await gemini.streamReply({
      history: historySnapshot,
      prompt: effectivePrompt,
      image,
      documentAttachment: doc,
      languageMode: state.chatLangMode,
      toolMode: activeTool,
      planTier: getCurrentPlanTier(),
      memories: state.memories,
      signal: abortController.signal,
      onChunk: (partial) => {
        state.streamingText = partial;
        updateStreamingBubbleDom(partial);
        scrollChatToBottom();
      },
    });

    await state.store.recordTokenEstimate((effectivePrompt || "").length + reply.length);

    if (shouldSave && convId) {
      await state.store.appendMessage({
        convId,
        role: "model",
        text: reply,
        languageHint: state.chatLangMode,
      });
    } else {
      state.messages = [
        ...state.messages,
        { id: `inc_ai_${Date.now()}`, role: "model", text: reply, createdAt: Date.now() },
      ];
    }

    if (state.profile?.voiceAutoReadEnabled) {
      voice.speak({
        id: "auto_latest",
        text: reply,
        localeTag: containsRtlScript(reply) ? resolveSpeechLocale() : "en-US",
      });
    }
  } catch (err) {
    if (err?.name !== "AbortError") {
      state.chatError = err?.message || "AI request failed.";
    }
  } finally {
    state.isStreaming = false;
    state.streamingText = "";
    state.streamingConvId = null;
    state.streamAbort = null;
    render();
    scrollChatToBottom();
  }
}

async function handleImageGeneration(promptText) {
  if (!promptText) return;
  try {
    await state.store.consumeDailyQuota("image_gen");
  } catch (err) {
    if (err instanceof QuotaLimitExceededError) {
      openQuotaModal(err);
      return;
    }
    state.chatError = err?.message || "Unable to verify image generation quota.";
    render();
    return;
  }

  state.draft = "";
  const shouldSave = state.profile?.saveHistoryEnabled !== false;
  let convId = state.activeConvId;

  if (shouldSave) {
    if (!convId) {
      convId = await state.store.createConversation(promptText, state.chatLangMode);
      state.activeConvId = convId;
      if (state.msgUnsub) state.msgUnsub();
      state.msgUnsub = state.store.observeMessages(convId, (msgs) => {
        state.messages = msgs;
        if (state.screen === "chat") {
          render();
          scrollChatToBottom();
        }
      });
    }
    await state.store.appendMessage({
      convId,
      role: "user",
      text: promptText,
      languageHint: state.chatLangMode,
    });
  } else {
    state.messages = [
      ...state.messages,
      { id: `inc_img_u_${Date.now()}`, role: "user", text: promptText, createdAt: Date.now() },
    ];
  }

  state.isGeneratingImage = true;
  render();
  scrollChatToBottom();

  try {
    const dataUrl = await gemini.generateImage(promptText);
    const label = `Generated image: ${promptText}`;
    if (shouldSave && convId) {
      const id = await state.store.appendMessage({
        convId,
        role: "model",
        text: label,
        hasImage: true,
        imageLabel: promptText.slice(0, 120),
        imageThumbUrl: state.isGuest ? dataUrl : null,
        languageHint: state.chatLangMode,
      });
      state.generatedImages.set(id, dataUrl);
    } else {
      const id = `inc_img_a_${Date.now()}`;
      state.generatedImages.set(id, dataUrl);
      state.messages = [
        ...state.messages,
        { id, role: "model", text: label, hasImage: true, createdAt: Date.now() },
      ];
    }
  } catch (err) {
    state.chatError = err?.message || "Image generation failed.";
  } finally {
    state.isGeneratingImage = false;
    render();
    scrollChatToBottom();
  }
}

function handleToggleVoice() {
  if (state.isListening) {
    voice.stopListening();
    state.isListening = false;
    render();
    return;
  }
  if (!voice.isSttSupported) {
    showToast(t().speechUnavailable);
    return;
  }
  state.isListening = true;
  const started = voice.startListening({
    localeTag: resolveSpeechLocale(),
    onPartial: (text) => {
      state.draft = text;
      const ta = document.getElementById("composer-textarea");
      if (ta) {
        ta.value = text;
        autoResizeTextarea(ta);
      }
      updateSendButtonState();
    },
    onFinal: (text) => {
      state.draft = text;
      const ta = document.getElementById("composer-textarea");
      if (ta) {
        ta.value = text;
        autoResizeTextarea(ta);
      }
      updateSendButtonState();
    },
    onError: (code) => {
      showToast(code === "unsupported" ? t().speechUnavailable : `Voice error: ${code}`);
    },
    onEnd: () => {
      state.isListening = false;
      render();
    },
  });
  if (!started) state.isListening = false;
  render();
}

function handleRegenerate() {
  const lastUser = [...state.messages].reverse().find((m) => m.role === "user");
  if (lastUser?.text) {
    handleSendPrompt(lastUser.text);
  }
}

function autoResizeTextarea(ta) {
  if (!ta) return;
  ta.style.height = "auto";
  ta.style.height = `${Math.min(140, ta.scrollHeight)}px`;
}

function updateSendButtonState() {
  const btn = document.getElementById("send-btn");
  const cap = document.getElementById("input-capsule");
  const hasContent = Boolean(state.draft.trim() || state.attachedImage || state.attachedDoc);
  if (btn && !state.isStreaming && !state.isGeneratingImage) {
    btn.classList.toggle("ready", hasContent);
    btn.disabled = !hasContent;
  }
  if (cap) cap.classList.toggle("has-content", hasContent);
}

function updateStreamingBubbleDom(text) {
  const container = document.getElementById("streaming-md-body");
  if (container) {
    renderMarkdownToElement(text, container);
  }
}

/* ==================== RENDERERS ==================== */

function renderEmblem(size = 40, pulsing = false) {
  return `
    <span class="emblem-wrap" style="width:${size}px;height:${size}px">
      ${pulsing ? '<span class="emblem-glow"></span>' : ""}
      <img class="emblem-img" src="./assets/ic_avrest_emblem.png" alt="Open Avrest AI" />
    </span>
  `;
}

function renderPoweredFooter() {
  return `
    <div class="powered-footer">
      ${icon("sparkles", 14)}
      <span>Powered by Avrest</span>
    </div>
  `;
}

function renderAuthScreen() {
  const s = t();
  const row1 = KURDISH_DIALECTS.slice(0, 2); // Sorani, Badini (Kurmanji)
  const row2 = KURDISH_DIALECTS.slice(2, 4); // Hawrami, Zazaki
  const row3 = KURDISH_DIALECTS[4]; // Laki

  return `
    <div class="auth-screen">
      <div class="auth-banner">
        <img src="./assets/img_avrest_banner.jpg" alt="" />
      </div>
      <div class="auth-inner">
        <div class="auth-lang-group">
          <div class="auth-top-lang-panel">
            ${NON_KURDISH_LANGUAGES.map(
              (lang) => `
              <button
                type="button"
                class="auth-top-lang-btn ${state.uiLang === lang.code ? "active" : ""}"
                data-lang-pick="${lang.code}"
              >${escapeHtml(lang.shortLabel)}</button>
            `
            ).join("")}
          </div>

          <div class="kurdish-dialect-section gradient-border-soft" dir="rtl">
            <div class="kurdish-row kurdish-row-1">
              ${row1
                .map(
                  (d) => `
                <button
                  type="button"
                  class="kurdish-chip ${state.uiLang === d.code ? "active" : ""}"
                  data-lang-pick="${d.code}"
                >${escapeHtml(d.dialectLabel)}</button>
              `
                )
                .join("")}
            </div>
            <div class="kurdish-row kurdish-row-2">
              ${row2
                .map(
                  (d) => `
                <button
                  type="button"
                  class="kurdish-chip ${state.uiLang === d.code ? "active" : ""}"
                  data-lang-pick="${d.code}"
                >${escapeHtml(d.dialectLabel)}</button>
              `
                )
                .join("")}
            </div>
            <button
              type="button"
              class="kurdish-chip kurdish-chip-center ${state.uiLang === row3.code ? "active" : ""}"
              data-lang-pick="${row3.code}"
            >${escapeHtml(row3.dialectLabel)}</button>
          </div>
        </div>

        <div class="auth-hero">
          ${renderEmblem(112, true)}
          <h1>${escapeHtml(s.signInTitle)}</h1>
          <div class="auth-tagline">${escapeHtml(s.tagline)}</div>
          <p class="auth-subtitle">${escapeHtml(s.signInSubtitle)}</p>
        </div>

        <div class="auth-actions">
          ${state.authError ? `<div class="error-box">${escapeHtml(state.authError)}</div>` : ""}
          <button type="button" class="btn-primary" id="btn-google-signin" ${state.authLoading ? "disabled" : ""}>
            ${state.authLoading ? '<span class="spinner"></span>' : `${icon("login", 20)}<span>${escapeHtml(s.signInWithGoogle)}</span>`}
          </button>
          <button type="button" class="btn-outline" id="btn-guest-mode" ${state.authLoading ? "disabled" : ""}>
            ${icon("user", 18)}
            <span>${escapeHtml(s.continueAsGuest)}</span>
          </button>
          ${!state.firebaseReady ? `<div class="auth-note">${escapeHtml(s.webSetupGuestOnly)}</div>` : ""}
          ${renderPoweredFooter()}
        </div>
      </div>
    </div>
  `;
}

function renderSidebar() {
  const s = t();
  const q = state.searchQuery.trim().toLowerCase();
  const filtered = state.conversations.filter((c) => {
    if (!q) return true;
    return (
      String(c.title || "").toLowerCase().includes(q) ||
      String(c.lastMessagePreview || "").toLowerCase().includes(q)
    );
  });
  const pinned = filtered.filter((c) => c.pinned);
  const recent = filtered.filter((c) => !c.pinned);
  const isPrem = getSubStatus().isActivePremium;

  const renderConvItem = (c) => {
    const langInfo = getChatLanguageMode(c.languageCode);
    const active = c.id === state.activeConvId && state.screen === "chat";
    return `
      <div class="conv-item ${active ? "active" : ""}" data-select-conv="${escapeHtml(c.id)}">
        ${c.pinned ? icon("pin", 15) : icon("chat", 15)}
        <div class="conv-item-text">
          <div class="conv-item-title">${escapeHtml(c.title || s.newChat)}</div>
          ${c.languageCode && c.languageCode !== "auto" ? `<div class="conv-item-lang">${escapeHtml(langInfo.menuLabel)}</div>` : ""}
        </div>
        <div class="conv-actions">
          <button type="button" class="conv-action-btn" data-pin-conv="${escapeHtml(c.id)}" data-pinned="${c.pinned ? "1" : "0"}" title="${escapeHtml(c.pinned ? s.unpinChat : s.pinChat)}">
            ${icon("pin", 14)}
          </button>
          <button type="button" class="conv-action-btn" data-rename-conv="${escapeHtml(c.id)}" title="${escapeHtml(s.renameChat)}">
            ${icon("edit", 14)}
          </button>
          <button type="button" class="conv-action-btn danger" data-delete-conv="${escapeHtml(c.id)}" title="${escapeHtml(s.deleteChat)}">
            ${icon("trash", 14)}
          </button>
        </div>
      </div>
    `;
  };

  const displayName = state.isGuest
    ? s.guestModeLabel
    : state.profile?.displayName || state.user?.displayName || state.user?.email || "User";
  const displaySub = state.isGuest
    ? s.guestModeLocalDesc
    : state.profile?.email || state.user?.email || "";
  const avatarChar = (displayName || "A").slice(0, 1).toUpperCase();

  return `
    <div class="sidebar-backdrop ${state.drawerOpen ? "open" : ""}" id="sidebar-backdrop"></div>
    <aside class="sidebar ${state.drawerOpen ? "open" : ""}" aria-label="${escapeHtml(s.chatHistory)}">
      <div class="sidebar-brand">
        ${renderEmblem(38, false)}
        <div class="sidebar-brand-text">
          <div class="sidebar-brand-title">${escapeHtml(s.appName)}</div>
          <div class="sidebar-brand-sub">${escapeHtml(s.chatHistory)}</div>
        </div>
        <button type="button" class="icon-btn mobile-only" id="btn-close-drawer" aria-label="${escapeHtml(s.close)}">
          ${icon("close", 18)}
        </button>
      </div>

      <button type="button" class="btn-primary" id="btn-new-chat-sidebar" style="min-height:46px;font-size:14px">
        ${icon("newChat", 18)}
        <span>${escapeHtml(s.newChat)}</span>
      </button>

      <div class="sidebar-search">
        ${icon("search", 16)}
        <input id="sidebar-search-input" type="search" value="${escapeHtml(state.searchQuery)}" placeholder="${escapeHtml(s.searchChats)}" />
      </div>

      <div class="sidebar-list">
        ${
          filtered.length === 0
            ? `<div class="sidebar-empty">${icon("sparkles", 24)}<span>${escapeHtml(s.noHistoryYet)}</span></div>`
            : `
              ${pinned.length ? `<div class="sidebar-section-label pinned">${escapeHtml(s.pinnedChats)}</div>${pinned.map(renderConvItem).join("")}` : ""}
              ${recent.length ? `<div class="sidebar-section-label">${escapeHtml(s.recentChats)}</div>${recent.map(renderConvItem).join("")}` : ""}
            `
        }
      </div>

      <div class="sidebar-divider"></div>

      <div class="sidebar-shortcuts">
        <button type="button" class="shortcut-pill premium ${isPrem ? "active" : ""}" id="btn-nav-premium">
          ${icon("crown", 15)}
          <span>${escapeHtml(isPrem ? s.planPremiumLabel : s.planFreeLabel)}</span>
        </button>
        <button type="button" class="shortcut-pill" id="btn-nav-memory">
          ${icon("brain", 15)}
          <span>${escapeHtml(s.memoryTitle.split(" ")[0])}</span>
        </button>
      </div>

      <button type="button" class="sidebar-profile" id="btn-nav-settings">
        <span class="avatar-circle">${state.isGuest ? icon("user", 18) : escapeHtml(avatarChar)}</span>
        <div class="profile-meta">
          <div class="profile-name">${escapeHtml(displayName)}</div>
          <div class="profile-sub">${escapeHtml(displaySub)}</div>
        </div>
        ${icon("settings", 18)}
      </button>
    </aside>
  `;
}

function renderTopbar(title, showBack = false) {
  const s = t();
  const isPrem = getSubStatus().isActivePremium;
  return `
    <header class="topbar">
      <div class="topbar-left">
        ${
          showBack
            ? `<button type="button" class="icon-btn" id="btn-nav-back" aria-label="${escapeHtml(s.back)}">${icon("back", 20)}</button>`
            : `<button type="button" class="icon-btn mobile-only" id="btn-open-drawer" aria-label="${escapeHtml(s.chatHistory)}">${icon("menu", 20)}</button>`
        }
        <span class="topbar-title">${escapeHtml(title)}</span>
      </div>
      <div class="topbar-right">
        ${
          !showBack
            ? `
            <button type="button" class="plan-pill ${isPrem ? "pro" : ""}" id="btn-topbar-premium">
              ${icon("crown", 14)}
              <span>${escapeHtml(isPrem ? "Pro" : s.planFreeLabel)}</span>
            </button>
            <button type="button" class="icon-btn" id="btn-new-chat-top" title="${escapeHtml(s.newChat)}" aria-label="${escapeHtml(s.newChat)}">
              ${icon("newChat", 20)}
            </button>
          `
            : ""
        }
      </div>
    </header>
  `;
}

function renderWelcomeEmpty() {
  const s = t();
  return `
    <div class="welcome-empty">
      <div class="welcome-banner-bg">
        <img src="./assets/img_avrest_banner.jpg" alt="" />
      </div>
      ${renderEmblem(88, true)}
      <h2>${escapeHtml(s.welcomeHeading)}</h2>
      <p>${escapeHtml(s.welcomeSubheading)}</p>
      <div class="starter-grid">
        ${s.starterPrompts
          .map(
            ([label, prompt]) => `
          <button type="button" class="starter-card" data-starter="${escapeHtml(prompt)}">
            ${icon("sparkles", 18)}
            <span>${escapeHtml(label)}</span>
          </button>
        `
          )
          .join("")}
      </div>
    </div>
  `;
}

function renderChatPane() {
  const s = t();
  const activeConv = state.conversations.find((c) => c.id === state.activeConvId);
  const title = activeConv?.title || s.appName;
  const incognito = state.profile?.saveHistoryEnabled === false;
  const hasMessages = state.messages.length > 0 || state.isStreaming || state.isGeneratingImage;

  const placeholder =
    state.toolMode === "image_gen"
      ? s.imageGenPromptHint
      : state.toolMode === "translator"
        ? `${s.translateToLabel}: ${getAppLanguage(state.translateTarget).nativeLabel}...`
        : s.askAnythingHint;

  const hasContent = Boolean(state.draft.trim() || state.attachedImage || state.attachedDoc);

  return `
    ${renderTopbar(title, false)}
    ${incognito ? `<div class="incognito-banner">${icon("eyeOff", 14)}<span>${escapeHtml(s.privateSessionBadge)}</span></div>` : ""}

    <div class="chat-scroll" id="chat-scroll">
      ${
        !hasMessages
          ? renderWelcomeEmpty()
          : `<div class="chat-container" id="chat-messages"></div>`
      }
    </div>

    <div class="composer-outer">
      <div class="composer-inner">
        ${
          state.chatError
            ? `<div class="chat-error-banner">
                <span>${escapeHtml(state.chatError)}</span>
                <button type="button" id="btn-retry-last">${escapeHtml(s.retry)}</button>
                <button type="button" id="btn-dismiss-err" aria-label="${escapeHtml(s.close)}">${icon("close", 16)}</button>
              </div>`
            : ""
        }

        ${
          state.isListening
            ? `<div class="voice-banner gradient-border">
                <span><strong>${escapeHtml(s.listeningPrompt)}</strong> ${escapeHtml(s.tapToStopVoice)}</span>
                <button type="button" class="msg-action-btn active" id="btn-stop-voice">${icon("stop", 16)}</button>
              </div>`
            : ""
        }

        ${
          state.attachedImage
            ? `<div class="attachment-chip">
                <img src="${escapeHtml(state.attachedImage.thumbUrl)}" alt="" />
                <span style="font-size:12px">${escapeHtml(s.imageAttached)}</span>
                <button type="button" class="conv-action-btn" id="btn-remove-image" aria-label="${escapeHtml(s.close)}">${icon("close", 16)}</button>
              </div>`
            : ""
        }

        ${
          state.attachedDoc
            ? `<div class="attachment-chip">
                ${icon("pdf", 20)}
                <span style="font-size:12px">${escapeHtml(state.attachedDoc.fileName)}</span>
                <button type="button" class="conv-action-btn" id="btn-remove-doc" aria-label="${escapeHtml(s.close)}">${icon("close", 16)}</button>
              </div>`
            : ""
        }

        <div class="tool-bar" role="tablist">
          ${AI_TOOL_MODES.map(
            (mode) => `
            <button
              type="button"
              class="tool-chip ${state.toolMode === mode ? "active" : ""}"
              data-tool-mode="${mode}"
            >
              ${icon(TOOL_ICONS[mode] || "sparkles", 14)}
              <span>${escapeHtml(s.toolLabels[mode] || mode)}</span>
            </button>
          `
          ).join("")}
        </div>

        ${
          state.toolMode === "translator"
            ? `<div class="translate-row">
                <span>${escapeHtml(s.translateToLabel)}:</span>
                <select id="translate-target-select">
                  ${APP_LANGUAGES.map(
                    (l) => `<option value="${l.code}" ${state.translateTarget === l.code ? "selected" : ""}>${escapeHtml(l.nativeLabel)}</option>`
                  ).join("")}
                </select>
              </div>`
            : ""
        }

        <div class="input-capsule ${hasContent ? "has-content" : ""}" id="input-capsule">
          <textarea
            id="composer-textarea"
            class="input-textarea"
            rows="1"
            placeholder="${escapeHtml(placeholder)}"
          >${escapeHtml(state.draft)}</textarea>

          <div class="input-toolbar">
            <div class="input-tools-left">
              <input type="file" id="image-file-input" accept="image/*" hidden />
              <input type="file" id="doc-file-input" accept=".pdf,.txt,.md,application/pdf,text/plain" hidden />

              <button type="button" class="icon-btn" id="btn-pick-image" title="${escapeHtml(s.attachImage)}" aria-label="${escapeHtml(s.attachImage)}">
                ${icon("image", 19)}
              </button>
              <button type="button" class="icon-btn" id="btn-pick-doc" title="${escapeHtml(s.attachPdf)}" aria-label="${escapeHtml(s.attachPdf)}">
                ${icon("pdf", 19)}
              </button>
              <button type="button" class="icon-btn ${state.isListening ? "active" : ""}" id="btn-mic" title="${escapeHtml(s.voiceInput)}" aria-label="${escapeHtml(s.voiceInput)}">
                ${icon("mic", 19)}
              </button>
              <div class="lang-select-pill" title="${escapeHtml(s.responseModeLabel)}">
                ${icon("globe", 14)}
                <select id="chat-lang-select" aria-label="${escapeHtml(s.responseModeLabel)}">
                  ${CHAT_LANGUAGE_MODES.map(
                    (m) => `<option value="${m.code}" ${state.chatLangMode === m.code ? "selected" : ""}>${escapeHtml(m.menuLabel)}</option>`
                  ).join("")}
                </select>
              </div>
            </div>

            ${
              state.isStreaming || state.isGeneratingImage
                ? `<button type="button" class="send-btn stop" id="btn-stop-stream" aria-label="${escapeHtml(s.stopReading)}">${icon("stop", 18)}</button>`
                : `<button type="button" class="send-btn ${hasContent ? "ready" : ""}" id="send-btn" ${hasContent ? "" : "disabled"} aria-label="${escapeHtml(s.send)}">${icon("send", 18)}</button>`
            }
          </div>
        </div>
      </div>
    </div>
  `;
}

function hydrateChatMessages() {
  const container = document.getElementById("chat-messages");
  if (!container) return;
  container.innerHTML = "";
  const s = t();

  state.messages.forEach((msg, idx) => {
    if (msg.role === "user") {
      const row = document.createElement("div");
      row.className = "msg-row-user";
      const bubble = document.createElement("div");
      bubble.className = "msg-bubble-user";
      const dir = containsRtlScript(msg.text) ? "rtl" : "ltr";
      bubble.dir = dir;

      const thumbUrl = msg.imageThumbUrl || state.localThumbnails.get(msg.id);
      if (thumbUrl) {
        const img = document.createElement("img");
        img.className = "msg-thumb";
        img.src = thumbUrl;
        img.alt = msg.imageLabel || "Attached image";
        bubble.appendChild(img);
      } else if (msg.hasImage || (msg.imageLabel && String(msg.imageLabel).startsWith("PDF:"))) {
        const badge = document.createElement("div");
        badge.className = "msg-badge";
        badge.innerHTML = `${icon(msg.hasImage ? "image" : "pdf", 14)}<span>${escapeHtml(msg.imageLabel || s.imageAnalyzedBadge)}</span>`;
        bubble.appendChild(badge);
      }

      if (msg.text) {
        const p = document.createElement("div");
        p.textContent = msg.text;
        bubble.appendChild(p);
      }
      row.appendChild(bubble);
      container.appendChild(row);
    } else {
      const bubble = document.createElement("div");
      bubble.className = "msg-bubble-ai";

      const header = document.createElement("div");
      header.className = "msg-ai-header";
      header.innerHTML = `${renderEmblem(24, false)}<span>${escapeHtml(s.appName)}</span>`;
      bubble.appendChild(header);

      const genUrl = state.generatedImages.get(msg.id) || (msg.hasImage ? msg.imageThumbUrl : null);
      if (genUrl) {
        const img = document.createElement("img");
        img.className = "msg-gen-img";
        img.src = genUrl;
        img.alt = msg.text || "Generated image";
        bubble.appendChild(img);
      }

      const body = document.createElement("div");
      body.className = "md-body";
      body.dir = containsRtlScript(msg.text) ? "rtl" : "ltr";
      renderMarkdownToElement(msg.text, body);
      bubble.appendChild(body);

      const actions = document.createElement("div");
      actions.className = "msg-actions";

      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "msg-action-btn";
      copyBtn.innerHTML = `${icon("copy", 15)}<span>${escapeHtml(s.copyText)}</span>`;
      copyBtn.addEventListener("click", async () => {
        try {
          await navigator.clipboard.writeText(msg.text || "");
          showToast(s.copied);
        } catch {
          showToast("Clipboard unavailable");
        }
      });
      actions.appendChild(copyBtn);

      if (voice.isTtsSupported) {
        const speakBtn = document.createElement("button");
        speakBtn.type = "button";
        speakBtn.className = `msg-action-btn ${state.speakingId === msg.id ? "active" : ""}`;
        speakBtn.dataset.speakId = msg.id;
        speakBtn.innerHTML = `${icon("volume", 15)}<span>${escapeHtml(s.readAloud)}</span>`;
        speakBtn.addEventListener("click", () => {
          if (state.speakingId === msg.id) {
            voice.stopSpeaking();
          } else {
            voice.speak({
              id: msg.id,
              text: msg.text,
              localeTag: containsRtlScript(msg.text) ? resolveSpeechLocale() : "en-US",
            });
          }
        });
        actions.appendChild(speakBtn);
      }

      if (idx === state.messages.length - 1 && !state.isStreaming && !state.isGeneratingImage) {
        const regenBtn = document.createElement("button");
        regenBtn.type = "button";
        regenBtn.className = "msg-action-btn";
        regenBtn.innerHTML = `${icon("refresh", 15)}<span>${escapeHtml(s.regenerate)}</span>`;
        regenBtn.addEventListener("click", handleRegenerate);
        actions.appendChild(regenBtn);
      }

      bubble.appendChild(actions);
      container.appendChild(bubble);
    }
  });

  if (state.isStreaming) {
    const bubble = document.createElement("div");
    bubble.className = "msg-bubble-ai streaming";
    const header = document.createElement("div");
    header.className = "msg-ai-header";
    header.innerHTML = `${renderEmblem(24, true)}<span>${escapeHtml(s.thinking)}</span><span class="stream-dot"></span>`;
    bubble.appendChild(header);

    const body = document.createElement("div");
    body.className = "md-body";
    body.id = "streaming-md-body";
    body.dir = containsRtlScript(state.streamingText) ? "rtl" : "ltr";
    if (state.streamingText) {
      renderMarkdownToElement(state.streamingText, body);
    }
    bubble.appendChild(body);
    container.appendChild(bubble);
  } else if (state.isGeneratingImage) {
    const bubble = document.createElement("div");
    bubble.className = "msg-bubble-ai streaming";
    bubble.innerHTML = `
      <div class="msg-ai-header">${renderEmblem(24, true)}<span>${escapeHtml(s.generatingImage)}</span></div>
      <div class="gen-img-shimmer"><span class="spinner spinner-accent"></span></div>
    `;
    container.appendChild(bubble);
  }
}

function renderUsageMeter(label, used, max, gradient) {
  const pct = max > 0 ? Math.min(100, Math.round((used / max) * 100)) : 0;
  return `
    <div class="meter-row">
      <div class="meter-head">
        <span>${escapeHtml(label)}</span>
        <strong style="color:${pct >= 100 ? "var(--error)" : "var(--cyan-glow)"}">${used} / ${max}</strong>
      </div>
      <div class="meter-track">
        <div class="meter-fill" style="width:${pct}%;background:${gradient}"></div>
      </div>
    </div>
  `;
}

function renderPremiumPane() {
  const s = t();
  const sub = getSubStatus();
  const limits = getCurrentLimits();
  const isPrem = sub.isActivePremium;
  const freeL = getPlanLimits("free");
  const proL = getPlanLimits("premium");

  return `
    ${renderTopbar(s.premiumHeadline, true)}
    <div class="subpage-scroll">
      <div class="subpage-inner">
        <div class="card card-elevated gradient-border" style="align-items:center;text-align:center">
          ${renderEmblem(72, true)}
          <h2 style="font-size:22px;font-weight:800">${escapeHtml(s.premiumHeadline)}</h2>
          <p style="color:var(--text-secondary);font-size:14px;line-height:1.55">${escapeHtml(s.premiumSubheadline)}</p>
          <div class="price-pill">
            <span class="price-amount">${PREMIUM_MONTHLY_PRICE_USD}</span>
            <span style="font-size:13px;color:var(--text-secondary)">${escapeHtml(s.monthlyPriceLabel)}</span>
          </div>
          <div class="status-badge ${isPrem ? "active" : ""}">
            ${icon(isPrem ? "verified" : "sparkles", 14)}
            <span>${escapeHtml(sub.kind === "active" ? s.planActiveLabel : sub.kind === "canceled_grace" ? s.planCanceledGraceLabel : s.planFreeLabel)}</span>
          </div>
        </div>

        <div class="card">
          <div class="section-header">${icon("sparkles", 16)}<span>${escapeHtml(s.todaysUsageTitle)}</span></div>
          ${renderUsageMeter(s.usageChatsLabel, state.usage.chatCount || 0, limits.maxDailyChats, "linear-gradient(90deg, var(--neon-purple), var(--electric-blue))")}
          ${renderUsageMeter(s.usageImagesLabel, state.usage.imageUploadCount || 0, limits.maxDailyImageUploads, "linear-gradient(90deg, var(--electric-blue), var(--cyan-glow))")}
          ${renderUsageMeter(s.usagePdfsLabel, state.usage.pdfAnalysisCount || 0, limits.maxDailyPdfAnalyses, "linear-gradient(90deg, var(--neon-purple), var(--cyan-glow))")}
          ${renderUsageMeter(s.usageImageGenLabel, state.usage.imageGenCount || 0, limits.maxDailyImageGenerations, "linear-gradient(90deg, #f472b6, var(--neon-purple))")}
        </div>

        <div class="card">
          <table class="comp-table">
            <thead>
              <tr>
                <th style="text-align:start">Feature</th>
                <th>${escapeHtml(s.planFreeLabel)}</th>
                <th>${escapeHtml(s.planPremiumLabel)}</th>
              </tr>
            </thead>
            <tbody>
              <tr><td>${escapeHtml(s.featureDailyChats)}</td><td>${freeL.maxDailyChats}/day</td><td>${proL.maxDailyChats}/day</td></tr>
              <tr><td>${escapeHtml(s.featureImageUploads)}</td><td>${freeL.maxDailyImageUploads}/day</td><td>${proL.maxDailyImageUploads}/day</td></tr>
              <tr><td>${escapeHtml(s.featurePdfAnalysis)}</td><td>${freeL.maxDailyPdfAnalyses}/day</td><td>${proL.maxDailyPdfAnalyses}/day</td></tr>
              <tr><td>${escapeHtml(s.featureImageGen)}</td><td>${escapeHtml(s.lockedLabel)}</td><td>${proL.maxDailyImageGenerations}/day</td></tr>
              <tr><td>${escapeHtml(s.featureAiModels)}</td><td>${escapeHtml(s.modelFlashLabel)}</td><td>${escapeHtml(s.modelAdvancedLabel)}</td></tr>
              <tr><td>${escapeHtml(s.featureDeepReasoning)}</td><td>—</td><td>${escapeHtml(s.includedLabel)}</td></tr>
              <tr><td>${escapeHtml(s.featureSmartMemory)}</td><td>${freeL.maxMemories}</td><td>${proL.maxMemories}</td></tr>
              <tr><td>${escapeHtml(s.featureAds)}</td><td>${escapeHtml(s.adsShownLabel)}</td><td>${escapeHtml(s.noAdsLabel)}</td></tr>
            </tbody>
          </table>
        </div>

        <button type="button" class="btn-primary" id="btn-premium-cta">
          ${icon(isPrem ? "settings" : "crown", 18)}
          <span>${escapeHtml(isPrem ? s.manageSubscription : `${s.upgradeToPremium} — ${s.monthlyPriceLabel}`)}</span>
        </button>

        ${
          !state.isGuest
            ? `<button type="button" class="btn-outline" id="btn-refresh-plan">
                ${icon("refresh", 18)}
                <span>${escapeHtml(s.refreshPlanStatus)}</span>
              </button>`
            : ""
        }
        ${renderPoweredFooter()}
      </div>
    </div>
  `;
}

function renderMemoryPane() {
  const s = t();
  const limit = getCurrentLimits().maxMemories;
  return `
    ${renderTopbar(s.memoryTitle, true)}
    <div class="subpage-scroll">
      <div class="subpage-inner">
        <div class="card">
          <div style="display:flex;justify-content:space-between;align-items:center">
            <span style="font-weight:700">${escapeHtml(s.memoryTitle)}</span>
            <span style="font-size:12px;color:var(--cyan-glow)">${state.memories.length} / ${limit}</span>
          </div>
          <p style="font-size:13px;color:var(--text-secondary)">${escapeHtml(s.memorySubtitle)}</p>

          <input
            id="memory-content-input"
            class="field-input"
            type="text"
            maxlength="240"
            value="${escapeHtml(state.memoryInput)}"
            placeholder="${escapeHtml(s.memoryAddHint)}"
          />

          <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center;justify-content:space-between">
            <select id="memory-cat-select" class="field-input" style="width:auto;min-width:140px;padding:8px 12px">
              ${MEMORY_CATEGORIES.map(
                (cat) => `<option value="${cat}" ${state.memoryCategory === cat ? "selected" : ""}>${escapeHtml(s.memoryCats[cat] || cat)}</option>`
              ).join("")}
            </select>
            <button type="button" class="btn-primary" id="btn-add-memory" style="width:auto;min-height:42px;padding:0 22px">
              ${icon("plus", 16)}
              <span>${escapeHtml(s.memoryAddButton)}</span>
            </button>
          </div>
        </div>

        ${
          state.memories.length === 0
            ? `<div class="card" style="align-items:center;text-align:center;color:var(--text-muted);padding:30px">
                ${icon("brain", 28)}
                <p style="font-size:13px">${escapeHtml(s.memoryEmpty)}</p>
              </div>`
            : state.memories
                .map(
                  (m) => `
              <div class="card" style="flex-direction:row;align-items:center;gap:12px">
                <div style="flex:1;min-width:0">
                  <div style="font-size:14px;line-height:1.45">${escapeHtml(m.content)}</div>
                  <div style="font-size:11px;color:var(--cyan-glow);margin-top:4px">${escapeHtml(s.memoryCats[m.category] || m.category)}</div>
                </div>
                <button type="button" class="switch ${m.enabled ? "on" : ""}" data-toggle-mem="${escapeHtml(m.id)}" data-enabled="${m.enabled ? "1" : "0"}" aria-label="Toggle memory"></button>
                <button type="button" class="icon-btn" data-delete-mem="${escapeHtml(m.id)}" aria-label="${escapeHtml(s.deleteChat)}" style="color:var(--error)">
                  ${icon("trash", 17)}
                </button>
              </div>
            `
                )
                .join("")
        }
        ${renderPoweredFooter()}
      </div>
    </div>
  `;
}

function renderSettingsPane() {
  const s = t();
  const isPrem = getSubStatus().isActivePremium;
  const savedCfg = loadSavedWebConfig();
  const saveHistoryOn = state.profile?.saveHistoryEnabled !== false;
  const autoReadOn = Boolean(state.profile?.voiceAutoReadEnabled);

  return `
    ${renderTopbar(s.settings, true)}
    <div class="subpage-scroll">
      <div class="subpage-inner">
        <div class="card gradient-border card-click" id="settings-open-premium" style="flex-direction:row;align-items:center;gap:14px">
          ${icon("crown", 24)}
          <div style="flex:1;min-width:0">
            <div style="font-weight:700">${escapeHtml(isPrem ? s.planPremiumLabel : s.upgradeToPremium)}</div>
            <div style="font-size:12px;color:var(--cyan-glow)">${escapeHtml(isPrem ? s.planActiveLabel : s.monthlyPriceLabel)}</div>
          </div>
          ${icon("chevronRight", 18)}
        </div>

        <div class="card card-click" id="settings-open-memory" style="flex-direction:row;align-items:center;gap:14px">
          ${icon("brain", 22)}
          <div style="flex:1;min-width:0">
            <div style="font-weight:700">${escapeHtml(s.memoryTitle)}</div>
            <div style="font-size:12px;color:var(--text-muted)">${state.memories.length} / ${getCurrentLimits().maxMemories}</div>
          </div>
          ${icon("chevronRight", 18)}
        </div>

        <div class="section-header">${icon("globe", 16)}<span>${escapeHtml(s.languageLabel)}</span></div>
        <div class="card">
          ${APP_LANGUAGES.map(
            (lang) => `
            <button type="button" class="option-row ${state.uiLang === lang.code ? "active" : ""}" data-settings-lang="${lang.code}">
              <span>${escapeHtml(lang.nativeLabel)}</span>
              ${state.uiLang === lang.code ? icon("check", 18) : ""}
            </button>
          `
          ).join("")}
        </div>

        <div class="section-header">${icon("palette", 16)}<span>${escapeHtml(s.themeLabel)}</span></div>
        <div class="theme-grid">
          ${THEME_MODES.map((tm) => {
            const label =
              tm.id === "oled_black"
                ? s.themeOledBlack
                : tm.id === "neon_midnight"
                  ? s.themeNeonMidnight
                  : s.themeElectricDark;
            return `
              <button type="button" class="theme-tile ${state.themeMode === tm.id ? "active" : ""}" style="background:${tm.bg}" data-settings-theme="${tm.id}">
                <span class="theme-swatch" style="background:${tm.swatch}"></span>
                <span>${escapeHtml(label)}</span>
              </button>
            `;
          }).join("")}
        </div>

        <div class="section-header">${icon("volume", 16)}<span>${escapeHtml(s.voiceSection)}</span></div>
        <div class="card">
          <div class="toggle-row">
            <div class="toggle-info">
              <div class="toggle-title">${escapeHtml(s.autoReadReplies)}</div>
              <div class="toggle-desc">${escapeHtml(s.autoReadDesc)}</div>
            </div>
            <button type="button" class="switch ${autoReadOn ? "on" : ""}" id="toggle-auto-read" role="switch" aria-checked="${autoReadOn}"></button>
          </div>
        </div>

        <div class="section-header">${icon("shield", 16)}<span>${escapeHtml(s.privacySection)}</span></div>
        <div class="card">
          <div class="toggle-row">
            <div class="toggle-info">
              <div class="toggle-title">${escapeHtml(s.saveCloudHistory)}</div>
              <div class="toggle-desc">${escapeHtml(state.isGuest ? s.saveLocalHistoryDesc : s.saveCloudHistoryDesc)}</div>
            </div>
            <button type="button" class="switch ${saveHistoryOn ? "on" : ""}" id="toggle-save-history" role="switch" aria-checked="${saveHistoryOn}"></button>
          </div>
          <div class="sidebar-divider"></div>
          <button type="button" class="danger-row" id="btn-clear-history">
            ${icon("trash", 18)}
            <span>${escapeHtml(s.clearAllHistory)}</span>
          </button>
        </div>

        <div class="section-header">${icon("lock", 16)}<span>${escapeHtml(s.webSetupTitle)}</span></div>
        <div class="card">
          <div style="font-size:13px;color:var(--text-secondary);line-height:1.5">${escapeHtml(s.webSetupDesc)}</div>
          <div class="status-badge ${state.firebaseReady ? "active" : ""}">
            ${icon(state.firebaseReady ? "verified" : "globe", 14)}
            <span>${escapeHtml(state.firebaseReady ? `${s.webSetupConnected} (${state.firebaseSource || PROJECT_METADATA.projectId})` : s.webSetupGuestOnly)}</span>
          </div>
          <input id="fb-api-key-input" class="field-input ltr-text" type="text" value="${escapeHtml(savedCfg?.apiKey || "")}" placeholder="Firebase Web API Key (optional for self-host)" />
          <input id="fb-app-id-input" class="field-input ltr-text" type="text" value="${escapeHtml(savedCfg?.appId || "")}" placeholder="Firebase Web App ID (1:...:web:...)" />
          <button type="button" class="btn-outline" id="btn-save-fb-cfg" style="min-height:44px;font-size:14px">
            ${escapeHtml(s.save)}
          </button>
        </div>

        <button type="button" class="btn-outline" id="btn-sign-out">
          ${icon("logout", 18)}
          <span>${escapeHtml(state.isGuest ? s.exitGuestMode : s.signOut)}</span>
        </button>

        ${renderPoweredFooter()}
      </div>
    </div>
  `;
}

function renderModal() {
  if (!state.modal) {
    modalRoot.innerHTML = "";
    return;
  }
  const s = t();
  const m = state.modal;

  if (m.type === "rename") {
    modalRoot.innerHTML = `
      <div class="modal-overlay" id="modal-overlay">
        <div class="modal-card">
          <h3>${escapeHtml(s.renameChat)}</h3>
          <input id="modal-rename-input" class="field-input" type="text" maxlength="120" value="${escapeHtml(m.title)}" />
          <div class="modal-actions">
            <button type="button" class="modal-btn" id="modal-cancel">${escapeHtml(s.cancel)}</button>
            <button type="button" class="modal-btn primary" id="modal-confirm">${escapeHtml(s.save)}</button>
          </div>
        </div>
      </div>
    `;
  } else if (m.type === "clear_history") {
    modalRoot.innerHTML = `
      <div class="modal-overlay" id="modal-overlay">
        <div class="modal-card">
          <h3>${escapeHtml(s.clearHistoryConfirmTitle)}</h3>
          <p>${escapeHtml(state.isGuest ? s.clearLocalHistoryConfirmBody : s.clearHistoryConfirmBody)}</p>
          <div class="modal-actions">
            <button type="button" class="modal-btn" id="modal-cancel">${escapeHtml(s.cancel)}</button>
            <button type="button" class="modal-btn danger" id="modal-confirm">${escapeHtml(s.confirm)}</button>
          </div>
        </div>
      </div>
    `;
  } else if (m.type === "quota") {
    modalRoot.innerHTML = `
      <div class="modal-overlay" id="modal-overlay">
        <div class="modal-card">
          <h3>${escapeHtml(m.title)}</h3>
          <p>${escapeHtml(m.body)}</p>
          <div class="modal-actions">
            <button type="button" class="modal-btn" id="modal-cancel">${escapeHtml(s.close)}</button>
            <button type="button" class="modal-btn primary" id="modal-upgrade">${escapeHtml(s.upgradeToPremium)}</button>
          </div>
        </div>
      </div>
    `;
  } else if (m.type === "billing") {
    modalRoot.innerHTML = `
      <div class="modal-overlay" id="modal-overlay">
        <div class="modal-card">
          <h3>${escapeHtml(m.title)}</h3>
          <p style="white-space:pre-line">${escapeHtml(m.body)}</p>
          <div class="modal-actions">
            <button type="button" class="modal-btn" id="modal-cancel">${escapeHtml(s.close)}</button>
            <a class="modal-btn primary" style="display:inline-flex;align-items:center;text-decoration:none" href="https://play.google.com/store/account/subscriptions" target="_blank" rel="noopener noreferrer">${escapeHtml(s.openPlaySubscriptions)}</a>
          </div>
        </div>
      </div>
    `;
  }

  document.getElementById("modal-overlay")?.addEventListener("click", (e) => {
    if (e.target.id === "modal-overlay") {
      state.modal = null;
      renderModal();
    }
  });
  document.getElementById("modal-cancel")?.addEventListener("click", () => {
    state.modal = null;
    renderModal();
  });
  document.getElementById("modal-upgrade")?.addEventListener("click", () => {
    state.modal = null;
    renderModal();
    state.screen = "premium";
    render();
  });
  document.getElementById("modal-confirm")?.addEventListener("click", async () => {
    if (m.type === "rename") {
      const val = document.getElementById("modal-rename-input")?.value?.trim();
      if (val && state.store) await state.store.renameConversation(m.convId, val);
    } else if (m.type === "clear_history") {
      if (state.store) {
        await state.store.clearAllHistory();
        state.activeConvId = null;
        state.messages = [];
      }
    }
    state.modal = null;
    renderModal();
    render();
  });
}

function render() {
  if (state.booting) {
    appRoot.innerHTML = `<div class="boot-screen"><img class="boot-logo" src="./assets/ic_avrest_emblem.png" alt="Open Avrest AI" /></div>`;
    return;
  }

  if (state.screen === "auth") {
    appRoot.innerHTML = renderAuthScreen();
    bindAuthEvents();
    return;
  }

  let mainHtml = "";
  if (state.screen === "settings") mainHtml = renderSettingsPane();
  else if (state.screen === "premium") mainHtml = renderPremiumPane();
  else if (state.screen === "memory") mainHtml = renderMemoryPane();
  else mainHtml = renderChatPane();

  appRoot.innerHTML = `
    <div class="workspace">
      ${renderSidebar()}
      <main class="main-pane">
        ${mainHtml}
      </main>
    </div>
  `;

  if (state.screen === "chat") {
    hydrateChatMessages();
    const ta = document.getElementById("composer-textarea");
    if (ta) autoResizeTextarea(ta);
  }
  bindWorkspaceEvents();
  renderModal();
}

/* ==================== EVENT BINDING ==================== */

function bindAuthEvents() {
  document.querySelectorAll("[data-lang-pick]").forEach((btn) => {
    btn.addEventListener("click", () => handleSelectUiLanguage(btn.dataset.langPick));
  });
  document.getElementById("btn-google-signin")?.addEventListener("click", handleGoogleSignIn);
  document.getElementById("btn-guest-mode")?.addEventListener("click", handleEnterGuest);
}

function bindWorkspaceEvents() {
  // Drawer
  document.getElementById("btn-open-drawer")?.addEventListener("click", () => {
    state.drawerOpen = true;
    render();
  });
  document.getElementById("btn-close-drawer")?.addEventListener("click", () => {
    state.drawerOpen = false;
    render();
  });
  document.getElementById("sidebar-backdrop")?.addEventListener("click", () => {
    state.drawerOpen = false;
    render();
  });

  // Navigation
  document.getElementById("btn-new-chat-sidebar")?.addEventListener("click", startNewChat);
  document.getElementById("btn-new-chat-top")?.addEventListener("click", startNewChat);
  document.getElementById("btn-nav-back")?.addEventListener("click", () => {
    state.screen = "chat";
    render();
  });
  document.getElementById("btn-nav-premium")?.addEventListener("click", () => {
    state.drawerOpen = false;
    state.screen = "premium";
    render();
  });
  document.getElementById("btn-topbar-premium")?.addEventListener("click", () => {
    state.screen = "premium";
    render();
  });
  document.getElementById("btn-nav-memory")?.addEventListener("click", () => {
    state.drawerOpen = false;
    state.screen = "memory";
    render();
  });
  document.getElementById("btn-nav-settings")?.addEventListener("click", () => {
    state.drawerOpen = false;
    state.screen = "settings";
    render();
  });

  // Sidebar search
  const searchInput = document.getElementById("sidebar-search-input");
  searchInput?.addEventListener("input", (e) => {
    state.searchQuery = e.target.value;
    const pos = e.target.selectionStart;
    render();
    const next = document.getElementById("sidebar-search-input");
    if (next) {
      next.focus();
      if (pos !== null) next.setSelectionRange(pos, pos);
    }
  });

  // Conversation actions
  document.querySelectorAll("[data-select-conv]").forEach((row) => {
    row.addEventListener("click", (e) => {
      if (e.target.closest("[data-pin-conv],[data-rename-conv],[data-delete-conv]")) return;
      selectConversation(row.dataset.selectConv);
    });
  });
  document.querySelectorAll("[data-pin-conv]").forEach((btn) => {
    btn.addEventListener("click", async (e) => {
      e.stopPropagation();
      if (!state.store) return;
      await state.store.togglePin(btn.dataset.pinConv, btn.dataset.pinned !== "1");
    });
  });
  document.querySelectorAll("[data-rename-conv]").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      e.stopPropagation();
      const conv = state.conversations.find((c) => c.id === btn.dataset.renameConv);
      if (conv) {
        state.modal = { type: "rename", convId: conv.id, title: conv.title || "" };
        renderModal();
      }
    });
  });
  document.querySelectorAll("[data-delete-conv]").forEach((btn) => {
    btn.addEventListener("click", async (e) => {
      e.stopPropagation();
      const id = btn.dataset.deleteConv;
      if (!state.store) return;
      await state.store.deleteConversation(id);
      if (state.activeConvId === id) selectConversation(null);
    });
  });

  // Chat screen events
  document.querySelectorAll("[data-starter]").forEach((btn) => {
    btn.addEventListener("click", () => handleSendPrompt(btn.dataset.starter));
  });
  document.querySelectorAll("[data-tool-mode]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.toolMode = btn.dataset.toolMode;
      render();
    });
  });
  document.getElementById("translate-target-select")?.addEventListener("change", (e) => {
    state.translateTarget = e.target.value;
    render();
  });
  document.getElementById("chat-lang-select")?.addEventListener("change", (e) => {
    state.chatLangMode = e.target.value;
  });

  const ta = document.getElementById("composer-textarea");
  ta?.addEventListener("input", (e) => {
    state.draft = e.target.value;
    autoResizeTextarea(ta);
    updateSendButtonState();
  });
  ta?.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      handleSendPrompt();
    }
  });

  document.getElementById("send-btn")?.addEventListener("click", () => handleSendPrompt());
  document.getElementById("btn-stop-stream")?.addEventListener("click", () => {
    state.streamAbort?.abort();
  });
  document.getElementById("btn-retry-last")?.addEventListener("click", handleRegenerate);
  document.getElementById("btn-dismiss-err")?.addEventListener("click", () => {
    state.chatError = null;
    render();
  });

  // Voice
  document.getElementById("btn-mic")?.addEventListener("click", handleToggleVoice);
  document.getElementById("btn-stop-voice")?.addEventListener("click", () => {
    voice.stopListening();
    state.isListening = false;
    render();
  });

  // File pickers
  document.getElementById("btn-pick-image")?.addEventListener("click", () => {
    document.getElementById("image-file-input")?.click();
  });
  document.getElementById("image-file-input")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    try {
      state.attachedImage = await fileToCompressedImage(file);
      state.attachedDoc = null;
      render();
    } catch (err) {
      showToast(err?.message || "Image failed to load.");
    }
  });
  document.getElementById("btn-remove-image")?.addEventListener("click", () => {
    state.attachedImage = null;
    render();
  });

  document.getElementById("btn-pick-doc")?.addEventListener("click", () => {
    document.getElementById("doc-file-input")?.click();
  });
  document.getElementById("doc-file-input")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    try {
      state.attachedDoc = await fileToDocumentAttachment(file);
      state.attachedImage = null;
      if (state.toolMode === "general") state.toolMode = "pdf";
      render();
    } catch (err) {
      showToast(err?.message || "Document failed to load.");
    }
  });
  document.getElementById("btn-remove-doc")?.addEventListener("click", () => {
    state.attachedDoc = null;
    render();
  });

  // Premium screen
  document.getElementById("btn-premium-cta")?.addEventListener("click", openBillingModal);
  document.getElementById("btn-refresh-plan")?.addEventListener("click", async () => {
    if (state.store?.refreshProfile) {
      try {
        const p = await state.store.refreshProfile();
        if (p) state.profile = p;
        showToast("Plan status refreshed from server.");
        render();
      } catch (err) {
        showToast(err?.message || "Could not refresh status.");
      }
    }
  });

  // Memory screen
  document.getElementById("memory-content-input")?.addEventListener("input", (e) => {
    state.memoryInput = e.target.value;
  });
  document.getElementById("memory-cat-select")?.addEventListener("change", (e) => {
    state.memoryCategory = e.target.value;
  });
  document.getElementById("btn-add-memory")?.addEventListener("click", async () => {
    if (!state.store) return;
    const text = state.memoryInput.trim();
    if (!text) return;
    try {
      await state.store.addMemory(text, state.memoryCategory);
      state.memoryInput = "";
      render();
    } catch (err) {
      if (err instanceof QuotaLimitExceededError) openQuotaModal(err);
      else showToast(err?.message || "Could not save memory.");
    }
  });
  document.querySelectorAll("[data-toggle-mem]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      if (!state.store) return;
      await state.store.toggleMemory(btn.dataset.toggleMem, btn.dataset.enabled !== "1");
    });
  });
  document.querySelectorAll("[data-delete-mem]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      if (!state.store) return;
      await state.store.deleteMemory(btn.dataset.deleteMem);
    });
  });

  // Settings screen
  document.getElementById("settings-open-premium")?.addEventListener("click", () => {
    state.screen = "premium";
    render();
  });
  document.getElementById("settings-open-memory")?.addEventListener("click", () => {
    state.screen = "memory";
    render();
  });
  document.querySelectorAll("[data-settings-lang]").forEach((btn) => {
    btn.addEventListener("click", () => handleSelectUiLanguage(btn.dataset.settingsLang));
  });
  document.querySelectorAll("[data-settings-theme]").forEach((btn) => {
    btn.addEventListener("click", () => handleSelectTheme(btn.dataset.settingsTheme));
  });
  document.getElementById("toggle-auto-read")?.addEventListener("click", async () => {
    if (!state.store) return;
    await state.store.updatePreferences({ voiceAutoReadEnabled: !state.profile?.voiceAutoReadEnabled });
  });
  document.getElementById("toggle-save-history")?.addEventListener("click", async () => {
    if (!state.store) return;
    await state.store.updatePreferences({ saveHistoryEnabled: state.profile?.saveHistoryEnabled === false });
  });
  document.getElementById("btn-clear-history")?.addEventListener("click", () => {
    state.modal = { type: "clear_history" };
    renderModal();
  });
  document.getElementById("btn-save-fb-cfg")?.addEventListener("click", async () => {
    const key = document.getElementById("fb-api-key-input")?.value || "";
    const appId = document.getElementById("fb-app-id-input")?.value || "";
    saveWebConfig(key, appId);
    await resetFirebaseContext();
    try {
      const ctx = await initFirebaseIfConfigured();
      state.firebaseReady = Boolean(ctx);
      state.firebaseSource = ctx?.webConfig?.source || null;
      showToast(ctx ? "Firebase Web configuration saved & connected." : "Saved config cleared.");
      if (ctx) bindAuthObserver(ctx);
    } catch (err) {
      state.firebaseReady = false;
      showToast(err?.message || "Failed to connect Firebase.");
    }
    render();
  });
  document.getElementById("btn-sign-out")?.addEventListener("click", handleSignOut);
}

/* ==================== BOOTSTRAP ==================== */

let authObserverBound = false;

function bindAuthObserver(ctx) {
  if (authObserverBound || !ctx) return;
  authObserverBound = true;
  ctx.authMod.onAuthStateChanged(ctx.auth, async (user) => {
    if (user) {
      state.user = user;
      setGuestSessionSaved(false);
      const cloudStore = new FirebaseCloudStore(ctx, user);
      try {
        const profile = await cloudStore.ensureProfile();
        state.profile = profile;
      } catch (err) {
        console.warn("ensureProfile warning:", err?.message || err);
      }
      attachStore(cloudStore, false);
      state.screen = "chat";
      state.booting = false;
      render();
    } else if (isGuestSessionSaved()) {
      attachStore(new LocalGuestStore(), true);
      state.screen = "chat";
      state.booting = false;
      render();
    } else {
      state.user = null;
      state.screen = "auth";
      state.booting = false;
      render();
    }
  });
}

async function boot() {
  applyDocumentThemeAndDir();
  render();

  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  }

  try {
    const ctx = await initFirebaseIfConfigured();
    if (ctx) {
      state.firebaseReady = true;
      state.firebaseSource = ctx.webConfig?.source || null;
      bindAuthObserver(ctx);
      return;
    }
  } catch (err) {
    console.warn("Firebase init skipped:", err?.message || err);
  }

  // No Firebase Web config yet — run smoothly in Guest-ready mode until connected
  state.firebaseReady = false;
  if (isGuestSessionSaved()) {
    attachStore(new LocalGuestStore(), true);
    state.screen = "chat";
  } else {
    state.screen = "auth";
  }
  state.booting = false;
  render();
}

boot();
