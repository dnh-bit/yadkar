/* Yadkar service worker — offline app shell. */
const CACHE = 'yadkar-v0.0.5';
const SHELL = [
  './', './index.html', './css/style.css', './manifest.webmanifest',
  './src/app.js',
  './css/fonts/vazirmatn-arabic-400-normal.woff2', './css/fonts/vazirmatn-arabic-500-normal.woff2', './css/fonts/vazirmatn-arabic-700-normal.woff2',
  './src/core/store.js', './src/core/model.js', './src/core/recurrence.js',
  './src/core/dates.js', './src/core/jalali.js', './src/core/text.js',
  './src/core/ids.js', './src/core/filters.js', './src/core/stats.js',
  './src/core/quickadd.js', './src/core/reminders.js', './src/core/i18n.js',
  './src/core/web-storage.js', './src/core/icons.js',
  './src/core/config.js', './src/core/native-bridge.js', './src/core/update-check.js',
  './assets/icons/icon-192.png', './assets/icons/icon-512.png', './assets/icons/favicon.png',
];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (e) => {
  const { request } = e;
  if (request.method !== 'GET') return;
  // network-first (always fresh when online), cache fallback (offline)
  e.respondWith(
    fetch(request).then((res) => {
      if (res.ok && new URL(request.url).origin === location.origin) {
        const copy = res.clone();
        caches.open(CACHE).then((c) => c.put(request, copy));
      }
      return res;
    }).catch(() => caches.match(request).then((cached) => cached ?? caches.match('./index.html'))),
  );
});
