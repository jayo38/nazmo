// Lo que solo sabe hacer el navegador: guardar datos y archivos, y sonar. Las decisiones son de la app.
(() => {
  const aviso = (t) => { const e = document.getElementById('carga-texto'); if (e) e.textContent = t; };
  let idb;
  const abrirIdb = () => new Promise((ok, mal) => {
    const p = indexedDB.open('nazmo-app', 1);
    p.onupgradeneeded = () => { p.result.createObjectStore('datos'); p.result.createObjectStore('archivos'); };
    p.onsuccess = () => ok(p.result); p.onerror = () => mal(p.error);
  });
  const tx = (almacen, modo, f) => new Promise((ok, mal) => {
    const t = idb.transaction(almacen, modo); const r = f(t.objectStore(almacen));
    t.oncomplete = () => ok(r && r.result); t.onerror = t.onabort = () => mal(t.error);
  });

  // ---- Base de datos: SQLite en memoria, con copia en el navegador ----
  let SQL, db, sucia = false, reloj = 0, enTransaccion = false;
  const tam = new Map();
  const guardar = async () => {
    clearTimeout(reloj); reloj = 0;
    if (!sucia || enTransaccion || !db) return;
    sucia = false;
    try {
      const bytes = db.export();            // export() cierra y reabre: hay que repetir el PRAGMA
      db.run('PRAGMA foreign_keys=ON');
      await tx('datos', 'readwrite', (s) => s.put(bytes, 'sqlite'));
    } catch (e) { sucia = true; console.error('No se pudo guardar', e); }
  };
  const tocar = () => { sucia = true; if (!reloj) reloj = setTimeout(guardar, 1500); };
  addEventListener('pagehide', guardar);
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') guardar(); });

  const nazmoDb = {
    run(sql, args) { db.run(sql, args); const n = db.getRowsModified(); tocar(); return n; },
    query(sql, args) { const s = db.prepare(sql); s.bind(args); return { s, fila: null }; },
    next(c) { if (!c.s.step()) return false; c.fila = c.s.get(); return true; },
    esNulo: (c, i) => c.fila[i] === null || c.fila[i] === undefined,
    texto: (c, i) => String(c.fila[i]),
    numero: (c, i) => Number(c.fila[i]),
    bytes: (c, i) => c.fila[i],
    cerrar(c) { c.s.free(); },
    transaccion(v) { enTransaccion = v; if (!v && sucia) tocar(); },
    guardar,
  };

  // ---- Archivos descargados ----
  const nazmoArchivos = {
    existe: (r) => tam.has(r),
    tamano: (r) => tam.get(r) || 0,
    empezar: () => [],
    anadir(partes, bytes) { partes.push(bytes); },
    async terminar(partes, ruta) {
      const b = new Blob(partes); await tx('archivos', 'readwrite', (s) => s.put(b, ruta)); tam.set(ruta, b.size); return b.size;
    },
    temporal: (partes) => URL.createObjectURL(new Blob(partes)),
    borrar(r) { tam.delete(r); tx('archivos', 'readwrite', (s) => s.delete(r)).catch(() => {}); return true; },
  };

  // ---- Sonido: un <audio> para la cola y otro para las muestras de 30 s ----
  // El iPhone solo deja que un <audio> suene sin tocar si antes se estrenó con un toque: se estrenan con silencio.
  const silencio = 'data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YQAAAAA=';
  const crearSonido = () => {
    const audio = new Audio(); audio.preload = 'auto';
    // Ecualizador: se monta solo si se enciende, porque después el sonido ya no puede volver a salir directo.
    let ctx = null, bandas = [], previo = null;
    const despertar = () => { if (ctx && ctx.state !== 'running') ctx.resume().catch(() => {}); };
    let turno = 0, oyente = null, urlLocal = null, estrenado = false;
    const avisa = (estado, detalle) => { if (oyente) oyente(estado, detalle || ''); };
    const estrenar = () => { if (!estrenado) { estrenado = true; if (!audio.src) { audio.src = silencio; audio.play().catch(() => {}); } } };
    for (const e of ['pointerup', 'touchend', 'keydown']) addEventListener(e, () => { estrenar(); despertar(); }, { capture: true });
    audio.addEventListener('playing', () => avisa('suena'));
    audio.addEventListener('waiting', () => avisa('carga'));
    audio.addEventListener('pause', () => { if (!audio.ended) avisa('pausa'); });
    audio.addEventListener('ended', () => avisa('fin'));
    audio.addEventListener('timeupdate', () => avisa('tiempo'));
    audio.addEventListener('durationchange', () => avisa('tiempo'));
    audio.addEventListener('error', () => avisa('error', String(audio.error ? audio.error.code : 0)));
    const soltar = () => { if (urlLocal) { URL.revokeObjectURL(urlLocal); urlLocal = null; } };
    return {
      async poner(url, desde, cb) {
        const mio = ++turno; oyente = null; audio.pause(); soltar();
        let final = url;
        if (url.startsWith('nazmo-archivo:')) {
          const b = await tx('archivos', 'readonly', (s) => s.get(url.slice(14)));
          if (mio !== turno) return;
          if (!b) { cb('error', '4'); return; }
          final = URL.createObjectURL(b);
        }
        if (final.startsWith('blob:')) urlLocal = final;
        estrenado = true; oyente = cb; audio.src = final;
        if (desde > 0) audio.addEventListener('loadedmetadata', () => { if (mio === turno) audio.currentTime = desde; }, { once: true });
        despertar();
        try { await audio.play(); } catch (e) { if (mio === turno && e.name === 'NotAllowedError') cb('pausa', ''); }
      },
      pausar() { audio.pause(); },
      seguir() { despertar(); audio.play().catch(() => avisa('pausa')); },
      parar() { turno++; oyente = null; audio.pause(); soltar(); if (audio.src) { audio.removeAttribute('src'); audio.load(); } },
      saltar(s) { audio.currentTime = s; },
      ecualizar(activo, texto) {
        const db = activo ? texto.split(',').map(Number) : [];
        if (!ctx) {
          if (!db.some((v) => v)) return;
          ctx = new AudioContext({ latencyHint: 'playback' }); previo = ctx.createGain();
          let ultimo = ctx.createMediaElementSource(audio); ultimo.connect(previo); ultimo = previo;
          bandas = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000].map((hz) => {
            const f = ctx.createBiquadFilter(); f.type = 'peaking'; f.frequency.value = hz; f.Q.value = 1.4; ultimo.connect(f); ultimo = f; return f;
          });
          ultimo.connect(ctx.destination); despertar();
        }
        bandas.forEach((f, i) => { f.gain.value = db[i] || 0; });
        previo.gain.value = 10 ** (-Math.max(0, ...db) / 20); // sitio para lo que se sube, sin saturar
      },
      volumen(v) { audio.volume = Math.max(0, Math.min(1, v)); },
      posicion: () => audio.currentTime || 0,
      duracion: () => (Number.isFinite(audio.duration) ? audio.duration : -1),
    };
  };
  const nazmoAudio = crearSonido(), nazmoMuestra = crearSonido();

  // ---- Pantalla de bloqueo ----
  const ms = navigator.mediaSession;
  const nazmoMedia = {
    accion(nombre, cb) { if (ms) try { ms.setActionHandler(nombre, cb ? (d) => cb(d.seekTime ?? -1) : null); } catch { /* no la tiene */ } },
    datos(titulo, artista, album, caratula) {
      if (ms) ms.metadata = titulo ? new MediaMetadata({ title: titulo, artist: artista, album,
        artwork: caratula ? [{ src: caratula, sizes: '512x512' }] : [] }) : null;
    },
    estado(e, pos, dur) {
      if (!ms) return; ms.playbackState = e;
      try { if (dur > 0) ms.setPositionState({ duration: dur, position: Math.min(Math.max(pos, 0), dur), playbackRate: 1 }); } catch { /* aún no */ }
    },
    imagen: (bytes) => URL.createObjectURL(new Blob([bytes])),
    soltar(u) { URL.revokeObjectURL(u); },
  };

  // ---- Teclado del ordenador (si no se está escribiendo) ----
  const nazmoTeclas = (cb) => addEventListener('keydown', (e) => {
    if (/^(INPUT|TEXTAREA)$/.test((e.composedPath()[0] || {}).tagName) || e.altKey) return;
    const t = e.code === 'Space' && !e.ctrlKey ? 'pausa' : (e.ctrlKey || e.metaKey) && e.code === 'ArrowRight' ? 'siguiente'
      : (e.ctrlKey || e.metaKey) && e.code === 'ArrowLeft' ? 'anterior' : null;
    if (t && !e.repeat) { e.preventDefault(); e.stopImmediatePropagation(); cb(t); }
  }, { capture: true });

  // ---- Copia de ajustes: un archivo que se baja o se elige ----
  const nazmoCopia = {
    bajar(nombre, texto) {
      const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([texto], { type: 'application/json' })); a.download = nombre;
      document.body.append(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(a.href), 60000);
    },
    elegir: () => new Promise((ok) => {
      const i = document.createElement('input'); i.type = 'file'; i.accept = '.json,application/json'; i.hidden = true;
      const fin = (v) => { i.remove(); ok(v); };
      i.onchange = async () => fin(i.files[0] ? await i.files[0].text() : null); i.addEventListener('cancel', () => fin(null));
      document.body.append(i); i.click();
    }),
  };

  // ---- Pantalla encendida ----
  let bloqueo = null;
  const nazmoPantalla = {
    async encender(si) {
      try { if (si) bloqueo = await navigator.wakeLock.request('screen'); else { await bloqueo?.release(); bloqueo = null; } } catch { /* sin permiso */ }
    },
  };

  const listo = async () => {
    try {
      idb = await abrirIdb();
      SQL = await initSqlJs({ locateFile: (f) => 'sqljs/' + f });
      const antes = await tx('datos', 'readonly', (s) => s.get('sqlite'));
      db = antes ? new SQL.Database(antes) : new SQL.Database();
      await new Promise((ok, mal) => {
        const t = idb.transaction('archivos'); const c = t.objectStore('archivos').openCursor();
        c.onsuccess = () => { const x = c.result; if (x) { tam.set(x.key, x.value.size); x.continue(); } };
        t.oncomplete = ok; t.onerror = () => mal(t.error);
      });
      navigator.storage?.persist?.();
    } catch (e) { aviso('No se pueden guardar datos en este navegador. Prueba fuera del modo privado.'); throw e; }
  };
  Object.assign(globalThis, { nazmoDb, nazmoArchivos, nazmoAudio, nazmoMuestra, nazmoMedia, nazmoPantalla, nazmoTeclas, nazmoCopia, nazmoListo: listo });
  if (typeof WebAssembly !== 'object') aviso('Este navegador es demasiado antiguo para Nazmo.');
  addEventListener('unhandledrejection', (e) => {
    if (e.reason instanceof WebAssembly.CompileError) aviso('Hace falta actualizar: en iPhone, iOS 18.2 o posterior.');
  });
})();
