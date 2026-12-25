#!/bin/sh
# Apunta en sw.js qué archivos tiene la web y su versión, para guardarla entera en el aparato. Uso: sh scripts/lista-web.sh carpeta
set -e
cd "$1"
LISTA=$(find . -type f ! -name '*.gz' ! -name sw.js ! -name settings.js ! -name index.html | sed 's|^\./||' | LC_ALL=C sort)
VERSION=$( { printf '%s\n' "$LISTA" index.html | tr '\n' '\0' | xargs -0 sha256sum; } | sha256sum | cut -c1-16)
JS=$(printf '%s\n' "$LISTA" | sed "s/.*/'&',/" | tr -d '\n')
sed -i "s|^const VERSION = .*|const VERSION = '$VERSION';|; s|^const LISTA = .*|const LISTA = ['',$JS];|" sw.js
grep -q "nazmo.wasm" sw.js && ! grep -q "sin-lista" sw.js
echo "version $VERSION, $(printf '%s\n' "$LISTA" | wc -l) archivos"
