import { createStore, del, get, set } from 'idb-keyval';
import { useEffect, useState, useSyncExternalStore } from 'react';

import { api } from '/@/renderer/api';
import { getItemImageUrl } from '/@/renderer/components/item-image/item-image';
import { useSettingsStore } from '/@/renderer/store';
import { toast } from '/@/shared/components/toast/toast';
import { LibraryItem, QueueSong, Song } from '/@/shared/types/domain-types';

// Canciones guardadas en este navegador (IndexedDB) para escucharlas sin conexión.
const store = createStore('nazmo-descargas', 'archivos');
const INDEX = 'indice';
const LOOSE = 'sueltas';

export interface OfflineList {
    ids: string[];
    key: string;
    name: string;
}

interface Index {
    covers: string[];
    lists: OfflineList[];
    sizes: Record<string, number>;
    songs: Record<string, Song>;
}

let index: Index = { covers: [], lists: [], sizes: {}, songs: {} };
type Progress = null | { done: number; key: string; total: number };

let progress = null as Progress;
let snapshot: { index: Index; progress: Progress } = { index, progress };
let queue: Promise<void> = Promise.resolve();
const listeners = new Set<() => void>();
const covers = new Map<string, Promise<string | undefined>>();

const notify = () => {
    snapshot = { index, progress };
    listeners.forEach((listener) => listener());
};

const ready = get<Index>(INDEX, store)
    .then((saved) => {
        if (saved) index = saved;
        notify();
    })
    .catch(() => undefined);

const save = async (next: Index) => {
    index = next;
    notify();
    await set(INDEX, next, store);
};

const subscribe = (listener: () => void) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
};

export const useOffline = () => useSyncExternalStore(subscribe, () => snapshot);

export const hasDownloads = async () => {
    await ready;
    return index.lists.length > 0;
};

const audioKey = (song: Pick<Song, '_serverId' | 'id'>) => `a:${song._serverId}:${song.id}`;
const coverKey = (serverId: string, id: string) => `c:${serverId}:${id}`;

const fetchBlob = async (url: string, kind: 'audio' | 'image') => {
    const response = await fetch(url);
    const blob = await response.blob();
    // Navidrome contesta los errores con un 200 y un texto.
    const bad = /json|xml|html|text/.test(blob.type);
    if (!response.ok || bad || blob.size === 0) throw new Error(`sin ${kind}`);
    return blob;
};

const downloadSong = async (song: Song) => {
    const { transcode } = useSettingsStore.getState().playback;
    const url = await api.controller.getStreamUrl({
        apiClientProps: { serverId: song._serverId },
        query: {
            bitrate: transcode.bitrate,
            format: transcode.format,
            id: song.id,
            transcode: transcode.enabled ?? false,
        },
    });
    const audio = await fetchBlob(url, 'audio');
    await set(audioKey(song), audio, store);

    let nextCovers = index.covers;
    if (song.imageId) {
        const key = coverKey(song._serverId, song.imageId);
        const image = getItemImageUrl({
            id: song.imageId,
            itemType: LibraryItem.SONG,
            serverId: song._serverId,
            type: 'fullScreenPlayer',
        });
        if (image && !index.covers.includes(key)) {
            try {
                await set(key, await fetchBlob(image, 'image'), store);
                nextCovers = [...index.covers, key];
            } catch {
                // Sin carátula también se puede escuchar.
            }
        }
    }
    await save({
        ...index,
        covers: nextCovers,
        sizes: { ...index.sizes, [audioKey(song)]: audio.size },
        songs: { ...index.songs, [audioKey(song)]: song },
    });
};

const addToList = (key: string, name: string, ids: string[]) => {
    const old = index.lists.find((list) => list.key === key);
    const list = { ids: [...new Set([...(old?.ids ?? []), ...ids])], key, name };
    return save({ ...index, lists: [...index.lists.filter((item) => item.key !== key), list] });
};

const run = async (key: string, name: string, songs: Song[]) => {
    await ready;
    void navigator.storage?.persist?.();
    // La página también se guarda, para poder abrirla sin conexión (solo con https).
    if ('caches' in window) {
        void caches
            .open('nazmo-pagina')
            .then((cache) => cache.addAll([window.location.pathname, 'settings.js']))
            .catch(() => undefined);
    }
    const done: string[] = [];
    let failed = 0;
    for (const [position, song] of songs.entries()) {
        progress = { done: position, key, total: songs.length };
        notify();
        try {
            if (!index.songs[audioKey(song)]) await downloadSong(song);
            done.push(audioKey(song));
        } catch (error) {
            failed += 1;
            // Sin sitio no tiene sentido seguir.
            if ((error as Error).name === 'QuotaExceededError') {
                failed += songs.length - position - 1;
                break;
            }
        }
    }
    progress = null;
    if (done.length > 0) await addToList(key, name, done);
    else notify();
    if (failed > 0) {
        toast.error({ message: `No se han podido descargar ${failed} de ${songs.length}` });
    } else {
        toast.success({ message: `Descargado: ${name}` });
    }
};

/** Las descargas van en fila, de una en una. */
export const download = (key: string, name: string, songs: Song[]) => {
    queue = queue.then(() => run(key, name, songs)).catch(() => undefined);
    return queue;
};

export const downloadLoose = (songs: Song[]) => download(LOOSE, 'Canciones sueltas', songs);

const removeFrom = async (key: string, gone: (id: string) => boolean) => {
    await ready;
    const lists = index.lists
        .map((list) =>
            list.key === key ? { ...list, ids: list.ids.filter((id) => !gone(id)) } : list,
        )
        .filter((list) => list.ids.length > 0);
    const used = new Set(lists.flatMap((list) => list.ids));
    const songs = Object.fromEntries(Object.entries(index.songs).filter(([id]) => used.has(id)));
    const sizes = Object.fromEntries(Object.entries(index.sizes).filter(([id]) => used.has(id)));
    const usedCovers = new Set(
        Object.values(songs).map((song) => coverKey(song._serverId, song.imageId ?? '')),
    );
    const dead = [
        ...Object.keys(index.songs).filter((id) => !used.has(id)),
        ...index.covers.filter((id) => !usedCovers.has(id)),
    ];
    await save({ covers: index.covers.filter((id) => usedCovers.has(id)), lists, sizes, songs });
    await Promise.all(dead.map((id) => del(id, store)));
};

export const removeDownload = (key: string) => removeFrom(key, () => true);

export const useOfflineList = (key: string) => {
    const { index: current } = useOffline();
    const list = current.lists.find((item) => item.key === key);
    return {
        list,
        songs: (list?.ids ?? []).map((id) => current.songs[id]).filter(Boolean),
    };
};

export const isDownloaded = (current: Index, song: Song) => Boolean(current.songs[audioKey(song)]);

/**
 * Dirección del archivo guardado: `undefined` mientras se mira y `null` si no está descargado.
 * Se decide una vez por canción, para no cortarla si se descarga mientras suena.
 */
export const useOfflineUrl = (song: QueueSong | undefined) => {
    const [state, setState] = useState<{ id?: string; url: null | string }>({ url: null });
    const uniqueId = song?._uniqueId;
    useEffect(() => {
        if (!song) return undefined;
        let url: null | string = null;
        let alive = true;
        const look = async () => {
            await ready;
            const blob = index.songs[audioKey(song)]
                ? await get<Blob>(audioKey(song), store).catch(() => undefined)
                : undefined;
            if (!alive) return;
            url = blob ? URL.createObjectURL(blob) : null;
            setState({ id: song._uniqueId, url });
        };
        void look();
        return () => {
            alive = false;
            if (url) URL.revokeObjectURL(url);
        };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [uniqueId]);
    return state.id === uniqueId ? state.url : undefined;
};

/** Carátula guardada, si la hay. */
export const useOfflineCover = (serverId: string | undefined, id: null | string) => {
    const { index: current } = useOffline();
    const key = serverId && id ? coverKey(serverId, id) : '';
    const saved = Boolean(key) && current.covers.includes(key);
    const [url, setUrl] = useState<string>();
    useEffect(() => {
        if (!saved) return undefined;
        let alive = true;
        if (!covers.has(key)) {
            covers.set(
                key,
                get<Blob>(key, store).then((blob) =>
                    blob ? URL.createObjectURL(blob) : undefined,
                ),
            );
        }
        void covers.get(key)?.then((value) => alive && setUrl(value));
        return () => {
            alive = false;
        };
    }, [key, saved]);
    return saved ? url : undefined;
};
