import clsx from 'clsx';
import { Suspense, useEffect } from 'react';
import { Outlet, useLocation } from 'react-router';

import styles from './main-content.module.css';

import { ExpandedListContainer } from '/@/renderer/components/item-list/expanded-list-container';
import { ExpandedListItem } from '/@/renderer/components/item-list/expanded-list-item';
import { useIsRadioActive } from '/@/renderer/features/radio/hooks/use-radio-player';
import { FullScreenVisualizerOverlay } from '/@/renderer/layouts/default-layout/full-screen-visualizer-overlay';
import { LeftSidebar } from '/@/renderer/layouts/default-layout/left-sidebar';
import { NazmoDock } from '/@/renderer/nazmo/nazmo-player';
import { QueuePanel, usePanel } from '/@/renderer/nazmo/nazmo-queue';
import { AppRoute } from '/@/renderer/router/routes';
import { useGlobalExpanded, usePlayerSong, useSetFullScreenPlayerStore } from '/@/renderer/store';
import { Spinner } from '/@/shared/components/spinner/spinner';

/** Como la app de PC: barra a la izquierda, contenido en el centro y reproductor a la derecha. */
export const MainContent = ({ shell }: { shell?: boolean }) => {
    const { pathname } = useLocation();
    const song = usePlayerSong();
    const isRadio = useIsRadioActive();
    const setFull = useSetFullScreenPlayerStore();
    const queueOpen = usePanel((state) => state.queue);
    const hasPlayer = !shell && pathname !== AppRoute.LOGIN && (Boolean(song) || isRadio);

    // Al ir a otra página se cierran la cola y la pantalla completa.
    useEffect(() => {
        usePanel.setState({ queue: false });
        setFull({ expanded: false });
    }, [pathname, setFull]);

    return (
        <div
            className={clsx(styles.mainContentContainer, {
                [styles.shell]: shell,
                [styles.withPlayer]: hasPlayer,
            })}
            id="main-content"
        >
            {!shell && (
                <>
                    <FullScreenVisualizerOverlay />
                    <LeftSidebar />
                </>
            )}
            <div className={styles.mainContentBody}>
                <div className={styles.mainContentBodyScroll}>
                    <Suspense fallback={<Spinner container />}>
                        <Outlet />
                    </Suspense>
                </div>
                <GlobalExpandedPanel />
                {hasPlayer && queueOpen && <QueuePanel />}
            </div>
            {hasPlayer && <NazmoDock />}
        </div>
    );
};

function GlobalExpandedPanel() {
    const globalExpanded = useGlobalExpanded();

    if (!globalExpanded) return null;

    return (
        <ExpandedListContainer>
            <ExpandedListItem item={globalExpanded.item} itemType={globalExpanded.itemType} />
        </ExpandedListContainer>
    );
}
