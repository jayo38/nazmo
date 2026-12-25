// Abre la web final en el motor de Safari (iPhone) y en Chromium, entra, busca y pone una canción.
import { execSync } from 'node:child_process';
import { chromium, devices, webkit } from 'playwright';

const CLAVE = process.env.CLAVE_PRUEBA;
let mal = 0;
const mira = (ok, texto) => { console.log(ok ? 'OK' : 'MAL', texto); if (!ok) mal++; };

// Entran con la misma cuenta y el último play para al otro (una sola sesión): cada uno suena y se mide en su turno.
let turno = Promise.resolve();
const enTurno = (hacer) => { const r = turno.then(hacer); turno = r.catch(() => {}); return r; };

const probar = async (nombre, motor, opciones, movil) => {
    const nav = await motor.launch(motor === chromium ? { args: ['--autoplay-policy=user-gesture-required'] } : {});
    const p = await (await nav.newContext({ ...opciones, locale: 'es-ES' })).newPage();
    const errores = [];
    let paso = 'abrir';
    // Safari se queja si la página se cierra a mitad de una descarga: durante la recarga solo se avisa.
    p.on('pageerror', (e) => {
        console.log(nombre, `ERROR en «${paso}»:`, String(e).slice(0, 200), String(e.stack).slice(0, 1500));
        if (paso !== 'recargando') errores.push(`${paso}: ${String(e).slice(0, 200)}`);
    });
    p.on('console', (m) => m.type() === 'error' && console.log(nombre, m.text().slice(0, 200)));
    const foto = (n) => p.screenshot({ path: `/tmp/p/${nombre}-${n}.png` });
    try {
        await p.goto('http://localhost:9180/');
        await p.waitForSelector('#carga', { state: 'detached', timeout: 60000 });
        await p.waitForTimeout(3000);
        await foto(1);
        mira(true, `${nombre}: arranca`);
        if (movil) {
            const toca = async (x, y, ms = 1000) => { await p.touchscreen.tap(x, y); await p.waitForTimeout(ms); };
            paso = 'entrar';
            const entra = p.waitForResponse((r) => r.url().includes('/navidrome/rest/') && r.ok(), { timeout: 30000 }).catch(() => null);
            await toca(100, 126); await p.keyboard.type('admin', { delay: 40 });
            await toca(290, 126); await p.keyboard.type(CLAVE, { delay: 40 }); await p.keyboard.press('Enter');
            mira(await entra, `${nombre}: entra en Navidrome`);
            await p.waitForTimeout(8000); await foto(2);
            paso = 'buscar';
            await toca(140, 620, 2000); await toca(180, 85); await p.keyboard.type('Cancion 1', { delay: 40 });
            await p.waitForTimeout(5000); await foto(3);
            paso = 'sonar';
            const seg = await enTurno(async () => {
                await toca(150, 206, 6000); await foto(4);
                return p.evaluate(() => globalThis.nazmoAudio.posicion());
            });
            console.log(nombre, 'segundos', seg);
            // El WebKit de Linux puede venir sin MP3: ahí solo se avisa.
            if (motor === chromium) mira(seg > 1, `${nombre}: suena`);
            // Lo guardado en el navegador no puede enseñar la contraseña, y al recargar hay que seguir dentro.
            const visto = await p.evaluate(async (clave) => {
                const d = await new Promise((ok) => { const r = indexedDB.open('nazmo-app', 1); r.onsuccess = () => ok(r.result); });
                const g = await new Promise((ok) => { const r = d.transaction('datos').objectStore('datos').get('sqlite'); r.onsuccess = () => ok(r.result); });
                const texto = new TextDecoder('latin1').decode(g.datos ?? g) + JSON.stringify(localStorage) + JSON.stringify(sessionStorage);
                return { cifrada: !!g.iv, clave: texto.includes(clave), sqlite: texto.includes('SQLite format') };
            }, CLAVE);
            mira(visto.cifrada && !visto.clave && !visto.sqlite, `${nombre}: contraseña cifrada ${JSON.stringify(visto)}`);
            const sigue = p.waitForResponse((r) => r.url().includes('/navidrome/rest/') && r.ok(), { timeout: 30000 }).catch(() => null);
            paso = 'recargando'; await p.reload({ waitUntil: 'commit' }); paso = 'reabierta';
            mira(await sigue, `${nombre}: al reabrir sigue dentro`);
            await p.waitForTimeout(4000); await foto(5);
        }
        mira(errores.length === 0, `${nombre}: sin errores ${errores.join(' | ')}`);
    } catch (e) { mira(false, `${nombre}: ${e}`); await foto('mal').catch(() => {}); }
    await nav.close();
};

const iphone = { ...devices['iPhone 14'] }; delete iphone.defaultBrowserType;
await Promise.all([
    probar('safari-movil', webkit, iphone, true),
    probar('chrome-movil', chromium, iphone, true),
    probar('safari-pc', webkit, { viewport: { width: 1366, height: 800 } }, false),
]);
// Una sola visita con conexión y después el servidor apagado: tiene que abrir igual, con la sesión puesta.
const visitas = await Promise.all([['safari', webkit], ['chrome', chromium]].map(async ([nombre, motor]) => {
    const nav = await motor.launch(); const c = await nav.newContext({ ...iphone, locale: 'es-ES' }); const p = await c.newPage();
    await p.goto('http://localhost:9180/');
    await p.waitForSelector('#carga', { state: 'detached', timeout: 60000 });
    const guardada = await p.evaluate(() => Promise.race([navigator.serviceWorker.ready.then(() => true), new Promise((ok) => setTimeout(() => ok(false), 60000))]));
    mira(guardada, `${nombre}: se guarda en la primera visita`);
    // La pestaña se deja abierta: al cerrar la última, el navegador de prueba borra lo guardado.
    return { nombre, nav, c };
}));
execSync('docker stop -t 2 nazmo-web-app');
for (const { nombre, nav, c } of visitas) {
    const p = await c.newPage();
    try {
        await p.goto('http://localhost:9180/');
        await p.waitForSelector('#carga', { state: 'detached', timeout: 45000 }); await p.waitForTimeout(3000);
        await p.screenshot({ path: `/tmp/p/sin-red-${nombre}.png` });
        mira(true, `${nombre}: abre sin servidor`);
    } catch (e) { mira(false, `${nombre}: abre sin servidor ${String(e).slice(0, 300)}`); }
    await nav.close();
}
execSync('docker start nazmo-web-app');
process.exit(mal ? 1 : 0);
