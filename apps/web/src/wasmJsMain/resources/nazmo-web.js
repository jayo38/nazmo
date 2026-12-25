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
    const t = idb.transaction(almacen, modo); const r = Array.isArray(almacen) ? f(...almacen.map((a) => t.objectStore(a))) : f(t.objectStore(almacen));
    // Siempre con motivo: la app no entiende un fallo vacío y se quedaría esperando.
    t.oncomplete = () => ok(r && r.result); t.onabort = () => mal(t.error || new Error('El navegador no pudo guardar o leer'));
  });

  // ---- Cifrado: la base lleva las contraseñas, así que nunca se escribe sin cifrar ----
  // La llave la crea el navegador y no se puede leer ni sacar de él (extractable: false).
  const cripto = globalThis.crypto?.subtle; // solo existe con https
  let llave = null;
  const abrirLlave = async () => {
    if (!cripto) return;
    llave = await tx('datos', 'readonly', (s) => s.get('llave'));
    if (llave) return;
    llave = await cripto.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    await tx('datos', 'readwrite', (s) => s.put(llave, 'llave'));
  };
  const cifrar = async (bytes) => {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    return { iv, datos: await cripto.encrypt({ name: 'AES-GCM', iv }, llave, bytes) };
  };
  const leerBase = async () => {
    const g = await tx('datos', 'readonly', (s) => s.get('sqlite'));
    if (!g) return null;
    if (g instanceof Uint8Array) { // copia antigua sin cifrar: se cifra ya, o se borra si no se puede
      await tx('datos', 'readwrite', (s) => s.delete('sqlite')); sucia = !!llave; return g;
    }
    if (!llave) return null;
    try { return new Uint8Array(await cripto.decrypt({ name: 'AES-GCM', iv: g.iv }, llave, g.datos)); } catch (e) { console.error('Base ilegible: se empieza de cero', e); return null; }
  };

  // ---- Cada 30 días se vuelve a pedir la contraseña. Sin conexión no: no se podría volver a entrar. ----
  const ENTRADA = 'nazmo_entrada', MAX = 30 * 24 * 3600 * 1000;
  const cuentas = () => {
    try { return db.exec("SELECT id, aurral_companion FROM media_source WHERE coalesce(password,'')<>'' OR coalesce(token,'')<>''")[0]?.values || []; }
    catch { return []; } // aún no hay tablas
  };
  const apuntarEntrada = () => {
    if (!cuentas().length) localStorage.removeItem(ENTRADA);
    else if (!localStorage.getItem(ENTRADA)) localStorage.setItem(ENTRADA, String(Date.now()));
  };
  const caducar = () => {
    const desde = Number(localStorage.getItem(ENTRADA));
    if (!desde || Date.now() - desde < MAX || !navigator.onLine) return;
    for (const [id, aurral] of cuentas()) {
      let sin = aurral; try { if (aurral) sin = JSON.stringify({ ...JSON.parse(aurral), password: '' }); } catch { sin = null; }
      db.run("UPDATE media_source SET password=NULL, token='', salt='', native_token=NULL, aurral_companion=? WHERE id=?", [sin, id]);
    }
    localStorage.removeItem(ENTRADA); sucia = true;
  };

  // ---- Base de datos: SQLite en memoria, con copia cifrada en el navegador ----
  let SQL, db, sucia = false, reloj = 0, enTransaccion = false;
  const tam = new Map();
  const guardar = async () => {
    clearTimeout(reloj); reloj = 0;
    if (!sucia || enTransaccion || !db || !llave) return; // sin https no se guarda nada
    sucia = false; apuntarEntrada();
    try {
      const bytes = db.export();            // export() cierra y reabre: hay que repetir el PRAGMA
      db.run('PRAGMA foreign_keys=ON');
      const caja = await cifrar(bytes);
      await tx('datos', 'readwrite', (s) => s.put(caja, 'sqlite'));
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
  // Como bytes y no como Blob: Safari no guarda Blobs en modo privado. Los tamaños van aparte para no leer la música al abrir.
  const TAM = 'tamanos';
  const nazmoArchivos = {
    existe: (r) => tam.has(r),
    tamano: (r) => tam.get(r) || 0,
    empezar: () => [],
    anadir(partes, bytes) { partes.push(bytes); },
    async terminar(partes, ruta) {
      const b = await new Blob(partes).arrayBuffer(); const antes = tam.get(ruta); tam.set(ruta, b.byteLength);
      try { await tx(['archivos', 'datos'], 'readwrite', (a, d) => { a.put(b, ruta); d.put(new Map(tam), TAM); }); } catch (e) {
        if (antes === undefined) tam.delete(ruta); else tam.set(ruta, antes);
        throw e;
      }
      return b.byteLength;
    },
    temporal: (partes) => URL.createObjectURL(new Blob(partes)),
    borrar(r) { tam.delete(r); tx(['archivos', 'datos'], 'readwrite', (a, d) => { a.delete(r); d.put(new Map(tam), TAM); }).catch(() => {}); return true; },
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
          final = URL.createObjectURL(new Blob([b]));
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
      sonando: () => !audio.paused,
      duracion: () => (Number.isFinite(audio.duration) ? audio.duration : -1),
    };
  };
  const nazmoAudio = crearSonido(), nazmoMuestra = crearSonido();

  // ---- Avisar a Navidrome de que la web se ha cerrado ----
  // Navidrome recuerda 30 min lo que quedó en pausa y lo enseñaría en los otros aparatos («Continuar aquí»). El iPhone no avisa
  // al cerrar la app, solo al dejar de verse: en pausa se quita entonces, y al volver a verse se pone otra vez.
  const pedir = globalThis.fetch;
  let dicho = null, quitado = false; // dicho: lo último que la app contó a Navidrome (solo en memoria)
  const contar = (estado) => {
    const { url, datos, enUrl } = dicho, d = new URLSearchParams(datos);
    d.set('state', estado); if (nazmoAudio.posicion() > 0) d.set('positionMs', Math.round(nazmoAudio.posicion() * 1000));
    if (enUrl) navigator.sendBeacon(`${url}?${d}`); else navigator.sendBeacon(url, d);
    quitado = estado === 'stopped';
  };
  const quitarSiPausa = () => { if (dicho && !quitado && document.hidden && !nazmoAudio.sonando()) contar('stopped'); };
  globalThis.fetch = function (r, o) {
    const p = pedir.call(this, r, o), u = String(r?.url ?? r);
    if (u.includes('/rest/reportPlayback.view')) (async () => {
      const [url, q] = u.split('?'), cuerpo = o?.body ? await new Response(o.body).text() : '';
      const datos = [q, cuerpo].filter(Boolean).join('&'), estado = new URLSearchParams(datos).get('state');
      dicho = estado === 'stopped' ? null : { url: new URL(url, location).href, datos, enUrl: !cuerpo }; quitado = false;
      await p; quitarSiPausa(); // se pausó desde la pantalla de bloqueo
    })().catch(() => {});
    return p;
  };
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) quitarSiPausa(); else if (dicho && quitado && !nazmoAudio.sonando()) contar('paused');
  });
  addEventListener('pagehide', (e) => { if (!e.persisted && dicho && !quitado) contar('stopped'); });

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

  // ---- Teclado del móvil ----
  // El iPhone pone el teclado encima de la página sin encogerla: se encoge aquí, y la app sube sola el campo donde se escribe.
  const vista = globalThis.visualViewport, tactil = /iPhone|iPad|Android/.test(navigator.userAgent) || navigator.maxTouchPoints > 0 || matchMedia('(any-pointer: coarse)').matches;
  const campoActivo = () => {
    let e = document.activeElement;
    while (e?.shadowRoot?.activeElement) e = e.shadowRoot.activeElement;
    return e && /^(INPUT|TEXTAREA)$/.test(e.tagName) ? e : null;
  };
  const altoTeclado = () => Math.round(document.documentElement.clientHeight - vista.height);
  // Hueco mínimo para la rayita de inicio del iPhone: lo justo para que no tape los nombres de la barra.
  let margen = 0;
  const medirMargen = (conTeclado) => {
    const d = document.createElement('div');
    d.style.cssText = 'position:fixed;visibility:hidden;width:0;height:env(safe-area-inset-bottom)';
    document.body.append(d); margen = conTeclado ? 0 : Math.min(16, d.offsetHeight); d.remove();
  };
  medirMargen(false); addEventListener('orientationchange', () => setTimeout(() => { medirMargen(false); dispatchEvent(new Event('resize')); }, 300));
  globalThis.nazmoMargen = () => margen;
  globalThis.nazmoEscribiendo = () => !!campoActivo();
  if (vista && tactil) {
    let puesto = '', espera = 0;
    const ajustar = () => {
      const caja = document.getElementById('nazmo'); if (!caja) return;
      const alto = document.documentElement.clientHeight;
      // En una tableta apaisada, encoger cambiaría el diseño entero mientras se escribe.
      const grande = innerWidth >= 900 && alto >= 480;
      const abierto = vista.scale < 1.02 && !grande && campoActivo() && altoTeclado() > 120;
      const arriba = abierto ? Math.max(0, Math.round(vista.offsetTop)) : 0;
      const nuevo = abierto ? arriba + '/' + Math.round(vista.height) : '';
      if (nuevo === puesto) return;
      puesto = nuevo;
      caja.style.top = abierto ? `max(${arriba}px, env(safe-area-inset-top))` : '';
      caja.style.bottom = abierto ? 'auto' : '';
      caja.style.height = abierto ? Math.round(arriba + vista.height - caja.getBoundingClientRect().top) + 'px' : '';
      medirMargen(abierto);
      dispatchEvent(new Event('resize')); // Compose solo se mide de nuevo con este aviso.
    };
    const luego = () => { clearTimeout(espera); espera = setTimeout(ajustar, 60); };
    vista.addEventListener('resize', luego); vista.addEventListener('scroll', luego);
    addEventListener('focusin', luego); addEventListener('focusout', luego); addEventListener('orientationchange', luego);
    // Safari a veces no hace caso a la primera petición de teclado y Compose ya no la repite: el campo parece activo
    // y no sale nada. Si al tocar ya estaba activo y no hay teclado, se vuelve a pedir dentro del propio toque.
    let antes = null, x = 0, y = 0;
    addEventListener('touchstart', (e) => { antes = campoActivo(); x = e.touches[0].clientX; y = e.touches[0].clientY; }, { capture: true, passive: true });
    addEventListener('touchend', (e) => {
      const campo = campoActivo(), t = e.changedTouches[0];
      if (!campo || campo !== antes || altoTeclado() > 120 || Math.hypot(t.clientX - x, t.clientY - y) > 10) return;
      campo.blur(); campo.focus();
    }, { passive: true });
  }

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
      await abrirLlave();
      const antes = await leerBase();
      db = antes ? new SQL.Database(antes) : new SQL.Database();
      caducar(); await guardar();
      for (const [r, n] of (await tx('datos', 'readonly', (s) => s.get(TAM))) || []) tam.set(r, n);
      navigator.storage?.persist?.();
    } catch (e) { aviso('No se pueden guardar datos en este navegador. Prueba fuera del modo privado.'); throw e; }
  };
  // Nombre propio de este navegador para Navidrome (no lleva datos personales).
  globalThis.nazmoAparato = () => {
    const u = navigator.userAgent;
    const tipo = /iPhone/.test(u) ? 'iPhone' : /iPad/.test(u) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1) ? 'iPad'
      : /Android/.test(u) ? 'Android' : 'Navegador';
    let id = null; try { id = localStorage.getItem('nazmo_aparato'); } catch { /* sin almacenamiento */ }
    if (!/^[a-z0-9]{8}$/.test(id || '')) {
      id = [...crypto.getRandomValues(new Uint8Array(8))].map((n) => 'abcdefghijklmnopqrstuvwxyz012345'[n % 32]).join('');
      try { localStorage.setItem('nazmo_aparato', id); } catch { /* sin almacenamiento */ }
    }
    return tipo + '-' + id;
  };
  Object.assign(globalThis, { nazmoDb, nazmoArchivos, nazmoAudio, nazmoMuestra, nazmoMedia, nazmoPantalla, nazmoTeclas, nazmoCopia, nazmoListo: listo });
  if (typeof WebAssembly !== 'object') aviso('Este navegador es demasiado antiguo para Nazmo.');
  addEventListener('unhandledrejection', (e) => {
    if (e.reason instanceof WebAssembly.CompileError) aviso('Hace falta actualizar: en iPhone, iOS 18.2 o posterior.');
  });
})();
