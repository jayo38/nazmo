import type { MouseEvent } from 'react';

import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { generatePath, useNavigate } from 'react-router';

import { aurralApi, spanishName, useAurralAvailable, useAurralSession } from './aurral-api';
import { AurralCover, AurralTrackRow, normalize, useOpenAurralPlaylist } from './aurral-ui';
import { mixName } from './nazmo-mixes';
import { useNazmoPlaylists } from './nazmo-recents';
import { Swipe } from './nazmo-swipe';
import { countLabel, ItemCover, RoundButton, Row, SearchField } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { searchQueries } from '/@/renderer/features/search/api/search-api';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServer, usePlayerSong } from '/@/renderer/store';
import { toast } from '/@/shared/components/toast/toast';
import { useDebouncedValue } from '/@/shared/hooks/use-debounced-value';
import { LibraryItem, Song } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

const RECENT_KEY = 'nazmo_busquedas';

const readSearches = (): string[] => {
    try {
        const value = JSON.parse(localStorage.getItem(RECENT_KEY) || '[]');
        return Array.isArray(value) ? value.filter((v) => typeof v === 'string') : [];
    } catch {
        return [];
    }
};

export const SongRow = ({
    itemType = LibraryItem.SONG,
    onPlay,
    song,
}: {
    itemType?: LibraryItem.PLAYLIST_SONG | LibraryItem.SONG;
    onPlay: () => void;
    song: Song;
}) => {
    const current = usePlayerSong();
    const player = usePlayer();
    const menu = (event: MouseEvent<HTMLElement>) => {
        event.preventDefault();
        ContextMenuController.call({
            cmd: { items: [song], type: itemType },
            event: event as MouseEvent<HTMLDivElement>,
        });
    };
    return (
        <Swipe
            right={{
                icon: 'mediaPlayLast',
                label: 'A la cola',
                run: () => {
                    player.addToQueueByData([song], Play.LAST);
                    toast.success({ message: `Añadida a la cola: ${song.name}` });
                },
            }}
        >
            <Row
                active={current?.id === song.id}
                cover={
                    <ItemCover
                        id={song.imageId}
                        itemType={LibraryItem.SONG}
                        serverId={song._serverId}
                        size={52}
                    />
                }
                onClick={onPlay}
                onContextMenu={menu}
                subtitle={[song.artistName, song.album].filter(Boolean).join(' - ')}
                title={song.name}
                trailing={
                    <RoundButton icon="ellipsisVertical" label="Más opciones" onClick={menu} />
                }
            />
        </Swipe>
    );
};

const Search = () => {
    const navigate = useNavigate();
    const player = usePlayer();
    const server = useCurrentServer();
    const session = useAurralSession();
    const aurral = useAurralAvailable() && Boolean(session);
    const openAurral = useOpenAurralPlaylist();
    const [query, setQuery] = useState(() => sessionStorage.getItem('nazmo_buscar') || '');
    const [searches, setSearches] = useState(readSearches);
    const debounced = useDebouncedValue(query.trim(), 350)[0] ?? '';
    const active = debounced.length > 1;

    useEffect(() => sessionStorage.setItem('nazmo_buscar', query), [query]);

    const local = useQuery(
        searchQueries.search({
            options: { enabled: active && Boolean(server?.id) },
            query: {
                albumArtistLimit: 0,
                albumArtistStartIndex: 0,
                albumLimit: 0,
                albumStartIndex: 0,
                query: debounced,
                songLimit: 30,
                songStartIndex: 0,
            },
            serverId: server?.id || '',
        }),
    );
    const remoteTracks = useQuery({
        enabled: active && aurral,
        queryFn: ({ signal }) => aurralApi.searchTracks(debounced, signal),
        queryKey: ['aurral', session?.username, 'canciones', debounced],
        staleTime: 60_000,
    });
    const remotePlaylists = useQuery({
        enabled: active && aurral,
        queryFn: ({ signal }) => aurralApi.searchPlaylists(debounced, signal),
        queryKey: ['aurral', session?.username, 'playlists', debounced],
        staleTime: 60_000,
    });
    const { searchable } = useNazmoPlaylists();
    const username = server?.username;

    const songs = active ? (local.data?.songs ?? []) : [];
    const playlists = active
        ? searchable.filter((p) => normalize(mixName(p, username)).includes(normalize(debounced)))
        : [];
    const have = new Set(songs.map((s) => `${normalize(s.name)}|${normalize(s.artistName)}`));
    const missing = (remoteTracks.data ?? []).filter(
        (t) => !t.inLibrary && !have.has(`${normalize(t.title)}|${normalize(t.artistName)}`),
    );
    const others = remotePlaylists.data ?? [];
    const loading = local.isFetching || remoteTracks.isFetching || remotePlaylists.isFetching;
    const empty = songs.length + playlists.length + missing.length + others.length === 0;

    const remember = () => {
        if (!debounced) return;
        const next = [debounced, ...readSearches().filter((s) => s !== debounced)].slice(0, 12);
        localStorage.setItem(RECENT_KEY, JSON.stringify(next));
        setSearches(next);
    };

    return (
        <div className={styles.page} onClickCapture={active ? remember : undefined}>
            <div className={styles.header}>
                <h1 className={styles.title}>Buscar</h1>
            </div>
            <SearchField
                // En el móvil no: abriría el teclado sin pedirlo.
                autoFocus={!query && !window.matchMedia('(pointer: coarse)').matches}
                onChange={setQuery}
                placeholder="¿Qué quieres escuchar?"
                value={query}
            />
            {!query && searches.length > 0 && (
                <>
                    <div className={styles.header}>
                        <h2 className={styles.section}>Búsquedas recientes</h2>
                        <div className={styles.grow} />
                        <button
                            className={styles.chip}
                            onClick={() => {
                                localStorage.removeItem(RECENT_KEY);
                                setSearches([]);
                            }}
                            type="button"
                        >
                            Borrar
                        </button>
                    </div>
                    <div className={styles.chips}>
                        {searches.map((text) => (
                            <button
                                className={styles.chip}
                                key={text}
                                onClick={() => setQuery(text)}
                                type="button"
                            >
                                {text}
                            </button>
                        ))}
                    </div>
                </>
            )}
            {songs.length + missing.length > 0 && <h2 className={styles.section}>Canciones</h2>}
            <div>
                {songs.map((song) => (
                    <SongRow
                        key={song.id}
                        onPlay={() => player.addToQueueByData([song], Play.NOW)}
                        song={song}
                    />
                ))}
                {active && missing.map((track) => <AurralTrackRow key={track.key} track={track} />)}
            </div>
            {playlists.length + others.length > 0 && <h2 className={styles.section}>Playlists</h2>}
            <div>
                {playlists.map((playlist) => (
                    <Row
                        cover={
                            <ItemCover
                                id={playlist.imageId}
                                itemType={LibraryItem.PLAYLIST}
                                serverId={playlist._serverId}
                                size={52}
                            />
                        }
                        key={playlist.id}
                        onClick={() =>
                            navigate(
                                generatePath(AppRoute.PLAYLISTS_DETAIL_SONGS, {
                                    playlistId: playlist.id,
                                }),
                            )
                        }
                        subtitle={countLabel(playlist.songCount)}
                        title={mixName(playlist, username)}
                    />
                ))}
                {active &&
                    others.map((playlist) => (
                        <Row
                            cover={<AurralCover size={52} url={playlist.imageUrl} />}
                            key={`${playlist.provider}/${playlist.id}`}
                            onClick={() => openAurral(playlist)}
                            subtitle={[countLabel(playlist.count), playlist.curator ?? 'Aurral']
                                .filter(Boolean)
                                .join(' • ')}
                            title={spanishName(playlist)}
                        />
                    ))}
            </div>
            {active && empty && (
                <p className={styles.muted}>{loading ? 'Buscando…' : 'No hay resultados'}</p>
            )}
        </div>
    );
};

const NazmoSearchRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Search />
        </AnimatedPage>
    </PageErrorBoundary>
);

export default NazmoSearchRoute;
