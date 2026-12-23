"""Busca una cancion en YouTube, YouTube Music y SoundCloud y puntua cada resultado. Lo usa Rebuscar (api.py)."""
import difflib, re, subprocess, unicodedata
from urllib.parse import quote_plus
VERSION = r"\b(remix|rmx|live|envivo|en vivo|en directo|directo|cover|karaoke|instrumental|acustic[oa]|acoustic|slowed|sped up|speed up|nightcore|extended|reaction|reaccion|8d|mashup|tutorial|teaser|snippet|bass boosted|mambo)\b"
def plano(s):
    s = unicodedata.normalize("NFKD", (s or "").lower().replace("ø", "o").replace("ł", "l"))
    return re.sub(r"\s+", " ", re.sub(r"[^\w]+|_", " ", "".join(c for c in s if not unicodedata.combining(c)))).strip()
def titulo_base(t):
    t = re.sub(r"[\(\[]\s*(feat|ft|with|con|prod|remaster\w*|\d{4})\b.*?[\)\]]", " ", t, flags=re.I)
    t = re.sub(r"\s-\s.*?(remaster\w*|remasterizad\w*).*$", " ", t, flags=re.I)
    return plano(re.sub(r"\b(feat|ft)\.? .*$", " ", t, flags=re.I))
def versiones(s): return {{"rmx": "remix", "envivo": "en vivo", "directo": "en vivo", "en directo": "en vivo", "live": "en vivo", "acoustic": "acustic", "acustica": "acustic", "acustico": "acustic"}.get(v, v) for v in re.findall(VERSION, plano(s))}
YT = ["yt-dlp", "--no-js-runtimes", "--js-runtimes", "node", "--no-warnings"]   # sin node, YouTube responde 403
def correr(*a, t=90): return subprocess.run(["timeout", str(t), *a], capture_output=True, text=True)
CAMPOS = "%(title)s\t%(duration)s\t%(channel,uploader)s\t"
def buscar(c, todas=False):
    q = f"{c['artista']} {re.sub(r'[()]', ' ', c['titulo'])}"; out = []
    for src, url, extra in (("youtube", "ytsearch12:" + q, ["--flat-playlist", "--print", CAMPOS + "%(url)s"]),
                            ("soundcloud", "scsearch8:" + q, ["--flat-playlist", "--print", CAMPOS + "%(url)s"]),
                            ("youtube music", "https://music.youtube.com/search?q=" + quote_plus(q) + "#songs", ["--playlist-end", "3", "--print", CAMPOS + "%(webpage_url)s"])):
        for l in correr(*YT, "--ignore-errors", *extra, url).stdout.splitlines():
            p = l.split("\t")
            try: out.append({"src": src, "titulo": p[0], "seg": float(p[1]), "canal": p[2], "url": p[3]})
            except (ValueError, IndexError): pass
        if not todas and any(nota(c, x) == 2 for x in out): break
    return out
def nota(c, x):
    """2 = segura, 1 = dudosa, 0 = no"""
    base, tx, todo = titulo_base(c["titulo"]), plano(x["titulo"]), plano(x["titulo"] + " " + x["canal"])
    pal = base.split(); hay = sum(p in tx.split() for p in pal) / max(1, len(pal))
    if hay < 0.75 and base.replace(" ", "") not in tx.replace(" ", ""): return 0
    partes = [plano(p) for p in re.split(r",|&| y | x | feat\.? | ft\.? ", c["artista"]) if plano(p)]
    junto = todo.replace(" ", "")
    artista = any(p.replace(" ", "") in junto for p in partes) or any(difflib.SequenceMatcher(None, p.replace(" ", ""), plano(x["canal"]).replace(" topic", "").replace(" ", "")).ratio() > 0.85 for p in partes)
    dif = abs(x["seg"] - c["seg"]) if c["seg"] else 999
    v1, v2 = versiones(c["titulo"] + " " + (c["album"] or "")), versiones(x["titulo"])
    if artista and len(base) >= 3 and dif <= max(3, c["seg"] * 0.02) and not (v2 - v1) and not (versiones(c["titulo"]) - v2): return 2
    return 1 if dif <= max(15, c["seg"] * 0.12) and not (v2 - v1) else 0
