import { useEffect, useSyncExternalStore } from 'react';
import { useLocation } from 'react-router';

import { useCurrentServerId } from '/@/renderer/store';

// Cuándo se abrió o se puso cada playlist en este navegador (para «Recientes»).
const KEY = 'nazmo_recientes';
const listeners = new Set<() => void>();
const EMPTY: Record<string, number> = {};
let cache: null | Record<string, number> = null;

const read = (): Record<string, number> => {
    if (cache) return cache;
    try {
        cache = JSON.parse(localStorage.getItem(KEY) || '{}') as Record<string, number>;
    } catch {
        cache = EMPTY;
    }
    return cache;
};

export const markRecent = (serverId: string, playlistId: string) => {
    const next = Object.entries({ ...read(), [`${serverId}:${playlistId}`]: Date.now() })
        .sort((a, b) => b[1] - a[1])
        .slice(0, 200);
    cache = Object.fromEntries(next);
    localStorage.setItem(KEY, JSON.stringify(cache));
    listeners.forEach((listener) => listener());
};

const subscribe = (listener: () => void) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
};

export const useRecentStamps = () => useSyncExternalStore(subscribe, read);

/** Ordena por uso reciente; las que nunca se han abierto conservan su orden, detrás. */
export const sortByRecent = <T extends { id: string }>(
    items: T[],
    stamps: Record<string, number>,
    serverId: string,
) =>
    [...items].sort(
        (a, b) => (stamps[`${serverId}:${b.id}`] ?? 0) - (stamps[`${serverId}:${a.id}`] ?? 0),
    );

export const useTrackRecentPlaylists = () => {
    const { pathname } = useLocation();
    const serverId = useCurrentServerId();

    useEffect(() => {
        const id = /^\/playlists\/([^/]+)\/songs/.exec(pathname)?.[1];
        if (id && serverId) markRecent(serverId, decodeURIComponent(id));
    }, [pathname, serverId]);
};
