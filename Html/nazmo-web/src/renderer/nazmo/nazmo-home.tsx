import type { MouseEvent, ReactNode } from 'react';

import { useIsFetching, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo, useRef } from 'react';
import { generatePath, Link, useNavigate } from 'react-router';

import { AurralForYou } from './aurral-ui';
import { ContinueCard } from './nazmo-continue';
import { openPlaylistMenu } from './nazmo-library';
import { mixName } from './nazmo-mixes';
import { fetchSimilar, useStartMix } from './nazmo-radio';
import { useNazmoPlaylists } from './nazmo-recents';
import { useSaveSnapshot, useSnapshot } from './nazmo-snapshot';
import { ItemCover, LikedCover, RoundButton } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { songsQueries } from '/@/renderer/features/songs/api/songs-api';
import { useIsMobile } from '/@/renderer/hooks/use-is-mobile';
import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServer, useCurrentServerId } from '/@/renderer/store';
import { LibraryItem, Song, SongListSort, SortOrder } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

const KEY = 'nazmo-inicio';
/** Lo elegido al azar dura medio día: así no cambia mientras se mira. «Actualizar» lo renueva. */
const RANDOM_MS = 12 * 60 * 60_000;

/** Una sección de Inicio: enseña la última copia al instante y la pone al día por detrás. */
const useSection = (
    name: string,
    id: string | undefined,
    options: {
        enabled: boolean;
        queryFn: () => Promise<Song[]>;
        refetchInterval?: number;
        refetchOnMount?: 'always';
        staleTime?: number;
    },
) => {
    const server = useCurrentServer();
    const queryKey = [KEY, server?.id, server?.username, name, id];
    const snapshot = useSnapshot<Song[]>(name, queryKey);
    const query = useQuery({ ...options, ...snapshot.initial, queryKey });
    useSaveSnapshot(snapshot, query);
    return query;
};

const Recents = () => {
    const navigate = useNavigate();
    const { likedAt, recent, usedAt } = useNazmoPlaylists();
    const username = useCurrentServer()?.username;
    const cards = recent.map((playlist) => ({
        at: usedAt(playlist),
        card: (
            <button
                className={styles.recentCard}
                key={playlist.id}
                onClick={() =>
                    navigate(
                        generatePath(AppRoute.PLAYLISTS_DETAIL_SONGS, { playlistId: playlist.id }),
                    )
                }
                onContextMenu={(event) => openPlaylistMenu(event, playlist)}
                type="button"
            >
                <ItemCover
                    id={playlist.imageId}
                    itemType={LibraryItem.PLAYLIST}
                    serverId={playlist._serverId}
                    size={56}
                />
                <span>{mixName(playlist, username)}</span>
            </button>
        ),
    }));
    // «Canciones que te gustan» va por orden de uso, como las demás.
    cards.push({
        at: likedAt,
        card: (
            <button
                className={styles.recentCard}
                key="me-gusta"
                onClick={() => navigate(AppRoute.FAVORITES)}
                type="button"
            >
                <LikedCover size={56} />
                <span>Canciones que te gustan</span>
            </button>
        ),
    });
    cards.sort((a, b) => b.at - a.at);
    return <div className={styles.recentGrid}>{cards.slice(0, 8).map(({ card }) => card)}</div>;
};

const Carousel = ({ children, title }: { children: ReactNode; title: string }) => {
    const railRef = useRef<HTMLDivElement>(null);
    const isMobile = useIsMobile();
    const move = (side: number) =>
        railRef.current?.scrollBy({
            behavior: 'smooth',
            left: side * railRef.current.clientWidth * 0.8,
        });
    return (
        <section>
            <div className={styles.carouselHead}>
                <h2 className={styles.section}>{title}</h2>
                <div className={styles.grow} />
                {!isMobile && (
                    <>
                        <RoundButton
                            icon="arrowLeftS"
                            label="Anteriores"
                            onClick={() => move(-1)}
                        />
                        <RoundButton
                            icon="arrowRightS"
                            label="Siguientes"
                            onClick={() => move(1)}
                        />
                    </>
                )}
            </div>
            <div className={styles.railCards} ref={railRef}>
                {children}
            </div>
        </section>
    );
};

const SongCard = ({
    name,
    onPlay,
    size = 128,
    song,
    subtitle,
}: {
    name?: string;
    onPlay: () => void;
    size?: number;
    song: Song;
    subtitle?: string;
}) => {
    const menu = (event: MouseEvent<HTMLElement>) => {
        event.preventDefault();
        ContextMenuController.call({
            cmd: { items: [song], type: LibraryItem.SONG },
            event: event as MouseEvent<HTMLDivElement>,
        });
    };
    return (
        <div className={styles.songCard}>
            <button
                aria-label={name ?? song.name}
                className={styles.card}
                onClick={onPlay}
                onContextMenu={menu}
                style={{ width: size }}
                type="button"
            >
                <ItemCover
                    id={song.imageId}
                    itemType={LibraryItem.SONG}
                    serverId={song._serverId}
                    size="100%"
                />
                <div className={styles.cardTitle}>{name ?? song.name}</div>
                <div className={styles.cardSub}>
                    {subtitle ?? [song.artistName, song.album].filter(Boolean).join(' - ')}
                </div>
            </button>
            <div>
                <RoundButton icon="ellipsisVertical" label="Más opciones" onClick={menu} />
            </div>
        </div>
    );
};

const Songs = ({
    onPlay,
    songs,
    title,
}: {
    onPlay?: (song: Song) => void;
    songs: Song[];
    title: string;
}) => {
    const player = usePlayer();
    if (songs.length === 0) return null;
    return (
        <Carousel title={title}>
            {songs.map((song) => (
                <SongCard
                    key={song.id}
                    onPlay={() =>
                        onPlay ? onPlay(song) : player.addToQueueByData(songs, Play.NOW, song.id)
                    }
                    song={song}
                />
            ))}
        </Carousel>
    );
};

/** Inicio con las secciones de la app y en su mismo orden. */
export const NazmoHome = () => {
    const queryClient = useQueryClient();
    const serverId = useCurrentServerId();
    const startMix = useStartMix();
    const navigate = useNavigate();
    const { refetch, weekly } = useNazmoPlaylists();
    const busy = useIsFetching({ queryKey: [KEY] }) > 0;

    const { data: played = [], isFetchedAfterMount } = useSection('escuchado', undefined, {
        enabled: Boolean(serverId),
        queryFn: async () => {
            const list = await queryClient.fetchQuery(
                songsQueries.list({
                    query: {
                        limit: 30,
                        sortBy: SongListSort.RECENTLY_PLAYED,
                        sortOrder: SortOrder.DESC,
                        startIndex: 0,
                    },
                    serverId,
                }),
            );
            return (list?.items ?? []).filter((song) => song.playCount > 0);
        },
        refetchInterval: 60_000,
        refetchOnMount: 'always',
    });
    const last = played[0];
    const { data: similar = [] } = useSection('parecido', last?.id, {
        enabled: Boolean(last) && isFetchedAfterMount,
        queryFn: () => fetchSimilar(queryClient, last),
        staleTime: 10 * 60_000,
    });

    // Con una cuenta nueva no hay historial: se completa con música al azar de la biblioteca, como la app.
    const { data: random = [] } = useSection('azar', undefined, {
        enabled: Boolean(serverId),
        queryFn: async () => {
            const list = await queryClient.fetchQuery(
                songsQueries.list({
                    query: {
                        limit: 40,
                        sortBy: SongListSort.RANDOM,
                        sortOrder: SortOrder.ASC,
                        startIndex: 0,
                    },
                    serverId,
                }),
            );
            return list?.items ?? [];
        },
        staleTime: RANDOM_MS,
    });

    const mixes = useMemo(() => {
        const seen = new Set<string>();
        return [...played, ...random]
            .filter((song) => !seen.has(song.artistName) && Boolean(seen.add(song.artistName)))
            .slice(0, 8);
    }, [played, random]);

    const genre = useMemo(() => {
        const count = new Map<string, { id: string; name: string; times: number }>();
        const known = played.some((song) => song.genres?.length) ? played : random;
        for (const { id, name } of known.flatMap((song) => song.genres ?? []))
            count.set(id, { id, name, times: (count.get(id)?.times ?? 0) + 1 });
        return [...count.values()].sort((a, b) => b.times - a.times)[0];
    }, [played, random]);
    const { data: ofGenre = [] } = useSection('genero', genre?.id, {
        enabled: Boolean(genre),
        queryFn: async () => {
            const list = await queryClient.fetchQuery(
                songsQueries.list({
                    query: {
                        genreIds: [genre.id],
                        limit: 20,
                        sortBy: SongListSort.RANDOM,
                        sortOrder: SortOrder.ASC,
                        startIndex: 0,
                    },
                    serverId,
                }),
            );
            return list?.items ?? [];
        },
        staleTime: RANDOM_MS,
    });

    return (
        <>
            <div>
                <div className={styles.header} style={{ marginBottom: 16 }}>
                    <h1 className={styles.title}>Inicio</h1>
                    <Link className={styles.chip} to={AppRoute.PLAYLISTS}>
                        Recientes
                    </Link>
                    <div className={styles.grow} />
                    <RoundButton
                        disabled={busy}
                        icon="refresh"
                        label="Actualizar"
                        onClick={() => {
                            refetch();
                            queryClient.invalidateQueries({ queryKey: [KEY] });
                            queryClient.invalidateQueries({ queryKey: ['aurral'] });
                        }}
                    />
                </div>
                <ContinueCard latest={isFetchedAfterMount ? last : undefined} />
                <Recents />
            </div>
            <Songs
                onPlay={startMix}
                songs={played.slice(0, 20)}
                title="Reproducido recientemente"
            />
            <Songs songs={similar.slice(0, 20)} title="Más como lo que escuchas" />
            {weekly.length + mixes.length > 0 && (
                <Carousel title="Mixes para ti">
                    {weekly.map(({ name, playlist, subtitle }) => (
                        <div className={styles.songCard} key={playlist.id}>
                            <button
                                aria-label={name}
                                className={styles.card}
                                onClick={() =>
                                    navigate(
                                        generatePath(AppRoute.PLAYLISTS_DETAIL_SONGS, {
                                            playlistId: playlist.id,
                                        }),
                                    )
                                }
                                onContextMenu={(event) => openPlaylistMenu(event, playlist)}
                                style={{ width: 200 }}
                                type="button"
                            >
                                <ItemCover
                                    id={playlist.imageId}
                                    itemType={LibraryItem.PLAYLIST}
                                    serverId={playlist._serverId}
                                    size="100%"
                                />
                                <div className={styles.cardTitle}>{name}</div>
                                <div className={styles.cardSub}>{subtitle}</div>
                            </button>
                            <div>
                                <RoundButton
                                    icon="ellipsisVertical"
                                    label="Más opciones"
                                    onClick={(event) => openPlaylistMenu(event, playlist)}
                                />
                            </div>
                        </div>
                    ))}
                    {mixes.map((song) => (
                        <SongCard
                            key={song.id}
                            name={`Mix de ${song.artistName}`}
                            onPlay={() => startMix(song)}
                            size={200}
                            song={song}
                            subtitle={`Empieza con ${song.name}`}
                        />
                    ))}
                </Carousel>
            )}
            {genre && <Songs songs={ofGenre} title={`Más de ${genre.name}`} />}
            <AurralForYou />
        </>
    );
};
