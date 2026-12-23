# Nazmo

Nazmo es mi versión personal de **[Naviamp](https://github.com/goosepod/naviamp)**, el reproductor de música para servidores Navidrome y Jellyfin creado por **goosepod**. La hice para mí, para que se parezca lo más posible a la comodidad de Spotify y encaje con mi servidor de música casero. Si a alguien le sirve, puede descargarla libremente. ( Aun tiene algunos Errores que estoy intentando corregir, Sí veis mas y me los decís también intentaré corregirlos)

## El nombre

Nazmo mezcla **Na**viamp con Da**zmo**:

- **Na** viene de *Naviamp*. Lo he mantenido como **tributo** a su autor: todo el trabajo de verdad es suyo, yo solo he cambiado detalles a mi gusto.
- **zmo** viene de *Dazmo*, un juego de palabras con mi nombre y el de mi hermana. Tambien uso Dazmo en el Logo.

## Qué cambia respecto al original

**Aspecto, estilo Spotify**
- **Colores Spotify**: fondo negro `#121212` y acentos verdes `#1DB954`. El botón de play, la barra de progreso, la canción que suena y los favoritos van en verde.
- **Barra inferior translúcida** con 4 botones grandes (Inicio · Buscar · Tu biblioteca · Ajustes). El contenido pasa por detrás, y la barra cubre también los botones de Android.
- **Mini reproductor en burbuja** con el color de la carátula: ❤ (mantener pulsado = añadir a playlist), play y siguiente.
- **Reproductor grande**:
  - Fondo del color del disco y barra de progreso fina.
  - En el PC va a la derecha y se puede poner a pantalla completa.
- **Menús ⋮** oscuros y redondeados. En el PC también se abren con clic derecho.

**Inicio**
- **Recientes**: radios y listas por último uso (también desde otros dispositivos), en una rejilla de 2 × 4.
  - La que suena sale en verde.
  - Manteniendo pulsado se puede quitar de Recientes, añadir a la cola, fijar, descargar…
- **Carruseles** grandes para los mixes y pequeños para "Reproducido recientemente".

**Biblioteca y búsqueda**
- **Tu biblioteca** como en Spotify:
  - Portadas grandes y buscador propio.
  - "Canciones que te gustan" siempre arriba.
  - Playlists fijadas con pulsación larga.
- **Buscar**: primero las canciones, después artistas y álbumes, con **búsquedas recientes**.
- **Listas de reproducción** con carátula en cada canción. Para reordenar, **mantener pulsado** y arrastrar.

**Radios que crecen solas**
- Al empezar una radio se guarda como playlist "Radio X".
- Cuando se acaba, sigue por **sonido** (AudioMuse) con canciones parecidas a la original y a las últimas que sonaron, de 10 en 10 hasta 50.
- Las 6 primeras no se tocan nunca.
- Las radios no ocupan Tu biblioteca salvo que las guardes.

**Datos sincronizados entre dispositivos**
- Últimos usos, radios, fijadas… se guardan en una playlist privada del servidor ("Nazmo · datos"), por usuario.

**Aurral (opcional)**
- Playlists para ti en Inicio, muestras de 30 segundos y **Solicitar** la música que no tienes, desde el propio buscador.

**Otros**
- **El botón Atrás del móvil** vuelve atrás de verdad (a la playlist anterior, a Inicio o a Ajustes) en vez de cerrar la app.
- **Ajustes por defecto a mi gusto**: fundido de 5 s, letras de LRCLIB, canciones similares por sonido, fuente Inter, etc.
- **Icono y nombre propios** para no confundirla con la app oficial.

## Descargar

Ve a **[Releases](../../releases)** y descarga:

- **Android:** `nazmo.apk`
- **Windows:** el instalador `Nazmo-….exe` (o el `.msi` / `.zip`).

En Android, la primera vez tendrás que permitir "instalar apps de origen desconocido". Las versiones nuevas se instalan **encima** de la anterior, sin desinstalar nada.

## Nazmo Web

La misma idea, en el navegador: en el ordenador se parece a la app de PC y en el móvil a la del móvil. Está hecha a partir de **[Feishin](https://github.com/jeffvli/feishin)**, de **jeffvli**. El código está en [`Html/nazmo-web`](Html/nazmo-web).

- **Recientes compartidos** con la app, a través de tu Navidrome.
- **Cola**, letras, radio y cola inteligente. En el móvil se desliza una canción para añadirla a la cola.
- **«No me gusta»**: esa canción no vuelve a sonar sola. Se guarda en Navidrome como 1 estrella.
- **Descargas** en el propio navegador, para escuchar sin conexión.
- **Aurral** (opcional): playlists para ti, muestras de 30 segundos y Solicitudes.

Se instala con Docker Compose (también en CasaOS, como app personalizada):

```yaml
name: nazmo-web
services:
    nazmo-web:
        container_name: nazmo-web
        image: ghcr.io/jayo38/nazmo-web:latest
        restart: unless-stopped
        environment:
            SERVER_NAME: 'Mi música'
            SERVER_TYPE: 'navidrome'
            SERVER_URL: 'http://TU-SERVIDOR:4533'
            SERVER_LOCK: 'true'
            AURRAL_URL: ''
            REVISAR_URL: ''
            ANALYTICS_DISABLED: 'true'
        ports:
            - '9180:9180'
```

- En `SERVER_URL` va la dirección de tu Navidrome, la misma que abres en el navegador. En `AURRAL_URL`, la de tu Aurral; vacía, sale sin Aurral. `REVISAR_URL` es para el [revisor de canciones](#revisor-de-canciones-opcional); si no lo usas, déjala vacía.
- Después se abre `http://TU-SERVIDOR:9180` y se entra con el usuario de Navidrome.
- **Para actualizar** basta con descargar la imagen nueva; el Docker Compose no cambia.
- **Con https** se puede además abrir sin conexión y elegir por qué altavoz suena: son límites del navegador. Navidrome puede seguir con http: Nazmo Web hace de puente.

## Revisor de canciones (opcional)

A veces se descarga una canción y el audio es de otra. El revisor escucha tu biblioteca poco a poco, la compara con [AcoustID](https://acoustid.org) (parecido a Shazam) y apunta las que no cuadran. Salen en **Solicitudes → Para revisar**, solo para administradores, con dos botones:

- **Guardar**: está bien, no vuelve a salir.
- **Rebuscar**: busca la correcta y, solo cuando la tiene, **borra la mala**. No hay papelera: ten copia de tu música.

También tiene un modo automático para las que están claramente mal. Viene **apagado**.

Es un programa aparte y va en el mismo servidor que Navidrome. La guía completa está en [`revisor`](revisor).

## Montarlo todo, en orden

Solo hace falta Navidrome; lo demás es opcional.

1. **[Navidrome](https://www.navidrome.org/docs/installation/)**, con tu música.
2. **[Aurral](https://github.com/lklynet/aurral)**, si quieres playlists para ti y Solicitudes.
3. **[Revisor](revisor)**, si quieres comprobar las canciones.
4. **[Nazmo Web](#nazmo-web)**: pon en su Docker Compose `SERVER_URL` y, si los usas, `AURRAL_URL` y `REVISAR_URL`.
5. **[La app](#descargar)**: entra con tu usuario de Navidrome. Para que «Para revisar» salga también en ella, entra antes una vez en Nazmo Web como administrador, por la dirección que uses siempre: la app coge de ahí la del revisor.

No abras a internet los puertos del revisor. Si sales de casa, usa https o una VPN.

## Cómo se actualiza la app

Esto va solo: cada día GitHub mira si goosepod ha publicado una versión estable nueva de Naviamp. Si la hay, le aplica mis cambios, compila y la publica en Releases (las versiones se llaman `vX.Y.Z-nz.NNN`, con la más nueva arriba).

La app avisa de que hay una actualización, en el móvil y en el PC, y el botón descarga directamente el APK o el instalador.

## Próximamente

- **Modo sin conexión**: la misma app, con el mismo aspecto, mostrando solo lo descargado (tus playlists e historial), sin errores de "host no resuelve".
- **Inicio**: un globo "Recientes" junto a Inicio y un botón de actualizar a la vista.
- **«No me gusta»**: que una canción se salte siempre (en Nazmo Web ya está).

## Licencia y créditos

- Todo el mérito del reproductor es de **[goosepod/naviamp](https://github.com/goosepod/naviamp)**. Si te gusta, apoya el proyecto original.
- Nazmo Web parte de **[jeffvli/feishin](https://github.com/jeffvli/feishin)**, también GPL-3.0. El mérito de esa base es de su autor y colaboradores.
- Nazmo mantiene la misma licencia, **GPL-3.0** (ver [LICENSE](LICENSE)). El revisor también. El código está aquí, público, como pide la licencia.
- Nazmo no es una app oficial ni está respaldada por el autor original.
