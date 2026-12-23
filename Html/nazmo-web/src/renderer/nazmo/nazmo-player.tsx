import type { CSSProperties, MouseEvent } from 'react';

import clsx from 'clsx';
import { motion } from 'motion/react';
import { useEffect, useRef, useState } from 'react';

import { useOfflineCover } from './nazmo-offline';
import { QueueSheet, usePanel } from './nazmo-queue';
import { useStartRadio } from './nazmo-radio';
import { useNazmoPlaylists } from './nazmo-recents';
import { RoundButton } from './nazmo-ui';
import styles from './nazmo.module.css';

import { useItemImageUrl } from '/@/renderer/components/item-image/item-image';
import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { Lyrics } from '/@/renderer/features/lyrics/lyrics';
import { MobileFullscreenPlayerControls } from '/@/renderer/features/player/components/mobile-fullscreen-player-controls';
import { MobileFullscreenPlayerMetadata } from '/@/renderer/features/player/components/mobile-fullscreen-player-metadata';
import { MobileFullscreenPlayerProgress } from '/@/renderer/features/player/components/mobile-fullscreen-player-progress';
import { MainPlayButton } from '/@/renderer/features/player/components/player-button';
import { PlayerConfig } from '/@/renderer/features/player/components/player-config';
import { SleepTimerButton } from '/@/renderer/features/player/components/sleep-timer-button';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import {
    useIsPlayingRadio,
    useIsRadioActive,
    useRadioControls,
    useRadioPlayer,
} from '/@/renderer/features/radio/hooks/use-radio-player';
import { useSetFavorite } from '/@/renderer/features/shared/hooks/use-set-favorite';
import { useFastAverageColor } from '/@/renderer/hooks';
import { useHotkeys } from '/@/renderer/hooks/use-hotkeys';
import {
    useCurrentPlaylistContextId,
    useFullScreenPlayerStore,
    useHotkeySettings,
    usePlayerMuted,
    usePlayerSong,
    usePlayerVolume,
    useSetFullScreenPlayerStore,
} from '/@/renderer/store';
import { Icon } from '/@/shared/components/icon/icon';
import { PlaybackSelectors } from '/@/shared/constants/playback-selectors';
import { LibraryItem } from '/@/shared/types/domain-types';

const useNowPlaying = () => {
    const song = usePlayerSong();
    const isRadio = useIsRadioActive();
    const { currentStationArt, metadata, stationName } = useRadioPlayer();
    const setFavorite = useSetFavorite();
    const contextId = useCurrentPlaylistContextId();
    const playlists = useNazmoPlaylists().data?.items;
    const saved = useOfflineCover(song?._serverId, isRadio ? null : (song?.imageId ?? null));
    const remote = useItemImageUrl({
        id: (isRadio ? currentStationArt?.imageId : song?.imageId) || undefined,
        itemType: isRadio ? LibraryItem.RADIO_STATION : LibraryItem.SONG,
        type: 'fullScreenPlayer',
    });
    const image = saved ?? remote;
    const { background } = useFastAverageColor({
        algorithm: 'dominant',
        src: image,
        srcLoaded: true,
    });

    return {
        favorite: Boolean(song?.userFavorite),
        image,
        isRadio,
        menu: (event: MouseEvent<HTMLElement>) => {
            event.preventDefault();
            if (!song) return;
            ContextMenuController.call({
                cmd: { items: [song], type: LibraryItem.SONG },
                event: event as MouseEvent<HTMLDivElement>,
            });
        },
        radioTitle: metadata?.title ?? undefined,
        song,
        source: isRadio
            ? 'Radio'
            : (playlists?.find((p) => p.id === contextId)?.name ?? song?.album ?? ''),
        stationName: stationName ?? undefined,
        style: { '--cover-color': background || '#333' } as CSSProperties,
        toggleFavorite: () => {
            if (song) setFavorite(song._serverId, [song.id], LibraryItem.SONG, !song.userFavorite);
        },
    };
};

type NowPlaying = ReturnType<typeof useNowPlaying>;

const Art = ({ image, isRadio }: Pick<NowPlaying, 'image' | 'isRadio'>) => (
    <div className={styles.art}>
        {image ? (
            <img
                alt=""
                className={PlaybackSelectors.playerCoverArt}
                draggable={false}
                src={image}
            />
        ) : (
            <div className={styles.artEmpty}>
                <Icon icon={isRadio ? 'radio' : 'itemSong'} />
            </div>
        )}
    </div>
);

const Metadata = ({ now }: { now: NowPlaying }) => (
    <MobileFullscreenPlayerMetadata
        currentSong={now.song}
        onToggleFavorite={now.toggleFavorite}
        onUpdateRating={() => {}}
        radioStationName={now.isRadio ? now.stationName : undefined}
        radioTitle={now.isRadio ? now.radioTitle : undefined}
        showFavorite
    />
);

const StationControls = () => {
    const playing = useIsPlayingRadio();
    const { currentStreamUrl } = useRadioPlayer();
    const { pause, play, stop } = useRadioControls();
    return (
        <div className={styles.station}>
            <RoundButton icon="mediaStop" label="Quitar la emisora" onClick={() => stop()} />
            <MainPlayButton
                isPaused={!playing}
                onClick={() => (playing ? pause() : currentStreamUrl && play())}
                style={{ height: 64, width: 64 }}
            />
            <span />
        </div>
    );
};

const Transport = ({ now }: { now: NowPlaying }) =>
    now.isRadio ? <StationControls /> : <MobileFullscreenPlayerControls currentSong={now.song} />;

const RadioButton = ({ now }: { now: NowPlaying }) => {
    const startRadio = useStartRadio();
    const [busy, setBusy] = useState(false);
    const { song } = now;
    return (
        <RoundButton
            disabled={!song || now.isRadio || busy}
            icon="radio"
            label="Radio"
            onClick={() => {
                if (!song) return;
                setBusy(true);
                startRadio(song).finally(() => setBusy(false));
            }}
        />
    );
};

const VolumeButton = () => {
    const volume = usePlayerVolume();
    const muted = usePlayerMuted();
    const { mediaToggleMute, setVolume } = usePlayer();
    const [open, setOpen] = useState(false);
    const boxRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
        if (!open) return undefined;
        const close = (event: PointerEvent) => {
            if (!boxRef.current?.contains(event.target as Node)) setOpen(false);
        };
        window.addEventListener('pointerdown', close);
        return () => window.removeEventListener('pointerdown', close);
    }, [open]);

    const change = (value: number) => {
        if (muted) mediaToggleMute();
        setVolume(Math.max(0, Math.min(100, value)));
    };

    return (
        <div
            className={styles.volume}
            onWheel={(event) => change(volume + (event.deltaY > 0 ? -5 : 5))}
            ref={boxRef}
        >
            {open && (
                <div className={styles.volumePop}>
                    <span>{muted ? 0 : Math.round(volume)}</span>
                    <input
                        aria-label="Volumen"
                        max={100}
                        min={0}
                        onChange={(event) => change(Number(event.currentTarget.value))}
                        type="range"
                        value={muted ? 0 : volume}
                    />
                    <RoundButton
                        icon={muted ? 'volumeMute' : 'volumeMax'}
                        label={muted ? 'Quitar silencio' : 'Silenciar'}
                        onClick={() => mediaToggleMute()}
                    />
                </div>
            )}
            <RoundButton
                icon={muted ? 'volumeMute' : 'volumeMax'}
                label="Ajustar volumen"
                onClick={() => setOpen(!open)}
            />
        </div>
    );
};

const PlayerHotkeys = ({ now }: { now: NowPlaying }) => {
    const { bindings } = useHotkeySettings();
    const { decreaseVolume, increaseVolume, mediaToggleMute } = usePlayer();
    const { expanded } = useFullScreenPlayerStore();
    const setFull = useSetFullScreenPlayerStore();
    useHotkeys([
        [bindings.volumeDown.hotkey, () => decreaseVolume(5)],
        [bindings.volumeUp.hotkey, () => increaseVolume(5)],
        [bindings.volumeMute.hotkey, () => mediaToggleMute()],
        [bindings.favoriteCurrentToggle.hotkey, now.toggleFavorite],
        [bindings.toggleQueue.hotkey, () => usePanel.setState((s) => ({ queue: !s.queue }))],
        [bindings.toggleFullscreenPlayer.hotkey, () => setFull({ expanded: !expanded })],
        ['Escape', () => setFull({ expanded: false })],
    ]);
    return null;
};

/** Ordenador: reproductor fijo a la derecha, o a pantalla completa. */
export const NazmoDock = () => {
    const now = useNowPlaying();
    const { expanded: full } = useFullScreenPlayerStore();
    const setFull = useSetFullScreenPlayerStore();
    const { lyrics, queue } = usePanel();

    const left = (
        <>
            <RadioButton now={now} />
            <span className={styles.toggle} data-active={queue && !full}>
                <RoundButton
                    icon="playlist"
                    label="Cola"
                    onClick={() => {
                        usePanel.setState({ queue: full || !queue });
                        if (full) setFull({ expanded: false });
                    }}
                />
            </span>
        </>
    );
    const right = (
        <>
            <span className={styles.toggle} data-active={lyrics}>
                <RoundButton
                    disabled={now.isRadio}
                    icon="microphone"
                    label="Letra"
                    onClick={() => usePanel.setState({ lyrics: !lyrics })}
                />
            </span>
            <VolumeButton />
            <RoundButton
                disabled={!now.song || now.isRadio}
                icon="ellipsisVertical"
                label="Más opciones de la canción"
                onClick={now.menu}
            />
        </>
    );
    const middle =
        lyrics && !now.isRadio ? (
            <div className={styles.lyrics}>
                <Lyrics fadeOutNoLyricsMessage={false} />
            </div>
        ) : (
            <Art image={now.image} isRadio={now.isRadio} />
        );

    return (
        <aside
            aria-label="Reproductor"
            className={clsx(styles.dock, PlaybackSelectors.mediaPlayer)}
            data-full={full}
            id="nazmo-reproductor"
            style={now.style}
        >
            <PlayerHotkeys now={now} />
            <div className={styles.dockTop}>
                <span className={styles.bubble}>
                    <RoundButton
                        icon={full ? 'shrink' : 'expand'}
                        label={full ? 'Salir de pantalla completa' : 'Pantalla completa'}
                        onClick={() => setFull({ expanded: !full })}
                    />
                </span>
                <div className={styles.source}>{now.source}</div>
                <div className={styles.dockButtons}>
                    <SleepTimerButton />
                    <PlayerConfig />
                </div>
            </div>
            {middle}
            {full ? (
                <>
                    <div className={styles.fullTitle}>
                        {now.isRadio ? now.radioTitle || now.stationName : now.song?.name}
                        <div className={styles.muted}>
                            {now.isRadio ? now.stationName : now.song?.artistName}
                        </div>
                    </div>
                    <div className={styles.fullBar}>
                        <div className={styles.dockButtons}>
                            <span className={styles.heart} data-active={now.favorite}>
                                <RoundButton
                                    disabled={!now.song || now.isRadio}
                                    icon="favorite"
                                    label="Me gusta"
                                    onClick={now.toggleFavorite}
                                />
                            </span>
                            {left}
                        </div>
                        <div>
                            <Transport now={now} />
                            <MobileFullscreenPlayerProgress currentSong={now.song} />
                        </div>
                        <div className={styles.dockButtons} data-end>
                            {right}
                        </div>
                    </div>
                </>
            ) : (
                <>
                    <Metadata now={now} />
                    <MobileFullscreenPlayerProgress currentSong={now.song} />
                    <Transport now={now} />
                    <div className={styles.dockButtons}>
                        {left}
                        <div className={styles.grow} />
                        {right}
                    </div>
                </>
            )}
        </aside>
    );
};

/** Móvil: reproductor grande; la letra está más abajo y la cola sube en una hoja. */
export const NazmoMobilePlayer = () => {
    const now = useNowPlaying();
    const setFull = useSetFullScreenPlayerStore();
    const [queue, setQueue] = useState(false);

    return (
        <motion.div
            animate={{ y: 0 }}
            className={styles.mobile}
            exit={{ y: '100%' }}
            id="nazmo-reproductor"
            initial={{ y: '100%' }}
            style={now.style}
            transition={{ duration: 0.3, ease: 'easeOut' }}
        >
            <div className={styles.mobileScroll}>
                <div className={styles.mobileMain}>
                    <div className={styles.dockTop}>
                        <RoundButton
                            icon="arrowDownS"
                            label="Cerrar el reproductor"
                            onClick={() => setFull({ expanded: false })}
                        />
                        <div className={styles.source}>{now.source}</div>
                        <RoundButton
                            disabled={!now.song || now.isRadio}
                            icon="ellipsisVertical"
                            label="Más opciones de la canción"
                            onClick={now.menu}
                        />
                    </div>
                    <Art image={now.image} isRadio={now.isRadio} />
                    <Metadata now={now} />
                    <MobileFullscreenPlayerProgress currentSong={now.song} />
                    <Transport now={now} />
                    <div className={styles.dockButtons}>
                        <RadioButton now={now} />
                        <SleepTimerButton />
                        <PlayerConfig />
                        <div className={styles.grow} />
                        <RoundButton icon="playlist" label="Cola" onClick={() => setQueue(true)} />
                    </div>
                </div>
                {!now.isRadio && (
                    <section aria-label="Letra" className={styles.lyricsCard}>
                        <h2 className={styles.section}>Letra</h2>
                        <div className={styles.lyrics}>
                            <Lyrics fadeOutNoLyricsMessage={false} />
                        </div>
                    </section>
                )}
            </div>
            <QueueSheet onClose={() => setQueue(false)} open={queue} />
        </motion.div>
    );
};
