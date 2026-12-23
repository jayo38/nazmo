#!/usr/bin/env python3
"""API de "Para revisar" para Nazmo: listar, guardar y rebuscar canciones que no suenan a lo que dicen.
Entra quien tenga sesion de administrador en Navidrome. Solo responde a las redes de REDES_PERMITIDAS."""
import contextlib, hashlib, ipaddress, json, os, queue, re, shutil, sqlite3, subprocess, sys, tempfile, threading, time, urllib.error, urllib.parse, urllib.request, base64
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import mutagen
import config, rescate as res, revisor as rev
CAMBIOS, BD, MIA = config.DATOS + "/cambios-automaticos.log", config.DATOS + "/revisadas.db", config.DATOS + "/api.db"
MAX_AUTO, CADA, RAIZ, ND_BD, ND_URL = config.AUTO_MAX_DIA, config.AUTO_CADA, config.MUSICA, config.ND_BD, config.ND_URL
AURRAL_BD, PUERTO, REDES = config.AURRAL_BD, config.PUERTO, config.REDES
@contextlib.contextmanager
def bd(f, ro=False):
    c = sqlite3.connect(f"file:{f}?mode=ro" if ro else f, uri=ro, timeout=30)
    try:
        with c: yield c
    finally: c.close()
def di(*a): print(time.strftime("%F %R"), *a, flush=True)
def ident(ruta): return hashlib.sha1(ruta.encode()).hexdigest()[:12]
def archivo(ruta):
    f = os.path.join(RAIZ, ruta)
    if not os.path.realpath(f).startswith(os.path.realpath(RAIZ) + "/"): raise ValueError("ruta fuera de la biblioteca")
    return f
def filas():
    with bd(BD, True) as c: return {ident(x[0]): dict(zip(("ruta", "tam", "titulo", "artista", "estado", "es", "cuando", "punt", "auto"), x)) for x in
                                    c.execute("select ruta,tam,titulo,artista,estado,es,cuando,punt,auto from r where estado in('sospechosa','ilegible') order by cuando desc")}
def estados():
    with bd(MIA) as c: return dict(c.execute("select ruta,estado from e"))
def poner(ruta, estado):
    with bd(MIA) as c:
        if estado: c.execute("insert or replace into e values(?,?)", (ruta, estado))
        else: c.execute("delete from e where ruta=?", (ruta,))
def listar():
    F, S, out, solo = filas(), estados(), [], rev.automatico()
    with bd(ND_BD, True) as n:
        for i, x in F.items():
            if S.get(x["ruta"]) == "buscando_auto" or (solo and x["auto"] and x["ruta"] not in S): continue   # se arreglan solas
            m = config.nd_cancion(n, x["ruta"])
            if not m and not os.path.exists(archivo(x["ruta"])): continue
            out.append({"id": i, "navidromeId": m and m[0], "titulo": x["titulo"], "artista": x["artista"], "album": m[1] if m else None,
                        "motivo": "danado" if x["estado"] == "ilegible" else "no_coincide", "suenaA": x["es"] or None, "estado": S.get(x["ruta"], "pendiente"), "revisada": x["cuando"]})
    return {"pendientes": sum(o["estado"] != "buscando" for o in out), "canciones": out}
# ---------- rebuscar ----------
cola = queue.Queue()
def duracion(ti, ar):
    """segundos que deberia durar: primero lo que diga Spotify (listas de Aurral), luego MusicBrainz"""
    try:
        with bd(AURRAL_BD, True) as a:
            for t, x, d in a.execute("select track_name,artist_name,duration_ms from playlist_tracks where duration_ms>0"):
                if res.plano(t) == res.plano(ti) and res.plano(x) == res.plano(ar): return d / 1000
    except sqlite3.Error: pass
    try:
        q = urllib.parse.quote(f'recording:"{res.titulo_base(ti)}" AND artist:"{re.split(r"[,;•&]", ar)[0].strip()}"')
        j = json.loads(urllib.request.urlopen(urllib.request.Request(f"https://musicbrainz.org/ws/2/recording?fmt=json&limit=15&query={q}", headers={"User-Agent": "revisor-musica/1.0"}), timeout=20).read())
        d = sorted(r["length"] / 1000 for r in j.get("recordings", []) if r.get("length") and int(r.get("score", 0)) >= 90 and res.versiones(r["title"]) == res.versiones(ti))
        if d: return d[len(d) // 2]
    except (OSError, ValueError, KeyError): pass
    return 0
def bajar(url, d):
    f = d + "/a.m4a"
    for _ in range(2):
        r = res.correr(*res.YT, "--no-playlist", "-f", "ba[ext=m4a]/ba", "-x", "--audio-format", "m4a", "--audio-quality", "0", "-o", d + "/a.%(ext)s", "--", url, t=300)
        if r.returncode == 0: break
    else: di("   no se pudo bajar:", r.stderr.strip()[-160:]); return None
    return f if os.path.exists(f) else None
def etiquetar(viejo, nuevo, x, url):
    """la nueva hereda las etiquetas de la vieja: asi Navidrome la reconoce como la misma cancion"""
    try: v = dict(mutagen.File(viejo, easy=True) or {})
    except Exception: v = {}
    n = mutagen.File(nuevo, easy=True); n.delete(); n = mutagen.File(nuevo, easy=True)
    if res.plano((v.get("title") or [""])[0]) != res.plano(x["titulo"]): v = {"title": [x["titulo"]], "artist": [x["artista"]]}   # etiquetas de otra cancion: fuera
    for k, val in v.items():
        try: n[k] = val
        except Exception: pass
    n.save(); m = mutagen.File(nuevo); m["\xa9cmt"] = ["rescate: " + url]; m.save()
def id_nd(ruta):
    with bd(ND_BD, True) as n: r = config.nd_cancion(n, ruta)
    return r and r[0]
def rebuscar(x, auto=False):
    ruta, viejo = x["ruta"], archivo(x["ruta"])
    if not config.CLAVE: di("falta ACOUSTID_CLAVE en el .env"); return False
    if auto and os.path.getsize(viejo) != x["tam"]: di("ha cambiado desde que se reviso:", ruta); return False
    clave = res.plano(x["artista"] + " | " + x["titulo"])
    with bd(MIA) as c: malas = {u for (u,) in c.execute("select url from malas where clave=?", (clave,))}
    try: malas |= set(re.findall(r"rescate: (\S+)", str(mutagen.File(viejo).tags)))
    except Exception: pass
    seg = duracion(x["titulo"], x["artista"]); c0 = {"artista": x["artista"], "titulo": x["titulo"], "album": "", "seg": seg}; cand = []
    for i, y in enumerate(res.buscar(c0, True)):
        if y["url"] in malas or y["url"] in [z[3]["url"] for z in cand]: continue
        s = c0 if seg else {**c0, "seg": y["seg"]}   # sin duracion conocida, decide AcoustID
        g = res.nota(s, y)
        if g: cand.append((-g, abs(y["seg"] - seg) if seg else 0, i, y))
    cand.sort(key=lambda z: z[:3]); di("rebuscar", x["artista"], "-", x["titulo"], f"({seg:.0f} s):", len(cand), "candidatas"); clave_ac = config.CLAVE
    for g, _, _, y in cand[:6]:
        d = tempfile.mkdtemp(prefix="revisar-")
        try:
            f = bajar(y["url"], d)
            if not f: continue
            h = rev.huella(f)
            if not h or (seg and abs(h[0] - seg) > max(15, seg * .12)): v = "mala"
            else:
                r = rev.consultar(clave_ac, *h)
                v = "ok" if rev.confirmada(x["titulo"], x["artista"], r, res.versiones) else "sospechosa" if rev.juzgar(x["titulo"], x["artista"], r)[0] == "sospechosa" else "sin confirmar"
            di("  ", y["titulo"], "|", y["canal"], "->", v)
            if v != "ok":   # solo vale si AcoustID confirma titulo, artista y version
                if v in ("mala", "sospechosa"):
                    with bd(MIA) as c: c.execute("insert or ignore into malas values(?,?)", (clave, y["url"]))
                continue
            if auto and not rev.automatico(): di("   parado a mitad, no cambio nada"); return None
            etiquetar(viejo, f, x, y["url"]); antes = id_nd(ruta)
            nueva = os.path.splitext(ruta)[0] + ".m4a"; destino = archivo(nueva)
            if nueva != ruta and os.path.exists(destino): di("   ya hay otro archivo con ese nombre"); return False
            shutil.copyfile(f, destino + ".parte")
            with open(destino + ".parte", "rb") as s: os.fsync(s.fileno())
            os.replace(destino + ".parte", destino)
            if nueva != ruta: os.remove(viejo)
            with bd(MIA) as c: c.executemany("insert or ignore into malas values(?,?)", [(clave, u) for u in malas])
            with bd(BD) as c: c.execute("delete from r where ruta=?", (ruta,))
            if auto:
                with bd(MIA) as c: c.execute("insert into autos values(?,?,?,?,?)", (int(time.time()), nueva, f"{x['artista']} - {x['titulo']}", x["es"], y["url"]))
                with open(CAMBIOS, "a", encoding="utf-8") as s: s.write(f"{time.strftime('%F %R')} | {x['artista']} - {x['titulo']} | sonaba a: {x['es'] or 'archivo dañado'} | {y['url']}\n")
            di("   sustituida:", nueva); threading.Thread(target=enlazar, args=(antes, nueva), daemon=True).start(); return True
        except (OSError, RuntimeError, ValueError, subprocess.SubprocessError, mutagen.MutagenError) as e: di("   fallo:", e)
        finally: shutil.rmtree(d, ignore_errors=True)
    return False
def enlazar(antes, nueva):
    """si Navidrome le da otro id a la nueva, pasa a ella las listas, el corazon y las escuchas"""
    if not antes: return
    for _ in range(60):
        time.sleep(5); ahora = id_nd(nueva)
        if ahora: break
    else: return di("   Navidrome aun no ve", nueva)
    if ahora == antes: return di("   Navidrome conserva el mismo id")
    if not config.ND_ESCRIBIR: return di("   Navidrome le ha dado otro id; no paso listas ni corazon (NAVIDROME_ACCESO=ro)")
    with bd(ND_BD) as n:
        n.execute("update playlist_tracks set media_file_id=? where media_file_id=?", (ahora, antes))
        n.execute("update or ignore annotation set item_id=? where item_id=? and item_type='media_file'", (ahora, antes))
    di("   listas y corazon pasados al nuevo id")
def obrero():
    while True:
        x, auto = cola.get(); ok = False
        try: ok = rebuscar(x, auto)
        except Exception as e: di("error al rebuscar:", type(e).__name__, e)
        try: poner(x["ruta"], None if ok or ok is None else "no_encontrada")
        except sqlite3.Error as e: di("error:", e)
def solo():
    """modo automatico: de una en una, AUTO_MAX_DIA cambios al dia como mucho"""
    while True:
        time.sleep(CADA)
        try:
            if not rev.automatico() or not cola.empty() or not config.musica_lista(): continue
            with candado:
                S = estados()
                with bd(MIA) as c: hoy, = c.execute("select count(*) from autos where cuando>=?", (rev.medianoche(),)).fetchone()
                if hoy >= MAX_AUTO or any(e.startswith("buscando") for e in S.values()): continue
                x = next((x for x in filas().values() if x["auto"] and x["ruta"] not in S and os.path.exists(archivo(x["ruta"]))), None)
                if x: poner(x["ruta"], "buscando_auto"); cola.put((x, True))
        except (sqlite3.Error, OSError, ValueError) as e: di("error en el automatico:", e)
# ---------- web ----------
vistos, candado = {}, threading.Lock()
def sesion(cab):
    """200 si es administrador, 401 o 403 si no. Lo decide Navidrome"""
    t = (cab or "").removeprefix("Bearer ").strip()
    if not re.fullmatch(r"[\w-]+\.[\w-]+\.[\w-]+", t): return 401
    k = hashlib.sha256(t.encode()).digest()
    if vistos.get(k, (0, 0))[1] > time.time(): return vistos[k][0]
    try:
        urllib.request.urlopen(urllib.request.Request(ND_URL + "/api/song?_start=0&_end=1", headers={"X-ND-Authorization": "Bearer " + t}), timeout=10).read()
        p = t.split(".")[1]; quien = json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4))).get("sub", "")
        with bd(ND_BD, True) as n: a = n.execute("select is_admin from user where user_name=?", (quien,)).fetchone()
        r = 200 if a and a[0] else 403
    except urllib.error.HTTPError as e: r = 401 if e.code in (401, 403) else 503
    except (OSError, sqlite3.Error): r = 503
    except ValueError: r = 401
    if r in (200, 403):
        if len(vistos) > 200: vistos.clear()
        vistos[k] = (r, time.time() + 60)
    return r
TEXTO = {401: "Vuelve a iniciar sesión", 403: "Solo para administradores", 404: "Esa canción ya no está en la lista", 409: "Ya se está buscando", 503: "Servidor o disco no disponible"}
def interruptor():
    with bd(MIA) as c: hoy, = c.execute("select count(*) from autos where cuando>=?", (rev.medianoche(),)).fetchone()
    return {"activo": rev.automatico(), "cambiosHoy": hoy, "maximoDiario": MAX_AUTO}
class Web(BaseHTTPRequestHandler):
    timeout = 30
    def log_message(self, *a): pass
    def sale(self, n, d=None):
        b = json.dumps(d if d is not None else {"error": TEXTO[n]}, ensure_ascii=False).encode()
        self.send_response(n); self.send_header("Content-Type", "application/json; charset=utf-8"); self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def atender(self, metodo):
        try:
            ip = ipaddress.ip_address(self.client_address[0])
            if not any(ip in r for r in REDES): return self.sale(403)
            s = sesion(self.headers.get("X-ND-Authorization"))
            if s != 200: return self.sale(s)
            if not config.musica_lista(): return self.sale(503)
            r = self.path.split("?")[0].rstrip("/")
            if metodo == "GET" and r == "/api/canciones": return self.sale(200, listar())
            if r == "/api/automatico" and metodo == "GET": return self.sale(200, interruptor())
            if r in ("/api/automatico/encender", "/api/automatico/apagar") and metodo == "POST":
                with candado:
                    if r.endswith("encender"):
                        open(rev.ACTIVO, "a").close()
                        if os.path.exists(rev.PARADO): os.remove(rev.PARADO)
                    elif os.path.exists(rev.ACTIVO): os.remove(rev.ACTIVO)
                di("modo automatico:", "encendido" if rev.automatico() else "apagado"); return self.sale(200, interruptor())
            m = re.fullmatch(r"/api/canciones/([0-9a-f]{12})/(guardar|rebuscar)", r)
            if metodo != "POST" or not m: return self.sale(404)
            with candado:
                x = filas().get(m[1])
                if not x: return self.sale(404)
                if estados().get(x["ruta"], "").startswith("buscando"): return self.sale(409)
                if m[2] == "guardar":
                    with bd(BD) as c:
                        c.execute("update r set estado='ok', auto=0 where ruta=?", (x["ruta"],)); c.execute("insert or ignore into guardadas values(?)", (rev.clave_guardada(x["titulo"], x["artista"], x["es"]),))
                    poner(x["ruta"], None); di("guardada:", x["artista"], "-", x["titulo"]); return self.sale(200, {"ok": True})
                if not os.path.exists(archivo(x["ruta"])): return self.sale(404)
                poner(x["ruta"], "buscando"); cola.put((x, False)); return self.sale(202, {"estado": "buscando"})
        except (sqlite3.Error, OSError, ValueError) as e: di("error:", e); return self.sale(503)
    def do_GET(self): self.atender("GET")
    def do_POST(self): self.atender("POST")
if __name__ == "__main__":
    with bd(BD) as c: rev.esquema(c)
    with bd(MIA) as c:
        c.execute("create table if not exists autos(cuando int, ruta text, cancion text, sonaba text, url text)")
        c.execute("create table if not exists e(ruta text primary key, estado text)"); c.execute("create table if not exists malas(clave text, url text, primary key(clave,url))")
        # si se fue la luz a mitad, se reanuda
        medias = [r for (r,) in c.execute("select ruta from e where estado='buscando'")]; c.execute("delete from e where estado='buscando_auto'")
    for x in filas().values():
        if x["ruta"] in medias: cola.put((x, False))
    threading.Thread(target=obrero, daemon=True).start(); threading.Thread(target=solo, daemon=True).start(); di("escuchando en", PUERTO)
    ThreadingHTTPServer(("0.0.0.0", PUERTO), Web).serve_forever()
