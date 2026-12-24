// Prueba automática con Navidrome y Aurral de mentira. Cada paso va aparte: un fallo no tapa los demás.
import { mkdirSync } from 'node:fs';
import { chromium, devices } from 'playwright';

const WEB = 'http://localhost:9180/';
const CLAVE = process.env.CLAVE_PRUEBA;
const fallos = [];
const externos = new Set();
mkdirSync('capturas', { recursive: true });

const rest = async (ruta, u = 'admin') => {
    const q = new URLSearchParams({ c: 'prueba', f: 'json', p: CLAVE, u, v: '1.16.1' });
    return (await (await fetch(`http://localhost:4533/rest/${ruta}&${q}`)).json())[
        'subsonic-response'
    ];
};
const { song: canciones } = (await rest('search3?query=Cancion&songCount=20')).searchResult3;
const deTrio = canciones.find((c) => c.artist === 'Trio Demo');
for (const nombre of [
    'Para correr',
    'Viaje largo',
    'Domingo',
    'Radio Prueba',
    'Canciones que te gustan',
])
    await rest(
        `createPlaylist?name=${encodeURIComponent(nombre)}&${canciones
            .slice(0, 5)
            .map((c) => `songId=${c.id}`)
            .join('&')}`,
    );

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
        .then((t) =>
            t
                .map((x) => x.trim())
                .filter((x) => NOMBRES.includes(x))
                .join(' > '),
        );

// Canciones ya escuchadas, para las secciones de Inicio.
for (const c of canciones.slice(0, 4)) await rest(`scrobble?id=${c.id}&submission=true`);

const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
const nueva = async (viewport, hasTouch = false) => {
    const page = await (await browser.newContext({ hasTouch, viewport })).newPage();
    page.setDefaultTimeout(20000);
    page.on('pageerror', (e) => fallos.push(`error de página: ${e.message}`));
    page.on(
        'console',
        (m) => m.type() === 'error' && console.log('consola:', m.text().slice(0, 250)),
    );
    page.on('request', (r) => {
        const u = new URL(r.url());
        if (u.protocol.startsWith('http') && u.hostname !== 'localhost') externos.add(u.hostname);
    });
    return page;
};
const foto = (page, n) => page.screenshot({ path: `capturas/${n}.png` });
// SOLO='^33': repite solo esos pasos, para ir rápido al arreglar algo.
const SOLO = process.env.SOLO && new RegExp(process.env.SOLO);
const paso = async (page, nombre, fn) => {
    if (SOLO && !SOLO.test(nombre)) return;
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
const entrar = async (page, conAurral, usuario = 'admin') => {
    await page.goto(WEB);
    await page.getByLabel('También uso Aurral').waitFor();
    exige(
        !(await page.getByLabel('Usuario de Aurral').count()),
        'pide Aurral sin marcar la casilla',
    );
    if (conAurral) await page.getByLabel('También uso Aurral').check();
    await page.waitForTimeout(600);
    await foto(page, conAurral ? '00-entrar' : '19-movil-entrar');
    await page.locator('form input').first().fill(usuario);
    await page.locator('input[type=password]').first().fill(CLAVE);
    if (conAurral) {
        await page.getByLabel('Usuario de Aurral').fill('prueba');
        await page.locator('input[type=password]').nth(1).fill(CLAVE);
    }
    await page.locator('button[type=submit]').click();
    await page.getByRole('heading', { exact: true, name: 'Inicio' }).waitFor();
    if (usuario === 'admin') await page.getByText('Viaje largo').first().waitFor();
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
    const tarjeta = pc
        .locator('main section')
        .first()
        .getByRole('button', { name: /^Cancion/ })
        .first();
    const nombre = await tarjeta.getAttribute('aria-label');
    await tarjeta.click();
    await pc.waitForFunction((n) => document.title.includes(n), nombre);
    exige(new URL(pc.url()).hash === '#/', 'pulsar una canción cambia de página');
    const caja = await repro(pc).boundingBox();
    exige(
        caja.x > 850 && caja.y < 5 && caja.height > 790,
        `reproductor en ${JSON.stringify(caja)}`,
    );
});
await paso(pc, '02-biblioteca', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Biblioteca' }).click();
    await pc.getByText('Lista • 5 canciones').first().waitFor();
    const texto = await pc.locator('main').innerText();
    exige(
        !texto.includes(DATOS) && !texto.includes('Radio Prueba'),
        'sobran listas en la biblioteca',
    );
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
    await hasta(
        async () => hora(await leer(), ids.Domingo) > hace(5),
        'la web no guarda en Navidrome',
    );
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
    await pc
        .locator('main')
        .getByRole('button', { exact: true, name: 'Más opciones' })
        .nth(1)
        .click();
    await pc
        .getByRole('menuitem', { name: /playlist/i })
        .first()
        .waitFor();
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
    await repro(pc)
        .getByRole('button', { exact: true, name: 'Siguiente' })
        .click({ timeout: 5000 });
    await pc.waitForFunction(
        (t) => document.title !== t && document.title.includes('Cancion'),
        antes,
    );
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
await paso(pc, '05c-audiomuse', async () => {
    // Un Navidrome con AudioMuse: anuncia «sonicSimilarity» y contesta con canciones de Trio Demo.
    const deTrioTodas = canciones.filter((c) => c.artist === 'Trio Demo');
    let preguntas = 0;
    const anuncio = async (r) => {
        const response = await r.fetch();
        const json = await response.json();
        json['subsonic-response'].openSubsonicExtensions.push({
            name: 'sonicSimilarity',
            versions: [1],
        });
        await r.fulfill({ json, response });
    };
    const respuesta = (r) => {
        preguntas++;
        return r.fulfill({
            headers: { 'access-control-allow-origin': '*' },
            json: {
                'subsonic-response': {
                    sonicMatch: deTrioTodas.map((entry) => ({ entry, similarity: 0.9 })),
                    status: 'ok',
                    version: '1.16.1',
                },
            },
        });
    };
    await pc.route(/getOpenSubsonicExtensions/, anuncio);
    await pc.route(/getSonicSimilarTracks/, respuesta);
    await pc.reload();
    await ir(pc, '/settings?p=radio');
    const boton = pc.getByRole('switch', { name: 'AudioMuse' });
    await boton.waitFor({ state: 'attached' });
    exige(await boton.isChecked(), 'AudioMuse no viene encendido');
    await foto(pc, '05d-ajuste-audiomuse');
    await repro(pc).getByRole('button', { exact: true, name: 'Radio' }).click();
    await pc
        .getByText(/^Radio de /)
        .first()
        .waitFor();
    exige(preguntas > 0, 'la radio no pregunta a AudioMuse');
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click();
    await pc.waitForFunction(
        () => document.title.includes('Trio Demo') || document.body.innerText.includes('Trio Demo'),
    );
    // Apagado, ya no pregunta.
    await boton.evaluate((e) => e.click());
    const antes = preguntas;
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click();
    await pc.waitForTimeout(800);
    await repro(pc).getByRole('button', { exact: true, name: 'Radio' }).click();
    await pc.waitForTimeout(3000);
    exige(preguntas === antes, 'apagado sigue preguntando a AudioMuse');
    await boton.evaluate((e) => e.click());
    await pc.unroute(/getOpenSubsonicExtensions/, anuncio);
    await pc.unroute(/getSonicSimilarTracks/, respuesta);
    await pc.reload();
});
// Parecidas de mentira y lentas: cada canción tiene las suyas, con títulos que no salen en otro sitio.
const parecidas = { espera: 0, falla: false, respondidas: 0 };
const PARECIDAS = /getSimilarSongs\.?/;
const responder = async (r) => {
    const pedido = r.request();
    const id = new URLSearchParams(pedido.postData() || pedido.url().split('?')[1]).get('id');
    await new Promise((ok) => setTimeout(ok, parecidas.espera));
    parecidas.respondidas++;
    if (parecidas.falla) return r.abort().catch(() => {});
    const base = canciones.find((c) => c.id === id) ?? canciones[0];
    const song = Array.from({ length: 12 }, (_, i) => ({
        ...base,
        id: `${id}-${i}`,
        title: `Parecida ${id} ${i}`,
    }));
    return r
        .fulfill({
            headers: { 'access-control-allow-origin': '*' },
            json: {
                'subsonic-response': { similarSongs: { song }, status: 'ok', version: '1.16.1' },
            },
        })
        .catch(() => {});
};
// Lo demás que se pida de una parecida de mentira se contesta con la canción de verdad, para que suene.
const DE_MENTIRA = /([A-Za-z0-9]{22})-\d+/g;
const pideMentira = (url) =>
    /\/(rest|api)\//.test(url.pathname) && url.href.search(DE_MENTIRA) >= 0;
const darVerdadera = (r) => r.continue({ url: r.request().url().replace(DE_MENTIRA, '$1') });
const enCola = async () => {
    const boton = repro(pc).getByRole('button', { exact: true, name: 'Cola' });
    await boton.click();
    await cola(pc).waitFor();
    await pc.waitForTimeout(700);
    const nombres = await cola(pc)
        .locator('div[role=button]')
        .evaluateAll((filas) => filas.map((f) => f.getAttribute('aria-label')));
    await boton.click();
    await cola(pc).waitFor({ state: 'detached' });
    return nombres;
};
const suena = () =>
    pc.waitForFunction(() =>
        [...document.querySelectorAll('audio')].some((a) => !a.paused && a.currentTime > 0.2),
    );
const recientes = () =>
    pc
        .locator('main section')
        .filter({ hasText: 'Reproducido recientemente' })
        .getByRole('button', { name: /^Cancion/ });
const idSonando = () =>
    pc.evaluate(() => JSON.parse(localStorage.getItem('nazmo_ultima:admin') || '{}').id);
await paso(pc, '05e-reciente-al-instante', async () => {
    await pc.route(pideMentira, darVerdadera);
    await pc.route(PARECIDAS, responder);
    parecidas.espera = 2500;
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Inicio' }).click();
    await recientes().nth(1).waitFor();
    // Que acabe lo que Inicio ya hubiera pedido, para medir solo lo de esta canción.
    await pc.waitForTimeout(3000);
    const antes = parecidas.respondidas;
    await recientes().nth(1).click();
    await suena();
    exige(parecidas.respondidas === antes, 'la canción ha esperado a las parecidas');
    const id = await idSonando();
    await pc.waitForTimeout(3500);
    const nombres = await enCola();
    console.log('cola tras una reciente:', nombres.length);
    exige(
        nombres.filter((n) => n.startsWith(`Parecida ${id} `)).length === 12,
        `faltan parecidas: ${nombres.join(' | ')}`,
    );
    exige(
        !nombres.some((n) => n.startsWith('Cancion')),
        `se ha metido el historial: ${nombres.join(' | ')}`,
    );
    exige(new Set(nombres).size === nombres.length, `duplicadas: ${nombres.join(' | ')}`);
});
await paso(pc, '05f-dos-seguidas', async () => {
    await recientes().nth(2).click();
    await pc.waitForTimeout(400);
    const primera = await idSonando();
    await recientes().nth(0).click();
    await pc.waitForTimeout(400);
    const segunda = await idSonando();
    exige(primera !== segunda, 'no ha cambiado de canción');
    await pc.waitForTimeout(3500);
    const nombres = await enCola();
    exige(nombres.length === 12, `la cola tiene ${nombres.length}: ${nombres.join(' | ')}`);
    exige(
        nombres.every((n) => n.startsWith(`Parecida ${segunda} `)),
        `quedan de la primera: ${nombres.join(' | ')}`,
    );
});
await paso(pc, '05g-sin-parecidas', async () => {
    parecidas.espera = 300;
    parecidas.falla = true;
    await recientes().nth(3).click();
    await suena();
    const id = await idSonando();
    await pc.waitForTimeout(3000);
    exige((await idSonando()) === id, 'ha cambiado de canción');
    await suena();
    parecidas.falla = false;
    exige(!(await pc.getByText(/error/i).count()), 'sale un error');
});
await paso(pc, '05h-buscar-sigue-con-parecidas', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Buscar' }).click();
    await pc.getByPlaceholder('¿Qué quieres escuchar?').fill('Cancion 2');
    await pc.locator('main').getByText('Cancion 2').first().click();
    await pc.waitForTimeout(4000);
    const id = await idSonando();
    const nombres = await enCola();
    exige(
        nombres.length > 0 && nombres.every((n) => n.startsWith(`Parecida ${id} `)),
        `tras buscar: ${nombres.join(' | ')}`,
    );
    // «Mixes para ti» usa lo mismo y debe seguir igual.
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Inicio' }).click();
    await pc
        .getByRole('button', { name: /^Mix de / })
        .first()
        .click();
    await suena();
    await pc.waitForTimeout(3000);
    exige((await enCola()).length === 12, 'el mix no trae parecidas');
    await pc.unroute(PARECIDAS, responder);
    await pc.unroute(pideMentira, darVerdadera);
    // Fuera las canciones de mentira antes de seguir.
    await ir(pc, `/playlists/${ids['Viaje largo']}/songs`);
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await suena();
});
await paso(pc, '06-aurral-inicio', async () => {
    await pc.locator('#left-sidebar').getByRole('link', { name: 'Inicio' }).click();
    exige(
        !(await pc.getByPlaceholder('Usuario de Aurral').count()),
        'Inicio pide el usuario de Aurral',
    );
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
    await pc.getByText('Prueba unchanged').waitFor();
    exige((await pc.getByText('Prueba cancel').count()) === 0, 'salen las canceladas');
    const disponibles = pc.getByRole('button', { exact: true, name: 'Disponible' });
    const antes = await disponibles.count();
    exige(antes > 0, 'sin mejora no sale como Disponible');
    await pc.getByRole('button', { exact: true, name: 'Revisar' }).click();
    await pc.getByText('Me vale, guardar').waitFor();
    await pc.waitForTimeout(500);
    await foto(pc, '09b-menu-revisar');
    await pc.getByText('Me vale, guardar').click();
    await disponibles.nth(antes).waitFor();
    await pc.getByRole('button', { exact: true, name: 'Fallido' }).click();
    await pc.getByText('Reintentar').click();
    await pc.getByRole('button', { exact: true, name: 'Fallido' }).waitFor({ state: 'detached' });
});
const ponerParaRevisar = async () => {
    const entrada = await (
        await fetch('http://localhost:4533/auth/login', {
            body: JSON.stringify({ password: CLAVE, username: 'admin' }),
            method: 'POST',
        })
    ).json();
    const base = {
        album: null,
        estado: 'pendiente',
        motivo: 'no_coincide',
        navidromeId: canciones[0].id,
        suenaA: 'Otro Artista - Otra',
    };
    await fetch(`${WEB}revisar/api/canciones/prueba`, {
        body: JSON.stringify([
            { ...base, artista: 'Ana Prueba', id: 'bien', titulo: 'La que está bien' },
            { ...base, artista: 'Ana Prueba', id: 'mala', titulo: 'La que está mal' },
            {
                ...base,
                artista: 'Trio Demo',
                id: 'rara',
                motivo: 'danado',
                navidromeId: null,
                suenaA: null,
                titulo: 'La rota',
            },
        ]),
        headers: { 'X-ND-Authorization': `Bearer ${entrada.token}` },
        method: 'POST',
    });
};
const fila = (titulo) => pc.locator('main [class*=review]', { hasText: titulo }).first();
await paso(pc, '09c-para-revisar', async () => {
    await ponerParaRevisar();
    exige(
        (await fetch(`${WEB}revisar/api/canciones`)).status === 401,
        'el revisor deja entrar sin sesión',
    );
    await ir(pc, '/settings');
    await pc.reload();
    await pc.getByText('Solicitudes (3)').click();
    await pc.getByText('Para revisar (3)').waitFor();
    await pc.getByText('Suena a: Otro Artista - Otra').first().waitFor();
    await pc.getByText('Archivo dañado').waitFor();
    await foto(pc, '09d-para-revisar');
    exige(
        await fila('La rota').getByRole('button', { name: 'Escuchar' }).isDisabled(),
        'se puede escuchar una sin id',
    );
    await fila('La que está mal').getByRole('button', { name: 'Escuchar' }).click();
    await fila('La que está mal').getByRole('button', { name: 'Parar' }).click();
    await fila('La que está bien').getByRole('button', { exact: true, name: 'Guardar' }).click();
    await pc.getByText('Para revisar (2)').waitFor();
});
await paso(pc, '09i-direccion-para-la-app', async () => {
    // La web deja su dirección en los datos compartidos, sin tocar lo de la app ni cambiar https por http.
    const buena = `u:revisar=${encodeURIComponent(`${WEB}revisar`)}`;
    await hasta(async () => (await leer()).includes(buena), 'no guarda la dirección del revisor');
    const texto = await leer();
    exige(
        DE_LA_APP.every((parte) => texto.includes(parte)),
        'ha tocado los datos de la app',
    );
    const segura = `u:revisar=${encodeURIComponent('https://ejemplo.test/revisar')}`;
    await guardar(texto.replace(buena, segura));
    await pc.reload();
    await pc.waitForTimeout(4000);
    exige((await leer()).split('u:revisar=').length === 2, 'dirección repetida');
    exige((await leer()).includes(segura), 'cambia la de https por la de http');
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
    const rebuscar = (titulo) =>
        fila(titulo).getByRole('button', { exact: true, name: 'Rebuscar' }).click();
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
    await pc.waitForFunction(
        () => document.title.includes('Trio Demo') || document.title.includes('Cancion'),
    );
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
    await pc
        .getByRole('button', { exact: true, name: '192' })
        .and(pc.locator('[data-active=true]'))
        .waitFor();
    const pedido = pc.waitForRequest(
        (r) => /stream|transcod/i.test(r.url()) && /192/.test(r.url() + (r.postData() ?? '')),
    );
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click();
    await pedido;
    await pc.getByRole('button', { exact: true, name: 'Original' }).click();
});
await paso(pc, '13-ajustes', async () => {
    // La dirección vieja de «Avanzado» lleva a los ajustes de Nazmo.
    await ir(pc, '/settings/avanzados');
    await pc.getByRole('heading', { name: 'Configuración' }).waitFor();
    await pc.locator('main').getByText('Copia de los ajustes').waitFor();
    exige(
        !(await pc.locator('main').getByText('Avanzado', { exact: true }).count()),
        'sigue «Avanzado»',
    );
    await pc.locator('main').getByText('Ecualizador', { exact: true }).click();
    const eq = pc.getByRole('switch', { name: 'Ecualizador' });
    await eq.evaluate((e) => e.click());
    await pc.getByRole('button', { exact: true, name: 'Más graves' }).click();
    await pc.getByText('+6 dB').waitFor();
    await pc.reload();
    await pc.getByText('+6 dB').waitFor();
    await pc.waitForTimeout(700);
    await foto(pc, '13d-ecualizador');
    await eq.evaluate((e) => e.click());
});
await paso(pc, '13e-teclas', async () => {
    await ir(pc, '/settings?p=teclas');
    await pc.getByRole('button', { exact: true, name: 'Tecla para Siguiente' }).click();
    await pc.keyboard.press('n');
    await pc
        .getByRole('button', { exact: true, name: 'Tecla para Siguiente' })
        .filter({ hasText: 'N' })
        .waitFor();
    const sonaba = () =>
        pc.evaluate(() => JSON.parse(localStorage.getItem('nazmo_ultima:admin') || '{}').id);
    await repro(pc).getByRole('button', { exact: true, name: 'Siguiente' }).click();
    await pc.waitForTimeout(1000);
    const antes = await sonaba();
    await pc.locator('h1').first().click();
    if (await pc.evaluate(() => [...document.querySelectorAll('audio')].every((x) => x.paused)))
        await pc.keyboard.press('Space');
    await suena();
    await foto(pc, '13e-teclas');
    await pc.keyboard.press('n');
    await hasta(async () => (await sonaba()) !== antes, 'la tecla nueva no hace nada');
});
await paso(pc, '13f-copia', async () => {
    await ir(pc, '/settings?p=ajustes');
    const bajada = pc.waitForEvent('download');
    await pc.getByText('Guardar una copia').click();
    const ruta = await (await bajada).path();
    await pc.locator('main input[type=file]').setInputFiles({
        buffer: Buffer.from('{"a":1}'),
        mimeType: 'application/json',
        name: 'mala.json',
    });
    await pc.getByText('Ese archivo no es una copia').first().waitFor();
    await pc.locator('main input[type=file]').setInputFiles(ruta);
    await pc.getByRole('dialog').getByRole('button', { name: 'Cargar' }).click();
    await pc.getByText('Ajustes cargados').waitFor();
});
await paso(pc, '13g-sonido', async () => {
    await ir(pc, '/settings?p=sonido');
    await pc.getByRole('button', { exact: true, name: 'Por canción' }).click();
    await pc
        .getByRole('button', { exact: true, name: 'Por canción' })
        .and(pc.locator('[data-active=true]'))
        .waitFor();
    await pc.getByRole('button', { exact: true, name: 'No' }).click();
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
    const apunta = (r) =>
        /stream/.test(r.url()) && pedidas.push(new URL(r.url()).searchParams.get('id'));
    pc.on('request', apunta);
    await pc.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await pc.waitForTimeout(1500);
    pc.off('request', apunta);
    // La primera de la lista es la que no gusta: tiene que empezar por la segunda.
    console.log('no gusta:', c.id, 'siguiente:', otra.id, 'pedidas:', pedidas.join());
    exige(pedidas.includes(otra.id) && !pedidas.includes(c.id), 'suena la que no gusta');
    await fila.click({ button: 'right' });
    await pc.getByText('Quitar «No me gusta»').click();
    await hasta(
        async () => !(await rest(`getSong?id=${c.id}`)).song.userRating,
        'no se puede deshacer',
    );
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
    await pc
        .locator('main')
        .getByRole('button', { exact: true, name: 'Quitar descarga' })
        .waitFor({ timeout: 60000 });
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
    await pc.waitForFunction(() =>
        [...document.querySelectorAll('audio')].some(
            (a) => a.src.startsWith('blob:') && a.currentTime > 1,
        ),
    );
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
    await pc
        .getByText(/Feishin/)
        .first()
        .waitFor();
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
    await deslizar(
        movil,
        movil.locator('main div[role=button]', { hasText: 'Cancion 1' }).nth(1),
        110,
    );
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
    await movil
        .locator('main')
        .getByRole('link', { name: /Ana Prueba|Los Ejemplos|Trio Demo/ })
        .first()
        .click();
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
    await ponerParaRevisar();
    await ir(movil, '/aurral/solicitudes?ver=revisar');
    await movil.getByText('Archivo dañado').waitFor();
    exige(
        await movil.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
        'se sale de la pantalla',
    );
    await foto(movil, '28c-movil-revisar');
    await ir(movil, '/settings?p=fuente');
    await movil.getByText('Cerrar sesión').waitFor();
});
await paso(movil, '29-cerrar-sesion', async () => {
    await movil.getByText('Cerrar sesión').click();
    await movil.getByRole('button', { name: 'Entrar' }).waitFor();
    exige(
        !(await movil.locator('#nazmo-bottom-bar, .media-player').count()),
        'siguen las barras tras cerrar sesión',
    );
});

// Un móvil de verdad: la barra de abajo va siempre pegada, y la página ni se amplía ni se mueve.
const real = await (
    await browser.newContext({
        ...devices['Galaxy S9+'],
        screen: { height: 760, width: 412 },
        viewport: { height: 760, width: 412 },
    })
).newPage();
real.setDefaultTimeout(20000);
const barraPegada = async (donde, page = real) => {
    await page.waitForTimeout(500);
    const m = await page.evaluate(() => {
        window.scrollTo(200, 400);
        const barra = document.querySelector('#nazmo-bottom-bar')?.getBoundingClientRect();
        const { height, scale } = window.visualViewport;
        return { alto: height, barra: barra?.bottom, escala: scale, x: scrollX, y: scrollY };
    });
    exige(
        m.barra !== undefined && Math.abs(m.barra - m.alto) < 2 && !m.x && !m.y && m.escala === 1,
        `barra fuera de sitio (${donde}): ${JSON.stringify(m)}`,
    );
};
await paso(real, '35-barra-pegada', async () => {
    await entrar(real, false);
    for (const ruta of [
        '/',
        '/library',
        '/search',
        '/settings',
        `/playlists/${ids['Viaje largo']}/songs`,
    ]) {
        await ir(real, ruta);
        await barraPegada(ruta);
    }
    // Ampliar con los dedos no hace nada, como en la app.
    const cdp = await real.context().newCDPSession(real);
    await cdp.send('Input.synthesizePinchGesture', { scaleFactor: 2, x: 200, y: 350 });
    await barraPegada('ampliar');
});
await paso(real, '36-teclado', async () => {
    await real.locator('#nazmo-bottom-bar').getByText('Buscar').click();
    const caja = real.getByPlaceholder('¿Qué quieres escuchar?');
    await caja.waitFor();
    await real.waitForTimeout(500);
    exige(
        !(await caja.evaluate((e) => e === document.activeElement)),
        'Buscar abre el teclado solo',
    );
    await caja.click();
    // El teclado encoge lo que se ve: la barra sube con él y se sigue pudiendo escribir.
    await real.setViewportSize({ height: 420, width: 412 });
    await barraPegada('teclado');
    await real.keyboard.type('Cancion');
    exige(
        (await caja.inputValue()) === 'Cancion',
        'se pierde lo que se escribe al salir el teclado',
    );
    await foto(real, '36b-teclado');
    await real.setViewportSize({ height: 760, width: 412 });
    await barraPegada('teclado cerrado');
});
const tumbado = await (
    await browser.newContext({
        ...devices['Galaxy S9+'],
        screen: { height: 360, width: 830 },
        viewport: { height: 360, width: 830 },
    })
).newPage();
tumbado.setDefaultTimeout(20000);
await paso(tumbado, '37-tumbado', async () => {
    await entrar(tumbado, false);
    exige((await tumbado.evaluate(() => innerWidth)) === 830, 'no está tumbado');
    for (const ruta of ['/', '/search', '/settings']) {
        await ir(tumbado, ruta);
        await barraPegada(ruta, tumbado);
    }
});

// Pestaña de antes de actualizar: el archivo de la página ya no existe y se recarga sola.
const vieja = await (
    await browser.newContext({ serviceWorkers: 'block', viewport: { height: 800, width: 1360 } })
).newPage();
vieja.setDefaultTimeout(20000);
await paso(vieja, '38-pestana-vieja', async () => {
    const falta = await vieja.request.get(`${WEB}assets/no-existe-123.js`);
    exige(falta.status() === 404, `un archivo que no existe da ${falta.status()}`);
    exige(falta.headers()['cache-control'] === 'no-store', 'el 404 se queda guardado');
    await entrar(vieja, false);
    let fallidos = 0;
    await vieja.route(/\/assets\/.*\.js/, (r) => {
        if (fallidos > 0) return r.continue();
        fallidos++;
        return r.fulfill({ status: 404 });
    });
    const recarga = vieja.waitForEvent('load');
    await vieja.locator('#left-sidebar').getByRole('link', { name: 'Ajustes' }).click();
    await recarga;
    exige(fallidos === 1, 'no ha pedido ningún archivo');
    await vieja.getByRole('heading', { name: 'Configuración' }).waitFor();
});

// Cuenta recién creada, sin historial ni listas: Inicio no puede salir vacío.
// Sin la parte de sin conexión: atendería ella las peticiones y no se podría simular el fallo de Aurral.
const maite = await (
    await browser.newContext({
        hasTouch: true,
        serviceWorkers: 'block',
        viewport: { height: 812, width: 390 },
    })
).newPage();
maite.setDefaultTimeout(20000);
await paso(maite, '39-cuenta-nueva', async () => {
    const { token } = await (
        await fetch('http://localhost:4533/auth/login', {
            body: JSON.stringify({ password: CLAVE, username: 'admin' }),
            method: 'POST',
        })
    ).json();
    const creada = await fetch('http://localhost:4533/api/user', {
        body: JSON.stringify({ isAdmin: false, name: 'maite', password: CLAVE, userName: 'maite' }),
        headers: { 'X-ND-Authorization': `Bearer ${token}` },
        method: 'POST',
    });
    exige(creada.ok, `no se crea la cuenta: ${creada.status}`);
    let falla = true;
    await maite.route(/made-for-you/, (r) =>
        falla ? r.fulfill({ json: {}, status: 503 }) : r.continue(),
    );
    await entrar(maite, true, 'maite');
    const main = maite.locator('main').first();
    await main
        .getByRole('button', { name: /^Mix de / })
        .first()
        .waitFor();
    exige(
        (await main.getByRole('button', { name: /^Mix de / }).count()) === 3,
        'no hay un mix por artista',
    );
    await main.getByRole('heading', { name: 'Más de Pop' }).waitFor();
    await foto(maite, '39b-sin-listas');
    // Aurral falla: lo dice y deja reintentar.
    await main.getByRole('heading', { name: 'Playlists que te podrían gustar' }).waitFor();
    await main.getByText('Aurral no responde ahora.').waitFor({ timeout: 40000 });
    falla = false;
    await main.getByRole('button', { name: 'Reintentar' }).click();
    await main.getByText('Mix diario 1').waitFor();
    // La lista semanal llega con el usuario delante; la de otra persona no es suya.
    const lista = (nombre, u) =>
        rest(
            `createPlaylist?name=${encodeURIComponent(nombre)}&songId=${canciones[0].id}&songId=${canciones[5].id}`,
            u,
        );
    await lista('Discover Weekly');
    const publica = (await listas()).find((p) => p.name === 'Discover Weekly');
    await rest(`updatePlaylist?playlistId=${publica.id}&public=true`);
    const ajena = maite.waitForResponse((r) => /playlist/.test(r.url()) && r.ok());
    await maite.reload();
    await ajena;
    await main.getByText('Mix diario 1').waitFor();
    await maite.waitForTimeout(1500);
    exige(!(await main.innerText()).includes('Discover Weekly'), 'enseña la lista de otra persona');
    await lista('maite - Discover Weekly', 'maite');
    const suya = (await rest('getPlaylists?', 'maite')).playlists.playlist.find(
        (p) => p.name === 'maite - Discover Weekly',
    );
    await maite.reload();
    const tarjeta = main.getByRole('button', { exact: true, name: 'Discover Weekly' });
    await main.getByText('Música nueva según tus gustos').waitFor();
    exige(!(await main.innerText()).includes('maite - '), 'enseña el usuario delante');
    await tarjeta.last().scrollIntoViewIfNeeded();
    await foto(maite, '39c-con-lista');
    await tarjeta.last().click();
    await maite.waitForURL(new RegExp(`/playlists/${suya.id}/`));
    await main.getByRole('heading', { exact: true, name: 'Discover Weekly' }).waitFor();
    // Se guarda en Tu biblioteca desde sus tres puntos, como cualquier otra, y se puede quitar.
    const barra = maite.locator('#nazmo-bottom-bar');
    const enBiblioteca = async (sale, texto) => {
        await barra.getByRole('link', { name: 'Biblioteca' }).click();
        await main.getByRole('heading', { name: 'Tu biblioteca' }).waitFor();
        await hasta(
            async () => (await main.innerText()).includes('Discover Weekly') === sale,
            texto,
        );
    };
    await enBiblioteca(false, 'sale en Tu biblioteca sin guardarla');
    await barra.getByRole('link', { name: 'Inicio' }).click();
    const tres = main
        .getByText('Música nueva según tus gustos')
        .locator('xpath=ancestor::button/following-sibling::div//button');
    await tres.scrollIntoViewIfNeeded();
    // Con la carátula ya cargada, que es cuando tapaba los tres puntos.
    await main.getByRole('button', { name: 'Discover Weekly' }).last().locator('img').waitFor();
    await maite.waitForTimeout(500);
    await tres.click();
    const menu = await maite.getByRole('menu').boundingBox();
    exige(menu.x >= 0 && menu.x + menu.width <= 390, 'el menú se sale de la pantalla');
    await foto(maite, '39d-menu');
    await maite.getByRole('menuitem', { name: 'Guardar en Tu biblioteca' }).click();
    await maite.getByText('Guardada en Tu biblioteca').waitFor();
    await enBiblioteca(true, 'no se guarda en Tu biblioteca');
    await foto(maite, '39e-guardada');
    const datos = (await rest('getPlaylists?', 'maite')).playlists.playlist.find(
        (p) => p.name === DATOS && p.owner === 'maite',
    );
    exige(
        new RegExp(`^nazmo1.*\\|k:${suya.id}=\\d+,1`).test(datos?.comment ?? ''),
        `la app no lo entendería: ${datos?.comment}`,
    );
    await main.getByRole('button', { name: 'Más opciones' }).first().click();
    await maite.getByRole('menuitem', { name: 'Quitar de Tu biblioteca' }).click();
    await enBiblioteca(false, 'no se quita de Tu biblioteca');
    // Y el administrador ve la suya, no la de maite.
    const jefe = await nueva({ height: 800, width: 1360 });
    await entrar(jefe, false);
    await jefe.locator('main').getByText('Música nueva según tus gustos').waitFor();
    exige(
        !(await jefe.locator('main').first().innerText()).includes('maite'),
        'Inicio enseña la de maite',
    );
    await jefe.locator('#left-sidebar').getByRole('link', { name: 'Biblioteca' }).click();
    await jefe.locator('main').getByText('Para correr').waitFor();
    exige(
        !(await jefe.locator('main').first().innerText()).includes('Discover Weekly'),
        'Tu biblioteca enseña listas semanales',
    );
    await jefe.context().close();
    await rest(`deletePlaylist?id=${publica.id}`);
});

// Con Navidrome lento, al volver a abrir sale enseguida lo de la última vez.
const rapida = await (
    await browser.newContext({ serviceWorkers: 'block', viewport: { height: 800, width: 1360 } })
).newPage();
rapida.setDefaultTimeout(20000);
await paso(rapida, '40-abre-rapido', async () => {
    await entrar(rapida, false);
    const main = rapida.locator('main').first();
    const mix = main.getByRole('button', { name: /^Mix de / }).first();
    await mix.waitFor();
    await rapida.waitForTimeout(1500);
    const copia = await rapida.evaluate(() =>
        Object.entries(localStorage)
            .filter(([k]) => k.startsWith('nazmo_copia:'))
            .map(([, v]) => v)
            .join(' '),
    );
    exige(copia.length > 100, 'no guarda la copia');
    exige(!/[?&](t|s|p|jwt|token)=/.test(copia), 'la copia lleva claves');
    await rapida.route(/:4533\/(api|rest)\//, async (r) => {
        await new Promise((ok) => setTimeout(ok, 6000));
        await r.continue().catch(() => undefined);
    });
    await rapida.reload();
    const t = Date.now();
    await main.getByText('Viaje largo').first().waitFor({ timeout: 4000 });
    await mix.waitFor({ timeout: 4000 });
    console.log('abre en', Date.now() - t, 'ms con Navidrome a 6 s');
    // Y sin copia de otra persona: va por usuario.
    exige(
        await rapida.evaluate(() =>
            Object.keys(localStorage)
                .filter((k) => k.startsWith('nazmo_copia:'))
                .every((k) => k.includes(':admin:')),
        ),
        'la copia no va por usuario',
    );
});

// Como en casa: se entra con https y Navidrome solo tiene http.
const seguro = await (
    await browser.newContext({ ignoreHTTPSErrors: true, viewport: { height: 800, width: 1360 } })
).newPage();
seguro.setDefaultTimeout(20000);
const HTTPS = 'https://localhost:9443/';
await paso(seguro, '30-https', async () => {
    await seguro.goto(HTTPS);
    await seguro.getByLabel('También uso Aurral').check();
    await seguro.locator('form input').first().fill('admin');
    await seguro.locator('input[type=password]').first().fill(CLAVE);
    await seguro.locator('button[type=submit]').click();
    await seguro.locator('main').getByText('Viaje largo').first().click();
    const audio = seguro.waitForResponse(
        (r) => /\/navidrome\/rest\/stream/.test(r.url()) && r.status() < 400,
    );
    await seguro.locator('main').getByRole('button', { exact: true, name: 'Reproducir' }).click();
    await audio;
    await seguro.waitForFunction(() =>
        [...document.querySelectorAll('audio')].some((a) => a.currentTime > 1),
    );
});
await paso(seguro, '31-caduca', async () => {
    await seguro.evaluate(() =>
        localStorage.setItem('nazmo_entrada', String(Date.now() - 31 * 86400000)),
    );
    await seguro.goto(HTTPS);
    await seguro.reload();
    await seguro.getByLabel('Usuario de Aurral').waitFor();
    exige(await seguro.getByLabel('También uso Aurral').isChecked(), 'no se acuerda de Aurral');
});
// El móvil está sonando: la web lo enseña y sigue desde ahí.
const otro = await nueva({ height: 800, width: 1360 });
const luego = await nueva({ height: 812, width: 390 }, true);
await paso(otro, '33-otro-aparato', async () => {
    const sonando = canciones.find((c) => c.artist === 'Ana Prueba' && c.title === 'Cancion 3');
    const visto = await rest(
        `reportPlayback?mediaId=${sonando.id}&mediaType=song&positionMs=20000&state=playing&ignoreScrobble=true`,
    );
    if (visto.status !== 'ok') await rest(`scrobble?id=${sonando.id}&submission=false`);
    const lista = (await rest('getNowPlaying?')).nowPlaying?.entry ?? [];
    console.log(
        'sonando:',
        JSON.stringify(
            lista.map((e) => ({
                min: e.minutesAgo,
                ms: e.positionMs,
                n: e.playerName,
                s: e.state,
                t: e.title,
                u: e.username,
            })),
        ),
    );
    await entrar(otro, false);
    const tarjeta = otro.getByRole('button', { name: 'Seguir aquí' });
    await tarjeta.filter({ hasText: 'Cancion 3' }).waitFor();
    await foto(otro, '33b-tarjeta');
    await tarjeta.click();
    const minimo = lista.find((e) => e.id === sonando.id)?.positionMs ? 18 : 0.5;
    await otro.waitForFunction(
        (s) => [...document.querySelectorAll('audio')].some((a) => !a.paused && a.currentTime > s),
        minimo,
    );
    await tarjeta.waitFor({ state: 'detached' });
    // Se queda en ese segundo (no vuelve al principio) y el reproductor lo enseña.
    await otro.waitForTimeout(2500);
    const seg = await otro.evaluate(() =>
        [...document.querySelectorAll('audio')].map((a) => (a.paused ? -1 : a.currentTime)),
    );
    const texto = await repro(otro).innerText();
    console.log('sigue en:', seg.join(' / '), JSON.stringify(texto.match(/\d:\d\d/g)));
    if (minimo > 1) {
        exige(Math.max(...seg) > 19, `vuelve al principio: ${seg}`);
        exige(
            /0:(2|3)\d/.test(texto.match(/\d:\d\d/)?.[0] ?? ''),
            'el reproductor no enseña el segundo',
        );
    }
    await foto(otro, '33c-siguiendo');
});
await paso(luego, '34-lo-ultimo', async () => {
    const sonando = canciones[0];
    // Ya no suena en ningún lado: ofrece lo último del historial. Lo de otra persona no sale.
    await otro.context().close();
    await luego.route(/getNowPlaying/, (r) =>
        r.fulfill({
            headers: { 'access-control-allow-origin': '*' },
            json: {
                'subsonic-response': {
                    nowPlaying: {
                        entry: [{ ...sonando, playerName: 'Naviamp', username: 'otra' }],
                    },
                    status: 'ok',
                    version: '1.16.1',
                },
            },
        }),
    );
    const ultima = canciones.find((c) => c.artist === 'Trio Demo' && c.title === 'Cancion 1');
    await rest(`scrobble?id=${ultima.id}&submission=true`);
    await entrar(luego, false);
    await luego.getByText('Lo último que escuchaste').waitFor();
    exige(
        (await luego.getByRole('button', { name: 'Seguir aquí' }).innerText()).includes(
            'Cancion 1',
        ),
        'no ofrece la última',
    );
    await foto(luego, '33d-ultima');
});

// El último: después de esto el servidor frena los inicios de sesión.
await paso(seguro, '32-freno', async () => {
    const intentos = await Promise.all(
        Array.from({ length: 25 }, () =>
            seguro.request.post(`${HTTPS}navidrome/auth/login`, {
                data: { password: 'mala', username: 'admin' },
            }),
        ),
    );
    exige(
        intentos.some((r) => r.status() === 429),
        'no frena a quien prueba contraseñas',
    );
    exige(
        (await seguro.request.get(`${HTTPS}navidrome/app/`)).status() === 404,
        'enseña la página de Navidrome',
    );
});

await browser.close();
console.log('Conexiones fuera:', [...externos].join(', ') || 'ninguna');
console.log(fallos.length ? `FALLO\n${fallos.map((f) => `FALLO ${f}`).join('\n')}` : 'OK');
process.exit(fallos.length ? 1 : 0);
