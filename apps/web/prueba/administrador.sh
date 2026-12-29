#!/bin/sh
# Lo que hace «Ajustes → Administrador», contra Navidrome y Aurral de verdad. Uso: CLAVE_PRUEBA=... sh administrador.sh
set -eu
W=http://localhost:9180; N=$(openssl rand -hex 8); T=$(mktemp -d)
json() { python3 -c "import json,sys; d=json.load(sys.stdin); print($1)"; }
# codigo METODO RUTA CABECERA CUERPO -> deja la respuesta en $T/r
codigo() { curl -s -o "$T/r" -w '%{http_code}' -X "$1" "$W$2" -H 'Content-Type: application/json' -H "$3" ${4:+-d "$4"}; }
espera() { [ "$1" = "$2" ] && echo "OK $3" || { echo "MAL $3: $1 en vez de $2"; head -c 400 "$T/r"; echo; exit 1; }; }

# Las entradas de las pruebas anteriores gastan el freno a quien prueba contraseñas.
sleep 45
espera "$(codigo POST /aurral/api/onboarding/complete 'X-A: 1' "{\"authUser\":\"admin\",\"authPassword\":\"$CLAVE_PRUEBA\"}")" 200 "Aurral preparado"
entra() { codigo POST "$1" 'X-A: 1' "{\"username\":\"$2\",\"password\":\"$3\"}" >/dev/null; json 'd["token"]' < "$T/r"; }
ND="X-ND-Authorization: Bearer $(entra /navidrome/auth/login admin "$CLAVE_PRUEBA")"
AU="Authorization: Bearer $(entra /aurral/api/auth/login admin "$CLAVE_PRUEBA")"

espera "$(codigo POST /navidrome/api/user "$ND" "{\"userName\":\"Marcos\",\"name\":\"Marcos\",\"email\":\"\",\"isAdmin\":false,\"password\":\"$N\"}")" 200 "cuenta en Navidrome"
espera "$(codigo POST /aurral/api/users "$AU" '{"username":"corta","password":"1234567","role":"user"}')" 400 "Aurral rechaza menos de 8"
espera "$(codigo POST /aurral/api/users "$AU" "{\"username\":\"Marcos\",\"password\":\"$N\",\"role\":\"user\",\"permissions\":{\"accessPlaylists\":true,\"accessFlows\":true}}")" 201 "cuenta en Aurral"
NM="X-ND-Authorization: Bearer $(entra /navidrome/auth/login Marcos "$N")"
AM="Authorization: Bearer $(entra /aurral/api/auth/login Marcos "$N")"
espera "$(codigo POST /aurral/api/playlists/flows "$AM" '{"name":"Discover Weekly","size":50,"deepDive":false,"mix":{"discover":100},"scheduleDays":[5],"scheduleTime":"00:00"}')" 200 "lista semanal"
F=$(json 'd["flow"]["id"]' < "$T/r")
espera "$(codigo PUT "/aurral/api/playlists/flows/$F/enabled" "$AM" '{"enabled":true}')" 200 "lista semanal encendida"

espera "$(codigo GET /ayudante/api/estado 'X-A: 1')" 401 "el ayudante pide sesión"
espera "$(codigo GET /ayudante/api/estado "$NM")" 403 "el ayudante no obedece a una cuenta normal"
espera "$(codigo POST /ayudante/api/reiniciar "$NM")" 403 "ni para reiniciar"
espera "$(codigo GET /ayudante/api/estado "$ND")" 200 "el ayudante contesta al administrador"; cat "$T/r"; echo

espera "$(codigo GET '/navidrome/api/user?_start=0&_end=500' "$ND")" 200 "lista de Navidrome"
cambia() { python3 - "$T/r" "$1" "$2" "${3:-}" <<'P'
import json,sys
u=next(x for x in json.load(open(sys.argv[1])) if x["userName"]==sys.argv[2]); u["password"]=sys.argv[3]
if sys.argv[4]: u["currentPassword"]=sys.argv[4]
print(u["id"]); print(json.dumps(u))
P
}
cambia Marcos "${N}x" > "$T/u"; cp "$T/r" "$T/todos"; I=$(sed -n 1p "$T/u")
espera "$(codigo PUT "/navidrome/api/user/$I" "$ND" "$(sed -n 2p "$T/u")")" 200 "contraseña nueva en Navidrome"
entra /navidrome/auth/login Marcos "${N}x" >/dev/null && echo "OK entra con la nueva"
espera "$(codigo GET /aurral/api/users "$AU")" 200 "lista de Aurral"
J=$(json 'next(x["id"] for x in d if x["username"]=="marcos")' < "$T/r")
espera "$(codigo PATCH "/aurral/api/users/$J" "$AU" "{\"password\":\"${N}x\"}")" 200 "contraseña nueva en Aurral"
entra /aurral/api/auth/login Marcos "${N}x" >/dev/null && echo "OK entra con la nueva"
espera "$(codigo DELETE "/navidrome/api/user/$I" "$ND")" 200 "borrada en Navidrome"
espera "$(codigo DELETE "/aurral/api/users/$J" "$AU")" 200 "borrada en Aurral"

# La propia: sin la de ahora no deja; con ella, sí. Se deja como estaba.
cp "$T/todos" "$T/r"; cambia admin "${N}y" mala > "$T/u"; A=$(sed -n 1p "$T/u")
espera "$(codigo PUT "/navidrome/api/user/$A" "$ND" "$(sed -n 2p "$T/u")")" 400 "la propia no cambia con la clave mal"
cp "$T/todos" "$T/r"; cambia admin "${N}y" "$CLAVE_PRUEBA" > "$T/u"
espera "$(codigo PUT "/navidrome/api/user/$A" "$ND" "$(sed -n 2p "$T/u")")" 200 "la propia cambia con la clave bien"
ND="X-ND-Authorization: Bearer $(entra /navidrome/auth/login admin "${N}y")"
cp "$T/todos" "$T/r"; cambia admin "$CLAVE_PRUEBA" "${N}y" > "$T/u"
espera "$(codigo PUT "/navidrome/api/user/$A" "$ND" "$(sed -n 2p "$T/u")")" 200 "y se deja como estaba"
ND="X-ND-Authorization: Bearer $(entra /navidrome/auth/login admin "$CLAVE_PRUEBA")"

espera "$(codigo POST /ayudante/api/reiniciar "$ND")" 200 "reiniciar"
sleep 4; espera "$(codigo GET /ayudante/api/estado "$ND")" 200 "vuelve después de reiniciar"
# Actualizarse de verdad, desde la última publicada, en un contenedor aparte que cree ser muy viejo.
docker run -d --name nazmo-vieja --network prueba -e SERVER_URL=http://navidrome-prueba:4533 nazmo-web:app >/dev/null
sleep 4; docker exec nazmo-vieja sh -c 'echo 0.1 > /usr/share/nginx/html/version.txt'
docker exec nazmo-vieja wget -q -O - --header "$ND" --post-data '' http://127.0.0.1:9180/ayudante/api/actualizar; echo
i=0; while [ $i -lt 40 ] && [ "$(docker exec nazmo-vieja cat /usr/share/nginx/html/version.txt)" = 0.1 ]; do sleep 3; i=$((i+1)); done
V=$(docker exec nazmo-vieja cat /usr/share/nginx/html/version.txt); docker logs nazmo-vieja 2>&1 | grep ayudante || true
[ "$V" != 0.1 ] && docker exec nazmo-vieja wget -q -O - http://127.0.0.1:9180/ | grep -q '<title>Nazmo</title>' && echo "OK actualizada a $V" || { echo "MAL: no se actualiza"; exit 1; }
docker rm -f nazmo-vieja >/dev/null
echo "OK administrador"
