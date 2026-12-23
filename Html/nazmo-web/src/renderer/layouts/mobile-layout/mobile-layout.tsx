import clsx from 'clsx';
import { AnimatePresence } from 'motion/react';
import { Suspense, useEffect } from 'react';
import { Outlet, useLocation } from 'react-router';

import styles from './mobile-layout.module.css';

import { ContextMenuController } from '/@/renderer/features/context-menu/context-menu-controller';
import { FullScreenVisualizer } from '/@/renderer/features/player/components/full-screen-visualizer';
import { useVisibleHeight } from '/@/renderer/hooks/use-visible-height';
import { PlayerBar } from '/@/renderer/layouts/default-layout/player-bar';
import { WindowBar } from '/@/renderer/layouts/window-bar';
import { NazmoBottomBar } from '/@/renderer/nazmo/nazmo-nav';
import { NazmoMobilePlayer } from '/@/renderer/nazmo/nazmo-player';
import { AppRoute } from '/@/renderer/router/routes';
import {
    useFullScreenPlayerOverlayState,
    useSetFullScreenPlayerStore,
    useWindowBarStyle,
} from '/@/renderer/store';
import { Spinner } from '/@/shared/components/spinner/spinner';
import { Platform } from '/@/shared/types/types';

interface MobileLayoutProps {
    shell?: boolean;
}

export const MobileLayout = ({ shell }: MobileLayoutProps) => {
    const {
        expanded: isFullScreenPlayerExpanded,
        visualizerExpanded: isFullScreenVisualizerExpanded,
    } = useFullScreenPlayerOverlayState();
    const windowBarStyle = useWindowBarStyle();
    const setFullScreenPlayerStore = useSetFullScreenPlayerStore();
    const { pathname } = useLocation();
    useVisibleHeight();

    // Al cambiar de página (también con «atrás»), el reproductor grande se cierra.
    useEffect(() => {
        setFullScreenPlayerStore({ expanded: false, visualizerExpanded: false });
    }, [pathname, setFullScreenPlayerStore]);

    return (
        <>
            <div
                className={clsx(styles.layout, {
                    [styles.macos]: windowBarStyle === Platform.MACOS,
                    [styles.windows]: windowBarStyle === Platform.WINDOWS,
                })}
                id="mobile-layout"
            >
                {!shell && <WindowBar />}
                <main className={styles.mainContent}>
                    <Suspense fallback={<Spinner container />}>
                        <Outlet />
                    </Suspense>
                </main>
                {pathname !== AppRoute.LOGIN && (
                    <>
                        <PlayerBar />
                        {!shell && <NazmoBottomBar />}
                    </>
                )}
            </div>
            <AnimatePresence initial={false}>
                {isFullScreenPlayerExpanded && (
                    <div className={styles.fullScreenPlayerOverlay}>
                        <NazmoMobilePlayer />
                    </div>
                )}
            </AnimatePresence>
            <AnimatePresence initial={false}>
                {isFullScreenVisualizerExpanded && (
                    <div className={styles.fullScreenPlayerOverlay}>
                        <FullScreenVisualizer />
                    </div>
                )}
            </AnimatePresence>
            <ContextMenuController.Root />
        </>
    );
};
