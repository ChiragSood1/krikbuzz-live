const version = 'krikbuzz-shell-__REVISION__'
const files = __FILES__
self.addEventListener('install', event => {
  event.waitUntil(caches.open(version).then(cache => cache.addAll(files)))
})
// Let existing tabs finish with their original shell before activating a new version.
self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    for (const key of await caches.keys()) {
      if (key.startsWith('krikbuzz-shell-') && key !== version) await caches.delete(key)
    }
    await self.clients.claim()
  })())
})
self.addEventListener('fetch', event => {
  const req = event.request
  const url = new URL(req.url)
  if (req.method !== 'GET' || url.origin !== location.origin || req.headers.has('Authorization')) return
  const key = req.mode === 'navigate' && url.pathname === '/' ? '/index.html' : url.pathname
  if (!files.includes(key)) return
  event.respondWith(caches.open(version).then(async cache => (await cache.match(key)) ?? fetch(req)))
})
