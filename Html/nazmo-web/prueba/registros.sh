#!/bin/sh
# Los registros no pueden llevar claves. Uso: sh registros.sh IMAGEN [CONTENEDOR...]
IMAGEN=$1; shift
docker rm -f nazmo-registros >/dev/null 2>&1
# Navidrome apagado a propósito: los errores también se miran.
docker run -d --name nazmo-registros -e SERVER_URL=http://127.0.0.1:1 -e SERVER_TYPE=navidrome -e SERVER_LOCK=true "$IMAGEN" >/dev/null
sleep 4
docker exec nazmo-registros wget -q -O /dev/null 'http://127.0.0.1:9180/navidrome/rest/ping.view?u=admin&t=SECRETO&s=SAL' 2>/dev/null
sleep 1
MAL=0
docker logs nazmo-registros 2>&1 | grep -q 'GET /navidrome/rest/ping.view" 502' || { echo "MAL: no apunta la petición"; docker logs nazmo-registros 2>&1 | tail -5; MAL=1; }
for c in nazmo-registros "$@"; do
    docker logs "$c" 2>&1 | grep -E '[?&](u|t|s|p|jwt|token)=|SECRETO' | head -3 | grep . && { echo "MAL: claves en los registros de $c"; MAL=1; }
done
docker rm -f nazmo-registros >/dev/null 2>&1
[ "$MAL" = 0 ] && echo "OK registros sin claves"
exit $MAL
