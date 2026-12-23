import type { MouseEvent } from 'react';

import { useQuery } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { generatePath, Link, useNavigate } from 'react-router';

import { sortByRecent, useRecentStamps } from './nazmo-recents';
import { countLabel, ItemCover, LikedCover, RoundButton, Row, SearchField } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { playlistsQueries } from '/@/renderer/features/playlists/api/playlists-api';
import { openCreatePlaylistModal } from '/@/renderer/features/playlists/components/create-playlist-form';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServer } from '/@/renderer/store';
import { LibraryItem, Playlist, PlaylistListSort, SortOrder } from '/@/shared/types/domain-types';

const SHORTCUTS = [
    { label: 'Álbumes', to: AppRoute.LIBRARY_ALBUMS },
    { label: 'Artistas', to: AppRoute.LIBRARY_ALBUM_ARTISTS },
    { label: 'Canciones', to: AppRoute.LIBRARY_SONGS },
    { label: 'Géneros', to: AppRoute.LIBRARY_GENRES },
    { label: 'Carpetas', to: AppRoute.LIBRARY_FOLDERS },
    { label: 'Radio', to: AppRoute.RADIO },
];

export const useNazmoPlaylists = () => {
    const server = useCurrentServer();
    return useQuery(
        playlistsQueries.list({
            options: { enabled: Boolean(server?.id) },
            query: { sortBy: PlaylistListSort.UPDATED_AT, sortOrder: SortOrder.DESC, startIndex: 0 },
            serverId: server?.id || '',
        }),
    );
};

export const openPlaylistMenu = (event: MouseEvent<HTMLElement>, playlist: Playlist) => {
    event.preventDefault();
    ContextMenuController.call({
        cmd: { items: [playlist], type: LibraryItem.PLAYLIST },
        event: event as MouseEvent<HTMLDivElement>,
    });
};

const Library = () => {
    const navigate = useNavigate();
    const server = useCurrentServer();
    const stamps = useRecentStamps();
    const [query, setQuery] = useState('');
    const [byName, setByName] = useState(() => localStorage.getItem('nazmo_orden') === 'nombre');
    const { data, isError, isFetching, isLoading, refetch } = useNazmoPlaylists();

    const playlists = useMemo(() => {
        const text = query.trim().toLocaleLowerCase();
        const all = (data?.items ?? []).filter((p) => p.name.toLocaleLowerCase().includes(text));
        return byName
            ? all.sort((a, b) => a.name.localeCompare(b.name, 'es'))
            : sortByRecent(all, stamps, server?.id || '');
    }, [byName, data, query, server?.id, stamps]);

    const order = (value: boolean) => {
        setByName(value);
        localStorage.setItem('nazmo_orden', value ? 'nombre' : 'reciente');
    };

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <h1 className={styles.title}>Tu biblioteca</h1>
                <div className={styles.grow} />
                <RoundButton
                    disabled={isFetching}
                    icon="refresh"
                    label="Actualizar"
                    onClick={() => refetch()}
                />
                <RoundButton
                    icon="add"
                    label="Crear playlist"
                    onClick={(event) => openCreatePlaylistModal(server ?? undefined, event)}
                />
            </div>
            <div className={styles.chips}>
                {SHORTCUTS.map((item) => (
                    <Link className={styles.chip} key={item.to} to={item.to}>
                        {item.label}
                    </Link>
                ))}
            </div>
            <SearchField onChange={setQuery} placeholder="Buscar en Tu biblioteca" value={query} />
            <div className={styles.chips}>
                <button
                    className={styles.chip}
                    data-active={!byName}
                    onClick={() => order(false)}
                    type="button"
                >
                    Recientes
                </button>
                <button
                    className={styles.chip}
                    data-active={byName}
                    onClick={() => order(true)}
                    type="button"
                >
                    A-Z
                </button>
            </div>
            <div>
                {!query && (
                    <Row
                        cover={<LikedCover size={64} />}
                        onClick={() => navigate(AppRoute.FAVORITES)}
                        subtitle="Lista"
                        title="Canciones que te gustan"
                    />
                )}
                {playlists.map((playlist) => (
                    <Row
                        cover={
                            <ItemCover
                                id={playlist.imageId}
                                itemType={LibraryItem.PLAYLIST}
                                serverId={playlist._serverId}
                                size={64}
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
                        onContextMenu={(event) => openPlaylistMenu(event, playlist)}
                        subtitle={['Lista', countLabel(playlist.songCount)].filter(Boolean).join(' • ')}
                        title={playlist.name}
                        trailing={
                            <RoundButton
                                icon="ellipsisVertical"
                                label="Más opciones"
                                onClick={(event) => openPlaylistMenu(event, playlist)}
                            />
                        }
                    />
                ))}
                {isLoading && <p className={styles.muted}>Cargando…</p>}
                {isError && <p className={styles.muted}>No se ha podido cargar. Pulsa Actualizar.</p>}
                {!isLoading && !isError && playlists.length === 0 && (
                    <p className={styles.muted}>
                        {query ? 'No hay ninguna con ese nombre.' : 'Aún no tienes playlists.'}
                    </p>
                )}
            </div>
        </div>
    );
};

const NazmoLibraryRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Library />
        </AnimatedPage>
    </PageErrorBoundary>
);

export default NazmoLibraryRoute;
