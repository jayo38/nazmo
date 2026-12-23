import type { MouseEvent, ReactNode } from 'react';

import { useQuery } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { generatePath, useNavigate, useParams } from 'react-router';

import { SongPage } from './nazmo-playlist';
import { SongRow } from './nazmo-search';
import { countLabel, ItemCover, LikedCover, RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { albumQueries } from '/@/renderer/features/albums/api/album-api';
import { artistsQueries } from '/@/renderer/features/artists/api/artists-api';
import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { useCreateFavorite } from '/@/renderer/features/shared/mutations/create-favorite-mutation';
import { useDeleteFavorite } from '/@/renderer/features/shared/mutations/delete-favorite-mutation';
import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServerId } from '/@/renderer/store';
import { Album, AlbumListSort, LibraryItem, SortOrder } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

const SECTIONS = ['Álbumes', 'EP', 'Sencillos', 'En directo', 'Recopilaciones', 'Aparece en'] as const;

const sectionOf = (album: Album, artistId: string): (typeof SECTIONS)[number] => {
    const types = [album.releaseType, ...(album.releaseTypes ?? [])].map((type) =>
        (type ?? '').toLowerCase(),
    );
    if (album.albumArtists?.length && !album.albumArtists.some(({ id }) => id === artistId)) {
        return 'Aparece en';
    }
    if (types.includes('live')) return 'En directo';
    if (types.includes('compilation')) return 'Recopilaciones';
    if (types.includes('ep')) return 'EP';
    if (types.includes('single')) return 'Sencillos';
    return 'Álbumes';
};

const useArtistId = () => {
    const { albumArtistId, artistId } = useParams();
    return artistId || albumArtistId || '';
};

const Card = ({
    cover,
    onClick,
    onContextMenu,
    subtitle,
    title,
}: {
    cover: ReactNode;
    onClick: () => void;
    onContextMenu?: (event: MouseEvent<HTMLElement>) => void;
    subtitle?: string;
    title: string;
}) => (
    <button className={styles.card} onClick={onClick} onContextMenu={onContextMenu} type="button">
        {cover}
        <div className={styles.cardTitle}>{title}</div>
        {subtitle && <div className={styles.muted}>{subtitle}</div>}
    </button>
);

const Artist = () => {
    const id = useArtistId();
    const serverId = useCurrentServerId();
    const navigate = useNavigate();
    const player = usePlayer();
    const [all, setAll] = useState(false);
    const [bio, setBio] = useState(false);
    const createFavorite = useCreateFavorite({});
    const deleteFavorite = useDeleteFavorite({});

    const detail = useQuery(artistsQueries.albumArtistDetail({ query: { id }, serverId }));
    const info = useQuery(artistsQueries.albumArtistInfo({ query: { id, limit: 12 }, serverId }));
    const albums = useQuery(
        albumQueries.list({
            query: {
                artistIds: [id],
                limit: -1,
                sortBy: AlbumListSort.RELEASE_DATE,
                sortOrder: SortOrder.DESC,
                startIndex: 0,
            },
            serverId,
        }),
    );
    // Siempre al día: se puede haber marcado una canción en la app o en otra página.
    const liked = useQuery({
        ...artistsQueries.favoriteSongs({ query: { artistId: id }, serverId }),
        refetchOnMount: 'always',
    });
    const artist = detail.data;
    const top = useQuery(
        artistsQueries.topSongs({
            options: { enabled: Boolean(artist?.name) },
            query: { artist: artist?.name ?? '', artistId: id, limit: 10, type: 'personal' },
            serverId,
        }),
    );

    const sections = useMemo(
        () =>
            SECTIONS.map((name) => ({
                items: (albums.data?.items ?? []).filter((album) => sectionOf(album, id) === name),
                name,
            })).filter(({ items }) => items.length > 0),
        [albums.data, id],
    );
    const topSongs = (top.data?.items ?? []).slice(0, 10);
    const likedCount = liked.data?.items.length ?? 0;
    const biography = (info.data?.biography ?? artist?.biography ?? '')
        .replace(/<[^>]*>/g, '')
        .trim();
    const similar = info.data?.similarArtists ?? [];

    const play = (type: Play) =>
        player.addToQueueByFetch(serverId, [id], LibraryItem.ALBUM_ARTIST, type);
    const openMenu = (event: MouseEvent<HTMLElement>, item: Album | typeof artist) => {
        if (!item) return;
        event.preventDefault();
        ContextMenuController.call({
            cmd:
                item._itemType === LibraryItem.ALBUM
                    ? { items: [item], type: LibraryItem.ALBUM }
                    : { items: [item], type: LibraryItem.ALBUM_ARTIST },
            event: event as MouseEvent<HTMLDivElement>,
        });
    };
    const toggleFavorite = () => {
        if (!artist) return;
        const mutation = artist.userFavorite ? deleteFavorite : createFavorite;
        mutation.mutate({
            apiClientProps: { serverId },
            query: { id: [artist.id], type: LibraryItem.ALBUM_ARTIST },
        });
    };

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                <h1 className={styles.title}>{artist?.name ?? ''}</h1>
            </div>
            <div className={styles.detail}>
                <div className={styles.artistCover}>
                    <ItemCover
                        id={artist?.imageId ?? null}
                        itemType={LibraryItem.ALBUM_ARTIST}
                        serverId={serverId}
                        size={120}
                    />
                </div>
                <div className={styles.grow}>
                    <div className={styles.muted}>
                        {detail.isLoading
                            ? 'Cargando…'
                            : [
                                  artist?.albumCount
                                      ? `${artist.albumCount} ${artist.albumCount === 1 ? 'álbum' : 'álbumes'}`
                                      : '',
                                  countLabel(artist?.songCount),
                              ]
                                  .filter(Boolean)
                                  .join(' • ')}
                    </div>
                    <div className={styles.header}>
                        {artist && (
                            <>
                                <span
                                    className={styles.heart}
                                    data-active={artist.userFavorite}
                                >
                                    <RoundButton
                                        icon="favorite"
                                        label={artist.userFavorite ? 'Quitar me gusta' : 'Me gusta'}
                                        onClick={toggleFavorite}
                                    />
                                </span>
                                <RoundButton
                                    icon="ellipsisVertical"
                                    label="Más opciones"
                                    onClick={(event) => openMenu(event, artist)}
                                />
                            </>
                        )}
                        <div className={styles.grow} />
                        <RoundButton
                            disabled={!artist}
                            icon="mediaShuffle"
                            label="Aleatorio"
                            onClick={() => play(Play.SHUFFLE)}
                        />
                        <RoundButton
                            disabled={!artist}
                            icon="mediaPlay"
                            label="Reproducir"
                            onClick={() => play(Play.NOW)}
                            play
                        />
                    </div>
                </div>
            </div>
            {detail.isError && <p className={styles.muted}>No se ha podido cargar.</p>}
            {likedCount > 0 && (
                <Row
                    cover={<LikedCover size={52} />}
                    onClick={() =>
                        navigate(
                            generatePath(AppRoute.LIBRARY_ALBUM_ARTISTS_DETAIL_FAVORITE_SONGS, {
                                albumArtistId: id,
                            }),
                        )
                    }
                    subtitle={`${countLabel(likedCount)} de ${artist?.name ?? ''}`}
                    title="Canciones que te gustan"
                />
            )}
            {topSongs.length > 0 && (
                <div>
                    <div className={styles.header}>
                        <h2 className={styles.section}>Populares</h2>
                        <div className={styles.grow} />
                        {topSongs.length > 5 && (
                            <button
                                className={styles.chip}
                                onClick={() => setAll((value) => !value)}
                                type="button"
                            >
                                {all ? 'Ver menos' : 'Ver más'}
                            </button>
                        )}
                    </div>
                    {topSongs.slice(0, all ? 10 : 5).map((song) => (
                        <SongRow
                            key={song.id}
                            onPlay={() => player.addToQueueByData(topSongs, Play.NOW, song.id)}
                            song={song}
                        />
                    ))}
                </div>
            )}
            {sections.map(({ items, name }) => (
                <div key={name}>
                    <h2 className={styles.section}>{name}</h2>
                    <div className={styles.railCards}>
                        {items.map((album) => (
                            <Card
                                cover={
                                    <ItemCover
                                        id={album.imageId}
                                        itemType={LibraryItem.ALBUM}
                                        serverId={serverId}
                                        size="100%"
                                    />
                                }
                                key={album.id}
                                onClick={() =>
                                    navigate(
                                        generatePath(AppRoute.LIBRARY_ALBUMS_DETAIL, {
                                            albumId: album.id,
                                        }),
                                    )
                                }
                                onContextMenu={(event) => openMenu(event, album)}
                                subtitle={album.releaseYear ? String(album.releaseYear) : undefined}
                                title={album.name}
                            />
                        ))}
                    </div>
                </div>
            ))}
            {similar.length > 0 && (
                <div>
                    <h2 className={styles.section}>Artistas parecidos</h2>
                    <div className={styles.railCards}>
                        {similar.map((other) => (
                            <Card
                                cover={
                                    <div className={styles.artistCover}>
                                        <ItemCover
                                            id={other.imageId}
                                            itemType={LibraryItem.ALBUM_ARTIST}
                                            serverId={serverId}
                                            size="100%"
                                        />
                                    </div>
                                }
                                key={other.id}
                                onClick={() =>
                                    navigate(
                                        generatePath(AppRoute.LIBRARY_ALBUM_ARTISTS_DETAIL, {
                                            albumArtistId: other.id,
                                        }),
                                    )
                                }
                                title={other.name}
                            />
                        ))}
                    </div>
                </div>
            )}
            {biography && (
                <div>
                    <h2 className={styles.section}>Sobre {artist?.name}</h2>
                    <p className={styles.bio} data-open={bio}>
                        {biography}
                    </p>
                    <button
                        className={styles.chip}
                        onClick={() => setBio((value) => !value)}
                        type="button"
                    >
                        {bio ? 'Ver menos' : 'Ver más'}
                    </button>
                </div>
            )}
        </div>
    );
};

const ArtistLiked = () => {
    const id = useArtistId();
    const serverId = useCurrentServerId();
    const detail = useQuery(artistsQueries.albumArtistDetail({ query: { id }, serverId }));
    // Siempre al día: se puede haber marcado una canción en la app o en otra página.
    const liked = useQuery({
        ...artistsQueries.favoriteSongs({ query: { artistId: id }, serverId }),
        refetchOnMount: 'always',
    });
    return (
        <SongPage
            cover={<LikedCover size={120} />}
            isError={liked.isError}
            isLoading={liked.isLoading}
            itemType={LibraryItem.SONG}
            songs={liked.data?.items ?? []}
            sortNames={{ fecha: 'Disco', nombre: 'Nombre' }}
            subtitle={<div className={styles.rowTitle}>{detail.data?.name}</div>}
            title="Canciones que te gustan"
        />
    );
};

export const NazmoArtistRoute = () => {
    const id = useArtistId();
    return (
        <PageErrorBoundary>
            <AnimatedPage key={id}>
                <Artist />
            </AnimatedPage>
        </PageErrorBoundary>
    );
};

export const NazmoArtistLikedRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <ArtistLiked />
        </AnimatedPage>
    </PageErrorBoundary>
);
