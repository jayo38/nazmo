// Deja abrir Nazmo sin conexión. Con conexión manda siempre lo del servidor, para no quedarse en una versión vieja.
const CAJA = 'nazmo-app';
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url); const base = new URL('./', self.location).pathname;
  if (e.request.method !== 'GET' || u.origin !== self.location.origin || !u.pathname.startsWith(base)) return;
  // La música y los datos no pasan por aquí.
  if (/^(navidrome|aurral|revisar)\//.test(u.pathname.slice(base.length))) return;
  e.respondWith((async () => {
    const caja = await caches.open(CAJA); const clave = e.request.mode === 'navigate' ? base : u.pathname;
    try {
      const r = await fetch(e.request, { cache: 'no-cache' });
      if (r.ok) await caja.put(clave, r.clone()).catch(() => {});
      return r;
    } catch (error) {
      const guardado = await caja.match(clave); if (guardado) return guardado; throw error;
    }
  })());
});
