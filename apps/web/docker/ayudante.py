#!/usr/bin/env python3
"""Ayudante de Nazmo Web: la reinicia y la actualiza desde dentro, sin Docker ni permisos sobre el servidor.
Solo escucha dentro del contenedor (nginx lo enseña en /ayudante/api/) y solo obedece al administrador de Navidrome.
Actualizar = bajar de ghcr.io la imagen oficial, comprobar su huella y cambiar los archivos de la web."""
import hashlib, io, json, os, platform, re, shutil, subprocess, sys, tarfile, tempfile, threading, time, urllib.error, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

RAIZ = os.environ.get("NAZMO_RAIZ", "/")
IMAGEN = "jayo38/nazmo-web"
HTML = "usr/share/nginx/html/"
# Lo único que una actualización puede cambiar.
SUELTOS = {"etc/nginx/templates/settings.js.template", "etc/nginx/templates/default.conf.template", "opt/nazmo/ayudante.py"}
PLANTILLAS = sorted(x for x in SUELTOS if x.startswith("etc/"))
VERSION = HTML + "version.txt"
TOPE = 300 * 1024 * 1024
estado = {"trabajando": False, "error": None}
candado = threading.Lock()
visto = [0.0, None]

def ruta(x): return os.path.join(RAIZ, x)
def di(*a): print("[ayudante]", *a, flush=True)
def version():
    try:
        with open(ruta(VERSION)) as f: return f.read().strip() or "?"
    except OSError: return "?"
def numero(v): return tuple(int(x) for x in re.findall(r"\d+", v or ""))

# ---------- quién manda ----------
def permiso(cab):
    """200 si es administrador. Lo decide Navidrome: solo a ellos les enseña las cuentas"""
    t = (cab or "").removeprefix("Bearer ").strip()
    if not re.fullmatch(r"[\w-]+\.[\w-]+\.[\w-]+", t): return 401
    p = urllib.request.Request(os.environ.get("SERVER_URL", "").rstrip("/") + "/api/user?_start=0&_end=1", headers={"X-ND-Authorization": "Bearer " + t})
    try:
        with urllib.request.urlopen(p, timeout=10) as r: return 200 if isinstance(json.load(r), list) else 403
    except urllib.error.HTTPError as e: return {401: 401, 403: 403}.get(e.code, 503)
    except (OSError, ValueError): return 503

# ---------- la imagen publicada ----------
class SinSeguir(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a): return None
def pide(url, cab, tope=8 * 1024 * 1024):
    """La clave de ghcr no se reenvía al almacén al que redirige"""
    try: r = urllib.request.build_opener(SinSeguir).open(urllib.request.Request(url, headers=cab), timeout=30)
    except urllib.error.HTTPError as e:
        if e.code not in (301, 302, 303, 307, 308) or not e.headers.get("Location", "").startswith("https://"): raise
        r = urllib.request.urlopen(e.headers["Location"], timeout=30)
    with r: b = r.read(tope + 1)
    if len(b) > tope: raise ValueError("demasiado grande")
    return b
class Registro:
    def __init__(self):
        t = json.loads(pide(f"https://ghcr.io/token?scope=repository:{IMAGEN}:pull&service=ghcr.io", {}))["token"]
        self.cab = {"Authorization": "Bearer " + t, "Accept": "application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json"}
    def trozo(self, tipo, huella, tope=8 * 1024 * 1024):
        b = pide(f"https://ghcr.io/v2/{IMAGEN}/{tipo}/{huella}", self.cab, tope)
        if huella.startswith("sha256:") and hashlib.sha256(b).hexdigest() != huella[7:]: raise ValueError("huella distinta")
        return b
    def ultima(self):
        m = json.loads(self.trozo("manifests", "latest"))
        if "manifests" in m:
            yo = {"x86_64": "amd64", "amd64": "amd64", "aarch64": "arm64", "arm64": "arm64"}.get(platform.machine().lower(), "amd64")
            m = json.loads(self.trozo("manifests", next(x["digest"] for x in m["manifests"] if x.get("platform", {}).get("architecture") == yo)))
        c = json.loads(self.trozo("blobs", m["config"]["digest"]))
        return c["config"]["Labels"]["org.opencontainers.image.version"], m, c
def ultima():
    if time.time() - visto[0] > 60:
        try: visto[1] = Registro().ultima()[0]
        except Exception as e: di("no puedo mirar la ultima version:", type(e).__name__); visto[1] = None
        visto[0] = time.time()
    return visto[1]

def bajar(destino):
    reg = Registro(); v, m, c = reg.ultima()
    if numero(v) <= numero(version()): return None
    hechas = [h.get("created_by", "") for h in c["history"] if not h.get("empty_layer")]
    if len(hechas) != len(m["layers"]): raise ValueError("imagen rara")
    total = 0
    for capa, orden in zip(m["layers"], hechas):
        if not orden.startswith("COPY"): continue
        with tarfile.open(fileobj=io.BytesIO(reg.trozo("blobs", capa["digest"], TOPE)), mode="r:*") as t:
            for f in t:
                n = f.name.removeprefix("./")
                if not f.isfile() or ".." in n.split("/") or "\\" in n or not (n.startswith(HTML) or n in SUELTOS): continue
                total += f.size
                if total > TOPE: raise ValueError("demasiado grande")
                x = os.path.join(destino, n); os.makedirs(os.path.dirname(x), exist_ok=True)
                with t.extractfile(f) as a, open(x, "wb") as b: shutil.copyfileobj(a, b)
    for n in ("index.html", "nazmo.mjs", "nazmo.wasm"):
        if not os.path.getsize(os.path.join(destino, HTML + n)): raise ValueError("falta " + n)
    with open(os.path.join(destino, VERSION), "w") as f: f.write(v + "\n")
    return v

# ---------- ponerla ----------
def recargar():
    """Vuelve a escribir la configuración, la prueba y recarga la web"""
    subprocess.run([ruta("docker-entrypoint.d/20-envsubst-on-templates.sh")], check=True, stdout=subprocess.DEVNULL, timeout=30)
    if subprocess.run(["nginx", "-t"], stderr=subprocess.DEVNULL, timeout=30).returncode: return False
    subprocess.run(["nginx", "-s", "reload"], check=True, stderr=subprocess.DEVNULL, timeout=30)
    return True
def poner(origen):
    antes = {n: open(ruta(n), "rb").read() for n in PLANTILLAS}
    def cambia(n):
        d = ruta(n); os.makedirs(os.path.dirname(d), exist_ok=True)
        shutil.copyfile(os.path.join(origen, n), d + ".nuevo"); os.chmod(d + ".nuevo", 0o755 if n.endswith(".py") else 0o644); os.replace(d + ".nuevo", d)
    todo = sorted(os.path.relpath(os.path.join(c, f), origen).replace(os.sep, "/") for c, _, fs in os.walk(origen) for f in fs)
    for n in todo:
        if n in PLANTILLAS: cambia(n)
    if not recargar():
        for n, b in antes.items():
            with open(ruta(n), "wb") as f: f.write(b)
        recargar(); raise ValueError("la configuracion nueva no vale")
    # La página y el número, al final: si algo se corta a medias, se puede repetir.
    ultimos = [HTML + "index.html", VERSION]
    for n in [x for x in todo if x not in PLANTILLAS and x not in ultimos] + ultimos: cambia(n)
def irse():
    time.sleep(1); os._exit(0)  # el bucle de 90-ayudante.sh lo vuelve a arrancar, ya con el archivo nuevo
def actualizar():
    try:
        with tempfile.TemporaryDirectory() as t:
            v = bajar(t)
            if v: poner(t); di("puesta la version", v)
        estado["error"] = None
    except Exception as e:
        di("no se ha podido actualizar:", type(e).__name__, e); estado["error"] = "No se ha podido actualizar. La web sigue como estaba"
        v = None
    finally:
        visto[0] = 0.0; estado["trabajando"] = False
    if v: irse()

TEXTO = {401: "Vuelve a iniciar sesión", 403: "Solo para administradores", 404: "No existe", 409: "Ya se está actualizando", 503: "Navidrome no contesta"}
class Web(BaseHTTPRequestHandler):
    timeout = 30
    def log_message(self, *a): pass
    def sale(self, n, d=None):
        b = json.dumps(d if d is not None else {"error": TEXTO[n]}, ensure_ascii=False).encode()
        self.send_response(n); self.send_header("Content-Type", "application/json; charset=utf-8"); self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def atender(self, metodo):
        p = permiso(self.headers.get("X-ND-Authorization"))
        if p != 200: return self.sale(p)
        r = self.path.split("?")[0]
        if (metodo, r) == ("GET", "/api/estado"):
            return self.sale(200, {"version": version(), "ultima": ultima(), "aurral": os.environ.get("AURRAL_URL") or None, **estado})
        if (metodo, r) == ("POST", "/api/actualizar"):
            with candado:
                if estado["trabajando"]: return self.sale(409)
                estado.update(trabajando=True, error=None)
            threading.Thread(target=actualizar, daemon=True).start(); return self.sale(200, {"ok": True})
        if (metodo, r) == ("POST", "/api/reiniciar"):
            if estado["trabajando"]: return self.sale(409)
            try: bien = recargar()
            except (OSError, subprocess.SubprocessError): bien = False
            if not bien: return self.sale(500, {"error": "No se ha podido reiniciar"})
            di("reiniciada"); self.sale(200, {"ok": True}); threading.Thread(target=irse, daemon=True).start(); return
        self.sale(404)
    def do_GET(self): self.atender("GET")
    def do_POST(self): self.atender("POST")

if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", int(os.environ.get("NAZMO_PUERTO", "9191"))), Web).serve_forever()
