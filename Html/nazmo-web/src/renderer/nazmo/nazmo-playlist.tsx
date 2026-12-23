import type { MouseEvent, ReactNode } from 'react';

import { useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { generatePath, Link, useNavigate, useParams } from 'react-router';

import { openPlaylistMenu } from './nazmo-library';
import { SongRow } from './nazmo-search';
import {
    countLabel,
    ItemCover,
    LikedCover,
    NAZMO_ROUTES,
    RoundButton,
    SearchField,
} from './nazmo-ui';
import styles from './nazmo.module.css';

import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { playlistsQueries } from '/@/renderer/features/playlists/api/playlists-api';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { songsQueries } from '/@/renderer/features/songs/api/songs-api';
import { useCurrentServerId } from '/@/renderer/store';
import { LibraryItem, Song, SongListSort, SortOrder } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

const STEP = 80;

interface SongPageProps {
    actions?: ReactNode;
    cover: ReactNode;
    isError: boolean;
    isLoading: boolean;
    itemType: LibraryItem.PLAYLIST_SONG | LibraryItem.SONG;
    onMenu?: (event: MouseEvent<HTMLElement>) => void;
    playlistId?: string;
    songs: Song[];
    title: string;
}

/** Página de canciones como la de la app: carátula, aleatorio, reproducir verde y orden Nombre/Fecha. */
const SongPage = ({
    actions,
    cover,
    isError,
    isLoading,
    itemType,
    onMenu,
    playlistId,
    songs,
    title,
}: SongPageProps) => {
    const navigate = useNavigate();
    const player = usePlayer();
    const [query, setQuery] = useState('');
    const [sort, setSort] = useState<{ by: 'fecha' | 'nombre'; down: boolean }>({
        by: 'fecha',
        down: false,
    });
    const [visible, setVisible] = useState(STEP);
    const endRef = useRef<HTMLDivElement>(null);

    const sorted = useMemo(() => {
        const next = [...songs];
        if (sort.by === 'nombre') next.sort((a, b) => a.name.localeCompare(b.name, 'es'));
        return sort.down ? next.reverse() : next;
    }, [songs, sort]);
    const shown = useMemo(() => {
        const text = query.trim().toLocaleLowerCase();
        return text
            ? sorted.filter((song) =>
                  `${song.name} ${song.artistName}`.toLocaleLowerCase().includes(text),
              )
            : sorted;
    }, [query, sorted]);

    // Las listas largas se pintan por tramos, según se baja.
    useEffect(() => {
        const end = endRef.current;
        if (!end || visible >= shown.length) return undefined;
        const observer = new IntersectionObserver(
            (entries) => entries[0].isIntersecting && setVisible((value) => value + STEP),
            { rootMargin: '800px' },
        );
        observer.observe(end);
        return () => observer.disconnect();
    }, [shown.length, visible]);

    const play = (type: Play, songId?: string) =>
        player.addToQueueByData(sorted, type, songId, playlistId);
    const pick = (by: 'fecha' | 'nombre') =>
        setSort((value) => ({ by, down: value.by === by ? !value.down : false }));

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                <h1 className={styles.title}>{title}</h1>
            </div>
            <div className={styles.detail}>
                {cover}
                <div className={styles.grow}>
                    <div className={styles.muted}>
                        {isLoading ? 'Cargando…' : countLabel(songs.length)}
                    </div>
                    <div className={styles.header}>
                        {onMenu && (
                            <RoundButton
                                icon="ellipsisVertical"
                                label="Más opciones"
                                onClick={onMenu}
                            />
                        )}
                        <div className={styles.grow} />
                        <RoundButton
                            disabled={songs.length < 2}
                            icon="mediaShuffle"
                            label="Aleatorio"
                            onClick={() => play(Play.SHUFFLE)}
                        />
                        <RoundButton
                            disabled={songs.length === 0}
                            icon="mediaPlay"
                            label="Reproducir"
                            onClick={() => play(Play.NOW)}
                            play
                        />
                    </div>
                </div>
            </div>
            <div className={styles.chips}>
                {(['nombre', 'fecha'] as const).map((by) => (
                    <button
                        className={styles.chip}
                        data-active={sort.by === by}
                        key={by}
                        onClick={() => pick(by)}
                        type="button"
                    >
                        {`${by === 'nombre' ? 'Nombre' : 'Fecha'}${
                            sort.by === by ? (sort.down ? ' ↓' : ' ↑') : ''
                        }`}
                    </button>
                ))}
                {actions}
            </div>
            {songs.length > 12 && (
                <SearchField onChange={setQuery} placeholder="Buscar en esta lista" value={query} />
            )}
            <div>
                {shown.slice(0, visible).map((song, index) => (
                    <SongRow
                        itemType={itemType}
                        key={`${song.playlistItemId ?? song.id}-${index}`}
                        onPlay={() => play(Play.NOW, song.id)}
                        song={song}
                    />
                ))}
                <div ref={endRef} />
            </div>
            {isError && <p className={styles.muted}>No se ha podido cargar.</p>}
            {!isLoading && !isError && shown.length === 0 && (
                <p className={styles.muted}>
                    {query ? 'No hay ninguna con ese nombre.' : 'Aún no hay canciones.'}
                </p>
            )}
        </div>
    );
};

const Playlist = () => {
    const { playlistId = '' } = useParams();
    const serverId = useCurrentServerId();
    const detail = useQuery(playlistsQueries.detail({ query: { id: playlistId }, serverId }));
    const songs = useQuery(playlistsQueries.songList({ query: { id: playlistId }, serverId }));
    const playlist = detail.data;

    return (
        <SongPage
            actions={
                <Link
                    className={styles.chip}
                    to={generatePath(NAZMO_ROUTES.PLAYLIST_EDIT, { playlistId })}
                >
                    Editar
                </Link>
            }
            cover={
                <ItemCover
                    id={playlist?.imageId ?? null}
                    itemType={LibraryItem.PLAYLIST}
                    serverId={serverId}
                    size={120}
                />
            }
            isError={songs.isError}
            isLoading={songs.isLoading}
            itemType={LibraryItem.PLAYLIST_SONG}
            onMenu={playlist ? (event) => openPlaylistMenu(event, playlist) : undefined}
            playlistId={playlistId}
            songs={songs.data?.items ?? []}
            title={playlist?.name ?? ''}
        />
    );
};

const Liked = () => {
    const serverId = useCurrentServerId();
    const songs = useQuery(
        songsQueries.list({
            query: {
                favorite: true,
                sortBy: SongListSort.FAVORITED,
                sortOrder: SortOrder.DESC,
                startIndex: 0,
            },
            serverId,
        }),
    );
    return (
        <SongPage
            actions={
                <>
                    <Link className={styles.chip} to={`${NAZMO_ROUTES.LIKED_OTHERS}?type=album`}>
                        Álbumes
                    </Link>
                    <Link
                        className={styles.chip}
                        to={`${NAZMO_ROUTES.LIKED_OTHERS}?type=albumArtist`}
                    >
                        Artistas
                    </Link>
                </>
            }
            cover={<LikedCover size={120} />}
            isError={songs.isError}
            isLoading={songs.isLoading}
            itemType={LibraryItem.SONG}
            songs={songs.data?.items ?? []}
            title="Canciones que te gustan"
        />
    );
};

export const NazmoPlaylistRoute = () => {
    const { playlistId } = useParams();
    return (
        <PageErrorBoundary>
            <AnimatedPage key={playlistId}>
                <Playlist />
            </AnimatedPage>
        </PageErrorBoundary>
    );
};

export const NazmoLikedRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Liked />
        </AnimatedPage>
    </PageErrorBoundary>
);
