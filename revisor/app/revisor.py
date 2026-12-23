#!/usr/bin/env python3
"""Comprueba que cada cancion suena a lo que dice su titulo, comparando su huella de audio con AcoustID (tipo Shazam).
Cada archivo se mira UNA vez. Primero lo recien descargado; luego lo antiguo, poco a poco. No borra ni cambia nada.
Clave gratuita (https://acoustid.org/new-application) en el .env. Resultado en sospechosas.txt.
  python3 revisor.py         una tanda
  python3 revisor.py bucle   una tanda cada CADA_MINUTOS
A AcoustID solo se envian la huella y la duracion, no nombres ni archivos."""
import contextlib, difflib, json, os, re, sqlite3, subprocess, sys, time, unicodedata, urllib.error, urllib.parse, urllib.request
import config
D, ND, RAIZ = config.DATOS, config.ND_BD, config.MUSICA
# modo automatico: activo si existe AUTO_ACTIVADO y no existe AUTO_PARADO
ACTIVO, PARADO, SEGURA, RELEER = D + "/AUTO_ACTIVADO", D + "/AUTO_PARADO", config.AUTO_SEGURIDAD, 6 * 3600
def automatico(): return os.path.exists(ACTIVO) and not os.path.exists(PARADO)
def medianoche(): return int(time.mktime(time.localtime()[:3] + (0, 0, 0, 0, 0, -1)))
def esquema(b):
    b.execute("create table if not exists r(ruta text primary key, tam int, titulo text, artista text, estado text, es text, cuando int, punt real, auto int default 0)")
    hay = {x[1] for x in b.execute("pragma table_info(r)")}
    for c, t in (("punt", "real"), ("auto", "int default 0")):
        if c not in hay: b.execute(f"alter table r add column {c} {t}")
    b.execute("create table if not exists guardadas(clave text primary key)")                     # las que el usuario dio por buenas
    b.commit()
def clave_guardada(ti, ar, es): return "|".join(map(plano, (ar, ti, es)))
TANDA, PAUSA = config.TANDA, config.PAUSA   # canciones por tanda y segundos entre ellas. Para no castigar el disco
def plano(s):
    s = unicodedata.normalize("NFKD", (s or "").lower()); s = "".join(c for c in s if not unicodedata.combining(c))
    return re.sub(r"\s+", " ", re.sub(r"[^\w]+|_", " ", s)).strip()
def base(t): return plano(re.split(r"\s-\s|\b(?:feat|ft)\b\.?", re.sub(r"[\(\[].*?[\)\]]", " ", t or ""), flags=re.I)[0]) or plano(t)
def parecido(a, b):
    a, b = a.replace(" ", ""), b.replace(" ", "")
    if not a or not b: return False
    return (min(len(a), len(b)) >= 4 and (a in b or b in a)) or difflib.SequenceMatcher(None, a, b).ratio() >= 0.75
def juzgar(titulo, artista, r):
    """ok / sospechosa / desconocida, con lo que cree AcoustID que es"""
    buenos = [(x["score"], g) for x in r.get("results", []) if x["score"] >= 0.6 for g in x.get("recordings", []) if g.get("title")]
    for _, g in buenos:
        if (titulo or "").strip().lower() == g["title"].strip().lower() or parecido(base(titulo), base(g["title"])) or parecido(plano(titulo), plano(g["title"])): return "ok", ""
    fuertes = [(s, g) for s, g in buenos if s >= 0.9]
    if not fuertes: return "desconocida", ""
    s, g = max(fuertes, key=lambda z: (z[0], z[1].get("sources", 0))); quien = ", ".join(x["name"] for x in g.get("artists", []))
    mismo = any(parecido(plano(p), plano(x["name"])) for p in re.split(r",|&|;|•| feat", artista or "") for x in g.get("artists", []))
    return "sospechosa", f"{quien} - {g['title']}" + ("  (mismo artista)" if mismo else "")
COMPOSITORES = """bach beethoven mozart chopin debussy brahms schubert schumann vivaldi handel haendel tchaikovsky chaikovski tchaikovski shostakovich rachmaninoff rachmaninov
 liszt wagner verdi puccini rossini satie ravel faure respighi delibes mendelssohn haydn grieg dvorak mahler bizet stravinsky prokofiev mussorgsky paganini albinoni pachelbel
 falla albeniz granados rodrigo tarrega sibelius elgar holst telemann scarlatti saint-saens offenbach strauss smetana bruckner bartok purcell monteverdi donizetti bellini
 massenet mascagni khachaturian orff boccherini corelli gluck borodin rimsky-korsakov scriabin barber gershwin copland glass part gorecki einaudi""".split()
CLASICA = r"\b(op|bwv|kv|k|hwv|woo|rv|hob|d)\.? ?\d+|\b(sonata|concerto|concierto para|symphony|sinfonia|nocturne|nocturno|prelude|preludio|etude|suite|requiem|minuet|minueto|fugue|fuga|adagio|allegro|andante|aria|waltz|vals|quartet|cuarteto)\b|\b(major|minor)\b|\b(mayor|menor)$"
def es_clasica(titulo, artista, genero="", album=""):
    if re.search(r"classic(al|o)\b(?! rock)|clasica|opera|baroque|barroc|orchestra", plano(genero)): return True
    return bool(set(plano(artista).split()) & {plano(c) for c in COMPOSITORES} or re.search(CLASICA, plano(titulo)) or re.search(r"\b(op|bwv|hwv|rv)\.? ?\d", plano(album)))
def limpio(s): return plano(re.split(r"\b(?:feat|ft|featuring)\b\.?", re.sub(r"[\(\[].*?[\)\]]", " ", s or ""), flags=re.I)[0]) or plano(s)
def se_parecen(a, b):
    """mas generoso que parecido(): ante la duda, si, y decide el usuario"""
    for x in {limpio(a), base(a)}:
        for y in {limpio(b), base(b)}:
            if x and x == y or parecido(x, y): return True
            p, q = set(x.split()), set(y.split())
            if p and q and len(p & q) / min(len(p), len(q)) >= 0.5 and any(len(w) >= 3 for w in p & q): return True
    return False
def artistas(s): return [p for p in re.split(r"\s*(?:,|&|;|•|/|\+|\bfeat\b\.?|\bft\b\.?|\bwith\b|\bcon\b| x | y | and | vs\.? )\s*", s or "", flags=re.I) if plano(p)] + [s or ""]
def nombres(g): return [x.get("name", "") for x in g.get("artists", [])]
def otro_alfabeto(s): return any(c.isalpha() and "LATIN" not in unicodedata.name(c, "") for c in s or "")
def puntuacion(r): return max((x["score"] for x in r.get("results", []) if any(g.get("title") for g in x.get("recordings", []))), default=None)
def por_que_preguntar(titulo, artista, r, genero="", album=""):
    """"" si es seguro que es otra cancion; si no, el motivo para preguntar al usuario"""
    p = puntuacion(r); G = [g for x in r.get("results", []) for g in x.get("recordings", []) if g.get("title")]
    if p is None or p < SEGURA: return "puntuacion baja"
    if es_clasica(titulo, artista, genero, album): return "clasica"
    if not plano(titulo) or not plano(artista) or plano(artista) in ("varios artistas", "various artists", "varios", "unknown artist", "desconocido"): return "faltan datos"
    if otro_alfabeto(titulo + artista): return "otro alfabeto"
    for g in G:
        N = nombres(g)
        if se_parecen(titulo, g["title"]): return "coincide el titulo"
        if any(se_parecen(a, n) for a in artistas(artista) for n in N + [", ".join(N)] if n): return "coincide el artista"
        if any(se_parecen(titulo, n) for n in N) or any(se_parecen(a, g["title"]) for a in artistas(artista)): return "titulo y artista cruzados"
        if not N or any(plano(n) in ("unknown", "various artists", "") for n in N): return "AcoustID no sabe el artista"
        if es_clasica(g["title"], ", ".join(N)): return "clasica"
        if otro_alfabeto(g["title"] + "".join(N)): return "otro alfabeto"
    return ""
def confirmada(titulo, artista, r, versiones=lambda s: set()):
    """la descargada es la correcta: AcoustID reconoce titulo, artista y version"""
    return any(x["score"] >= 0.9 and g.get("title") and (parecido(base(titulo), base(g["title"])) or parecido(plano(titulo), plano(g["title"]))) and versiones(titulo) == versiones(g["title"])
               and any(parecido(plano(a), plano(n)) or plano(a) == plano(n) for a in artistas(artista) for n in nombres(g)) for x in r.get("results", []) for g in x.get("recordings", []))
def cortada(ti, ar, dura):
    """un archivo de pocos segundos cuya cancion dura mucho mas: descarga a medias. Las intros de verdad no cuentan"""
    if re.search(r"\b(intro|introduction|outro|interlud\w*|skit|preludio|prelude|welcome)\b", plano(ti)) or not plano(ti): return False
    D = []
    try:
        with contextlib.closing(sqlite3.connect(f"file:{config.AURRAL_BD}?mode=ro", uri=True, timeout=30)) as a:   # opcional: sin Aurral, solo MusicBrainz
            D = [d / 1000 for t, x, d in a.execute("select track_name,artist_name,duration_ms from playlist_tracks where duration_ms>0") if plano(t) == plano(ti) and plano(x) == plano(ar)]
    except sqlite3.Error: pass
    if not D:
        q = urllib.parse.quote(f'recording:"{limpio(ti)}" AND artist:"{artistas(ar)[0]}"')
        try:
            j = json.loads(urllib.request.urlopen(urllib.request.Request(f"https://musicbrainz.org/ws/2/recording?fmt=json&limit=25&query={q}", headers={"User-Agent": "revisor-musica/1.0"}), timeout=20).read())
            D = [g["length"] / 1000 for g in j.get("recordings", []) if g.get("length") and limpio(g["title"]) == limpio(ti)]
        except (OSError, ValueError): return False
    return bool(D) and min(D) > max(30, 3 * dura)
def consultar(clave, dur, huella):
    d = urllib.parse.urlencode({"client": clave, "format": "json", "meta": "recordings sources", "duration": int(dur), "fingerprint": huella}).encode()
    for i in range(4):
        try: r = json.loads(urllib.request.urlopen("https://api.acoustid.org/v2/lookup", d, timeout=20).read()); break
        except urllib.error.HTTPError as e:
            try: r = json.loads(e.read() or b"{}")
            except ValueError: r = {}
            if e.code < 500 and e.code != 429: break
        except OSError:
            if i == 3: raise
        time.sleep(5 * (i + 1))
    if r.get("status") != "ok": raise RuntimeError(r.get("error", {}).get("message", "respuesta rara de AcoustID"))
    return r
def huella(f):
    p = subprocess.run(["fpcalc", "-json", "-length", "120", f], capture_output=True, text=True, timeout=120)
    j = json.loads(p.stdout or "{}"); return (j["duration"], j["fingerprint"]) if j.get("fingerprint") else None
def main():
    clave = config.CLAVE
    if not clave: sys.exit("falta ACOUSTID_CLAVE en el .env")
    if not config.musica_lista(): sys.exit("la carpeta de musica esta vacia o no esta montada")
    if not os.path.exists(ND): sys.exit("no encuentro navidrome.db: revisa NAVIDROME_DATOS")
    b = sqlite3.connect(D + "/revisadas.db", timeout=30); esquema(b)
    vistas = {(os.path.basename(x), t) for x, t in b.execute("select ruta,tam from r where estado<>'por_confirmar' or cuando>?", (time.time() - RELEER,))}
    fallo_antes = {x for (x,) in b.execute("select ruta from r where estado='por_confirmar'")}; guardadas = {x for (x,) in b.execute("select clave from guardadas")}
    n = sqlite3.connect(f"file:{ND}?mode=ro", uri=True, timeout=30)
    filas = n.execute("select l.path,m.path,m.size,m.title,m.artist,m.genre,m.album,m.duration from media_file m join library l on l.id=m.library_id where m.missing=0 order by m.created_at desc").fetchall()
    n.close()
    con_ruta = [(config.nd_a_ruta(x[0], x[1]), *x[2:]) for x in filas]
    if filas and not any(x[0] for x in con_ruta): sys.exit(f"NAVIDROME_MUSICA no coincide: Navidrome tiene la musica en {filas[0][0]}")
    todas = [x for x in con_ruta if x[0] and (os.path.basename(x[0]), x[1]) not in vistas]   # de la mas reciente a la mas antigua
    lote, cuenta = [], {}
    for x in todas:
        if len(lote) >= TANDA: break
        if os.path.exists(f"{RAIZ}/{x[0]}"): lote.append(x)
    if todas and not lote: print("Navidrome tiene canciones que no estan en la carpeta de musica: revisa MUSICA_DIR y NAVIDROME_MUSICA. Ejemplo:", todas[0][0])
    for ruta, tam, ti, ar, gen, alb, dura in lote:
        f = f"{RAIZ}/{ruta}"
        try: h = huella(f)
        except (subprocess.TimeoutExpired, ValueError): h = None
        punt, auto = None, 0
        if h:
            try: r = consultar(clave, *h)
            except (RuntimeError, OSError) as x: print("AcoustID:", x); break
            e, es = juzgar(ti, ar, r); punt = puntuacion(r)
            if e == "sospechosa":
                if clave_guardada(ti, ar, es) in guardadas: e = "ok"
                else: auto = int(not por_que_preguntar(ti, ar, r, gen, alb))
        else:
            es = ""
            try:
                with open(f, "rb") as s:
                    while s.read(1 << 20): pass
            except OSError as x: print("el disco falla al leer, lo dejo:", x); break   # culpa del disco, no de la cancion
            if (dura or 99) < 10 and not cortada(ti, ar, dura): e = "desconocida"                                    # demasiado corta para AcoustID
            elif ruta not in fallo_antes: e = "por_confirmar"                          # se vuelve a leer pasadas 6 horas
            else: e, auto = "ilegible", 1
        b.execute("insert or replace into r(ruta,tam,titulo,artista,estado,es,cuando,punt,auto) values(?,?,?,?,?,?,?,?,?)", (ruta, tam, ti, ar, e, es, int(time.time()), punt, auto))
        b.commit(); cuenta[e] = cuenta.get(e, 0) + 1
        time.sleep(PAUSA)
    with open(D + "/sospechosas.txt", "w", encoding="utf-8") as s:
        s.write("Canciones que no suenan a lo que dice su titulo (mirar antes de borrar, AcoustID tambien se equivoca)\n\n")
        for ruta, ti, ar, e, es in b.execute("select ruta,titulo,artista,estado,es from r where estado in('sospechosa','ilegible') order by es like '%(mismo artista)', ruta"):
            s.write(f"{ar} - {ti}\n    " + (f"suena a: {es}" if e == "sospechosa" else "archivo ilegible o roto") + f"\n    {ruta}\n\n")
    print(time.strftime("%F %R"), cuenta, "| por mirar:", len(todas) - sum(cuenta.values()))
    b.close()
def bucle():
    while True:
        try: main()
        except SystemExit as e: print(time.strftime("%F %R"), "no se ha revisado nada:", e)
        except Exception as e: print(time.strftime("%F %R"), "error:", type(e).__name__, e)
        time.sleep(config.CADA_MINUTOS * 60)
if __name__ == "__main__": bucle() if sys.argv[1:] == ["bucle"] else main()
