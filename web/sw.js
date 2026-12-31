const CACHE_NAME = "open-avrest-ai-shell-v1";
const APP_SHELL = [
  "./",
  "./index.html",
  "./styles.css",
  "./manifest.webmanifest",
  "./assets/ic_avrest_emblem.png",
  "./assets/img_avrest_banner.jpg",
  "./js/app.js",
  "./js/config.js",
  "./js/gemini.js",
  "./js/icons.js",
  "./js/markdown.js",
  "./js/models.js",
  "./js/storage.js",
  "./js/strings.js",
  "./js/voice.js",
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(CACHE_NAME)
      .then((cache) => cache.addAll(APP_SHELL))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;

  const url = new URL(req.url);
  // Never cache Firebase Hosting init, Auth, Firestore, AI, or external API calls
  if (
    url.origin !== self.location.origin ||
    url.pathname.startsWith("/__/")
  ) {
    return;
  }

  event.respondWith(
    fetch(req)
      .then((res) => {
        if (res.ok && res.type === "basic") {
          const clone = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, clone)).catch(() => {});
        }
        return res;
      })
      .catch(() => caches.match(req).then((cached) => cached || caches.match("./index.html")))
  );
});
