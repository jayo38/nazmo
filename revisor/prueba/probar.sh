#!/bin/sh
# Prueba de verdad: Navidrome de mentira (tonos generados) + instalar/docker-compose.yml, con y sin revisor.
# Uso: sh revisor/prueba/probar.sh IMAGEN_DEL_REVISOR [IMAGEN_DE_LA_WEB]
# Solo para un equipo de pruebas: usa los puertos 4533 y 9180 y los contenedores nazmo-*.
set -eu
IMG=$1
WEB=${2:-ghcr.io/jayo38/nazmo-web:latest}
RAIZ=$(cd "$(dirname "$0")/../.." && pwd)
UG=1234:1234 # a propósito distinto de root y del usuario de siempre
CLAVE=$(od -An -N12 -tx1 /dev/urandom | tr -d ' \n')

if docker ps -a --format '{{.Names}}' | grep -qE '^(nazmo-web|nazmo-revisor|nazmo-revisor-tandas|nazmo-revisor-permisos|navidrome-prueba)$'; then
    echo "Ya hay contenedores de Nazmo en este equipo: no lo toco."; exit 1
fi
T=$(mktemp -d); chmod 755 "$T"; mkdir "$T/music" "$T/data"

limpiar() {
    fin=$?
    if [ $fin -ne 0 ]; then
        for c in nazmo-web nazmo-revisor nazmo-revisor-tandas nazmo-revisor-permisos; do echo "--- $c"; docker logs "$c" 2>&1 | tail -20 || true; done
    fi
    docker compose -f "$T/compose.yml" down >/dev/null 2>&1 || true
    docker rm -f navidrome-prueba >/dev/null 2>&1 || true
    docker run --rm -u 0 -v "$T:/t" "$IMG" sh -c 'rm -rf /t/*' >/dev/null 2>&1 || true
    rmdir "$T" 2>/dev/null || true
}
trap limpiar EXIT

bien() { echo "OK  $*"; }
mal() { echo "FALLO  $*"; exit 1; }
codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# espera hasta 60 s a que una orden salga bien
esperar() { n=0; until "$@" >/dev/null 2>&1; do n=$((n+1)); [ $n -lt 30 ] || return 1; sleep 2; done; }

# ---------- Navidrome de mentira ----------
docker run --rm -u 0 -v "$T/music:/m" "$IMG" sh -c "for n in 1 2 3; do mkdir -p '/m/Ana Prueba/Disco'; ffmpeg -nostdin -loglevel error -y -f lavfi -i sine=frequency=\$((300+n*50)):duration=40 -metadata artist='Ana Prueba' -metadata album='Disco' -metadata title=\"Cancion \$n\" \"/m/Ana Prueba/Disco/0\$n.mp3\"; done; chown -R $UG /m"
docker run --rm -u 0 -v "$T/data:/d" "$IMG" chown -R $UG /d
docker run -d --name navidrome-prueba -p 4533:4533 -u $UG -v "$T/music:/music:ro" -v "$T/data:/data" \
    -e ND_DEVAUTOCREATEADMINPASSWORD="$CLAVE" -e ND_ENABLEINSIGHTSCOLLECTOR=false deluan/navidrome:latest >/dev/null
esperar curl -fs http://localhost:4533/ping || mal "Navidrome no arranca"
entrar() { curl -fs -H 'Content-Type: application/json' -d "{\"username\":\"admin\",\"password\":\"$CLAVE\"}" http://localhost:4533/auth/login | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'; }
TOKEN=$(entrar); [ -n "$TOKEN" ] || mal "no se pudo entrar en Navidrome"
canciones() { curl -fs -H "X-ND-Authorization: Bearer $TOKEN" 'http://localhost:4533/api/song?_start=0&_end=10' | grep -q 'Cancion 3'; }
esperar canciones || mal "Navidrome no ha leído la música"
bien "Navidrome de prueba con 3 canciones"

# ---------- el compose tal cual, cambiando solo los datos ----------
sed -e "s#ghcr.io/jayo38/nazmo-web:latest#$WEB#" -e "s#ghcr.io/jayo38/nazmo-revisor:latest#$IMG#" \
    -e "s#http://TU-SERVIDOR:4533#http://localhost:4533#" -e "s#'1000:1000'#'$UG'#" \
    -e "s#/DATA/AppData/nazmo-revisor/datos#$T/datos#" -e "s#/ruta/a/tu/musica#$T/music#" \
    -e "s#/ruta/a/navidrome/data#$T/data#" "$RAIZ/instalar/docker-compose.yml" > "$T/compose.yml"

echo "== Con revisor"
docker compose -f "$T/compose.yml" up -d
W=http://localhost:9180
esperar curl -fs $W/ || mal "la web no responde"
curl -fs $W/ | grep -q '<title>Nazmo</title>' || mal "la web no es Nazmo"
bien "la web responde"
pedir() { curl -fs -H "X-ND-Authorization: Bearer $TOKEN" "$@"; }
esperar pedir $W/revisar/api/canciones || mal "la web no llega al revisor"
bien "la web llega al revisor por la red interna"
[ "$(codigo $W/revisar/api/canciones)" = 401 ] || mal "sin sesión debía dar 401"
bien "sin sesión no entra"
[ "$(codigo http://localhost:9190/api/canciones)" = 000 ] || mal "el puerto 9190 está abierto"
bien "el puerto 9190 no está abierto"
[ "$(docker inspect -f '{{.State.ExitCode}}' nazmo-revisor-permisos)" = 0 ] || mal "falló el arreglo de permisos"
docker exec nazmo-revisor sh -c 'touch /datos/x && rm /datos/x' || mal "el revisor no puede escribir en datos"
bien "datos creada sola y con permiso de escritura ($UG)"
pedir $W/revisar/api/automatico | grep -q '"activo": false' || mal "el modo automático no está apagado"
bien "modo automático apagado"
# con una clave falsa, AcoustID la rechaza: eso demuestra que ha leído navidrome.db y sacado la huella
rechazada() { docker logs nazmo-revisor-tandas 2>&1 | grep -q 'AcoustID:'; }
esperar rechazada || mal "la tanda no llegó a AcoustID"
bien "la tanda lee Navidrome y llega a AcoustID ($(docker logs nazmo-revisor-tandas 2>&1 | grep -m1 'AcoustID:'))"
# una dudosa puesta a mano, para probar la lista y Guardar
docker exec nazmo-revisor python3 -c "
import sqlite3; c = sqlite3.connect('/datos/revisadas.db')
c.execute(\"insert or replace into r(ruta,tam,titulo,artista,estado,es,cuando) values('Ana Prueba/Disco/01.mp3',1,'Cancion 1','Ana Prueba','sospechosa','Otro - Tema',1)\"); c.commit()"
LISTA=$(pedir $W/revisar/api/canciones)
ID=$(echo "$LISTA" | sed -n 's/.*"id": "\([0-9a-f]\{12\}\)".*/\1/p')
[ -n "$ID" ] || mal "la dudosa no sale en la lista: $LISTA"
echo "$LISTA" | grep -q '"navidromeId": "' || mal "no la enlaza con Navidrome: $LISTA"
pedir -X POST $W/revisar/api/canciones/$ID/guardar | grep -q '"ok": true' || mal "Guardar no funciona"
pedir $W/revisar/api/canciones | grep -q '"canciones": \[\]' || mal "sigue en la lista tras Guardar"
bien "Para revisar: sale en la lista y Guardar la quita"
docker run --rm --entrypoint sh "$IMG" -c 'yt-dlp --version && node --version && fpcalc -version && ffmpeg -version | head -1' || mal "falta un programa en la imagen"
bien "yt-dlp, node, fpcalc y ffmpeg en la imagen"

echo "== Sin revisor"
docker compose -f "$T/compose.yml" down >/dev/null
sed -i -e "s#REVISAR_URL: 'http://revisor-api:9190'#REVISAR_URL: ''#" -e '/>>> REVISOR -/,/<<< REVISOR -/d' "$T/compose.yml"
docker compose -f "$T/compose.yml" up -d
[ "$(docker compose -f "$T/compose.yml" config --services)" = nazmo-web ] || mal "quedan servicios del revisor"
esperar curl -fs $W/ || mal "la web no responde sin revisor"
[ "$(codigo -H "X-ND-Authorization: Bearer $TOKEN" $W/revisar/api/canciones)" = 404 ] || mal "sin revisor debía dar 404"
bien "sin revisor la web funciona y «Para revisar» no existe"
echo "TODO OK"
