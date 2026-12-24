# Revisor de canciones

Comprueba que cada canción de tu biblioteca suena a lo que dice su título. Compara su huella de audio con [AcoustID](https://acoustid.org) (parecido a Shazam) y, si no coincide, la pone en «Para revisar» de Nazmo Web.

Allí decides:

- **Guardar**: está bien, no se vuelve a marcar.
- **Rebuscar**: busca la correcta en YouTube, YouTube Music y SoundCloud y cambia el archivo.

También tiene un **modo automático**, apagado de serie, que cambia solo las que están claramente mal.

## Qué hace falta

- Un servidor Linux con Docker y Docker Compose.
- Navidrome 0.55 o posterior **en ese mismo servidor** (el revisor lee su base de datos).
- Una [clave gratuita de AcoustID](https://acoustid.org/new-application).
- Opcional: Nazmo Web, para usar «Para revisar» con botones.
- Opcional: Aurral, para saber mejor cuánto dura cada canción.

## Instalación

¿Quieres también Nazmo Web? No sigas esta guía: usa [`instalar/docker-compose.yml`](../instalar), que lo trae todo ya conectado. Esta es para instalar **solo el revisor**.

1. Descarga esta carpeta y entra en ella.

2. Crea tu configuración y rellena la parte obligatoria. Cada opción está explicada dentro:

   ```bash
   cp .env.example .env
   nano .env
   ```

3. La carpeta `datos` tiene que ser del usuario que pusiste en `PUID` y `PGID`. Si no es el tuyo:

   ```bash
   sudo chown 1000:1000 datos
   ```

4. Arráncalo:

   ```bash
   docker compose up -d
   ```

5. Mira si funciona. Deberías ver `escuchando en 9190` y, tras la primera tanda (un par de minutos), un recuento de canciones:

   ```bash
   docker compose logs -f
   ```

No hace falta cron ni systemd. Las canciones se revisan poco a poco, 20 cada 15 minutos, y cada una solo una vez. Las dudosas también salen en `datos/sospechosas.txt`.

**Si tu música está en varias carpetas**, crea un `docker-compose.override.yml` que las monte igual que en Navidrome:

```yaml
services:
  api:
    volumes: ["/otra/carpeta:/musica/Otra"]
  revisor:
    volumes: ["/otra/carpeta:/musica/Otra:ro"]
```

## Conectarlo con Nazmo Web

Añade esta variable al contenedor de Nazmo Web, con la IP de tu servidor y tu puerto, y vuelve a crearlo:

```
REVISAR_URL=http://IP-DE-TU-SERVIDOR:9190
```

Sin nada detrás del puerto. Solo pueden entrar los **administradores** de Navidrome. No abras este puerto a internet: Nazmo Web ya hace de puente.

## Qué archivos puede borrar

| Qué | Cuándo |
|---|---|
| La canción equivocada o dañada | Al pulsar **Rebuscar**, o sola con el modo automático encendido |

Solo la borra cuando ya tiene otra y AcoustID confirma título, artista y versión. Si no la encuentra, no toca nada. **No hay papelera**: ten copia de tu música. La nueva es siempre `.m4a` y conserva las etiquetas de texto habituales, pero no la carátula incrustada.

Con `NAVIDROME_ACCESO=rw` también escribe en la base de datos de Navidrome, solo para que la canción nueva siga en tus listas y favoritos. Con `ro` no escribe nunca.

### Modo automático

Cambia sin preguntar las canciones dañadas y las que AcoustID reconoce con mucha seguridad como otra. Máximo, 10 al día.

Encender:

```bash
docker compose exec api touch /datos/AUTO_ACTIVADO
```

Apagar:

```bash
docker compose exec api rm -f /datos/AUTO_ACTIVADO
```

Cada cambio queda apuntado en `datos/cambios-automaticos.log`.

## Actualizar

Si Rebuscar deja de encontrar canciones, casi siempre es que YouTube ha cambiado algo y `yt-dlp` se ha quedado viejo. La imagen se vuelve a construir sola cada lunes con el último, pero **tu servidor no la cambia solo**: hay que descargarla.

```bash
docker compose pull
```

```bash
docker compose up -d
```

## Desinstalar

```bash
docker compose down --rmi all
```

Después borra esta carpeta y quita `REVISAR_URL` de Nazmo Web. Tu música y Navidrome se quedan como están.

## Construir la imagen tú mismo

Solo si has cambiado el código:

```bash
docker compose up -d --build
```

La prueba automática es [`prueba/probar.sh`](prueba/probar.sh).

## Privacidad y uso

- A AcoustID se envían la huella y la duración. A MusicBrainz, YouTube y SoundCloud, el título y el artista cuando hay que buscarlos.
- Descarga solo música que tengas derecho a descargar.

## API

Cabecera `X-ND-Authorization: Bearer <token de Navidrome>`.

- `GET /api/canciones`
- `POST /api/canciones/{id}/guardar`
- `POST /api/canciones/{id}/rebuscar`
- `GET /api/automatico`
- `POST /api/automatico/encender`
- `POST /api/automatico/apagar`

## Licencia

Copyright (C) 2026 Nazmo (jayo38). Licencia [GPL-3.0](LICENSE), la misma que el resto de Nazmo: puedes usarlo, cambiarlo y compartirlo, pero si repartes tu versión tiene que llevar esta misma licencia y su código.

Usa [mutagen](https://github.com/quodlibet/mutagen) (GPL-2.0 o posterior), [yt-dlp](https://github.com/yt-dlp/yt-dlp), [Chromaprint](https://acoustid.org/chromaprint) y [FFmpeg](https://ffmpeg.org).
