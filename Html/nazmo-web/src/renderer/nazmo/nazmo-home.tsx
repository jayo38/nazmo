import { useMemo } from 'react';
import { generatePath, Link, useNavigate } from 'react-router';

import { openPlaylistMenu, useNazmoPlaylists } from './nazmo-library';
import { sortByRecent, useRecentStamps } from './nazmo-recents';
import { ItemCover, LikedCover } from './nazmo-ui';
import styles from './nazmo.module.css';

import { AppRoute } from '/@/renderer/router/routes';
import { useCurrentServer } from '/@/renderer/store';
import { LibraryItem } from '/@/shared/types/domain-types';

/** Arriba de Inicio, como en la app: título, «Recientes» y la rejilla de playlists. */
export const NazmoHomeTop = () => {
    const navigate = useNavigate();
    const server = useCurrentServer();
    const stamps = useRecentStamps();
    const { data } = useNazmoPlaylists();
    const recent = useMemo(
        () => sortByRecent(data?.items ?? [], stamps, server?.id || '').slice(0, 7),
        [data, server?.id, stamps],
    );

    return (
        <div>
            <div className={styles.header} style={{ marginBottom: 16 }}>
                <h1 className={styles.title}>Inicio</h1>
                <Link className={styles.chip} to={AppRoute.PLAYLISTS}>
                    Recientes
                </Link>
            </div>
            <div className={styles.recentGrid}>
                <button
                    className={styles.recentCard}
                    onClick={() => navigate(AppRoute.FAVORITES)}
                    type="button"
                >
                    <LikedCover size={56} />
                    <span>Canciones que te gustan</span>
                </button>
                {recent.map((playlist) => (
                    <button
                        className={styles.recentCard}
                        key={playlist.id}
                        onClick={() =>
                            navigate(
                                generatePath(AppRoute.PLAYLISTS_DETAIL_SONGS, {
                                    playlistId: playlist.id,
                                }),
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
                        <span>{playlist.name}</span>
                    </button>
                ))}
            </div>
        </div>
    );
};
