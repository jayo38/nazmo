import { useSearchParams } from 'react-router';

import {
    downloadLoose,
    isDownloaded,
    removeDownload,
    useOffline,
    useOfflineList,
} from './nazmo-offline';
import { SongPage } from './nazmo-playlist';
import { countLabel, ItemCover, RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { ContextMenu } from '/@/shared/components/context-menu/context-menu';
import { LibraryItem, Song } from '/@/shared/types/domain-types';

const size = (bytes: number) =>
    bytes > 1e9 ? `${(bytes / 1e9).toFixed(1)} GB` : `${Math.max(1, Math.round(bytes / 1e6))} MB`;

/** Menú ⋮ de una canción: guardarla en este navegador. */
export const OfflineAction = ({ songs }: { songs: Song[] }) => {
    const { index } = useOffline();
    const saved = songs.length > 0 && songs.every((song) => isDownloaded(index, song));
    return (
        <ContextMenu.Item
            disabled={saved || songs.length === 0}
            leftIcon={saved ? 'check' : 'download'}
            onSelect={() => void downloadLoose(songs)}
        >
            {saved ? 'Descargada' : 'Descargar'}
        </ContextMenu.Item>
    );
};

const Downloaded = ({ listKey }: { listKey: string }) => {
    const { list, songs } = useOfflineList(listKey);
    return (
        <SongPage
            cover={
                <ItemCover
                    id={songs[0]?.imageId ?? null}
                    itemType={LibraryItem.SONG}
                    serverId={songs[0]?._serverId}
                    size={120}
                />
            }
            downloadKey={listKey}
            isError={false}
            isLoading={false}
            itemType={LibraryItem.SONG}
            songs={songs}
            title={list?.name ?? 'Descargas'}
        />
    );
};

const Downloads = () => {
    const [params, setParams] = useSearchParams();
    const { index } = useOffline();
    const total = Object.values(index.sizes).reduce((sum, value) => sum + value, 0);
    const listKey = params.get('l');
    if (listKey) return <Downloaded key={listKey} listKey={listKey} />;

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <h1 className={styles.title}>Descargas</h1>
            </div>
            <p className={styles.muted}>
                {index.lists.length > 0
                    ? `${countLabel(Object.keys(index.songs).length)} • ${size(total)} en este navegador`
                    : 'Aún no hay nada. Abre una playlist o un álbum y pulsa el botón de descargar.'}
            </p>
            {!window.isSecureContext && (
                <p className={styles.muted}>
                    Has entrado con http. Lo descargado suena mientras tengas la página abierta;
                    para abrirla sin conexión hace falta entrar con https.
                </p>
            )}
            {index.lists.map((list) => {
                const first = index.songs[list.ids[0]];
                return (
                    <Row
                        cover={
                            <ItemCover
                                id={first?.imageId ?? null}
                                itemType={LibraryItem.SONG}
                                serverId={first?._serverId}
                                size={52}
                            />
                        }
                        key={list.key}
                        onClick={() => setParams({ l: list.key })}
                        subtitle={countLabel(list.ids.length)}
                        title={list.name}
                        trailing={
                            <RoundButton
                                icon="delete"
                                label={`Quitar descarga de ${list.name}`}
                                onClick={() => void removeDownload(list.key)}
                            />
                        }
                    />
                );
            })}
        </div>
    );
};

const DownloadsRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Downloads />
        </AnimatedPage>
    </PageErrorBoundary>
);

export default DownloadsRoute;
