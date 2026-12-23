import type { ReactNode } from 'react';

import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';

import { useAurralAvailable, useAurralSession } from './aurral-api';
import { openNazmoAbout } from './nazmo-about';
import { NAZMO_ROUTES } from './nazmo-ui';
import styles from './nazmo.module.css';

import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import {
    useAuthStoreActions,
    useCurrentServer,
    usePlayerActions,
    usePlayerProperties,
} from '/@/renderer/store';
import {
    useAutoDJSettings,
    usePlaybackSettings,
    useSettingsStoreActions,
} from '/@/renderer/store/settings.store';
import { AppIcon, Icon } from '/@/shared/components/icon/icon';
import { Switch } from '/@/shared/components/switch/switch';
import { PlayerStyle } from '/@/shared/types/types';

const QUALITIES = [
    { bitrate: undefined, label: 'Original' },
    { bitrate: 320, label: '320' },
    { bitrate: 192, label: '192' },
    { bitrate: 128, label: '128' },
];
const FADES = [3, 5, 8, 12];

const Setting = ({
    children,
    icon,
    onClick,
    subtitle,
    title,
}: {
    children?: ReactNode;
    icon: keyof typeof AppIcon;
    onClick?: () => void;
    subtitle?: string;
    title: string;
}) => {
    const content = (
        <>
            <Icon icon={icon} />
            <div className={styles.settingText}>
                <div className={styles.rowTitle}>{title}</div>
                {subtitle && <div className={styles.muted}>{subtitle}</div>}
            </div>
            {children}
        </>
    );
    return onClick ? (
        <button className={styles.setting} data-click onClick={onClick} type="button">
            {content}
        </button>
    ) : (
        <div className={styles.setting}>{content}</div>
    );
};

const Settings = () => {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const server = useCurrentServer();
    const { logout } = useAuthStoreActions();
    const { setSettings, setTranscodingConfig } = useSettingsStoreActions();
    const autoDJ = useAutoDJSettings();
    const { transcode } = usePlaybackSettings();
    const { crossfadeDuration, transitionType } = usePlayerProperties();
    const { clearQueue, setCrossfadeDuration, setTransitionType } = usePlayerActions();
    const aurral = useAurralAvailable();
    const aurralSession = useAurralSession();
    const fade = transitionType === PlayerStyle.CROSSFADE;
    const bitrate = transcode.enabled ? transcode.bitrate : undefined;

    const leave = async () => {
        clearQueue();
        await queryClient.cancelQueries();
        logout();
        setTimeout(() => queryClient.clear(), 0);
    };

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <h1 className={styles.title}>Ajustes</h1>
            </div>
            <h2 className={styles.section}>Reproducción</h2>
            <Setting
                icon="radio"
                subtitle="Al acabar la cola, sigue con canciones parecidas"
                title="Cola inteligente"
            >
                <Switch
                    aria-label="Cola inteligente"
                    checked={autoDJ.enabled}
                    onChange={(event) =>
                        setSettings({ autoDJ: { enabled: event.currentTarget.checked } })
                    }
                />
            </Setting>
            <Setting
                icon="mediaShuffle"
                subtitle="Mezcla el final de una con el principio de la otra"
                title="Fundido entre canciones"
            >
                <Switch
                    aria-label="Fundido entre canciones"
                    checked={fade}
                    onChange={(event) =>
                        setTransitionType(
                            event.currentTarget.checked
                                ? PlayerStyle.CROSSFADE
                                : PlayerStyle.GAPLESS,
                        )
                    }
                />
            </Setting>
            {fade && (
                <div className={styles.settingChips}>
                    {FADES.map((seconds) => (
                        <button
                            className={styles.chip}
                            data-active={crossfadeDuration === seconds}
                            key={seconds}
                            onClick={() => setCrossfadeDuration(seconds)}
                            type="button"
                        >
                            {seconds} s
                        </button>
                    ))}
                </div>
            )}
            <Setting
                icon="mediaPlay"
                subtitle="En kbps. Con menos calidad se gastan menos datos"
                title="Calidad del sonido"
            />
            <div className={styles.settingChips}>
                {QUALITIES.map((quality) => (
                    <button
                        className={styles.chip}
                        data-active={bitrate === quality.bitrate}
                        key={quality.label}
                        onClick={() =>
                            setTranscodingConfig({
                                ...transcode,
                                bitrate: quality.bitrate,
                                enabled: quality.bitrate !== undefined,
                                format: quality.bitrate === undefined ? undefined : 'mp3',
                            })
                        }
                        type="button"
                    >
                        {quality.label}
                    </button>
                ))}
            </div>
            <h2 className={styles.section}>Cuenta</h2>
            <Setting
                icon="library"
                subtitle={server?.username ? `Conectado como ${server.username}` : undefined}
                title={server?.name || 'Navidrome'}
            />
            {aurral && (
                <Setting
                    icon="download"
                    onClick={() => navigate(NAZMO_ROUTES.REQUESTS)}
                    subtitle={aurralSession ? 'Tus solicitudes' : 'Conectar'}
                    title="Aurral"
                />
            )}
            <Setting icon="signOut" onClick={leave} title="Cerrar sesión" />
            <h2 className={styles.section}>Más</h2>
            <Setting
                icon="settings2"
                onClick={() => navigate(NAZMO_ROUTES.SETTINGS_ADVANCED)}
                subtitle="Aspecto, teclas, letras, ecualizador y lo demás"
                title="Ajustes avanzados"
            />
            <Setting
                icon="info"
                onClick={() => openNazmoAbout('Acerca de Nazmo')}
                subtitle="Hecho a partir de Feishin"
                title="Acerca de Nazmo"
            />
        </div>
    );
};

export const NazmoSettingsRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Settings />
        </AnimatedPage>
    </PageErrorBoundary>
);
