import { useCallback, useSyncExternalStore } from 'react';

import { aurralFetch } from './aurral-api';

import { usePlayer } from '/@/renderer/features/player/context/player-context';

// Reproductor aparte para las muestras de 30 segundos; nunca entra en la cola.
type State = { key: null | string; status: 'failed' | 'loading' | 'playing' };

let state: State = { key: null, status: 'loading' };
let audio: HTMLAudioElement | null = null;
let turn = 0;
const listeners = new Set<() => void>();

const setState = (next: State) => {
    state = next;
    listeners.forEach((listener) => listener());
};

export const stopSample = () => {
    turn += 1;
    if (audio) {
        audio.pause();
        if (audio.src.startsWith('blob:')) URL.revokeObjectURL(audio.src);
        audio = null;
    }
    if (state.key) setState({ key: null, status: 'loading' });
};

const start = async (key: string, path: string) => {
    stopSample();
    const mine = turn;
    setState({ key, status: 'loading' });
    try {
        // Una dirección completa es una canción de Navidrome; lo demás, una muestra de Aurral.
        const url = /^https?:/.test(path)
            ? path
            : URL.createObjectURL(await (await aurralFetch(path)).blob());
        if (mine !== turn) return;
        audio = new Audio(url);
        audio.onended = stopSample;
        await audio.play();
        if (mine === turn) setState({ key, status: 'playing' });
    } catch {
        if (mine === turn) setState({ key, status: 'failed' });
    }
};

export const useSample = () => {
    const player = usePlayer();
    const current = useSyncExternalStore(
        (listener) => {
            listeners.add(listener);
            return () => listeners.delete(listener);
        },
        () => state,
    );
    const toggle = useCallback(
        (key: string, path: string) => {
            if (state.key === key && state.status !== 'failed') {
                stopSample();
                return;
            }
            player.mediaPause();
            void start(key, path);
        },
        [player],
    );
    return { current, toggle };
};
