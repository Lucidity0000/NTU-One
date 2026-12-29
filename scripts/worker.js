// The build adds the exact asset list and version. API responses and OAuth requests never enter this cache.
const urls = new Set(assets.map((path) => new URL(path, self.location.origin).href))
self.addEventListener('install', (event) => {
  event.waitUntil(
    (async () => {
      const cache = await caches.open(cacheName)
      await cache.addAll(assets.map((url) => new Request(url, { cache: 'reload' })))
      await self.skipWaiting()
    })(),
  )
})
self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      const keys = await caches.keys()
      await Promise.all(
        keys
          .filter((key) => key.startsWith('cool-static-') && key !== cacheName)
          .map((key) => caches.delete(key)),
      )
      await self.clients.claim()
    })(),
  )
})
self.addEventListener('fetch', (event) => {
  const request = event.request
  if (request.method !== 'GET' || !urls.has(request.url)) return
  event.respondWith(
    (async () => {
      const cache = await caches.open(cacheName)
      if (request.mode === 'navigate') {
        try {
          return await fetch(request)
        } catch {
          const shell = await cache.match('/')
          if (shell) return shell
        }
      }
      return (await cache.match(request)) || fetch(request)
    })(),
  )
})
