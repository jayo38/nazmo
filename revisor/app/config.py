"""Opciones del revisor. Todas salen del archivo .env (ver .env.example); aqui solo estan los valores por defecto."""
import ipaddress, os
def texto(n, d=""): return (os.environ.get(n) or "").strip() or d
def numero(n, d, tipo=int):
    try: return tipo(texto(n, str(d)))
    except ValueError: raise SystemExit(f"{n} debe ser un numero, y pone: {texto(n)}")
# carpetas dentro del contenedor; las de tu servidor se eligen en docker-compose.yml con el .env
DATOS, MUSICA = texto("DATOS", "/datos"), texto("MUSICA", "/musica").rstrip("/")
ND_BD, AURRAL_BD = texto("NAVIDROME_BD", "/navidrome/navidrome.db"), texto("AURRAL_BD", "/aurral/aurral.db")
ND_URL = texto("NAVIDROME_URL", "http://host.docker.internal:4533").rstrip("/")
ND_MUSICA = texto("NAVIDROME_MUSICA", "/music").rstrip("/")
ND_ESCRIBIR = texto("NAVIDROME_ACCESO", "rw") == "rw"
CLAVE = texto("ACOUSTID_CLAVE")
PUERTO = numero("PUERTO_INTERNO", 9190)
REDES = [ipaddress.ip_network(r.strip()) for r in texto("REDES_PERMITIDAS", "127.0.0.0/8,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,100.64.0.0/10").split(",") if r.strip()]
TANDA, PAUSA, CADA_MINUTOS = numero("CANCIONES_POR_TANDA", 20), numero("PAUSA_SEGUNDOS", 4, float), max(1, numero("CADA_MINUTOS", 15))
AUTO_MAX_DIA, AUTO_CADA, AUTO_SEGURIDAD = numero("AUTO_MAX_DIA", 10), max(1, numero("AUTO_CADA_SEGUNDOS", 120)), numero("AUTO_SEGURIDAD", 0.95, float)
def musica_lista():
    """hay algo en la carpeta de musica: si el disco no esta montado, no se toca nada"""
    try:
        with os.scandir(MUSICA) as s: return any(True for _ in s)
    except OSError: return False
def nd_a_ruta(biblioteca, path):
    """ruta de Navidrome -> ruta dentro de MUSICA, o None si esa biblioteca no esta en NAVIDROME_MUSICA"""
    f = path if path.startswith("/") else biblioteca.rstrip("/") + "/" + path
    return f[len(ND_MUSICA) + 1:] if f.startswith(ND_MUSICA + "/") else None
def nd_cancion(n, ruta):
    """(id, album) de Navidrome para una ruta dentro de MUSICA"""
    f = ND_MUSICA + "/" + ruta
    for b, p in n.execute("select id,path from library").fetchall():
        p = p.rstrip("/") + "/"
        if f.startswith(p):
            r = n.execute("select id,album from media_file where library_id=? and path in(?,?) and missing=0", (b, f[len(p):], f)).fetchone()
            if r: return r
    return None
