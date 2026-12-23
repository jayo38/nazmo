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

/** Pone la canción y detrás otras parecidas. */
export const useStartMix = () => {
    const player = usePlayer();
    const queryClient = useQueryClient();
    return useCallback(
        async (song: Song) => {
            const similar = await fetchSimilar(queryClient, song);
            player.addToQueueByData([song, ...similar], Play.NOW);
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
