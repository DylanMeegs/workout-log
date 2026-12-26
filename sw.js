/* Bewaart de app op het toestel, zodat hij zonder internet opent. Een nieuwe VERSION haalt alles opnieuw op;
   de volgende keer dat je de app opent, zie je de nieuwe versie. */
const PREFIX = 'workout-log-', VERSION = PREFIX + 'bfea1c1d3261';
const FILES = ['./', 'manifest.webmanifest', 'koppeling.gs', 'dumbbell-192.png', 'dumbbell-512.png', 'sora.woff2', 'dm-sans.woff2'];
self.addEventListener('install', e => e.waitUntil(
  caches.open(VERSION).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' })))).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil(
  caches.keys().then(k => Promise.all(k.filter(x => x.startsWith(PREFIX) && x !== VERSION).map(x => caches.delete(x)))).then(() => self.clients.claim())));
self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin || e.request.url.endsWith('.apk')) return;
  const key = e.request.mode === 'navigate' ? './' : e.request;
  e.respondWith(caches.match(key).then(r => r || fetch(e.request)));
});
