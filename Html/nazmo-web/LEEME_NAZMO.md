# Nazmo Web
Versión modificada de [Feishin](https://github.com/jeffvli/feishin) 1.17.0, de jeffvli y sus colaboradores (GPL-3.0, ver `LICENSE`).
Modificada para Nazmo desde el 23-dic-2026: nombre, logo, colores, español de fábrica, sin efectos al pulsar,
sin estadísticas ni avisos de versión de Feishin, menú, Inicio, Biblioteca, Buscar, playlists y Aurral propios.

## Ponerla en CasaOS
1. CasaOS → «+» → «Instalar una app personalizada» → «Importar» y pega `docker-compose.yaml`.
2. Cambia `SERVER_URL` por la dirección de tu Navidrome. Si usas Aurral, pon su dirección en `AURRAL_URL` (si no, déjalo vacío).
3. Instala, abre `http://IP-DEL-SERVIDOR:9180` y entra con tu usuario de Navidrome.
4. Aurral: en Inicio, abajo del todo, entra con tu usuario de Aurral.

GitHub construye y prueba la imagen sola (`.github/workflows/nazmo-web.yml`): solo se publica si pasa la prueba.
Construirla a mano: `docker build -t nazmo-web .`

## Dónde está lo de Nazmo
- `src/renderer/nazmo/`: pantallas propias, logo y «Acerca de Nazmo» (con el crédito a Feishin).
- `src/shared/themes/default-dark/default-dark.ts`: colores.
