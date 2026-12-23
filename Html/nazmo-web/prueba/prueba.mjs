// Prueba automática con Navidrome y Aurral de mentira. Cada paso va aparte: un fallo no tapa los demás.
import { mkdirSync } from 'node:fs';
import { chromium } from 'playwright';

const WEB = 'http://localhost:9180/';
const CLAVE = process.env.CLAVE_PRUEBA;
const fallos = [];
const externos = new Set();
mkdirSync('capturas', { recursive: true });

const rest = async (ruta) => {
    const q = new URLSearchParams({ c: 'prueba', f: 'json', p: CLAVE, u: 'admin', v: '1.16.1' });
    return (await (await fetch(`http://localhost:4533/rest/${ruta}&${q}`)).json())['subsonic-response'];
};
const { song: canciones } = (await rest('search3?query=Cancion&songCount=20')).searchResult3;
const deTrio = canciones.find((c) => c.artist === 'Trio Demo');
for (const nombre of ['Para correr', 'Viaje largo', 'Domingo', 'Radio Prueba', 'Canciones que te gustan'])
    await rest(`createPlaylist?name=${encodeURIComponent(nombre)}&${canciones.slice(0, 5).map((c) => `songId=${c.id}`).join('&')}`);

// Datos compartidos como los deja la app (ForkCloud.encode): la web los lee y no puede estropearlos.
const DATOS = 'Nazmo · datos';
const listas = async () => (await rest('getPlaylists?')).playlists.playlist;
const ids = Object.fromEntries((await listas()).map((p) => [p.name, p.id]));
const hace = (min) => Date.now() - min * 60000;
const guardar = async (texto) => {
    const { id } = (await listas()).find((p) => p.name === DATOS);
    await rest(`updatePlaylist?playlistId=${id}&comment=${encodeURIComponent(texto)}`);
};
const leer = async () => (await listas()).find((p) => p.name === DATOS)?.comment ?? '';
const DE_LA_APP = [
    `p:${hace(90)}=${ids['Para correr']}`,
    `k:${ids['Viaje largo']}=${hace(80)},1`,
    `h:${ids.Domingo}=${hace(10)}`,
    `x:mixes~abc=${hace(70)}`,
    `o:${ids['Viaje largo']}=${hace(60)},name-`,
    `z:futuro=1,2`,
];
await rest(`createPlaylist?name=${encodeURIComponent(DATOS)}`);
await guardar(
    [
        'nazmo1',
        `s:${ids['Viaje largo']}=${hace(20)}`,
        `s:${ids['Radio Prueba']}=${hace(30)}`,
        `s:${ids['Para correr']}=${hace(40)}`,
        `s:${ids.Domingo}=${hace(50)}`,
        `r:${ids['Radio Prueba']}=3`,
        ...DE_LA_APP,
    ].join('|'),
);
const hasta = async (fn, texto) => {
    for (let i = 0; i < 40; i++) {
        if (await fn()) return;
        await new Promise((ok) => setTimeout(ok, 500));
    }
    throw new Error(texto);
};
const hora = (texto, id) => Number(new RegExp(`\\|s:${id}=(\\d+)`).exec(texto)?.[1] ?? 0);
const NOMBRES = ['Para correr', 'Viaje largo', 'Domingo', 'Radio Prueba', DATOS];
const orden = (page) =>
    page
        .locator('main button')
        .allInnerTexts()
        .then((t) => t.map((x) => x.trim()).filter((x) => NOMBRES.includes(x)).join(' > '));

// Canciones ya escuchadas, para las secciones de Inicio.
for (const c of canciones.slice(0, 4)) await rest(`scrobble?id=${c.id}&submission=true`);

const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
const nueva = async (viewport, hasTouch = false) => {
    const page = await (await browser.newContext({ hasTouch, viewport })).newPage();
    page.setDefaultTimeout(20000);
    page.on('pageerror', (e) => fallos.push(`error de página: ${e.message}`));
    page.on('console', (m) => m.type() === 'error' && console.log('consola:', m.text().slice(0, 250)));
    page.on('request', (r) => {
        const u = new URL(r.url());
        if (u.protocol.startsWith('http') && u.hostname !== 'localhost') externos.add(u.hostname);
    });
    return page;
};
const foto = (page, n) => page.screenshot({ path: `capturas/${n}.png` });
const paso = async (page, nombre, fn) => {
    try {
        await fn();
        await page.waitForTimeout(1200);
        await foto(page, nombre);
        console.log('bien:', nombre);
    } catch (e) {
        fallos.push(`${nombre}: ${String(e).split('\n').slice(0, 3).join(' ')}`);
        await foto(page, `FALLO-${nombre}`);
    }
};
const ir = (page, ruta) => page.goto(`${WEB}#${ruta}`);
const exige = (ok, texto) => {
    if (!ok) throw new Error(texto);
};
const entrar = async (page, conAurral) => {
    await page.goto(WEB);
    await page.getByLabel('También uso Aurral').waitFor();
    exige(!(await page.getByLabel('Usuario de Aurral').count()), 'pide Aurral sin marcar la casilla');
    if (conAurral) await page.getByLabel('También uso Aurral').check();
    await page.waitForTimeout(600);
    await foto(page, conAurral ? '00-entrar' : '19-movil-entrar');
    await page.locator('form input').first().fill('admin');
    await page.locator('input[type=password]').first().fill(CLAVE);
    if (conAurral) {
        await page.getByLabel('Usuario de Aurral').fill('prueba');
        await page.locator('input[type=password]').nth(1).fill(CLAVE);
    }
    await page.locator('button[type=submit]').click();
    await page.getByRole('heading', { exact: true, name: 'Inicio' }).waitFor();
    await page.getByText('Para correr').first().waitFor();
};
const repro = (page) => page.locator('#nazmo-reproductor');
const cola = (page) => page.getByRole('region', { name: 'Cola' });
// Deslizar con el dedo de verdad (eventos táctiles).
const deslizar = async (page, fila, dx) => {
    const { height, width, x, y } = await fila.boundingBox();
    const cdp = await page.context().newCDPSession(page);
    const punto = (px) => [{ x: px, y: y + height / 2 }];
    const x0 = x + width / 2;
    await cdp.send('Input.dispatchTouchEvent', { touchPoints: punto(x0), type: 'touchStart' });
    for (let i = 1; i <= 8; i++) {
        await cdp.send('Input.dispatchTouchEvent', {
            touchPoints: punto(x0 + (dx * i) / 8),
            type: 'touchMove',
        });
        await page.waitForTimeout(20);
    }
    if (dx > 0) await foto(page, 'deslizando');
    await cdp.send('Input.dispatchTouchEvent', { touchPoints: [], type: 'touchEnd' });
};

const pc = await nueva({ height: 800, width: 1360 });
await paso(pc, '01-inicio', async () => {
    await entrar(pc, true);
    exige((await pc.title()) === 'Nazmo', `título ${await pc.title()}`);
    const verde = await pc.evaluate(() =>
        getComputedStyle(document.documentElement).getPropertyValue('--theme-colors-primary'),
    );
    exige(verde.replace(/\s/g, '') === 'rgb(29,185,84)', `verde ${verde}`);
    for (const n of ['Inicio', 'Buscar', 'Biblioteca', 'Ajustes'])
        await pc.locator('#left-sidebar').getByRole('link', { name: n }).waitFor();
});
await paso(pc, '01b-recientes-de-la-app', async () => {
    const visto = await orden(pc);
    exige(visto === 'Viaje largo > Radio Prueba > Para correr', `recientes: ${visto}`);
    const gustan = await pc.locator('main button', { hasText: 'Canciones que te gustan' }).count();
    exige(gustan === 1, `«Canciones que te gustan» sale ${gustan} veces`);
});
await paso(pc, '01c-inicio-canciones', async () => {
    await pc.getByRole('heading', { name: 'Mixes para ti' }).waitFor();
    const titulos = await pc.locator('main h2').allInnerTexts();
    console.log('secciones:', titulos.join(' > '));
    exige(titulos[0] === 'Reproducido recientemente', `primera sección: ${titulos[0]}`);
    exige(!(await repro(pc).count()), 'sale el reproductor sin haber puesto nada');
    const tarjeta = pc.locator('main section').first().getByRole('button', { name: /^Cancion/ }).first();
    const nombre = await tarjeta.getAttribute('aria-label');
    await tarjeta.click();
    await pc.waitForFunction((n) => document.title.includes(n), nombre);
    exige(new URL(pc.url()).hash === '#/', 'pulsar una canción cambia de página');
    const caja = await repro(pc).boundingBox();
    exige(caja.x > 850 && caja.y < 5 && caja.height > 790, `reproductor en ${JSON.stringify(caja)}`);
});
await paso(pc, '02-biblioteca', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Biblioteca' }).click();
    await pc.getByText('Lista • 5 canciones').first().waitFor();
    const texto = await pc.locator('main').innerText();
    exige(!texto.includes(DATOS) && !texto.includes('Radio Prueba'), 'sobran listas en la biblioteca');
    exige(texto.indexOf('Para correr') < texto.indexOf('Viaje largo'), 'la fijada no va arriba');
});
await paso(pc, '03-playlist', async () => {
    await pc.getByText('Domingo').first().click();
    await pc.getByText('Cancion 1').first().waitFor();
    await pc.getByText('5 canciones', { exact: true }).waitFor();
    await pc.locator('main').getByRole('button', { name: 'Reproducir' }).click();
    await pc.waitForFunction(() => document.title.includes('Cancion'));
});
await paso(pc, '03a-recientes-en-navidrome', async () => {
    await hasta(async () => hora(await leer(), ids.Domingo) > hace(5), 'la web no guarda en Navidrome');
    const texto = await leer();
    for (const parte of [...DE_LA_APP, `r:${ids['Radio Prueba']}=3`])
        exige(texto.split('|').includes(parte), `se ha perdido ${parte}`);
    exige(hora(texto, ids['Viaje largo']) > 0, 'se ha perdido el uso de la app');
    exige((await listas()).filter((p) => p.name === DATOS).length === 1, 'datos duplicados');
});
await paso(pc, '03d-cola', async () => {
    await repro(pc).getByRole('button', { exact: true, name: 'Cola' }).click();
    const filas = cola(pc).locator('div[role=button]');
    await filas.first().waitFor();
    exige((await filas.count()) === 4, `la cola tiene ${await filas.count()} canciones`);
    const nombre = await filas.nth(1).getAttribute('aria-label');
    await filas.nth(1).click();
    await pc.waitForFunction((n) => document.title.includes(n), nombre);
    exige((await filas.count()) === 2, 'al saltar, la cola no avanza');
});
await paso(pc, '03e-cola-atras', async () => {
    await pc.getByRole('tab', { name: 'ATRÁS' }).click();
    exige((await cola(pc).locator('div[role=button]').count()) === 2, 'el historial no cuadra');
    await pc.getByRole('tab', { name: 'SONORO' }).click();
    await pc.waitForTimeout(1500);
    await repro(pc).getByRole('button', { exact: true, name: 'Cola' }).click();
    await cola(pc).waitFor({ state: 'detached' });
});
await paso(pc, '03f-letra-y-volumen', async () => {
    await repro(pc).getByRole('button', { exact: true, name: 'Letra' }).click();
    await repro(pc).getByRole('button', { name: 'Ajustar volumen' }).click();
    await repro(pc).getByRole('slider', { name: 'Volumen' }).fill('40');
    await repro(pc).getByText('40', { exact: true }).waitFor();
    await foto(pc, '03g-volumen');
    await repro(pc).getByRole('slider', { name: 'Volumen' }).fill('100');
    await repro(pc).getByRole('button', { exact: true, name: 'Letra' }).click();
    await pc.locator('main h1').first().click();
});
await paso(pc, '03b-playlist-menu', async () => {
    await pc.locator('main').getByRole('button', { exact: true, name: 'Más opciones' }).nth(1).click();
    await pc.getByRole('menuitem', { name: /playlist/i }).first().waitFor();
});
await paso(pc, '03c-playlist-editar', async () => {
    await pc.keyboard.press('Escape');
    await pc.getByRole('link', { name: 'Editar' }).click();
    await pc.getByText('Cancion 1').first().waitFor();
});
await paso(pc, '04-buscar-y-sonar', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Buscar' }).click();
    await pc.getByPlaceholder('¿Qué quieres escuchar?').fill('Cancion 2');
    const audio = pc.waitForResponse((r) => /\/rest\/stream/.test(r.url()) && r.status() < 400);
    await pc.locator('main').getByText('Cancion 2').first().click();
    await audio;
    await pc.waitForFunction(() => document.title.includes('Cancion 2'));
});
await paso(pc, '05-cola-inteligente', async () => {
    // Solo se puso una canción: si «siguiente» trae otra, la cola inteligente la añadió.
    await pc.waitForTimeout(4000);
    const antes = await pc.title();
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click({ timeout: 5000 });
    await pc.waitForFunction((t) => document.title !== t && document.title.includes('Cancion'), antes);
});
await paso(pc, '05b-recientes-al-dia', async () => {
    // La app pone «Para correr»: la web lo ve sin recargar. Domingo, puesta aquí, vuelve a salir.
    const texto = await leer();
    await guardar(
        texto.replace(/s:([^=]+)=\d+/g, (parte, id) =>
            id === ids['Para correr'] ? `s:${id}=${Date.now()}` : parte,
        ),
    );
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Inicio' }).click();
    const bien = 'Para correr > Domingo > Viaje largo > Radio Prueba';
    let visto = '';
    await hasta(async () => (visto = await orden(pc)) === bien, 'no se pone al día').catch(() => {
        throw new Error(`recientes: ${visto}`);
    });
});
await paso(pc, '06-aurral-inicio', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Inicio' }).click();
    exige(!(await pc.getByPlaceholder('Usuario de Aurral').count()), 'Inicio pide el usuario de Aurral');
    await pc.getByText('Nuevo para ti').scrollIntoViewIfNeeded();
    await pc.getByText('Mix diario 1').waitFor();
});
await paso(pc, '07-aurral-playlist', async () => {
    await pc.getByText('Nuevo para ti').click();
    await pc.getByText('Tienes 1 de 3 canciones').waitFor();
    await pc.getByText('Tema que falta').click();
    await pc.getByText('Muestra de 30 s').waitFor();
});
await paso(pc, '08-solicitar', async () => {
    await pc.getByRole('button', { exact: true, name: 'Solicitar' }).first().click();
    await pc.getByText('Descargando').first().waitFor();
});
await paso(pc, '09-solicitudes', async () => {
    await ir(pc, '/aurral/solicitudes');
    await pc.getByText('Descarga rota').waitFor();
    await pc.getByRole('button', { exact: true, name: 'Revisar' }).click();
    await pc.getByText('Me vale, guardar').waitFor();
    await pc.waitForTimeout(500);
    await foto(pc, '09b-menu-revisar');
    await pc.getByText('Me vale, guardar').click();
    await pc.getByText('Disponible').first().waitFor();
    await pc.getByRole('button', { exact: true, name: 'Fallido' }).click();
    await pc.getByText('Reintentar').click();
    await pc.getByRole('button', { exact: true, name: 'Fallido' }).waitFor({ state: 'detached' });
});
const fila = (titulo) => pc.locator('main [class*=review]', { hasText: titulo }).first();
await paso(pc, '09c-para-revisar', async () => {
    const entrada = await (
        await fetch('http://localhost:4533/auth/login', {
            body: JSON.stringify({ password: CLAVE, username: 'admin' }),
            method: 'POST',
        })
    ).json();
    const base = { album: null, estado: 'pendiente', motivo: 'no_coincide', navidromeId: canciones[0].id, suenaA: 'Otro Artista - Otra' };
    await fetch(`${WEB}revisar/api/canciones/prueba`, {
        body: JSON.stringify([
            { ...base, artista: 'Ana Prueba', id: 'bien', titulo: 'La que está bien' },
            { ...base, artista: 'Ana Prueba', id: 'mala', titulo: 'La que está mal' },
            { ...base, artista: 'Trio Demo', id: 'rara', motivo: 'danado', navidromeId: null, suenaA: null, titulo: 'La rota' },
        ]),
        headers: { 'X-ND-Authorization': `Bearer ${entrada.token}` },
        method: 'POST',
    });
    exige((await fetch(`${WEB}revisar/api/canciones`)).status === 401, 'el revisor deja entrar sin sesión');
    await ir(pc, '/settings');
    await pc.reload();
    await pc.getByText('Solicitudes (3)').click();
    await pc.getByText('Para revisar (3)').waitFor();
    await pc.getByText('Suena a: Otro Artista - Otra').first().waitFor();
    await pc.getByText('Archivo dañado').waitFor();
    await foto(pc, '09d-para-revisar');
    exige(await fila('La rota').getByRole('button', { name: 'Escuchar' }).isDisabled(), 'se puede escuchar una sin id');
    await fila('La que está mal').getByRole('button', { name: 'Escuchar' }).click();
    await fila('La que está mal').getByRole('button', { name: 'Parar' }).click();
    await fila('La que está bien').getByRole('button', { exact: true, name: 'Guardar' }).click();
    await pc.getByText('Para revisar (2)').waitFor();
});
await paso(pc, '09g-automatico', async () => {
    const boton = pc.getByRole('switch', { name: 'Modo automático' });
    const pulsar = () => boton.evaluate((e) => e.click());
    await pc.getByText('Te preguntará por todas').waitFor();
    await pulsar();
    await pc.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
    await pc.getByText('Te preguntará por todas').waitFor();
    await pulsar();
    await pc.getByRole('dialog').getByRole('button', { name: 'Encender' }).click();
    await pc.getByText('Hoy: 3 de 10').waitFor();
    exige(await boton.isChecked(), 'no se ve encendido');
    await foto(pc, '09h-automatico');
    // El primer apagado falla: se queda como estaba y enseña el error.
    await pulsar();
    await pc.getByText('Prueba más tarde').waitFor();
    exige(await boton.isChecked(), 'con el error se ha cambiado');
    await pulsar();
    await pc.getByText('Te preguntará por todas').waitFor();
});
await paso(pc, '09e-rebuscar', async () => {
    const rebuscar = (titulo) => fila(titulo).getByRole('button', { exact: true, name: 'Rebuscar' }).click();
    const aviso = pc.getByRole('dialog');
    await rebuscar('La que está mal');
    await foto(pc, '09f-confirmar');
    await aviso.getByRole('button', { name: 'Cancelar' }).click();
    exige((await pc.getByText('Buscando…').count()) === 0, 'cancelar ha buscado');
    await rebuscar('La que está mal');
    await aviso.getByRole('button', { name: 'Rebuscar' }).click();
    await pc.getByText('Buscando…').first().waitFor();
    await pc.waitForTimeout(600);
    await rebuscar('La rota');
    await aviso.getByRole('button', { name: 'Rebuscar' }).click();
    await pc.getByText('No encontrada').waitFor({ timeout: 45000 });
    exige((await fila('La que está mal').count()) === 0, 'la cambiada sigue en la lista');
});
await paso(pc, '10-album', async () => {
    await ir(pc, '/library/albums');
    await pc.locator('main').getByText('Primer disco').first().click();
    await pc.getByText('Cancion 3').first().waitFor();
    await pc.getByText('3 canciones').waitFor();
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await pc.waitForFunction(() => document.title.includes('Cancion 1'));
});
await paso(pc, '11-artistas', () => ir(pc, '/library/album-artists'));
await paso(pc, '11b-artista', async () => {
    await pc.getByText('Trio Demo').first().click();
    await pc.locator('main').getByText('Segundo disco').first().waitFor();
    await pc.getByRole('heading', { name: 'Trio Demo' }).waitFor();
    await pc.locator('main').getByRole('button', { exact: true, name: 'Me gusta' }).click();
    await pc.locator('main').getByRole('button', { name: 'Quitar me gusta' }).waitFor();
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await pc.waitForFunction(() => document.title.includes('Trio Demo') || document.title.includes('Cancion'));
});
await paso(pc, '12-me-gusta', async () => {
    await rest(`star?id=${deTrio.id}`);
    await ir(pc, '/favorites');
    await pc.getByText('1 canción').waitFor();
});
await paso(pc, '12b-artista-me-gusta', async () => {
    await ir(pc, `/library/album-artists/${deTrio.artistId}`);
    await pc.getByText('Canciones que te gustan').click();
    await pc.getByText('1 canción').waitFor();
});
await paso(pc, '13a-ajustes', async () => {
    await ir(pc, '/settings');
    await pc.getByRole('heading', { name: 'Configuración' }).waitFor();
    await foto(pc, '13b-configuracion');
    await pc.getByPlaceholder('Buscar en ajustes').fill('cola int');
    await pc.locator('main').getByText('Radio y mixes').click();
    await pc.getByText('Cola inteligente', { exact: true }).waitFor();
    await foto(pc, '13c-radio-y-mixes');
    await ir(pc, '/settings?p=sonido');
    await pc.getByText('Fundidos', { exact: true }).waitFor();
    await pc.getByRole('button', { exact: true, name: '192' }).click();
    await pc.getByRole('button', { exact: true, name: '192' }).and(pc.locator('[data-active=true]')).waitFor();
    const pedido = pc.waitForRequest((r) => /stream|transcod/i.test(r.url()) && /192/.test(r.url() + (r.postData() ?? '')));
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click();
    await pedido;
    await pc.getByRole('button', { exact: true, name: 'Original' }).click();
});
await paso(pc, '13-ajustes', async () => {
    await ir(pc, '/settings/avanzados');
    await pc.waitForTimeout(1500);
    exige(!/feishin/i.test(await pc.locator('body').innerText()), 'sale «Feishin» en Ajustes');
});
await paso(pc, '14-pantalla-completa', async () => {
    await ir(pc, '/');
    await repro(pc).getByRole('button', { name: 'Pantalla completa' }).click();
    exige((await repro(pc).boundingBox()).width > 1350, 'no ocupa toda la pantalla');
    await pc.waitForTimeout(1500);
});

await paso(pc, '14b-menu-logo', async () => {
    await ir(pc, '/settings/avanzados');
    await pc.getByRole('button', { name: 'Menú de Nazmo' }).click();
    await pc.waitForTimeout(800);
    await foto(pc, '14c-menu-logo');
    exige((await pc.getByRole('menuitem').count()) < 8, 'sobran opciones en el menú del logo');
    await pc.keyboard.press('Escape');
    const pestanas = await pc.getByRole('tab').all();
    for (let i = 0; i < pestanas.length; i++) {
        await pestanas[i].click();
        await pc.waitForTimeout(700);
        await foto(pc, `14d-avanzado-${i + 1}`);
    }
});
await paso(pc, '14e-cascos', async () => {
    await ir(pc, '/settings?p=cascos');
    await pc.getByText('Botones de los cascos').waitFor();
});
await paso(pc, '14f-no-me-gusta', async () => {
    const [c, otra] = canciones;
    await ir(pc, `/playlists/${ids['Viaje largo']}/songs`);
    const fila = pc.locator('main').getByRole('button', { exact: true, name: c.title }).first();
    await fila.click({ button: 'right' });
    await pc.waitForTimeout(500);
    await foto(pc, '14g-menu-cancion');
    await pc.getByText('No me gusta', { exact: true }).click();
    await hasta(
        async () => (await rest(`getSong?id=${c.id}`)).song.userRating === 1,
        '«No me gusta» no se guarda en Navidrome',
    );
    await pc.reload();
    await fila.waitFor();
    // Por identificador: hay varias canciones con el mismo título y artista.
    const pedidas = [];
    const apunta = (r) => /stream/.test(r.url()) && pedidas.push(new URL(r.url()).searchParams.get('id'));
    pc.on('request', apunta);
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await pc.waitForTimeout(1500);
    pc.off('request', apunta);
    // La primera de la lista es la que no gusta: tiene que empezar por la segunda.
    console.log('no gusta:', c.id, 'siguiente:', otra.id, 'pedidas:', pedidas.join());
    exige(pedidas.includes(otra.id) && !pedidas.includes(c.id), 'suena la que no gusta');
    await fila.click({ button: 'right' });
    await pc.getByText('Quitar «No me gusta»').click();
    await hasta(async () => !(await rest(`getSong?id=${c.id}`)).song.userRating, 'no se puede deshacer');
});
await paso(pc, '14ga-corte-sin-descargas', async () => {
    await pc.waitForFunction(() => navigator.serviceWorker.controller !== null);
    await pc.reload();
    await pc.waitForTimeout(3000);
    await pc.context().setOffline(true);
    await pc.goto(WEB);
    await pc.reload();
    await pc.waitForTimeout(6000);
    await foto(pc, '14gb-sin-red');
    exige(!(await pc.locator('input[type=password]').count()), 'un corte de red cierra la sesión');
    await pc.context().setOffline(false);
    await pc.goto(WEB);
    await pc.reload();
    await pc.getByText('Para correr').first().waitFor();
});
await paso(pc, '14h-descargar', async () => {
    await ir(pc, `/playlists/${ids['Para correr']}/songs`);
    await pc.locator('main').getByRole('button', { exact: true, name: 'Descargar' }).click();
    await pc.locator('main').getByRole('button', { exact: true, name: 'Quitar descarga' }).waitFor({ timeout: 60000 });
    await ir(pc, '/descargas');
    await pc.locator('main').getByText('Para correr').waitFor();
});
await paso(pc, '14i-sin-conexion', async () => {
    await pc.waitForFunction(() => navigator.serviceWorker.controller !== null);
    await pc.reload();
    await pc.waitForTimeout(3000);
    // Se corta todo: ni la página ni Navidrome contestan.
    await pc.context().setOffline(true);
    await pc.goto(WEB);
    await pc.getByRole('heading', { name: 'Descargas' }).waitFor({ timeout: 40000 });
    await pc.locator('main').getByText('Para correr').click();
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await pc.waitForFunction(() => [...document.querySelectorAll('audio')].some((a) => a.src.startsWith('blob:') && a.currentTime > 1));
});
await paso(pc, '14j-otra-vez-en-linea', async () => {
    await pc.context().setOffline(false);
    await pc.goto(WEB);
    await pc.getByText('Para correr').first().waitFor();
    await ir(pc, '/descargas');
    await pc.getByRole('button', { name: 'Quitar descarga de Para correr' }).click();
    await pc.getByText('Aún no hay nada').waitFor();
});
await paso(pc, '15-recargar', async () => {
    await pc.goto(WEB);
    await pc.reload();
    await pc.getByText('Para correr').first().waitFor();
    await pc.getByText('Mix diario 1').waitFor();
});
await paso(pc, '16-buscar-aurral', async () => {
    await ir(pc, '/search/song');
    await pc.getByPlaceholder('¿Qué quieres escuchar?').fill('tema');
    await pc.getByRole('button', { exact: true, name: 'Tema que falta' }).waitFor();
});
await paso(pc, '17-acerca', async () => {
    await pc.getByRole('button', { name: 'Menú de Nazmo' }).click();
    await pc.getByText('Acerca de Nazmo').click();
    await pc.getByText(/Feishin/).first().waitFor();
});

const movil = await nueva({ height: 812, width: 390 }, true);
await paso(movil, '20-movil-inicio', () => entrar(movil));
await paso(movil, '21-movil-buscar', async () => {
    await movil.locator('#nazmo-bottom-bar').getByRole('link', { name: 'Buscar' }).click();
    await movil.getByPlaceholder('¿Qué quieres escuchar?').fill('Cancion 1');
    await movil.locator('main').getByText('Cancion 1').first().click();
    await movil.waitForFunction(() => document.title.includes('Cancion 1'));
});
await paso(movil, '22-movil-biblioteca', () =>
    movil.locator('#nazmo-bottom-bar').getByRole('link', { name: 'Biblioteca' }).click(),
);
await paso(movil, '23-movil-playlist', async () => {
    await movil.getByText('Viaje largo').first().click();
    await movil.getByText('Cancion 1').first().waitFor();
});
await paso(movil, '23b-movil-datos-nuevos', async () => {
    // Usuario que nunca ha usado la app: la web crea los datos, privados.
    const vieja = (await listas()).find((p) => p.name === DATOS);
    await rest(`deletePlaylist?id=${vieja.id}`);
    await movil.locator('main').getByRole('button', { name: 'Reproducir' }).click();
    await hasta(async () => hora(await leer(), ids['Viaje largo']) > hace(5), 'no crea los datos');
    const datos = (await listas()).filter((p) => p.name === DATOS);
    exige(datos.length === 1 && !datos[0].public, 'datos duplicados o públicos');
});
await paso(movil, '23c-movil-deslizar', async () => {
    await deslizar(movil, movil.locator('main div[role=button]', { hasText: 'Cancion 1' }).nth(1), 110);
    await movil.getByText('Añadida a la cola: Cancion 1').waitFor();
});
await paso(movil, '24-movil-reproductor', async () => {
    await movil.locator('.media-player [role=button]').first().click();
    await repro(movil).getByRole('button', { exact: true, name: 'Cola' }).waitFor();
    await movil.waitForTimeout(1500);
});

await paso(movil, '25-movil-cola', async () => {
    await repro(movil).getByRole('button', { exact: true, name: 'Cola' }).click();
    const filas = cola(movil).locator('div[role=button]');
    await filas.first().waitFor();
    await movil.waitForTimeout(500);
    const antes = await filas.count();
    exige(antes === 5, `hay ${antes} en la cola, con la añadida deberían ser 5`);
    await foto(movil, '25a-movil-cola');
    await deslizar(movil, filas.first(), -110);
    await hasta(async () => (await filas.count()) === antes - 1, 'deslizar no quita de la cola');
});
await paso(movil, '25b-movil-letra', async () => {
    await movil.getByRole('button', { name: 'Cerrar la cola' }).click();
    await cola(movil).waitFor({ state: 'detached' });
    await movil.getByRole('heading', { name: 'Letra' }).scrollIntoViewIfNeeded();
});

await paso(movil, '26-movil-album', async () => {
    await movil.goto(WEB);
    await ir(movil, '/library/albums');
    await movil.getByText('Primer disco').first().click();
    await movil.getByText('Cancion 3').first().waitFor();
});

await paso(movil, '27-movil-artista', async () => {
    await movil.locator('main').getByRole('link', { name: /Ana Prueba|Los Ejemplos|Trio Demo/ }).first().click();
    await movil.getByRole('heading', { name: 'Álbumes' }).waitFor();
});
await paso(movil, '28-movil-ajustes', async () => {
    await movil.locator('#nazmo-bottom-bar').getByRole('link', { name: 'Ajustes' }).click();
    await movil.getByRole('heading', { name: 'Configuración' }).waitFor();
    await foto(movil, '28a-movil-configuracion');
    await movil.locator('main').getByText('Fuente', { exact: true }).click();
    await movil.getByPlaceholder('Usuario de Aurral').fill('prueba');
    await movil.getByPlaceholder('Contraseña de Aurral').fill(CLAVE);
    await movil.getByRole('button', { exact: true, name: 'Conectar' }).click();
    await movil.getByText('Conectado como prueba').waitFor();
    await movil.getByText('Cerrar sesión').waitFor();
});
await paso(movil, '28b-movil-revisar', async () => {
    await ir(movil, '/aurral/solicitudes?ver=revisar');
    await movil.getByText('Archivo dañado').waitFor();
    exige(await movil.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'se sale de la pantalla');
    await foto(movil, '28c-movil-revisar');
    await ir(movil, '/settings?p=fuente');
    await movil.getByText('Cerrar sesión').waitFor();
});
await paso(movil, '29-cerrar-sesion', async () => {
    await movil.getByText('Cerrar sesión').click();
    await movil.getByRole('button', { name: 'Entrar' }).waitFor();
    exige(!(await movil.locator('#nazmo-bottom-bar, .media-player').count()), 'siguen las barras tras cerrar sesión');
});

// Como en casa: se entra con https y Navidrome solo tiene http.
const seguro = await (await browser.newContext({ ignoreHTTPSErrors: true, viewport: { height: 800, width: 1360 } })).newPage();
seguro.setDefaultTimeout(20000);
const HTTPS = 'https://localhost:9443/';
await paso(seguro, '30-https', async () => {
    await seguro.goto(HTTPS);
    await seguro.getByLabel('También uso Aurral').check();
    await seguro.locator('form input').first().fill('admin');
    await seguro.locator('input[type=password]').first().fill(CLAVE);
    await seguro.locator('button[type=submit]').click();
    await seguro.locator('main').getByText('Viaje largo').first().click();
    const audio = seguro.waitForResponse((r) => /\/navidrome\/rest\/stream/.test(r.url()) && r.status() < 400);
    await seguro.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await audio;
    await seguro.waitForFunction(() => [...document.querySelectorAll('audio')].some((a) => a.currentTime > 1));
});
await paso(seguro, '31-caduca', async () => {
    await seguro.evaluate(() => localStorage.setItem('nazmo_entrada', String(Date.now() - 31 * 86400000)));
    await seguro.goto(HTTPS);
    await seguro.reload();
    await seguro.getByLabel('Usuario de Aurral').waitFor();
    exige(await seguro.getByLabel('También uso Aurral').isChecked(), 'no se acuerda de Aurral');
});
await paso(seguro, '32-freno', async () => {
    const intentos = await Promise.all(
        Array.from({ length: 25 }, () =>
            seguro.request.post(`${HTTPS}navidrome/auth/login`, { data: { password: 'mala', username: 'admin' } }),
        ),
    );
    exige(intentos.some((r) => r.status() === 429), 'no frena a quien prueba contraseñas');
    exige((await seguro.request.get(`${HTTPS}navidrome/app/`)).status() === 404, 'enseña la página de Navidrome');
});

await browser.close();
console.log('Conexiones fuera:', [...externos].join(', ') || 'ninguna');
console.log(fallos.length ? `FALLO\n${fallos.map((f) => `FALLO ${f}`).join('\n')}` : 'OK');
process.exit(fallos.length ? 1 : 0);
