// Aurral de mentira para la prueba automática. Solo contesta lo que usa Nazmo Web.
import { createServer } from 'node:http';

const TOKEN = 'token-de-prueba';
const jobs = [
    ...['cancelled', 'canceled', 'unchanged'].map((status) => ({
        artistName: 'Los Ejemplos',
        id: status,
        jobId: `job-${status}`,
        kind: 'track_download',
        requestedAt: '2026-01-01T00:00:00Z',
        status,
        trackName: `Prueba ${status}`,
    })),
    {
        artistName: 'Los Ejemplos',
        id: 'a',
        jobId: 'job-a',
        kind: 'track_download',
        requestedAt: '2026-01-02T10:00:00Z',
        status: 'failed',
        trackName: 'Descarga rota',
    },
    {
        artistName: 'Ana Prueba',
        id: 'b',
        jobId: 'job-b',
        kind: 'track_download',
        requestedAt: '2026-01-01T10:00:00Z',
        status: 'blocked',
        trackName: 'Para revisar',
    },
];
let revisar = [];
let activo = false;
let fallaUna = true;
let vueltas = 0;
const card = {
    curator: 'Aurral',
    id: 'nuevo',
    name: 'New to You',
    source: 'discovery',
    trackCount: 3,
};
const falta = {
    albumTitle: 'Otro disco',
    artistName: 'Artista Nuevo',
    durationMs: 180000,
    title: 'Tema que falta',
};

const wav = () => {
    const rate = 8000,
        n = rate * 30,
        b = Buffer.alloc(44 + n * 2);
    b.write('RIFF', 0);
    b.writeUInt32LE(36 + n * 2, 4);
    b.write('WAVEfmt ', 8);
    b.writeUInt32LE(16, 16);
    b.writeUInt16LE(1, 20);
    b.writeUInt16LE(1, 22);
    b.writeUInt32LE(rate, 24);
    b.writeUInt32LE(rate * 2, 28);
    b.writeUInt16LE(2, 32);
    b.writeUInt16LE(16, 34);
    b.write('data', 36);
    b.writeUInt32LE(n * 2, 40);
    for (let i = 0; i < n; i++) b.writeInt16LE(Math.sin(i / 4) * 4000, 44 + i * 2);
    return b;
};

createServer(async (req, res) => {
    let body = '';
    for await (const part of req) body += part;
    const data = body ? JSON.parse(body) : {};
    const url = new URL(req.url, 'http://x');
    const send = (value, code = 200) => {
        res.writeHead(code, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify(value));
    };
    const route = `${req.method} ${url.pathname}`;
    console.log(route);
    if (route === 'GET /api/health/bootstrap') return send({ api: { version: 2 } });
    if (route === 'POST /api/auth/login')
        return data.username === 'prueba' && data.password === process.env.CLAVE_PRUEBA
            ? send({
                  expiresAt: Date.now() + 3600000,
                  token: TOKEN,
                  user: { permissions: { addAlbum: true } },
              })
            : send({ error: 'no' }, 401);
    // Revisor de mentira («Para revisar»).
    if (/^\/api\/(canciones|automatico)/.test(url.pathname)) {
        if (!/^Bearer .{40,}/.test(req.headers['x-nd-authorization'] ?? ''))
            return send({ error: 'Vuelve a iniciar sesión' }, 401);
        if (route === 'POST /api/canciones/prueba') {
            revisar = data;
            return send({ ok: true });
        }
        if (url.pathname.startsWith('/api/automatico')) {
            if (route === 'POST /api/automatico/encender') activo = true;
            if (route === 'POST /api/automatico/apagar') {
                if (fallaUna) {
                    fallaUna = false;
                    return send({ error: 'Prueba más tarde' }, 503);
                }
                activo = false;
            }
            return send({ activo, cambiosHoy: 3, maximoDiario: 10 });
        }
        if (route === 'GET /api/canciones') {
            vueltas += 1;
            const buscando = revisar.filter((c) => c.estado === 'buscando');
            if (buscando.length && vueltas > 2) {
                revisar = revisar.filter((c) => c.estado !== 'buscando' || c.id === 'rara');
                revisar.forEach((c) => c.id === 'rara' && (c.estado = 'no_encontrada'));
            }
            return send({ canciones: revisar, pendientes: revisar.length });
        }
        const [, id, accion] =
            /^POST \/api\/canciones\/([^/]+)\/(guardar|rebuscar)$/.exec(route) ?? [];
        const cancion = revisar.find((c) => c.id === id);
        if (!cancion) return send({ error: 'Ya no está en la lista' }, 404);
        if (accion === 'guardar') {
            revisar = revisar.filter((c) => c !== cancion);
            return send({ ok: true });
        }
        vueltas = 0;
        cancion.estado = 'buscando';
        return send({ estado: 'buscando' }, 202);
    }
    if (req.headers.authorization !== `Bearer ${TOKEN}`) return send({ error: 'no' }, 401);
    if (route === 'GET /api/discover/playlists/made-for-you')
        return send({
            discovery: [card],
            mixes: [{ ...card, id: 'mix1', name: 'Daily Mix 1', source: 'mix' }],
        });
    if (route === 'GET /api/discover/playlists/discovery/nuevo')
        return send({
            ...card,
            tracks: [
                { artistName: 'Los Ejemplos', trackName: 'Cancion 1' },
                { artistName: 'Artista Nuevo', trackName: 'Tema que falta' },
                { artistName: 'Artista Nuevo', trackName: 'Otro que falta' },
            ],
        });
    if (route === 'GET /api/search/unified') return send({ tracks: [falta] });
    if (route === 'GET /api/search/playlists') return send({ playlists: [] });
    if (route === 'GET /api/deezer/preview') {
        res.writeHead(200, { 'Content-Type': 'audio/wav' });
        return res.end(wav());
    }
    if (route === 'POST /api/library/downloads/track') {
        jobs.unshift({
            artistName: data.artistName,
            id: `n${jobs.length}`,
            jobId: 'job-n',
            kind: 'track_download',
            requestedAt: new Date().toISOString(),
            status: 'downloading',
            trackName: data.trackName,
        });
        return send({ success: true });
    }
    if (route === 'GET /api/requests') return send(jobs);
    const action = /^POST \/api\/playlists\/jobs\/([^/]+)\/(retry|approve|deny)$/.exec(route);
    if (action) {
        jobs.find((j) => j.jobId === action[1]).status =
            action[2] === 'approve' ? 'complete' : 'searching';
        return send({ success: true });
    }
    return send({ error: 'no existe' }, 404);
}).listen(3001, '0.0.0.0');
