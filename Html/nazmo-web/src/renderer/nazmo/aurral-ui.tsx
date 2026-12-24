import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { generatePath, Link, useNavigate } from 'react-router';

import {
    aurralApi,
    AurralError,
    AurralPlaylist,
    AurralTrack,
    loginAurral,
    RequestState,
    spanishName,
    useAurralAvailable,
    useAurralImage,
    useAurralSession,
} from './aurral-api';
import { useSample } from './aurral-sample';
import { countLabel, Cover, NAZMO_ROUTES, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { Icon } from '/@/shared/components/icon/icon';
import { toast } from '/@/shared/components/toast/toast';

export const REQUEST_LABEL: Record<RequestState, string> = {
    available: 'Disponible',
    downloading: 'Descargando',
    failed: 'Fallido',
    idle: 'Solicitar',
    review: 'Revisar',
};

export const normalize = (value: string) =>
    value
        .normalize('NFD')
        .replace(/\p{M}/gu, '')
        .toLocaleLowerCase()
        .replace(/[^\p{L}\p{N}]+/gu, ' ')
        .trim();

export const AurralCover = ({ size, url }: { size: number | string; url: null | string }) => {
    const src = useAurralImage(url);
    const [broken, setBroken] = useState<null | string>(null);
    return (
        <Cover badge size={size}>
            {src && broken !== src && <img alt="" onError={() => setBroken(src)} src={src} />}
        </Cover>
    );
};

export const useAurralRequests = () => {
    const session = useAurralSession();
    return useQuery({
        enabled: Boolean(session),
        queryFn: ({ signal }) => aurralApi.requests(signal),
        queryKey: ['aurral', session?.username, 'solicitudes'],
        refetchInterval: 20_000,
    });
};

const RequestPill = ({ track }: { track: AurralTrack }) => {
    const queryClient = useQueryClient();
    const { data } = useAurralRequests();
    const found = data?.find(
        (request) =>
            normalize(request.title) === normalize(track.title) &&
            normalize(request.artistName) === normalize(track.artistName),
    );
    const request = useMutation({
        mutationFn: () => aurralApi.request(track),
        onError: (error) =>
            toast.error({
                message: error instanceof AurralError ? error.message : 'No se ha podido solicitar',
            }),
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['aurral'] }),
        retry: false,
    });
    const state: RequestState = found?.state ?? (request.isSuccess ? 'downloading' : 'idle');
    const label = request.isPending
        ? '…'
        : !found && request.isSuccess
          ? 'Solicitado'
          : REQUEST_LABEL[state];
    return (
        <button
            className={styles.pill}
            data-state={state}
            disabled={state !== 'idle' || request.isPending}
            onClick={() => request.mutate()}
            type="button"
        >
            {label}
        </button>
    );
};

/** Canción que no tienes: al pulsar suenan 30 segundos; «Solicitar» la pide a Aurral. */
export const AurralTrackRow = ({ track }: { track: AurralTrack }) => {
    const { current, toggle } = useSample();
    const key = `${track.title}|${track.artistName}`;
    const mine = current.key === key;
    const note = !mine
        ? track.artistName
        : current.status === 'failed'
          ? 'No hay muestra de esta canción'
          : current.status === 'loading'
            ? 'Cargando muestra…'
            : `Muestra de 30 s • ${track.artistName}`;
    return (
        <Row
            active={mine && current.status === 'playing'}
            cover={
                <div style={{ position: 'relative' }}>
                    <AurralCover size={52} url={track.imageUrl} />
                    {mine && current.status === 'playing' && (
                        <div className={styles.sample}>
                            <Icon icon="mediaPause" />
                        </div>
                    )}
                </div>
            }
            onClick={() => toggle(key, aurralApi.preview(track))}
            subtitle={note}
            title={track.title}
            trailing={<RequestPill track={track} />}
        />
    );
};

export const useOpenAurralPlaylist = () => {
    const navigate = useNavigate();
    return (playlist: AurralPlaylist) =>
        navigate(
            generatePath(NAZMO_ROUTES.AURRAL_PLAYLIST, {
                id: playlist.id,
                provider: playlist.provider,
            }),
        );
};

export const AurralLogin = () => {
    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const login = useMutation({
        mutationFn: () => loginAurral(username.trim(), password),
        retry: false,
    });
    return (
        <form
            className={styles.chips}
            onSubmit={(event) => {
                event.preventDefault();
                login.mutate();
            }}
        >
            <div className={styles.search}>
                <input
                    aria-label="Usuario de Aurral"
                    autoComplete="username"
                    onChange={(event) => setUsername(event.currentTarget.value)}
                    placeholder="Usuario de Aurral"
                    required
                    value={username}
                />
            </div>
            <div className={styles.search}>
                <input
                    aria-label="Contraseña de Aurral"
                    autoComplete="current-password"
                    onChange={(event) => setPassword(event.currentTarget.value)}
                    placeholder="Contraseña de Aurral"
                    required
                    type="password"
                    value={password}
                />
            </div>
            <button
                className={styles.chip}
                data-active="true"
                disabled={login.isPending}
                type="submit"
            >
                {login.isPending ? 'Conectando…' : 'Conectar'}
            </button>
            {login.isError && (
                <p className={styles.muted}>
                    {login.error instanceof AurralError && login.error.status === 401
                        ? 'Usuario o contraseña incorrectos.'
                        : 'No se ha podido conectar con Aurral.'}
                </p>
            )}
        </form>
    );
};

/** Inicio, abajo: playlists a tu gusto. Sin Aurral configurado, no ocupa sitio. */
export const AurralForYou = () => {
    const available = useAurralAvailable();
    const session = useAurralSession();
    const open = useOpenAurralPlaylist();
    const { data, isError, isFetching, refetch } = useQuery({
        enabled: available && Boolean(session),
        queryFn: ({ signal }) => aurralApi.forYou(signal),
        queryKey: ['aurral', session?.username, 'para-ti'],
        // De serie reintenta sin fin y no avisaría nunca.
        retry: 2,
        staleTime: 10 * 60_000,
    });
    // Sin nada que enseñar no ocupa sitio, como en la app.
    if (!available || !session || (data?.length === 0 && !isError)) return null;
    return (
        <section>
            <div className={styles.header} style={{ marginBottom: 12 }}>
                <h2 className={styles.section}>Playlists que te podrían gustar</h2>
                <div className={styles.grow} />
                <Link className={styles.chip} to={NAZMO_ROUTES.REQUESTS}>
                    Solicitudes
                </Link>
            </div>
            {!data && (
                <div className={styles.header}>
                    <div className={styles.muted}>
                        {isError && !isFetching ? 'Aurral no responde ahora.' : 'Cargando…'}
                    </div>
                    {isError && !isFetching && (
                        <button className={styles.chip} onClick={() => refetch()} type="button">
                            Reintentar
                        </button>
                    )}
                </div>
            )}
            <div className={styles.railCards}>
                {data?.map((playlist) => (
                    <button
                        className={styles.card}
                        key={`${playlist.provider}/${playlist.id}`}
                        onClick={() => open(playlist)}
                        type="button"
                    >
                        <AurralCover size="100%" url={playlist.imageUrl} />
                        <div>{spanishName(playlist)}</div>
                        <div className={styles.muted}>{countLabel(playlist.count)}</div>
                    </button>
                ))}
            </div>
        </section>
    );
};
