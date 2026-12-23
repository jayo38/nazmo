import { QueryClient, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';

import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { songsQueries } from '/@/renderer/features/songs/api/songs-api';
import { usePlayerStoreBase } from '/@/renderer/store/player.store';
import { toast } from '/@/shared/components/toast/toast';
import { QueueSong, Song, SongListSort, SortOrder } from '/@/shared/types/domain-types';
import { Play, PlayerShuffle } from '/@/shared/types/types';

const SIZE = 40;

/** Canciones parecidas según Navidrome; si tiene pocas, completa con otras del mismo género. */
export const fetchSimilar = async (queryClient: QueryClient, song: Song): Promise<Song[]> => {
    const serverId = song._serverId;
    const similar = await queryClient
        .fetchQuery(songsQueries.similar({ query: { count: SIZE, songId: song.id }, serverId }))
        .catch(() => [] as Song[]);
    const all = [...(similar ?? [])];
    const genre = song.genres?.[0]?.id;
    if (all.length < 10 && genre) {
        const more = await queryClient
            .fetchQuery(
                songsQueries.list({
                    query: {
                        genreIds: [genre],
                        limit: SIZE,
                        sortBy: SongListSort.RANDOM,
                        sortOrder: SortOrder.ASC,
                        startIndex: 0,
                    },
                    serverId,
                }),
            )
            .catch(() => null);
        all.push(...(more?.items ?? []));
    }
    const seen = new Set([song.id]);
    return all.filter((item) => !seen.has(item.id) && Boolean(seen.add(item.id)));
};

const queueIds = () => usePlayerStoreBase.getState().queue.default;
const sameQueue = (ids: string[]) => {
    const now = queueIds();
    return ids.length === now.length && ids.every((id, i) => id === now[i]);
};

/** Cola tal como la dejó el último mix. Si cambia por otra cosa, sus parecidas ya no valen. */
let mix: null | { ids: string[] } = null;

/** Lo que añade sola la cola inteligente no cuenta como un cambio hecho por el usuario. */
export const addAutomatically = (add: () => void) => {
    const current = mix;
    const intact = current !== null && sameQueue(current.ids);
    add();
    if (current && intact) current.ids = [...queueIds()];
};

/** Pone la canción al instante y, cuando llegan, añade detrás otras parecidas. */
export const useStartMix = () => {
    const player = usePlayer();
    const queryClient = useQueryClient();
    return useCallback(
        async (song: Song) => {
            player.addToQueueByData([song], Play.NOW);
            const mine = { ids: [...queueIds()] };
            mix = mine;
            const similar = await fetchSimilar(queryClient, song).catch(() => [] as Song[]);
            // Se ha tocado otra canción o la cola: estas parecidas ya no pintan nada.
            if (mix !== mine) return;
            mix = null;
            if (!sameQueue(mine.ids)) return;
            const { queue } = usePlayerStoreBase.getState();
            const queued = new Set(queue.default.map((id) => queue.songs[id]?.id));
            const fresh = similar.filter((item) => !queued.has(item.id));
            if (fresh.length > 0) player.addToQueueByData(fresh, Play.LAST);
        },
        [player, queryClient],
    );
};

/** Botón Radio: la canción sigue sonando y lo que viene detrás pasa a ser parecido. */
export const useStartRadio = () => {
    const player = usePlayer();
    const queryClient = useQueryClient();
    return useCallback(
        async (song: Song) => {
            const similar = await fetchSimilar(queryClient, song);
            if (similar.length === 0) {
                toast.info({ message: 'No hay canciones parecidas' });
                return;
            }
            const { next } = readQueue(usePlayerStoreBase.getState());
            if (next.length > 0) player.clearSelected(next);
            player.addToQueueByData(similar, Play.LAST);
            toast.success({ message: `Radio de ${song.name}` });
        },
        [player, queryClient],
    );
};

type PlayerState = ReturnType<typeof usePlayerStoreBase.getState>;

/** La cola en el orden en que suena, también en aleatorio. */
export const readQueue = ({ player, queue }: Pick<PlayerState, 'player' | 'queue'>) => {
    const shuffled = player.shuffle === PlayerShuffle.TRACK && queue.shuffled.length > 0;
    const order = shuffled ? queue.shuffled.map((i) => queue.default[i]) : queue.default;
    const songs = (ids: string[]) =>
        ids.map((id) => queue.songs[id]).filter((song): song is QueueSong => Boolean(song));
    return {
        back: songs(order.slice(0, Math.max(0, player.index))).reverse(),
        next: songs(order.slice(player.index + 1)),
    };
};
