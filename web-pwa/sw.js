const CACHE_NAME = "susmu-pwa-v3";

const PRECACHE_ASSETS = [
    "./",
    "./index.html",
    "./styles.css",
    "./engine.js",
    "./storage.js",
    "./mtf-parser.js",
    "./app.js",
    "./jszip.min.js",
    "./manifest.json",
    "./icons/icon-192.png",
    "./icons/icon-512.png",
    "./icons/apple-touch-icon.png",
    "./fonts/montserrat-cyrillic-400.woff2",
    "./fonts/montserrat-cyrillic-600.woff2",
    "./fonts/montserrat-cyrillic-700.woff2",
    "./fonts/montserrat-latin-400.woff2",
    "./fonts/montserrat-latin-600.woff2",
    "./fonts/montserrat-latin-700.woff2"
];

self.addEventListener("install", (event) => {
    event.waitUntil(
        caches.open(CACHE_NAME).then((cache) => cache.addAll(PRECACHE_ASSETS))
    );
    self.skipWaiting();
});

self.addEventListener("activate", (event) => {
    event.waitUntil(
        caches.keys().then((keys) =>
            Promise.all(
                keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key))
            )
        )
    );
    self.clients.claim();
});

self.addEventListener("fetch", (event) => {
    if (event.request.method !== "GET") return;
    const url = new URL(event.request.url);
    if (url.origin !== self.location.origin) return;

    event.respondWith(
        caches.match(event.request, { ignoreSearch: true }).then((cached) => {
            if (cached) return cached;
            return fetch(event.request)
                .then((networkResp) => {
                    if (networkResp && networkResp.status === 200 && networkResp.type === "basic") {
                        const copy = networkResp.clone();
                        caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
                    }
                    return networkResp;
                })
                .catch(() => {
                    if (event.request.mode === "navigate") {
                        return caches.match("./index.html");
                    }
                    return new Response("", { status: 503, statusText: "Offline" });
                });
        })
    );
});
