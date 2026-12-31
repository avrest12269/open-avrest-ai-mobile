/**
 * Open Avrest AI — Shared Firebase project configuration for the Web platform.
 *
 * SECURITY: Never hardcode private secrets or Gemini API keys here.
 * - When deployed to Firebase Hosting, `/__/firebase/init.json` is automatically
 *   loaded with your registered Web App config.
 * - When self-hosted elsewhere, provide `window.OPEN_AVREST_WEB_CONFIG` or save
 *   your Firebase Web App `apiKey` & `appId` inside Settings → Web Firebase Setup.
 */

export const PROJECT_METADATA = {
  projectId: "gen-lang-client-0171055778",
  authDomain: "gen-lang-client-0171055778.firebaseapp.com",
  storageBucket: "gen-lang-client-0171055778.firebasestorage.app",
  messagingSenderId: "757304352233",
  databaseId: "ai-studio-android-openavre-e6153193-3995-458d-aab3-41d9797e060f",
  recaptchaSiteKey: "6LdiVEkuAAAAAFKRuT3NWqynkhAR_zEEtFr3vTeC",
};

export const MODELS = {
  FAST: "gemini-3.5-flash-lite",
  PREMIUM: "gemini-4-hydrogen",
  IMAGE_GEN: "gemini-nano-banana-2.1",
};

const WEB_CONFIG_KEY = "avrest_web_firebase_config";

export function loadSavedWebConfig() {
  try {
    const raw = localStorage.getItem(WEB_CONFIG_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (parsed && parsed.apiKey && parsed.appId) return parsed;
  } catch {
    // Ignore malformed saved config
  }
  return null;
}

export function saveWebConfig(apiKey, appId) {
  const cleanKey = String(apiKey || "").trim();
  const cleanAppId = String(appId || "").trim();
  if (!cleanKey || !cleanAppId) {
    localStorage.removeItem(WEB_CONFIG_KEY);
    return;
  }
  localStorage.setItem(
    WEB_CONFIG_KEY,
    JSON.stringify({ apiKey: cleanKey, appId: cleanAppId })
  );
}

export async function resolveFirebaseWebConfig() {
  // 1. Firebase Hosting auto-config (recommended, zero secrets in repo)
  try {
    const res = await fetch("/__/firebase/init.json", { cache: "no-store" });
    if (res.ok) {
      const hostingCfg = await res.json();
      if (hostingCfg?.apiKey && hostingCfg?.appId) {
        return { ...PROJECT_METADATA, ...hostingCfg, source: "firebase_hosting" };
      }
    }
  } catch {
    // Not running on Firebase Hosting
  }

  // 2. Runtime window override (e.g. injected at deploy time)
  const runtimeCfg = window.OPEN_AVREST_WEB_CONFIG;
  if (runtimeCfg?.apiKey && runtimeCfg?.appId) {
    return { ...PROJECT_METADATA, ...runtimeCfg, source: "runtime_config" };
  }

  // 3. Saved local Web App config supplied by owner in Settings
  const saved = loadSavedWebConfig();
  if (saved?.apiKey && saved?.appId) {
    return { ...PROJECT_METADATA, ...saved, source: "local_settings" };
  }

  return null;
}
