#!/bin/sh
# Navidrome de mentira, con tonos generados. Uso: CLAVE_PRUEBA=... sh navidrome.sh
set -e
T=$(mktemp -d); mkdir -p "$T/music" "$T/data"; i=0
for a in "Los Ejemplos" "Ana Prueba" "Trio Demo"; do for b in "Primer disco" "Segundo disco"; do
    i=$((i+1)); mkdir -p "$T/music/$a/$b"
    for n in 1 2 3; do
        echo "ffmpeg -nostdin -loglevel error -y -f lavfi -i sine=frequency=$((200+i*40+n*20)):duration=40 -metadata artist='$a' -metadata album_artist='$a' -metadata album='$b' -metadata title='Cancion $n' -metadata track=$n -metadata genre=Pop -metadata date=202$i '/music/$a/$b/0$n.mp3'"
    done
    echo "ffmpeg -nostdin -loglevel error -y -f lavfi -i gradients=s=500x500:d=1:seed=$i -frames:v 1 '/music/$a/$b/cover.jpg'"
done; done > "$T/data/gen.sh"
docker run --rm -u 0 --entrypoint sh -v "$T/music:/music" -v "$T/data:/data" deluan/navidrome:latest -e /data/gen.sh
docker run -d --name navidrome-prueba -p 4533:4533 -u 0 -v "$T/music:/music:ro" -v "$T/data:/data" \
    -e ND_DEVAUTOCREATEADMINPASSWORD="$CLAVE_PRUEBA" -e ND_ENABLEINSIGHTSCOLLECTOR=false deluan/navidrome:latest
