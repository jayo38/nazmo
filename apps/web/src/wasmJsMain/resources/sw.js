// Guarda Nazmo entera en el aparato la primera vez que se abre, para que después abra sin conexión.
// scripts/lista-web.sh rellena estas dos líneas al montar la web.
const VERSION = 'sin-lista';
const LISTA = [];
// Cada archivo va con su huella: al actualizar solo se baja lo que ha cambiado.
const HUELLAS = '__huellas';
const huellaDe = async (r) => [...new Uint8Array(await crypto.subtle.digest('SHA-256', await r.arrayBuffer()))]
  .map((n) => n.toString(16).padStart(2, '0')).join('').slice(0, 12);
const CAJA = 'nazmo-' + VERSION, AJUSTES = 'nazmo-ajustes';
const base = new URL('./', self.location).pathname;
const espera = (ms) => new Promise((_, no) => setTimeout(() => no(new Error('sin respuesta')), ms));

self.addEventListener('install', (e) => e.waitUntil((async () => {
  // Se guarda todo o nada: así nunca se mezclan archivos de dos versiones.
  const caja = await caches.open(CAJA);
  const viejas = [];
  for (const n of await caches.keys()) {
    if (!n.startsWith('nazmo-') || n === CAJA || n === AJUSTES) continue;
    const vieja = await caches.open(n), h = await vieja.match(base + HUELLAS);
    if (h) viejas.push([vieja, await h.json()]);
  }
  // Lo que la página acaba de bajar en esta misma visita, si es exactamente de esta versión.
  const previa = await caches.open('nazmo-previa');
  const faltan = [];
  for (const [f, huella] of LISTA) {
    if (await caja.match(base + f)) continue;
    const igual = viejas.find(([, h]) => h[f] === huella);
    let copia = igual && await igual[0].match(base + f);
    if (!copia) { const p = await previa.match(base + f); if (p && await huellaDe(p.clone()) === huella) copia = p; }
    if (copia) await caja.put(base + f, copia); else faltan.push(f);
  }
  const uno = async () => {
    for (let f; (f = faltan.shift()) !== undefined;) {
      const r = await fetch(base + f, { cache: 'no-cache' });
      if (!r.ok || r.redirected) throw new Error('No se pudo guardar ' + f);
      await caja.put(base + f, r);
    }
  };
  await Promise.all([uno(), uno(), uno(), uno()]);
  await caja.put(base + HUELLAS, new Response(JSON.stringify(Object.fromEntries(LISTA))));
  const ajustes = await fetch(base + 'settings.js', { cache: 'no-cache' });
  if (ajustes.ok) await (await caches.open(AJUSTES)).put(base + 'settings.js', ajustes);
  await self.skipWaiting();
})()));

self.addEventListener('activate', (e) => e.waitUntil((async () => {
  for (const n of await caches.keys()) if (n.startsWith('nazmo-') && n !== CAJA && n !== AJUSTES) await caches.delete(n);
  await self.clients.claim();
})()));

self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== self.location.origin || !u.pathname.startsWith(base)) return;
  const ruta = u.pathname.slice(base.length);
  // La música y los datos no pasan por aquí.
  if (/^(navidrome|aurral|revisar)\//.test(ruta) || ruta === 'sw.js') return;
  if (ruta === 'settings.js') {
    // Las direcciones pueden cambiar en el compose: primero el servidor y, si no contesta, lo último que dijo.
    e.respondWith((async () => {
      const caja = await caches.open(AJUSTES);
      try {
        const r = await Promise.race([fetch(e.request, { cache: 'no-cache' }), espera(3000)]);
        if (r.ok) await caja.put(u.pathname, r.clone());
        return r;
      } catch (error) { const g = await caja.match(u.pathname); if (g) return g; throw error; }
    })());
    return;
  }
  e.respondWith((async () => {
    const guardado = await (await caches.open(CAJA)).match(e.request.mode === 'navigate' ? base : u.pathname);
    return guardado || fetch(e.request);
  })());
});
