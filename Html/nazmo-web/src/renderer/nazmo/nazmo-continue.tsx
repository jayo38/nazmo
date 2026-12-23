import { useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';

import { ItemCover } from './nazmo-ui';
import styles from './nazmo.module.css';

import { ssApiClient } from '/@/renderer/api/subsonic/subsonic-api';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import {
    getServerById,
    useCurrentServerId,
    usePlayerSong,
    usePlayerStatus,
} from '/@/renderer/store';
import { ssNormalize } from '/@/shared/api/subsonic/subsonic-normalize';
import { Icon } from '/@/shared/components/icon/icon';
import { LibraryItem, Song } from '/@/shared/types/domain-types';
import { PlayerStatus } from '/@/shared/types/types';

const DAY = 24 * 60 * 60 * 1000;

interface Last {
    at: number;
    id: string;
}

const lastKey = (serverId: string) =>
    `nazmo_ultima:${getServerById(serverId)?.username.toLowerCase() ?? ''}`;

const readLast = (serverId: string): Last | null => {
    try {
        return JSON.parse(localStorage.getItem(lastKey(serverId)) || 'null');
    } catch {
        return null;
    }
};

/** Apunta lo último que ha sonado aquí, para no ofrecerlo como si viniera de otro aparato. */
export const useRememberSong = () => {
    const song = usePlayerSong();
    const status = usePlayerStatus();
    const id = song?.id;
    const serverId = song?._serverId;
    useEffect(() => {
        if (!id || !serverId || status !== PlayerStatus.PLAYING) return;
        localStorage.setItem(lastKey(serverId), JSON.stringify({ at: Date.now(), id }));
    }, [id, serverId, status]);
};

const isWeb = (player: string) => /nazmoweb/i.test(player);

const whereFrom = (player: string) => {
    if (isWeb(player)) return 'otro navegador';
    if (/android|dalvik|okhttp|iphone/i.test(player)) return 'el móvil';
    if (/windows|desktop|java/i.test(player)) return 'el ordenador';
    return 'otro aparato';
};

interface Playing {
    seconds: number;
    song: Song;
    where: string;
}

const fetchPlaying = async (serverId: string): Promise<null | Playing> => {
    const server = getServerById(serverId);
    if (!server) return null;
    const response = await ssApiClient({ server, silent: true }).getNowPlaying();
    if (response.status !== 200) return null;
    const last = readLast(serverId);
    // Navidrome enseña lo de todos los usuarios: aquí solo vale lo del que ha entrado.
    const mine = (response.body.nowPlaying?.entry ?? [])
        .filter((entry) => entry.username?.toLowerCase() === server.username.toLowerCase())
        .filter((entry) => entry.state !== 'stopped')
        .filter((entry) => !(isWeb(entry.playerName ?? '') && entry.id === last?.id));
    const entry = mine.find((item) => !isWeb(item.playerName ?? '')) ?? mine[0];
    if (!entry) return null;
    return {
        seconds: Math.floor((entry.positionMs ?? 0) / 1000),
        song: ssNormalize.song(entry, server),
        where: whereFrom(entry.playerName ?? ''),
    };
};

const clock = (seconds: number) =>
    `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;

/** La última del historial, si se escuchó en otro aparato hace menos de un día. */
const heardElsewhere = (serverId: string, latest?: Song) => {
    const last = readLast(serverId);
    if (!latest?.lastPlayedAt || latest.id === last?.id) return undefined;
    const heardAt = Date.parse(latest.lastPlayedAt);
    return heardAt > (last?.at ?? 0) && Date.now() - heardAt < DAY ? latest : undefined;
};

/** «Sonando en el móvil»: seguir aquí. Si ya no suena, ofrece lo último escuchado en otro aparato. */
export const ContinueCard = ({ latest }: { latest?: Song }) => {
    const serverId = useCurrentServerId();
    const player = usePlayer();
    const status = usePlayerStatus();
    const idle = status !== PlayerStatus.PLAYING;
    const { data, isFetched, refetch } = useQuery({
        enabled: Boolean(serverId) && idle,
        gcTime: 0,
        queryFn: () => fetchPlaying(serverId).catch(() => null),
        queryKey: ['nazmo-otro-aparato', serverId],
        refetchInterval: 20_000,
        refetchOnMount: 'always',
        refetchOnWindowFocus: 'always',
        staleTime: 0,
    });
    if (!idle || !isFetched) return null;

    const song = data?.song ?? heardElsewhere(serverId, latest);
    if (!song) return null;

    const start = async () => {
        // Se vuelve a mirar para coger el segundo de ahora.
        const now = data ? ((await refetch()).data ?? data) : null;
        player.setQueue([now?.song ?? song], 0, now?.seconds ?? 0);
    };

    return (
        <button aria-label="Seguir aquí" className={styles.continue} onClick={start} type="button">
            <ItemCover
                id={song.imageId}
                itemType={LibraryItem.SONG}
                serverId={song._serverId}
                size={52}
            />
            <div className={styles.settingText}>
                <div className={styles.muted}>
                    {data ? `Sonando en ${data.where}` : 'Lo último que escuchaste'}
                </div>
                <div className={styles.rowTitle}>{song.name}</div>
                <div className={styles.muted}>{song.artistName}</div>
            </div>
            <span className={styles.chip}>
                {data?.seconds ? `Seguir en ${clock(data.seconds)}` : 'Seguir aquí'}
            </span>
            <Icon icon="mediaPlay" />
        </button>
    );
};
