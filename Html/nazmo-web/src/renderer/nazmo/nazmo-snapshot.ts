import { useEffect } from 'react';

import { useCurrentServer } from '/@/renderer/store';

// Copia de lo último que se vio, por usuario y solo en este navegador: al abrir sale al instante y
// Navidrome lo pone al día por detrás.
const MAX_CHARS = 1_000_000;

interface Saved<T> {
    at: number;
    data: T;
    key: string;
}

/** Punto de partida para `useQuery`; vacío si no hay copia de esa misma petición. */
export const useSnapshot = <T>(name: string, queryKey: readonly unknown[]) => {
    const server = useCurrentServer();
    const key = JSON.stringify(queryKey);
    const place = server ? `nazmo_copia:${server.id}:${server.username}:${name}` : null;

    const read = (): null | Saved<T> => {
        try {
            const saved = JSON.parse((place && localStorage.getItem(place)) || 'null');
            return saved?.key === key ? (saved as Saved<T>) : null;
        } catch {
            return null;
        }
    };
    return {
        initial: {
            initialData: () => read()?.data,
            initialDataUpdatedAt: () => read()?.at,
        },
        key,
        place,
    };
};

export const useSaveSnapshot = (
    { key, place }: { key: string; place: null | string },
    { data, dataUpdatedAt }: { data: unknown; dataUpdatedAt: number },
) => {
    useEffect(() => {
        if (!place || !data || !dataUpdatedAt) return;
        try {
            const text = JSON.stringify({ at: dataUpdatedAt, data, key });
            if (text.length < MAX_CHARS) localStorage.setItem(place, text);
            else localStorage.removeItem(place);
        } catch {
            // Sin sitio en el navegador: solo se pierde la carga rápida.
        }
    }, [data, dataUpdatedAt, key, place]);
};
