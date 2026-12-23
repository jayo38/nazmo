import { memo } from 'react';
import { useTranslation } from 'react-i18next';

import styles from './mobile-fullscreen-player.module.css';

import { MainPlayButton, PlayerButton } from '/@/renderer/features/player/components/player-button';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { usePlayerRepeat, usePlayerShuffle, usePlayerStatus } from '/@/renderer/store';
import { Icon } from '/@/shared/components/icon/icon';
import { QueueSong } from '/@/shared/types/domain-types';
import { PlayerRepeat, PlayerShuffle, PlayerStatus } from '/@/shared/types/types';

interface MobileFullscreenPlayerControlsProps {
    currentSong?: QueueSong;
}

export const MobileFullscreenPlayerControls = memo(
    ({ currentSong }: MobileFullscreenPlayerControlsProps) => {
        const currentSongId = currentSong?.id;
        const { t } = useTranslation();
        const repeat = usePlayerRepeat();
        const shuffle = usePlayerShuffle();
        const status = usePlayerStatus();
        const {
            mediaNext,
            mediaPrevious,
            mediaTogglePlayPause,
            toggleRepeat,
            toggleShuffle,
        } = usePlayer();

        return (
            <div className={styles.controlsContainer}>
                <PlayerButton
                    aria-label="Aleatorio"
                    icon={
                        <Icon
                            fill={shuffle === PlayerShuffle.NONE ? 'default' : 'primary'}
                            icon="mediaShuffle"
                            size="xl"
                        />
                    }
                    onClick={toggleShuffle}
                    variant="tertiary"
                />
                <PlayerButton
                    aria-label="Anterior"
                    icon={<Icon fill="default" icon="mediaPrevious" size="xl" />}
                    onClick={(e) => mediaPrevious(e.altKey)}
                    tooltip={{
                        label: t('player.previous'),
                        openDelay: 0,
                    }}
                    variant="secondary"
                />
                <MainPlayButton
                    aria-label={status === PlayerStatus.PLAYING ? 'Pausa' : 'Reproducir'}
                    disabled={currentSongId === undefined}
                    isPaused={status !== PlayerStatus.PLAYING}
                    onClick={mediaTogglePlayPause}
                    style={{
                        height: '64px',
                        width: '64px',
                    }}
                />
                <PlayerButton
                    aria-label="Siguiente"
                    icon={<Icon fill="default" icon="mediaNext" size="xl" />}
                    onClick={(e) => mediaNext(e.altKey)}
                    tooltip={{
                        label: t('player.next'),
                        openDelay: 0,
                    }}
                    variant="secondary"
                />
                <PlayerButton
                    aria-label="Repetir"
                    icon={
                        <Icon
                            fill={repeat === PlayerRepeat.NONE ? 'default' : 'primary'}
                            icon={repeat === PlayerRepeat.ONE ? 'mediaRepeatOne' : 'mediaRepeat'}
                            size="xl"
                        />
                    }
                    onClick={toggleRepeat}
                    variant="tertiary"
                />
            </div>
        );
    },
);

MobileFullscreenPlayerControls.displayName = 'MobileFullscreenPlayerControls';
