import { useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useSyncExternalStore } from 'react';

import { isWeeklyMix, pickWeekly } from './nazmo-mixes';
import { useSaveSnapshot, useSnapshot } from './nazmo-snapshot';

import { api } from '/@/renderer/api';
import { queryKeys } from '/@/renderer/api/query-keys';
import { playlistsQueries } from '/@/renderer/features/playlists/api/playlists-api';
import { queryClient } from '/@/renderer/lib/react-query';
import { getServerById, useCurrentServer } from '/@/renderer/store';
import { logger } from '/@/renderer/utils/logger';
import {
    Playlist,
    PlaylistListResponse,
    PlaylistListSort,
    SortOrder,
} from '/@/shared/types/domain-types';

// «Recientes» compartido con la app: va en el comentario de la playlist privada «Nazmo · datos» de
// Navidrome. Mismo formato que ForkCloud en la app (ForkRecentUse.kt): "nazmo1|s:id=hora|r:id=veces|…".
// La web solo cambia «s» (último uso) y «r» (veces de cada radio); lo demás se devuelve igual.
export const DATA_NAME = 'Nazmo · datos';
export const LIKED_NAME = 'Canciones que te gustan';
const MAGIC = 'nazmo1';
const MAX_USED = 60;

interface Cloud {
    hidden: Record<string, number>;
    kept: Set<string>;
    pins: string[];
    radios: Set<string>;
    used: Record<string, number>;
}

/** Lo de este navegador: horas vistas y veces que aún no se han podido guardar en Navidrome. */
interface Local {
    pending: Record<string, number>;
    used: Record<string, number>;
}

type Server = { id: string; userId: null | string; username: string };

const EMPTY: Local = { pending: {}, used: {} };
const listeners = new Set<() => void>();
const cache = new Map<string, Local>();

const storageKey = (server: Server) => `nazmo_uso:${server.id}:${server.username}`;

const readLocal = (server: null | Server): Local => {
    if (!server) return EMPTY;
    const key = storageKey(server);
    let local = cache.get(key);
    if (!local) {
        try {
            local = { ...EMPTY, ...JSON.parse(localStorage.getItem(key) || '{}') } as Local;
        } catch {
            local = EMPTY;
        }
        cache.set(key, local);
    }
    return local;
};

const writeLocal = (server: Server, local: Local) => {
    cache.set(storageKey(server), local);
    localStorage.setItem(storageKey(server), JSON.stringify(local));
    listeners.forEach((listener) => listener());
};

const subscribe = (listener: () => void) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
};

const split = (part: string) => {
    const colon = part.indexOf(':');
    const equal = part.indexOf('=', colon);
    if (colon < 0 || equal < 0) return null;
    return {
        key: part.slice(colon + 1, equal),
        kind: part.slice(0, colon),
        value: part.slice(equal + 1),
    };
};

const newest = (used: Record<string, number>) =>
    Object.entries(used)
        .sort((a, b) => b[1] - a[1])
        .slice(0, MAX_USED);

const isOurs = (comment: null | string) => comment === MAGIC || comment?.startsWith(`${MAGIC}|`);

const parse = (comment: null | string): Cloud => {
    const cloud: Cloud = { hidden: {}, kept: new Set(), pins: [], radios: new Set(), used: {} };
    if (!comment || !isOurs(comment)) return cloud;
    for (const part of comment.split('|').slice(1)) {
        const item = split(part);
        if (!item) continue;
        const { key, kind, value } = item;
        if (kind === 's' && Number(value)) cloud.used[key] = Number(value);
        else if (kind === 'r') cloud.radios.add(key);
        else if (kind === 'h' && Number(value)) cloud.hidden[key] = Number(value);
        else if (kind === 'k' && value.split(',')[1] === '1') cloud.kept.add(key);
        else if (kind === 'p') cloud.pins = value.split(',').filter(Boolean);
    }
    return cloud;
};

const mergeUsed = (a: Record<string, number>, b: Record<string, number>) => {
    const next = { ...a };
    for (const [id, at] of Object.entries(b)) next[id] = Math.max(next[id] ?? 0, at);
    return next;
};

/** Mete el uso de este navegador en el comentario, sin tocar lo que guarda la app. */
const update = (comment: null | string, local: Local) => {
    const used = newest(mergeUsed(parse(comment).used, local.used));
    const rest = (comment ?? '')
        .split('|')
        .slice(1)
        .filter((part) => !part.startsWith('s:'))
        .map((part) => {
            const item = split(part);
            const plays = item?.kind === 'r' ? local.pending[item.key] : 0;
            return item && plays ? `r:${item.key}=${(Number(item.value) || 0) + plays}` : part;
        });
    return [MAGIC, ...used.map(([id, at]) => `s:${id}=${at}`), ...rest].join('|');
};

const isMine = (playlist: Playlist, server: Server) =>
    (Boolean(server.userId) && playlist.ownerId === server.userId) ||
    playlist.owner?.toLowerCase() === server.username.toLowerCase();

const findData = (items: Playlist[], server: Server) =>
    items.find((playlist) => playlist.name === DATA_NAME && isMine(playlist, server));

/** Lee los datos, los cambia y los guarda. `change` devuelve `null` si no hay nada que cambiar. */
const rewrite = async (server: Server, change: (comment: null | string) => null | string) => {
    const apiClientProps = { serverId: server.id };
    // Siempre se lee antes de escribir: otro aparato puede haber guardado algo.
    const list = await api.controller.getPlaylistList({
        apiClientProps,
        query: { sortBy: PlaylistListSort.NAME, sortOrder: SortOrder.ASC, startIndex: 0 },
    });
    if (!list) throw new Error('sin lista de playlists');
    const data = findData(list.items, server);
    // Un formato que no conocemos no se pisa.
    if (data?.description && !isOurs(data.description)) return false;

    const comment = change(data?.description ?? null);
    if (comment === null) return false;
    if (data) {
        await api.controller.updatePlaylist({
            apiClientProps,
            body: {
                comment,
                name: data.name,
                ownerId: data.ownerId ?? undefined,
                public: data.public ?? false,
            },
            query: { id: data.id },
        });
    } else {
        await api.controller.createPlaylist({
            apiClientProps,
            body: { comment, name: DATA_NAME, public: false },
        });
    }
    return true;
};

const REVIEW = 'u:revisar=';

/** Deja la dirección del revisor («u:revisar=…») en los datos compartidos, para que la app no la pida. */
const withReview = (comment: null | string, address: string) => {
    const parts = (comment ?? MAGIC).split('|');
    const saved = parts.find((part) => part.startsWith(REVIEW))?.slice(REVIEW.length) ?? '';
    const next = encodeURIComponent(address);
    // La de https sirve también fuera de casa: no se cambia por una de http.
    if (saved === next || (saved.startsWith('https') && !next.startsWith('https'))) return null;
    return [...parts.filter((part) => !part.startsWith(REVIEW)), `${REVIEW}${next}`].join('|');
};

/** Marca «Guardar en Tu biblioteca» con el formato de la app: «k:id=hora,1», o «,0» al quitarla. */
const withKept = (comment: null | string, id: string, keep: boolean) => {
    const parts = (comment ?? MAGIC).split('|').filter((part) => !part.startsWith(`k:${id}=`));
    return [...parts, `k:${id}=${Date.now()},${keep ? 1 : 0}`].join('|');
};

const push = async (server: Server) => {
    const sent = readLocal(server);
    if (Object.keys(sent.pending).length === 0) return;
    if (!(await rewrite(server, (comment) => update(comment, sent)))) return;

    // Lo que se haya puesto mientras se guardaba sigue pendiente.
    const now = readLocal(server);
    const pending: Record<string, number> = {};
    for (const [id, count] of Object.entries(now.pending)) {
        const left = count - (sent.pending[id] ?? 0);
        if (left > 0) pending[id] = left;
    }
    writeLocal(server, { pending, used: now.used });
    queryClient.invalidateQueries({ queryKey: queryKeys.playlists.list(server.id) });
};

let queue: Promise<void> = Promise.resolve();
const flush = (server: Server) => {
    queue = queue
        .then(() => push(server))
        .catch((error) => logger.warn('Recientes: se guardará más tarde', { error: `${error}` }));
};

export const shareReviewAddress = (serverId: string, address: string) => {
    const server = getServerById(serverId);
    if (!server) return;
    queue = queue
        .then(async () => {
            await rewrite(server, (comment) => withReview(comment, address));
        })
        .catch((error) => logger.warn('Revisor: no se ha guardado', { error: `${error}` }));
};

export const keepInLibrary = (serverId: string, playlistId: string, keep: boolean) => {
    const server = getServerById(serverId);
    if (!server) return Promise.resolve(false);
    const saved = queue
        .then(() => rewrite(server, (comment) => withKept(comment, playlistId, keep)))
        .catch((error) => {
            logger.warn('Tu biblioteca: no se ha guardado', { error: `${error}` });
            return false;
        });
    queue = saved.then(() => undefined);
    return saved.then(async (ok) => {
        await queryClient.invalidateQueries({ queryKey: queryKeys.playlists.list(server.id) });
        return ok;
    });
};

/** Se ha puesto una playlist: apuntarla y guardarla en Navidrome, como hace la app. */
export const markPlaylistPlayed = (serverId: string | undefined, playlistId: string) => {
    const server = getServerById(serverId);
    if (!server) return;
    const local = readLocal(server);
    writeLocal(server, {
        pending: { ...local.pending, [playlistId]: (local.pending[playlistId] ?? 0) + 1 },
        used: Object.fromEntries(newest({ ...local.used, [playlistId]: Date.now() })),
    });
    flush(server);
};

/** Al entrar, guarda lo que quedara pendiente de otra vez. */
export const useRetryRecents = () => {
    const server = useCurrentServer();
    const serverId = server?.id;
    useEffect(() => {
        const current = getServerById(serverId);
        if (current) flush(current);
    }, [serverId, server?.username]);
};

const isFingerprint = (name: string) =>
    name
        .toLowerCase()
        .replace(/[^\p{L}]/gu, '')
        .includes('sonicfingerprint');

/** Playlists como las enseña la app: «Recientes», Tu biblioteca y sus fijadas. */
export const useNazmoPlaylists = () => {
    const server = useCurrentServer();
    const local = useSyncExternalStore(subscribe, () => readLocal(server));
    const options = playlistsQueries.list({
        query: {
            sortBy: PlaylistListSort.UPDATED_AT,
            sortOrder: SortOrder.DESC,
            startIndex: 0,
        },
        serverId: server?.id || '',
    });
    const snapshot = useSnapshot<PlaylistListResponse>('listas', options.queryKey);
    const query = useQuery({
        ...options,
        ...snapshot.initial,
        enabled: Boolean(server?.id),
        // Para ver lo que se pone en la app sin recargar la página.
        refetchInterval: 60_000,
        refetchOnMount: 'always',
        refetchOnWindowFocus: 'always',
    });
    useSaveSnapshot(snapshot, query);
    const items = query.data?.items;

    const lists = useMemo(() => {
        const all = items ?? [];
        const cloud = parse((server && findData(all, server)?.description) || null);
        const used = mergeUsed(cloud.used, local.used);
        const at = (playlist: Playlist) => used[playlist.id] ?? 0;
        const pin = (playlist: Playlist) => {
            const index = cloud.pins.indexOf(playlist.id);
            return index < 0 ? Number.MAX_SAFE_INTEGER : index;
        };
        const weekly = pickWeekly(all, server?.username ?? '');
        const own = new Set(weekly.map(({ playlist }) => playlist.id));
        // Radios y semanales: en Tu biblioteca solo si se han guardado.
        const optional = (p: Playlist) => cloud.radios.has(p.id) || own.has(p.id);
        const visible = all
            // Un administrador recibe también las semanales de los demás: fuera.
            .filter((p) => !isWeeklyMix(p) || own.has(p.id))
            .filter((p) => p.name !== DATA_NAME && p.name !== LIKED_NAME && !isFingerprint(p.name))
            .sort((a, b) => at(b) - at(a));
        const recent = visible.filter((p) => at(p) > 0);
        return {
            kept: (playlist: Playlist) => cloud.kept.has(playlist.id),
            library: visible
                .filter((p) => !optional(p) || cloud.kept.has(p.id))
                .sort((a, b) => pin(a) - pin(b)),
            likedAt: used[all.find((p) => p.name === LIKED_NAME)?.id ?? ''] ?? 0,
            likedId: all.find((p) => p.name === LIKED_NAME)?.id,
            optional,
            pin,
            pinned: (playlist: Playlist) => cloud.pins.includes(playlist.id),
            recent: (recent.length > 0 ? recent : visible).filter(
                (p) => !cloud.hidden[p.id] || cloud.hidden[p.id] < at(p),
            ),
            searchable: visible.filter((p) => !cloud.radios.has(p.id) || cloud.kept.has(p.id)),
            usedAt: at,
            weekly,
        };
    }, [items, local, server]);

    return { ...query, ...lists };
};
