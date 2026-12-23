import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';

import { useSample } from './aurral-sample';
import { shareReviewAddress } from './nazmo-recents';
import { ItemCover, RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { api } from '/@/renderer/api';
import { getServerById, useCurrentServer, useCurrentServerId } from '/@/renderer/store';
import { closeAllModals, ConfirmModal, openModal } from '/@/shared/components/modal/modal';
import { Switch } from '/@/shared/components/switch/switch';
import { Text } from '/@/shared/components/text/text';
import { toast } from '/@/shared/components/toast/toast';
import { LibraryItem } from '/@/shared/types/domain-types';

// «Para revisar»: canciones cuyo sonido no es el de su título. Las da la API del servidor (REVISAR_URL).
const BASE = 'revisar/api';
const SONGS = '/canciones';
const AUTO = '/automatico';
const KEY = 'nazmo-revisar';
const POLL_MS = 10_000;

interface Review {
    album: null | string;
    artista: string;
    estado: 'buscando' | 'no_encontrada' | 'pendiente';
    id: string;
    motivo: 'danado' | 'no_coincide';
    navidromeId: null | string;
    suenaA: null | string;
    titulo: string;
}

interface Reviews {
    canciones: Review[];
    pendientes: number;
}

class ReviewError extends Error {
    constructor(
        public status: number,
        message: string,
    ) {
        super(message);
    }
}

const call = async (serverId: string, path: string, init: RequestInit = {}) => {
    const token = getServerById(serverId)?.ndCredential;
    const response = await fetch(`${BASE}${path}`, {
        ...init,
        headers: token ? { 'X-ND-Authorization': `Bearer ${token}` } : {},
    });
    if (response.ok) return response.json();
    const data = await response.json().catch(() => null);
    const { status } = response;
    throw new ReviewError(
        status,
        data?.error || (status === 401 ? 'Vuelve a iniciar sesión' : 'Prueba más tarde'),
    );
};

/** Si aquí funciona el revisor, apunta su dirección en Navidrome para que la app la use sola. */
export const useShareReview = (ready: boolean) => {
    const serverId = useCurrentServerId();
    const isAdmin = Boolean(useCurrentServer()?.isAdmin);
    useEffect(() => {
        if (!ready || !serverId || !isAdmin) return;
        call(serverId, SONGS)
            .then(() => shareReviewAddress(serverId, new URL('revisar', document.baseURI).href))
            .catch(() => undefined);
    }, [isAdmin, ready, serverId]);
};

/** `null` si no está puesto en el servidor o el usuario no es administrador. */
export const useReviews = () => {
    const serverId = useCurrentServerId();
    const isAdmin = Boolean(useCurrentServer()?.isAdmin);
    return useQuery<null | Reviews>({
        // Solo el administrador revisa; la API también lo exige.
        enabled: Boolean(serverId) && isAdmin,
        queryFn: async ({ signal }) => {
            try {
                const data = await call(serverId, SONGS, { signal });
                return Array.isArray(data?.canciones) ? (data as Reviews) : null;
            } catch (error) {
                const status = error instanceof ReviewError ? error.status : 0;
                if (status === 403 || status === 404) return null;
                throw error;
            }
        },
        queryKey: [KEY, serverId],
        refetchInterval: ({ state }) =>
            state.data?.canciones.some((song) => song.estado === 'buscando') ? POLL_MS : false,
        // Al abrir se pide siempre: puede haber cambiado en otro aparato.
        refetchOnMount: 'always',
        retry: false,
        staleTime: 30_000,
    });
};

const ReviewRow = ({ song }: { song: Review }) => {
    const serverId = useCurrentServerId();
    const queryClient = useQueryClient();
    const { current, toggle } = useSample();
    const key = `revisar:${song.id}`;
    const listening = current.key === key && current.status !== 'failed';
    const searching = song.estado === 'buscando';

    const action = useMutation({
        mutationFn: (name: 'guardar' | 'rebuscar') =>
            call(serverId, `${SONGS}/${encodeURIComponent(song.id)}/${name}`, { method: 'POST' }),
        onError: (error) => toast.error({ message: error.message }),
        onSettled: () => queryClient.invalidateQueries({ queryKey: [KEY] }),
        onSuccess: (_, name) =>
            toast.success({ message: name === 'guardar' ? 'Guardada' : 'Buscando otra versión' }),
        retry: false,
    });
    const busy = action.isPending || searching;

    const listen = async () => {
        if (!song.navidromeId) return;
        const url = await api.controller.getStreamUrl({
            apiClientProps: { serverId },
            query: { id: song.navidromeId, transcode: false },
        });
        toggle(key, url);
    };
    const searchAgain = () =>
        openModal({
            children: (
                <ConfirmModal
                    labels={{ cancel: 'Cancelar', confirm: 'Rebuscar' }}
                    onConfirm={() => {
                        closeAllModals();
                        action.mutate('rebuscar');
                    }}
                >
                    <Text>
                        {`Se busca otra versión de «${song.titulo}». La de ahora se borra solo cuando la nueva esté lista.`}
                    </Text>
                </ConfirmModal>
            ),
            title: 'Rebuscar canción',
        });

    return (
        <div className={styles.review}>
            <Row
                active={listening}
                cover={
                    <ItemCover
                        id={song.navidromeId}
                        itemType={LibraryItem.SONG}
                        serverId={serverId}
                        size={52}
                    />
                }
                subtitle={song.artista}
                title={song.titulo}
                trailing={
                    <RoundButton
                        disabled={!song.navidromeId}
                        icon={listening ? 'mediaPause' : 'mediaPlay'}
                        label={listening ? 'Parar' : 'Escuchar'}
                        onClick={() => void listen()}
                    />
                }
            />
            <div className={styles.reviewInfo}>
                {song.motivo === 'danado'
                    ? 'Archivo dañado'
                    : `Suena a: ${song.suenaA ?? 'otra canción'}`}
                {song.estado === 'no_encontrada' && ' • No encontrada'}
            </div>
            <div className={styles.chips}>
                <button
                    className={styles.chip}
                    disabled={busy}
                    onClick={() => action.mutate('guardar')}
                    type="button"
                >
                    Guardar
                </button>
                <button className={styles.chip} disabled={busy} onClick={searchAgain} type="button">
                    {searching ? 'Buscando…' : 'Rebuscar'}
                </button>
            </div>
        </div>
    );
};

interface Auto {
    activo: boolean;
    cambiosHoy: number;
    maximoDiario: number;
}

const AutoSwitch = () => {
    const serverId = useCurrentServerId();
    const queryClient = useQueryClient();
    const queryKey = [KEY, serverId, 'automatico'];
    // Se pide cada vez que se abre: se puede cambiar desde otro sitio.
    const { data, error } = useQuery<Auto, Error>({
        gcTime: 0,
        queryFn: ({ signal }) => call(serverId, AUTO, { signal }),
        queryKey,
        refetchOnMount: 'always',
        retry: false,
        staleTime: 0,
    });
    const change = useMutation({
        mutationFn: (name: 'apagar' | 'encender'): Promise<Auto> =>
            call(serverId, `${AUTO}/${name}`, { method: 'POST' }),
        onError: (reason) => {
            toast.error({ message: reason.message });
            if (reason instanceof ReviewError && reason.status === 403) {
                void queryClient.invalidateQueries({ queryKey });
            }
        },
        onSuccess: (next) => {
            queryClient.setQueryData(queryKey, next);
            // Al apagarlo pueden salir canciones que se iban a cambiar solas.
            void queryClient.invalidateQueries({ exact: true, queryKey: [KEY, serverId] });
        },
        retry: false,
    });

    if (error instanceof ReviewError && [403, 404].includes(error.status)) return null;

    const toggle = () => {
        if (!data) return;
        if (data.activo) {
            change.mutate('apagar');
            return;
        }
        openModal({
            children: (
                <ConfirmModal
                    labels={{ cancel: 'Cancelar', confirm: 'Encender' }}
                    onConfirm={() => {
                        closeAllModals();
                        change.mutate('encender');
                    }}
                >
                    <Text>
                        Las canciones claramente malas se cambiarán solas y se borrará la versión
                        vieja.
                    </Text>
                </ConfirmModal>
            ),
            title: 'Modo automático',
        });
    };

    return (
        <div className={styles.globe}>
            <div className={styles.entry}>
                <div className={styles.settingText}>
                    <div className={styles.rowTitle}>Modo automático</div>
                    <div className={styles.muted}>
                        {error && !data
                            ? error.message
                            : !data
                              ? 'Cargando…'
                              : data.activo
                                ? `Cambia solo las canciones claramente malas. Hoy: ${data.cambiosHoy} de ${data.maximoDiario}`
                                : 'Te preguntará por todas'}
                    </div>
                </div>
                <Switch
                    aria-label="Modo automático"
                    checked={data?.activo ?? false}
                    disabled={!data || change.isPending}
                    onChange={toggle}
                />
            </div>
        </div>
    );
};

export const ReviewList = () => (
    <>
        <AutoSwitch />
        <Songs />
    </>
);

const Songs = () => {
    const { data, error, isLoading } = useReviews();
    if (isLoading) return <p className={styles.muted}>Cargando…</p>;
    if (error) return <p className={styles.muted}>{error.message}</p>;
    if (!data?.canciones.length) return <p className={styles.muted}>Nada que revisar</p>;
    return (
        <div>
            {data.canciones.map((song) => (
                <ReviewRow key={song.id} song={song} />
            ))}
        </div>
    );
};
