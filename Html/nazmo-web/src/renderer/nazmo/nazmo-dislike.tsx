import { readQueue } from './nazmo-radio';

import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { useSetRating } from '/@/renderer/features/shared/hooks/use-set-rating';
import { usePlayerSong } from '/@/renderer/store';
import { usePlayerStoreBase } from '/@/renderer/store/player.store';
import { ContextMenu } from '/@/shared/components/context-menu/context-menu';
import { toast } from '/@/shared/components/toast/toast';
import { LibraryItem, Song } from '/@/shared/types/domain-types';

// «No me gusta» se guarda en Navidrome como 1 estrella: vale para todos los aparatos del usuario.
const DISLIKE = 1;

export const isDisliked = (song: Song) => song.userRating === DISLIKE;

/** Quita las que no gustan, salvo la que se ha pulsado a propósito. */
export const skipDisliked = (songs: Song[], keepId?: string) =>
    songs.length > 1 ? songs.filter((song) => !isDisliked(song) || song.id === keepId) : songs;

export const DislikeAction = ({ songs }: { songs: Song[] }) => {
    const player = usePlayer();
    const current = usePlayerSong();
    const setRating = useSetRating();
    const disliked = songs.length > 0 && songs.every(isDisliked);

    const onSelect = () => {
        const ids = songs.map((song) => song.id);
        setRating(songs[0]._serverId, ids, LibraryItem.SONG, disliked ? 0 : DISLIKE);
        if (disliked) {
            toast.success({ message: 'Volverá a sonar' });
            return;
        }
        const { back, next } = readQueue(usePlayerStoreBase.getState());
        const queued = [...back, ...next].filter((song) => ids.includes(song.id));
        const isCurrent = Boolean(current && ids.includes(current.id));
        if (isCurrent && next.length > 0) {
            player.mediaNext(false);
            queued.push(current!);
        }
        if (queued.length > 0) player.clearSelected(queued);
        toast.success({ message: 'No volverá a sonar sola' });
    };

    return (
        <ContextMenu.Item
            disabled={songs.length === 0}
            leftIcon={disliked ? 'check' : 'x'}
            onSelect={onSelect}
        >
            {disliked ? 'Quitar «No me gusta»' : 'No me gusta'}
        </ContextMenu.Item>
    );
};
