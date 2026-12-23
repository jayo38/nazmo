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

const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
const nueva = async (viewport) => {
    const page = await (await browser.newContext({ viewport })).newPage();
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
const entrar = async (page) => {
    await page.goto(WEB);
    await page.locator('input[type=password]').waitFor();
    await page.locator('form input').first().fill('admin');
    await page.locator('input[type=password]').fill(CLAVE);
    await page.locator('button[type=submit]').click();
    await page.getByRole('heading', { name: 'Inicio' }).waitFor();
    await page.getByText('Para correr').first().waitFor();
};

const pc = await nueva({ height: 800, width: 1360 });
await paso(pc, '01-inicio', async () => {
    await entrar(pc);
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
    await pc.getByText('5 canciones').waitFor();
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
    await pc.getByRole('button', { name: 'Siguiente' }).first().click({ timeout: 5000 });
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
    await pc.getByPlaceholder('Usuario de Aurral').fill('prueba');
    await pc.getByPlaceholder('Contraseña de Aurral').fill(CLAVE);
    await pc.getByRole('button', { name: 'Conectar' }).click();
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
await paso(pc, '10-album', async () => {
    await ir(pc, '/library/albums');
    await pc.getByText('Primer disco').first().click();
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
    await rest(`star?id=${canciones[0].id}`);
    await ir(pc, '/favorites');
    await pc.getByText('1 canción').waitFor();
});
await paso(pc, '12b-artista-me-gusta', async () => {
    await ir(pc, `/library/album-artists/${canciones[0].artistId}`);
    await pc.getByText('Canciones que te gustan').click();
    await pc.getByText('1 canción').waitFor();
});
await paso(pc, '13a-ajustes', async () => {
    await ir(pc, '/settings');
    await pc.getByText('Fundido entre canciones', { exact: true }).waitFor();
    await pc.getByRole('button', { exact: true, name: '192' }).click();
    await pc.getByRole('button', { exact: true, name: '192' }).and(pc.locator('[data-active=true]')).waitFor();
    const pedido = pc.waitForRequest((r) => /stream|transcod/i.test(r.url()) && /192/.test(r.url() + (r.postData() ?? '')));
    await pc.getByRole('button', { name: 'Siguiente' }).first().click();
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
    await pc.locator('.media-player [role=button]').first().click();
    await pc.waitForTimeout(1500);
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

const movil = await nueva({ height: 812, width: 390 });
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
await paso(movil, '24-movil-reproductor', async () => {
    await movil.locator('.media-player [role=button]').first().click();
    await movil.waitForTimeout(1500);
});

await paso(movil, '25-movil-cola', async () => {
    await movil.locator('button:has(svg)').nth(-3).click();
    await movil.waitForTimeout(800);
});

await paso(movil, '26-movil-album', async () => {
    await movil.goto(WEB);
    await movil.getByText('Primer disco').first().click();
    await movil.getByText('Cancion 3').first().waitFor();
});

await paso(movil, '27-movil-artista', async () => {
    await movil.locator('main').getByRole('link', { name: /Ana Prueba|Los Ejemplos|Trio Demo/ }).first().click();
    await movil.getByRole('heading', { name: 'Álbumes' }).waitFor();
});
await paso(movil, '28-movil-ajustes', async () => {
    await movil.locator('#nazmo-bottom-bar').getByRole('link', { name: 'Ajustes' }).click();
    await movil.getByText('Cerrar sesión').waitFor();
});
await paso(movil, '29-cerrar-sesion', async () => {
    await movil.getByText('Cerrar sesión').click();
    await movil.getByRole('button', { name: 'Entrar' }).waitFor();
    exige(!(await movil.locator('#nazmo-bottom-bar, .media-player').count()), 'siguen las barras tras cerrar sesión');
});

await browser.close();
console.log('Conexiones fuera:', [...externos].join(', ') || 'ninguna');
console.log(fallos.length ? `FALLO\n${fallos.map((f) => `FALLO ${f}`).join('\n')}` : 'OK');
process.exit(fallos.length ? 1 : 0);
