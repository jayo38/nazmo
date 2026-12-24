import { Playlist } from '/@/shared/types/domain-types';

// Listas semanales que deja el servidor en Navidrome: van las primeras en «Mixes para ti», como en la app
// (ForkHomeMixes.kt). En Tu biblioteca solo salen si se guardan desde su menú.
const WEEKLY: Record<string, string> = {
    'Recomendado para ti': 'Guardadas de semanas anteriores',
    // eslint-disable-next-line perfectionist/sort-objects -- es el orden en que salen
    'Discover Weekly': 'Música nueva según tus gustos',
    'Library Blend': 'Más de los artistas que ya tienes',
    'Listening History': 'Parecido a lo último que escuchas',
};

type Named = Pick<Playlist, 'name'>;

/** Aurral pone «usuario - » delante si otra persona ya tiene una lista con ese nombre. */
const ownName = (name: string, username = '') => {
    const prefix = `${username} - `.toLowerCase();
    if (!username || !name.toLowerCase().startsWith(prefix)) return null;
    const rest = name.slice(prefix.length).trim();
    return rest in WEEKLY ? rest : null;
};

/** Nombre para enseñar, sin el usuario delante. */
export const mixName = ({ name }: Named, username?: string) => ownName(name, username) ?? name;

/** Una lista semanal de cualquiera, con o sin usuario delante. */
export const isWeeklyMix = ({ name }: Named) =>
    Object.keys(WEEKLY).some((weekly) => name === weekly || name.endsWith(` - ${weekly}`));

/** Las de esta persona que tienen canciones, en su orden. Las de los demás no se enseñan nunca. */
export const pickWeekly = (playlists: Playlist[], username: string) => {
    const mine = (p: Playlist) => p.owner?.toLowerCase() === username.toLowerCase();
    const full = playlists.filter((p) => (p.songCount ?? 0) > 0);
    return Object.entries(WEEKLY).flatMap(([name, subtitle]) => {
        const playlist =
            full.find((p) => ownName(p.name, username) === name) ??
            full.find((p) => p.name === name && mine(p));
        return playlist ? [{ name, playlist, subtitle }] : [];
    });
};
