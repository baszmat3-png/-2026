/* Offline support: network first, cached copy when there is no connection. API calls are never cached. */
const CACHE = 'masareefi-v1';
const FILES = ['/', '/report-core.js', '/xlsx.js', '/manifest.webmanifest', '/icon.svg'];
self.addEventListener('install', e => { self.skipWaiting(); e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES))); });
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== location.origin || /^\/(api|dl|healthz)/.test(url.pathname)) return;
  const key = e.request.mode === 'navigate' && url.pathname === '/' ? '/' : e.request;
  e.respondWith(fetch(e.request).then(r => {
    if (r.ok) { const copy = r.clone(); e.waitUntil(caches.open(CACHE).then(c => c.put(key, copy))); }
    return r;
  }).catch(async () => (await caches.match(key)) || Response.error()));
});
