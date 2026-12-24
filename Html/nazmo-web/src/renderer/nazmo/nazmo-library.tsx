import type { MouseEvent } from 'react';

import { useQuery } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { generatePath, useNavigate } from 'react-router';

import { mixName } from './nazmo-mixes';
import { useNazmoPlaylists } from './nazmo-recents';
import { countLabel, ItemCover, LikedCover, RoundButton, Row, SearchField } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { openCreatePlaylistModal } from '/@/renderer/features/playlists/components/create-playlist-form';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { songsQueries } from '/@/renderer/features/songs/api/songs-api';
import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServer } from '/@/renderer/store';
import { Icon } from '/@/shared/components/icon/icon';
import { LibraryItem, Playlist, SongListSort, SortOrder } from '/@/shared/types/domain-types';

export const openPlaylistMenu = (event: MouseEvent<HTMLElement>, playlist: Playlist) => {
    event.preventDefault();
    ContextMenuController.call({
        cmd: { items: [playlist], type: LibraryItem.PLAYLIST },
        event: event as MouseEvent<HTMLDivElement>,
    });
};

const listLabel = (count: null | number | undefined) =>
    ['Lista', countLabel(count)].filter(Boolean).join(' • ');

const Library = () => {
    const navigate = useNavigate();
    const server = useCurrentServer();
    const [query, setQuery] = useState('');
    const [byName, setByName] = useState(() => localStorage.getItem('nazmo_orden') === 'nombre');
    const { isError, isFetching, isLoading, library, pin, pinned, refetch } = useNazmoPlaylists();

    const liked = useQuery(
        songsQueries.list({
            options: { enabled: Boolean(server?.id) },
            query: {
                favorite: true,
                limit: 1,
                sortBy: SongListSort.FAVORITED,
                sortOrder: SortOrder.DESC,
                startIndex: 0,
            },
            serverId: server?.id || '',
        }),
    );

    const playlists = useMemo(() => {
        const text = query.trim().toLocaleLowerCase();
        const all = library.filter((p) => p.name.toLocaleLowerCase().includes(text));
        return byName
            ? all.sort((a, b) => pin(a) - pin(b) || a.name.localeCompare(b.name, 'es'))
            : all;
    }, [byName, library, pin, query]);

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
                    icon="playlistAdd"
                    label="Crear playlist"
                    onClick={(event) => openCreatePlaylistModal(server ?? undefined, event)}
                />
                <span className={styles.toggle} data-active={byName}>
                    <RoundButton icon="sortAsc" label="Por nombre" onClick={() => order(true)} />
                </span>
                <span className={styles.toggle} data-active={!byName}>
                    <RoundButton
                        icon="duration"
                        label="Por uso reciente"
                        onClick={() => order(false)}
                    />
                </span>
            </div>
            <SearchField onChange={setQuery} placeholder="Buscar en Tu biblioteca" value={query} />
            <div>
                {!query && (
                    <Row
                        cover={<LikedCover size={64} />}
                        onClick={() => navigate(AppRoute.FAVORITES)}
                        subtitle={
                            <>
                                <Icon className={styles.pin} icon="pin" />
                                {listLabel(liked.data?.totalRecordCount)}
                            </>
                        }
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
                        subtitle={
                            <>
                                {pinned(playlist) && <Icon className={styles.pin} icon="pin" />}
                                {listLabel(playlist.songCount)}
                            </>
                        }
                        title={mixName(playlist, server?.username)}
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
                {isError && (
                    <p className={styles.muted}>No se ha podido cargar. Pulsa Actualizar.</p>
                )}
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
