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

self.addEventListener('push', event => {
  if (!event.data) return
  const data = event.data.json()
  if (![data.seq,data.game,data.innings,data.over].every(n => Number.isSafeInteger(n) && n>0)) return
  event.waitUntil(self.registration.showNotification(data.title, {
    body:data.body, tag:'wicket-'+data.seq, icon:'/icon-192.png',
    data:'#ball/'+[data.game,data.innings,data.over,data.seq].join('/'),
  }))
})
self.addEventListener('notificationclick', event => {
  event.notification.close()
  const path = event.notification.data
  if (/^#ball\/\d+\/\d+\/\d+\/\d+$/.test(path)) event.waitUntil(self.clients.openWindow('/'+path))
})
