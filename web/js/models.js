export const GUEST_USER_ID = "guest_local_user";
export const PREMIUM_MONTHLY_PRICE_USD = "$4.00";
export const PREMIUM_PRODUCT_ID = "open_avrest_premium_monthly";

export const APP_LANGUAGES = [
  {
    code: "ckb",
    nativeLabel: "کوردی (سۆرانی)",
    shortLabel: "کوردی (سۆرانی)",
    dialectLabel: "کوردی سۆرانی",
    speechLocaleTag: "ckb-IQ",
    isRtl: true,
    isKurdish: true,
  },
  {
    code: "kmr",
    nativeLabel: "کوردی بادینی",
    shortLabel: "کوردی بادینی",
    dialectLabel: "کوردی بادینی (کورمانجی)",
    speechLocaleTag: "kmr-IQ",
    isRtl: true,
    isKurdish: true,
  },
  {
    code: "hac",
    nativeLabel: "کوردی هەورامی",
    shortLabel: "کوردی هەورامی",
    dialectLabel: "کوردی هەورامی",
    speechLocaleTag: "ckb-IQ",
    isRtl: true,
    isKurdish: true,
  },
  {
    code: "diq",
    nativeLabel: "کوردی زازاکی",
    shortLabel: "کوردی زازاکی",
    dialectLabel: "کوردی زازاکی",
    speechLocaleTag: "ckb-IQ",
    isRtl: true,
    isKurdish: true,
  },
  {
    code: "lki",
    nativeLabel: "کوردی لەکی",
    shortLabel: "کوردی لەکی",
    dialectLabel: "کوردی لەکی",
    speechLocaleTag: "ckb-IQ",
    isRtl: true,
    isKurdish: true,
  },
  {
    code: "ar",
    nativeLabel: "العربية",
    shortLabel: "العربية",
    dialectLabel: null,
    speechLocaleTag: "ar-IQ",
    isRtl: true,
    isKurdish: false,
  },
  {
    code: "en",
    nativeLabel: "English",
    shortLabel: "English",
    dialectLabel: null,
    speechLocaleTag: "en-US",
    isRtl: false,
    isKurdish: false,
  },
];

export const KURDISH_DIALECTS = APP_LANGUAGES.filter((l) => l.isKurdish);
export const NON_KURDISH_LANGUAGES = APP_LANGUAGES.filter((l) => !l.isKurdish);

export function getAppLanguage(code) {
  return APP_LANGUAGES.find((l) => l.code === code) || APP_LANGUAGES.find((l) => l.code === "en");
}

export const CHAT_LANGUAGE_MODES = [
  { code: "auto", chipLabel: "Auto", menuLabel: "Auto (کوردی / AR / EN)", speechLocaleTag: null },
  { code: "ckb", chipLabel: "سۆرانی", menuLabel: "کوردی (سۆرانی)", speechLocaleTag: "ckb-IQ" },
  { code: "kmr", chipLabel: "بادینی", menuLabel: "کوردی بادینی", speechLocaleTag: "kmr-IQ" },
  { code: "hac", chipLabel: "هەورامی", menuLabel: "کوردی هەورامی", speechLocaleTag: "ckb-IQ" },
  { code: "diq", chipLabel: "زازاکی", menuLabel: "کوردی زازاکی", speechLocaleTag: "ckb-IQ" },
  { code: "lki", chipLabel: "لەکی", menuLabel: "کوردی لەکی", speechLocaleTag: "ckb-IQ" },
  { code: "ar", chipLabel: "عربي", menuLabel: "العربية", speechLocaleTag: "ar-IQ" },
  { code: "en", chipLabel: "EN", menuLabel: "English", speechLocaleTag: "en-US" },
];

export function getChatLanguageMode(code) {
  return CHAT_LANGUAGE_MODES.find((m) => m.code === code) || CHAT_LANGUAGE_MODES[0];
}

export const PLAN_LIMITS = {
  free: {
    tier: "free",
    maxDailyChats: 30,
    maxDailyImageUploads: 4,
    maxDailyPdfAnalyses: 2,
    maxDailyImageGenerations: 0,
    maxMemories: 5,
    maxHistoryTurns: 12,
    maxHistoryCharsPerMessage: 1600,
    maxOutputTokens: 2048,
    adsEnabled: true,
    deepReasoningEnabled: false,
  },
  premium: {
    tier: "premium",
    maxDailyChats: 300,
    maxDailyImageUploads: 40,
    maxDailyPdfAnalyses: 30,
    maxDailyImageGenerations: 20,
    maxMemories: 20,
    maxHistoryTurns: 24,
    maxHistoryCharsPerMessage: 3200,
    maxOutputTokens: 4096,
    adsEnabled: false,
    deepReasoningEnabled: true,
  },
};

export function getPlanLimits(tier) {
  return tier === "premium" ? PLAN_LIMITS.premium : PLAN_LIMITS.free;
}

export const AI_TOOL_MODES = ["general", "reasoning", "coding", "translator", "study", "pdf", "image_gen"];

export const MEMORY_CATEGORIES = ["preference", "language", "study", "work", "general"];

export const THEME_MODES = [
  { id: "oled_black", bg: "#0A0A12", swatch: "linear-gradient(135deg, #A855F7, #3B82F6)" },
  { id: "neon_midnight", bg: "#111124", swatch: "linear-gradient(135deg, #C084FC, #60A5FA)" },
  { id: "electric_dark", bg: "#0C1322", swatch: "linear-gradient(135deg, #818CF8, #0EA5E9)" },
];

export class QuotaLimitExceededError extends Error {
  constructor(quotaType, limit, tier) {
    super(`Daily ${quotaType} limit reached (${limit}/day on ${tier} plan).`);
    this.name = "QuotaLimitExceededError";
    this.quotaType = quotaType;
    this.limit = limit;
    this.tier = tier;
  }
}

export function currentUtcDateKey(nowMs = Date.now()) {
  const d = new Date(nowMs);
  const y = d.getUTCFullYear();
  const m = String(d.getUTCMonth() + 1).padStart(2, "0");
  const day = String(d.getUTCDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

export function containsRtlScript(text) {
  return /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]/.test(String(text || ""));
}

export function timestampToMillis(ts) {
  if (!ts) return 0;
  if (typeof ts === "number") return ts;
  if (typeof ts.toMillis === "function") return ts.toMillis();
  if (typeof ts.seconds === "number") return ts.seconds * 1000;
  if (ts instanceof Date) return ts.getTime();
  return 0;
}

export function hasVerifiedActivePremium(profile, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (!profile) return false;
  const tier = String(profile.subscriptionTier || "free").toLowerCase();
  const status = String(profile.subscriptionStatus || "inactive").toLowerCase();
  if (tier !== "premium") return false;
  if (status !== "active" && status !== "canceled") return false;
  const expiresMs = timestampToMillis(profile.subscriptionExpiresAt);
  return expiresMs > 0 && Math.floor(expiresMs / 1000) > nowSeconds;
}

export function resolveSubscriptionStatus(profile) {
  if (!profile) {
    return { kind: "free", tier: "free", isActivePremium: false, expiresAtMillis: null };
  }
  const status = String(profile.subscriptionStatus || "inactive").toLowerCase();
  const expiresAtMillis = timestampToMillis(profile.subscriptionExpiresAt) || null;
  if (hasVerifiedActivePremium(profile)) {
    if (status === "canceled" || !profile.subscriptionAutoRenew) {
      return { kind: "canceled_grace", tier: "premium", isActivePremium: true, expiresAtMillis };
    }
    return { kind: "active", tier: "premium", isActivePremium: true, expiresAtMillis };
  }
  if (status === "expired" || status === "past_due") {
    return { kind: "expired", tier: "free", isActivePremium: false, status, expiresAtMillis };
  }
  return { kind: "free", tier: "free", isActivePremium: false, expiresAtMillis: null };
}
