import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router';

import { aurralApi, AurralTrack, spanishName, useAurralSession } from './aurral-api';
import { AurralCover, AurralLogin, AurralTrackRow, normalize } from './aurral-ui';
import { SongRow } from './nazmo-search';
import { RoundButton } from './nazmo-ui';
import styles from './nazmo.module.css';

import { api } from '/@/renderer/api';
import { usePlayer } from '/@/renderer/features/player/context/player-context';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { useCurrentServerId } from '/@/renderer/store';
import { toast } from '/@/shared/components/toast/toast';
import { Song } from '/@/shared/types/domain-types';
import { Play } from '/@/shared/types/types';

const LOOKUPS = 4;

/** Busca en tu Navidrome cuáles de estas canciones ya tienes. */
const findOwned = async (serverId: string, wanted: AurralTrack[], signal: AbortSignal) => {
    const owned: Record<string, Song> = {};
    const queue = [...wanted];
    const worker = async () => {
        for (let track = queue.shift(); track && !signal.aborted; track = queue.shift()) {
            const title = normalize(track.title);
            const artist = normalize(track.artistName);
            const found = await api.controller.search({
                apiClientProps: { serverId, signal },
                query: {
                    albumArtistLimit: 0,
                    albumArtistStartIndex: 0,
                    albumLimit: 0,
                    albumStartIndex: 0,
                    query: track.title,
                    songLimit: 40,
                    songStartIndex: 0,
                },
            });
            const song = found.songs.find((item) => {
                const names = [item.artistName, ...item.artists.map((a) => a.name)].map(normalize);
                return (
                    normalize(item.name) === title &&
                    names.some((name) => name && (name.includes(artist) || artist.includes(name)))
                );
            });
            if (song) owned[track.key] = song;
        }
    };
    await Promise.all(Array.from({ length: LOOKUPS }, worker));
    return owned;
};

const AurralPlaylistPage = () => {
    const { id = '', provider = '' } = useParams();
    const navigate = useNavigate();
    const player = usePlayer();
    const queryClient = useQueryClient();
    const serverId = useCurrentServerId();
    const session = useAurralSession();
    const { data, isError, isLoading } = useQuery({
        enabled: Boolean(session),
        queryFn: ({ signal }) => aurralApi.playlist(provider, id, signal),
        queryKey: ['aurral', session?.username, 'playlist', provider, id],
        staleTime: 5 * 60_000,
    });
    const owned = useQuery({
        enabled: Boolean(serverId && data?.tracks.length),
        queryFn: ({ signal }) => findOwned(serverId, data!.tracks, signal),
        queryKey: ['aurral', session?.username, 'tengo', serverId, provider, id],
        staleTime: 60_000,
    });
    const save = useMutation({
        mutationFn: () => aurralApi.save(provider, id),
        onError: () => toast.error({ message: 'No se ha podido guardar la playlist' }),
        onSuccess: () => {
            toast.success({ message: 'Playlist guardada en tu biblioteca' });
            queryClient.invalidateQueries();
        },
        retry: false,
    });
    const tracks = data?.tracks ?? [];
    const songs = tracks.map((track) => owned.data?.[track.key]).filter((s): s is Song => !!s);
    const play = (type: Play, songId?: string) => player.addToQueueByData(songs, type, songId);
    const saved = data?.saved || save.isSuccess;

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                <h1 className={styles.title}>
                    {data?.playlist ? spanishName(data.playlist) : 'Playlist'}
                </h1>
            </div>
            {!session && <AurralLogin />}
            <div className={styles.detail}>
                <AurralCover size={120} url={data?.playlist?.imageUrl ?? null} />
                <div className={styles.grow}>
                    <div className={styles.muted}>
                        {isLoading
                            ? 'Cargando…'
                            : owned.isLoading
                              ? `${tracks.length} canciones • mirando cuáles tienes…`
                              : tracks.length > 0
                                ? `Tienes ${songs.length} de ${tracks.length} canciones`
                                : ''}
                    </div>
                    <div className={styles.header}>
                        {tracks.length > 0 && (
                            <button
                                className={styles.chip}
                                disabled={saved || save.isPending}
                                onClick={() => save.mutate()}
                                type="button"
                            >
                                {saved ? 'Guardada' : save.isPending ? 'Guardando…' : 'Guardar'}
                            </button>
                        )}
                        <div className={styles.grow} />
                        <RoundButton
                            disabled={songs.length < 2}
                            icon="mediaShuffle"
                            label="Aleatorio"
                            onClick={() => play(Play.SHUFFLE)}
                        />
                        <RoundButton
                            disabled={songs.length === 0}
                            icon="mediaPlay"
                            label="Reproducir"
                            onClick={() => play(Play.NOW)}
                            play
                        />
                    </div>
                </div>
            </div>
            {isError && <p className={styles.muted}>No se ha podido abrir la playlist</p>}
            {data && tracks.length === 0 && (
                <p className={styles.muted}>Esta playlist está vacía</p>
            )}
            <div>
                {tracks.map((track) => {
                    const song = owned.data?.[track.key];
                    return song ? (
                        <SongRow
                            key={track.key}
                            onPlay={() => play(Play.NOW, song.id)}
                            song={song}
                        />
                    ) : (
                        <AurralTrackRow key={track.key} track={track} />
                    );
                })}
            </div>
        </div>
    );
};

const AurralPlaylistRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <AurralPlaylistPage />
        </AnimatedPage>
    </PageErrorBoundary>
);

export default AurralPlaylistRoute;
