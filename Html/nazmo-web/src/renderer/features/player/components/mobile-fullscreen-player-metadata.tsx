import { memo, MouseEvent } from 'react';
import { generatePath, Link } from 'react-router';

import styles from './mobile-fullscreen-player.module.css';

import { AppRoute } from '/@/renderer/router/routes';
import { useSetFullScreenPlayerStore } from '/@/renderer/store';
import { ActionIcon } from '/@/shared/components/action-icon/action-icon';
import { Group } from '/@/shared/components/group/group';
import { Rating } from '/@/shared/components/rating/rating';
import { QueueSong } from '/@/shared/types/domain-types';

interface MobileFullscreenPlayerMetadataProps {
    currentSong?: QueueSong;
    onToggleFavorite: (e: MouseEvent<HTMLButtonElement>) => void;
    onUpdateRating: (rating: number) => void;
    radioStationName?: string;
    radioTitle?: string;
    showFavorite?: boolean;
    showRating?: boolean;
}

export const MobileFullscreenPlayerMetadata = memo(
    ({
        currentSong,
        onToggleFavorite,
        onUpdateRating,
        radioStationName,
        radioTitle,
        showFavorite,
        showRating,
    }: MobileFullscreenPlayerMetadataProps) => {
        const setFullScreen = useSetFullScreenPlayerStore();
        const isRadio = radioTitle !== undefined || radioStationName !== undefined;

        const isFavorite = currentSong?.userFavorite;
        const rating = currentSong?.userRating;

        return (
            <div className={styles.metadataContainer}>
                <div className={styles.songText}>
                    <div className={styles.songTitle}>
                        {isRadio ? radioTitle || radioStationName : currentSong?.name}
                    </div>
                    <div className={styles.songArtists}>
                        {isRadio
                            ? radioStationName
                            : currentSong?.artists.map((artist, index) => (
                                  <span key={artist.id || artist.name}>
                                      {index > 0 && ', '}
                                      {artist.id ? (
                                          <Link
                                              onClick={() => setFullScreen({ expanded: false })}
                                              to={generatePath(
                                                  AppRoute.LIBRARY_ALBUM_ARTISTS_DETAIL,
                                                  { albumArtistId: artist.id },
                                              )}
                                          >
                                              {artist.name}
                                          </Link>
                                      ) : (
                                          artist.name
                                      )}
                                  </span>
                              ))}
                    </div>
                </div>

                {!isRadio && (
                    <Group align="center" className={styles.actionsRow} gap="xs">
                        {showFavorite && (
                            <ActionIcon
                                aria-label="Me gusta"
                                icon="favorite"
                                iconProps={{
                                    fill: isFavorite ? 'primary' : undefined,
                                    size: '2xl',
                                }}
                                onClick={onToggleFavorite}
                                size="lg"
                                variant="transparent"
                            />
                        )}
                        {showRating && (
                            <Rating onChange={onUpdateRating} size="sm" value={rating || 0} />
                        )}
                    </Group>
                )}
            </div>
        );
    },
);

MobileFullscreenPlayerMetadata.displayName = 'MobileFullscreenPlayerMetadata';
