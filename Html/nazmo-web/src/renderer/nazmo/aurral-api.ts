import { useQuery } from '@tanstack/react-query';
import { useEffect, useState, useSyncExternalStore } from 'react';

// Aurral va por /aurral/ en la misma dirección de Nazmo Web (lo reenvía nginx).
// Cada persona entra con su cuenta; aquí solo se guarda la sesión, nunca la contraseña.
const BASE = 'aurral';
const KEY = 'nazmo_aurral_sesion';
const API_VERSION = 2;

export interface AurralPlaylist {
    count: null | number;
    curator: null | string;
    id: string;
    imageUrl: null | string;
    name: string;
    provider: string;
}

export interface AurralRequest {
    artistName: string;
    awaitingReview: boolean;
    id: string;
    imageUrl: null | string;
    jobIds: string[];
    state: RequestState;
    title: string;
}

export interface AurralTrack {
    albumMbid?: string;
    albumName?: string;
    artistMbid?: string;
    artistName: string;
    durationMs?: number;
    imageUrl: null | string;
    inLibrary: boolean;
    key: string;
    title: string;
    trackMbid?: string;
}

export type RequestState = 'available' | 'downloading' | 'failed' | 'idle' | 'review';

type Json = Record<string, any>;

interface Session {
    expiresAt: number;
    permissions: Record<string, boolean>;
    token: string;
    username: string;
}

const listeners = new Set<() => void>();
let session: null | Session | undefined;

const getSession = (): null | Session => {
    if (session === undefined) {
        try {
            session = JSON.parse(localStorage.getItem(KEY) || 'null') as null | Session;
        } catch {
            session = null;
        }
    }
    if (session && session.expiresAt <= Date.now() + 30_000) session = null;
    return session ?? null;
};

const setSession = (value: null | Session) => {
    session = value;
    if (value) localStorage.setItem(KEY, JSON.stringify(value));
    else localStorage.removeItem(KEY);
    listeners.forEach((listener) => listener());
};

export const useAurralSession = () =>
    useSyncExternalStore((listener) => {
        listeners.add(listener);
        return () => listeners.delete(listener);
    }, getSession);

export const logoutAurral = () => setSession(null);

export class AurralError extends Error {
    constructor(public status: number) {
        super(
            status === 401
                ? 'Vuelve a conectar con Aurral'
                : status === 403
                  ? 'Tu cuenta de Aurral no tiene permiso'
                  : 'Aurral no responde',
        );
    }
}

export const aurralFetch = async (path: string, init: RequestInit = {}) => {
    const token = getSession()?.token;
    const response = await fetch(`${BASE}${path}`, {
        ...init,
        headers: {
            ...(init.body ? { 'Content-Type': 'application/json' } : {}),
            ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
    });
    if (response.status === 401 && token) setSession(null);
    if (!response.ok) throw new AurralError(response.status);
    return response;
};

const get = async (path: string, signal?: AbortSignal) =>
    (await aurralFetch(path, { signal })).json() as Promise<any>;
const post = async (path: string, body: Json = {}) => {
    const response = await aurralFetch(path, { body: JSON.stringify(body), method: 'POST' });
    return response.json().catch(() => ({})) as Promise<Json>;
};

const text = (value: unknown) =>
    typeof value === 'string' && value.trim() ? value.trim() : undefined;
const list = (value: unknown): Json[] => (Array.isArray(value) ? value : []);

export const loginAurral = async (username: string, password: string) => {
    const data = await post('/api/auth/login', { password, username });
    if (!text(data.token)) throw new AurralError(401);
    setSession({
        expiresAt: Number(data.expiresAt) || Date.now() + 86_400_000,
        permissions: (data.user?.permissions as Record<string, boolean>) ?? {},
        token: data.token,
        username,
    });
};

/** true si quien instaló Nazmo Web puso AURRAL_URL y Aurral contesta. */
export const useAurralAvailable = () =>
    useQuery({
        queryFn: async ({ signal }) => {
            try {
                const response = await fetch(`${BASE}/api/health/bootstrap`, { signal });
                if (!response.ok) return false;
                const data = (await response.json()) as Json;
                return data?.api?.version === API_VERSION;
            } catch {
                return false;
            }
        },
        queryKey: ['aurral', 'disponible'],
        retry: false,
        staleTime: 5 * 60_000,
    }).data === true;

const PROVIDER = /^[a-z-]+$/;

const toPlaylist = (row: Json, provider?: string): AurralPlaylist | null => {
    const source = text(row.provider) ?? text(row.source) ?? provider;
    const id = row.id == null ? undefined : text(String(row.id));
    const name = text(row.name);
    if (!source || !PROVIDER.test(source) || !id || !name || row.trackCount === 0) return null;
    return {
        count: typeof row.trackCount === 'number' ? row.trackCount : null,
        curator: text(row.curator) ?? null,
        id,
        imageUrl: text(row.artworkUrl) ?? text(row.coverUrl) ?? null,
        name,
        provider: source,
    };
};

const toPlaylists = (rows: Json[]) => {
    const seen = new Set<string>();
    return rows
        .map((row) => toPlaylist(row))
        .filter((p): p is AurralPlaylist => {
            if (!p || seen.has(`${p.provider}/${p.id}`)) return false;
            seen.add(`${p.provider}/${p.id}`);
            return true;
        });
};

const toTrack = (row: Json, index: number): AurralTrack | null => {
    const title = text(row.title) ?? text(row.trackName);
    const artistName = text(row.artistName);
    if (!title || !artistName) return null;
    return {
        albumMbid: text(row.albumMbid),
        albumName: text(row.albumTitle) ?? text(row.albumName),
        artistMbid: text(row.artistMbid),
        artistName,
        durationMs: Number(row.durationMs) > 0 ? Math.round(Number(row.durationMs)) : undefined,
        imageUrl: text(row.coverUrl) ?? text(row.artworkUrl) ?? null,
        inLibrary: row.inLibrary === true,
        key: `${index}:${title}|${artistName}`,
        title,
        trackMbid: text(row.trackMbid),
    };
};

const tracks = (rows: Json[]) =>
    rows.map(toTrack).filter((track): track is AurralTrack => track !== null);

const playlistPath = (provider: string, id: string) =>
    `/api/discover/playlists/${encodeURIComponent(provider)}/${encodeURIComponent(id)}`;

export const aurralApi = {
    forYou: async (signal?: AbortSignal) => {
        const data = await get('/api/discover/playlists/made-for-you', signal);
        return toPlaylists([...list(data.discovery), ...list(data.mixes)]);
    },
    playlist: async (provider: string, id: string, signal?: AbortSignal) => {
        const data = await get(playlistPath(provider, id), signal);
        return {
            playlist: toPlaylist(data, provider),
            saved: Boolean(text(data.libraryPlaylistId)),
            tracks: tracks(list(data.tracks).slice(0, 500)),
        };
    },
    preview: (track: Pick<AurralTrack, 'artistName' | 'durationMs' | 'title'>) => {
        const query = new URLSearchParams({ artist: track.artistName, track: track.title });
        if (track.durationMs) query.set('durationMs', String(track.durationMs));
        return `/api/deezer/preview?${query}`;
    },
    request: (track: AurralTrack) =>
        post('/api/library/downloads/track', {
            albumMbid: track.albumMbid,
            albumName: track.albumName,
            artistMbid: track.artistMbid,
            artistName: track.artistName,
            durationMs: track.durationMs,
            trackMbid: track.trackMbid,
            trackName: track.title,
        }),
    requestAction: async (jobIds: string[], action: 'approve' | 'deny' | 'retry') => {
        const results = await Promise.allSettled(
            jobIds.map((id) => post(`/api/playlists/jobs/${encodeURIComponent(id)}/${action}`)),
        );
        const failed = results.find((r) => r.status === 'rejected');
        if (failed && results.every((r) => r.status === 'rejected')) throw failed.reason;
    },
    requests: async (signal?: AbortSignal) => {
        const rows = list(await get('/api/requests', signal));
        return rows
            .filter(
                (row) =>
                    row.id != null &&
                    (row.albumMbid || KINDS.has(row.kind)) &&
                    !CANCELLED.has(String(row.status ?? '').toLowerCase()),
            )
            .slice(0, 200)
            .map(toRequest)
            .sort((a, b) => b.at - a.at);
    },
    review: (jobId: string) => `/api/playlists/staging-stream/${encodeURIComponent(jobId)}`,
    save: (provider: string, id: string) => post(`${playlistPath(provider, id)}/library`),
    searchPlaylists: async (query: string, signal?: AbortSignal) =>
        toPlaylists(
            list(
                (await get(`/api/search/playlists?q=${encodeURIComponent(query)}`, signal))
                    .playlists,
            ),
        ),
    searchTracks: async (query: string, signal?: AbortSignal) =>
        tracks(
            list(
                (await get(`/api/search/unified?q=${encodeURIComponent(query)}&limit=24`, signal))
                    .tracks,
            ),
        ),
};

const KINDS = new Set([
    'album_download',
    'album_grab',
    'album_requested',
    'playlist_import',
    'track_download',
]);

// Al renovar sus listas, Aurral cancela lo que seguía en cola: no es un fallo ni hay nada que hacer.
const CANCELLED = new Set(['canceled', 'cancelled']);

// Mismos estados que la app; lo desconocido queda en «Revisar».
const STATES: Record<string, RequestState> = {
    added: 'available',
    adding: 'downloading',
    available: 'available',
    complete: 'available',
    completed: 'available',
    downloaded: 'available',
    downloading: 'downloading',
    failed: 'failed',
    importing: 'downloading',
    inlibrary: 'downloading',
    moving: 'downloading',
    pending: 'downloading',
    processing: 'downloading',
    queued: 'downloading',
    saved: 'downloading',
    searching: 'downloading',
    // Buscó una versión mejor y no la había: la canción ya está.
    unchanged: 'available',
    unreleased: 'downloading',
};

const requestState = (status: unknown): RequestState =>
    STATES[String(status ?? '').toLowerCase()] ?? 'review';

const toRequest = (row: Json): AurralRequest & { at: number } => {
    const jobIds = [
        ...(Array.isArray(row.jobIds) ? row.jobIds : []),
        ...(row.jobId ? [row.jobId] : []),
    ].map(String);
    return {
        artistName:
            text(row.artistName) ?? (row.kind === 'playlist_import' ? 'Playlist' : 'Aurral'),
        at: Date.parse(row.requestedAt) || 0,
        awaitingReview: row.status === 'blocked',
        id: String(row.id),
        imageUrl: text(row.albumMbid)
            ? `/api/artists/release-group/${row.albumMbid}/cover/image?artistName=${encodeURIComponent(
                  text(row.artistName) ?? '',
              )}&albumTitle=${encodeURIComponent(text(row.albumName) ?? '')}`
            : null,
        jobIds: row.canControl === false ? [] : [...new Set(jobIds)],
        state: requestState(row.status),
        title:
            text(row.trackName) ??
            text(row.title) ??
            text(row.albumName) ??
            text(row.artistName) ??
            'Solicitud',
    };
};

const EXACT: Record<string, string> = {
    'Deep Cuts': 'Joyas ocultas',
    'New Releases': 'Novedades de tus artistas',
    'New to You': 'Nuevo para ti',
    'On Repeat': 'Lo que más repites',
    Rediscover: 'Redescubre',
    Rewind: 'Vuelta atrás',
    Unplayed: 'Sin escuchar',
};

/** Aurral nombra sus mezclas en inglés; las conocidas salen en español, como en la app. */
export const spanishName = ({ name, provider }: Pick<AurralPlaylist, 'name' | 'provider'>) => {
    if (provider !== 'discovery' && provider !== 'mix') return name;
    if (EXACT[name]) return EXACT[name];
    if (name.startsWith('Daily Mix ')) return `Mix diario ${name.slice(10)}`;
    if (name.startsWith('Best of ')) return `Lo mejor de ${name.slice(8)}`;
    if (name.endsWith(' Radio')) return `Radio de ${name.slice(0, -6)}`;
    return name;
};

const blobs = new Map<string, Promise<string>>();

/** Las carátulas propias de Aurral necesitan la sesión: se piden con ella. Las de fuera, directas. */
export const useAurralImage = (url: null | string) => {
    const [src, setSrc] = useState<null | string>(null);
    useEffect(() => {
        let alive = true;
        setSrc(null);
        if (!url) return undefined;
        if (!url.startsWith('/') || url.startsWith('//')) {
            setSrc(url);
            return undefined;
        }
        if (!blobs.has(url)) {
            const pending = aurralFetch(url)
                .then((response) => response.blob())
                .then((blob) => URL.createObjectURL(blob));
            pending.catch(() => blobs.delete(url));
            blobs.set(url, pending);
        }
        blobs
            .get(url)!
            .then((value) => alive && setSrc(value))
            .catch(() => undefined);
        return () => {
            alive = false;
        };
    }, [url]);
    return src;
};
