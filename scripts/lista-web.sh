#!/bin/sh
# Apunta en sw.js qué archivos tiene la web y su versión, para guardarla entera en el aparato. Uso: sh scripts/lista-web.sh carpeta
set -e
cd "$1"
LISTA=$(find . -type f ! -name '*.gz' ! -name '*.br' ! -name sw.js ! -name settings.js ! -name index.html | sed 's|^\./||' | LC_ALL=C sort)
VERSION=$( { printf '%s\n' "$LISTA" index.html | tr '\n' '\0' | xargs -0 sha256sum; } | sha256sum | cut -c1-16)
# Solo español e inglés (el de respaldo): los otros idiomas se piden al servidor si hacen falta.
GUARDAR=$(printf '%s\n' "$LISTA" | grep -vE '/values-[^/]+/' ; printf '%s\n' "$LISTA" | grep '/values-es/')
JS=$(printf '%s\n' "$GUARDAR" | tr '\n' '\0' | xargs -0 sha256sum | sed -E "s/^\\\\?([0-9a-f]{12})[0-9a-f]* [ *](.*)$/['\2','\1'],/" | tr -d '\n')
INICIO=$(sha256sum index.html | cut -c1-12)
sed -i "s|^const VERSION = .*|const VERSION = '$VERSION';|; s|^const LISTA = .*|const LISTA = [['','$INICIO'],$JS];|" sw.js
grep -q "nazmo.wasm" sw.js && ! grep -q "sin-lista" sw.js
echo "version $VERSION, $(printf '%s\n' "$GUARDAR" | wc -l) archivos"
