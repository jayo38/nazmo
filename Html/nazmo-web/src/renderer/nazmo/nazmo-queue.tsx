import type { MouseEvent } from 'react';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import formatDuration from 'format-duration';
import { AnimatePresence, motion, useDragControls } from 'motion/react';
import { useState } from 'react';
import { create } from 'zustand';
import { useShallow } from 'zustand/react/shallow';

import { fetchSimilar, readQueue } from './nazmo-radio';
import { Swipe } from './nazmo-swipe';
import { ItemCover, RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { usePlayerSong } from '/@/renderer/store';
import { usePlayerStoreBase } from '/@/renderer/store/player.store';
import { LibraryItem, QueueSong, Song } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

/** Cola y letra abiertas en el reproductor del ordenador. */
export const usePanel = create<{ lyrics: boolean; queue: boolean }>(() => ({
    lyrics: false,
    queue: false,
}));

const MAX = 200;

const useQueueLists = () => {
    const back = usePlayerStoreBase(useShallow((state) => readQueue(state).back));
    const next = usePlayerStoreBase(useShallow((state) => readQueue(state).next));
    return { back, next };
};

const SongLine = ({
    onClick,
    onMenu,
    song,
}: {
    onClick: () => void;
    onMenu: (event: MouseEvent<HTMLElement>) => void;
    song: Song;
}) => (
    <Row
        cover={
            <ItemCover
                id={song.imageId}
                itemType={LibraryItem.SONG}
                serverId={song._serverId}
                size={48}
            />
        }
        onClick={onClick}
        onContextMenu={onMenu}
        subtitle={song.artistName}
        title={song.name}
        trailing={
            <div className={styles.queueEnd}>
                <span className={styles.muted}>{formatDuration(song.duration)}</span>
                <RoundButton icon="ellipsisVertical" label="Más opciones" onClick={onMenu} />
            </div>
        }
    />
);

const QueueRows = ({ empty, songs }: { empty: string; songs: QueueSong[] }) => {
    const player = usePlayer();
    if (songs.length === 0) return <p className={styles.muted}>{empty}</p>;
    return (
        <>
            {songs.slice(0, MAX).map((song) => (
                <Swipe
                    key={song._uniqueId}
                    left={{
                        danger: true,
                        icon: 'delete',
                        label: 'Quitar',
                        run: () => player.clearSelected([song]),
                    }}
                    right={{
                        icon: 'mediaPlayNext',
                        label: 'A continuación',
                        run: () => player.moveSelectedToNext([song]),
                    }}
                >
                    <SongLine
                        onClick={() => player.mediaPlay(song._uniqueId)}
                        onMenu={(event) => {
                            event.preventDefault();
                            ContextMenuController.call({
                                cmd: { items: [song], type: LibraryItem.QUEUE_SONG },
                                event: event as MouseEvent<HTMLDivElement>,
                            });
                        }}
                        song={song}
                    />
                </Swipe>
            ))}
            {songs.length > MAX && (
                <p className={styles.muted}>Y {songs.length - MAX} canciones más.</p>
            )}
        </>
    );
};

const Related = () => {
    const player = usePlayer();
    const queryClient = useQueryClient();
    const song = usePlayerSong();
    const { data, isLoading } = useQuery({
        enabled: Boolean(song),
        queryFn: () => fetchSimilar(queryClient, song!),
        queryKey: ['nazmo', 'parecidas', song?._serverId, song?.id],
        staleTime: Infinity,
    });
    if (isLoading) return <p className={styles.muted}>Buscando canciones parecidas…</p>;
    if (!data?.length) return <p className={styles.muted}>No hay canciones parecidas.</p>;
    return (
        <>
            {data.map((item) => (
                <SongLine
                    key={item.id}
                    onClick={() => {
                        player.addToQueueByData([item], Play.NEXT);
                        player.mediaNext(false);
                    }}
                    onMenu={(event) => {
                        event.preventDefault();
                        ContextMenuController.call({
                            cmd: { items: [item], type: LibraryItem.SONG },
                            event: event as MouseEvent<HTMLDivElement>,
                        });
                    }}
                    song={item}
                />
            ))}
        </>
    );
};

const TABS = [
    { id: 'back', label: 'ATRÁS' },
    { id: 'next', label: 'A CONTINUACIÓN' },
    { id: 'related', label: 'SONORO' },
] as const;

/** Ordenador: ocupa el centro, con sus tres pestañas. */
export const QueuePanel = () => {
    const [tab, setTab] = useState<(typeof TABS)[number]['id']>('next');
    const { back, next } = useQueueLists();
    return (
        <section aria-label="Cola" className={styles.queuePanel}>
            <div className={styles.queueTabs} role="tablist">
                {TABS.map((item) => (
                    <button
                        aria-selected={tab === item.id}
                        key={item.id}
                        onClick={() => setTab(item.id)}
                        role="tab"
                        type="button"
                    >
                        {item.label}
                    </button>
                ))}
            </div>
            <div className={styles.queueList}>
                {tab === 'back' && (
                    <QueueRows empty="El historial de reproducción aparecerá aquí." songs={back} />
                )}
                {tab === 'next' && <QueueRows empty="La cola está vacía." songs={next} />}
                {tab === 'related' && <Related />}
            </div>
        </section>
    );
};

/** Móvil: hoja que sube desde abajo y se cierra tirando de ella. */
export const QueueSheet = ({ onClose, open }: { onClose: () => void; open: boolean }) => {
    const controls = useDragControls();
    const { next } = useQueueLists();
    return (
        <AnimatePresence>
            {open && (
                <>
                    <motion.div
                        animate={{ opacity: 1 }}
                        className={styles.sheetBack}
                        exit={{ opacity: 0 }}
                        initial={{ opacity: 0 }}
                        key="fondo"
                        onClick={onClose}
                    />
                    <motion.section
                        animate={{ y: 0 }}
                        aria-label="Cola"
                        className={styles.sheet}
                        drag="y"
                        dragConstraints={{ bottom: 0, top: 0 }}
                        dragControls={controls}
                        dragElastic={{ bottom: 1, top: 0 }}
                        dragListener={false}
                        exit={{ y: '100%' }}
                        initial={{ y: '100%' }}
                        key="hoja"
                        onDragEnd={(_, info) => {
                            if (info.offset.y > 90 || info.velocity.y > 500) onClose();
                        }}
                        transition={{ duration: 0.25, ease: 'easeOut' }}
                    >
                        <div
                            className={styles.sheetHead}
                            onPointerDown={(event) => controls.start(event)}
                        >
                            <span className={styles.sheetHandle} />
                            <h2 className={styles.title}>Cola</h2>
                            <div className={styles.grow} />
                            <RoundButton
                                icon="arrowDownS"
                                label="Cerrar la cola"
                                onClick={onClose}
                            />
                        </div>
                        <div className={styles.queueList}>
                            <QueueRows empty="La cola está vacía." songs={next} />
                        </div>
                    </motion.section>
                </>
            )}
        </AnimatePresence>
    );
};
