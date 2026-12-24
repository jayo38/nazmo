import { keepInLibrary, useNazmoPlaylists } from './nazmo-recents';

import { ContextMenu } from '/@/shared/components/context-menu/context-menu';
import { toast } from '/@/shared/components/toast/toast';
import { Playlist } from '/@/shared/types/domain-types';

/** Las radios y las listas semanales no salen en Tu biblioteca si no se guardan. */
export const KeepAction = ({ playlist }: { playlist: Playlist }) => {
    const { kept, optional } = useNazmoPlaylists();
    if (!optional(playlist)) return null;
    const saved = kept(playlist);
    const toggle = async () => {
        if (await keepInLibrary(playlist._serverId, playlist.id, !saved)) {
            toast.success({
                message: saved ? 'Quitada de Tu biblioteca' : 'Guardada en Tu biblioteca',
            });
        } else toast.error({ message: 'No se ha podido guardar' });
    };
    return (
        <ContextMenu.Item leftIcon={saved ? 'check' : 'library'} onSelect={() => void toggle()}>
            {saved ? 'Quitar de Tu biblioteca' : 'Guardar en Tu biblioteca'}
        </ContextMenu.Item>
    );
};
