#!/bin/sh
# Junta lo compilado en apps/web/build/nazmo-web. Uso: sh scripts/monta-web.sh developmentExecutable|productionExecutable
set -e
cd "$(dirname "$0")/.."
D=apps/web/build/nazmo-web; rm -rf "$D"; mkdir -p "$D"
C="apps/web/build/compileSync/wasmJs/main/$1"
cp -r apps/web/build/processedResources/wasmJs/main/. "$D/"
cp apps/web/build/compose/skiko-runtime-processed-wasmjs/*.mjs apps/web/build/compose/skiko-runtime-processed-wasmjs/*.wasm "$D/"
cp -r "$C/kotlin/." "$D/"
# La versión optimizada (Binaryen) sustituye al .wasm normal.
[ -f "$C/optimized/nazmo.wasm" ] && cp "$C/optimized/nazmo.wasm" "$D/nazmo.wasm"
rm -f "$D"/*.map "$D"/skikod8.mjs
[ -f "$D/skiko.wasm" ] && [ -f "$D/nazmo.wasm" ] && [ -d "$D/composeResources" ] || { echo "Falta algo en $D"; ls "$D"; exit 1; }
du -sh "$D"
