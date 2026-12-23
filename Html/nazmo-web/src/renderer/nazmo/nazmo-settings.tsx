import type { ReactNode } from 'react';

import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';

import { logoutAurral, useAurralAvailable, useAurralSession } from './aurral-api';
import { AurralLogin, normalize } from './aurral-ui';
import { openNazmoAbout } from './nazmo-about';
import { Backup, Equalizer, Keys } from './nazmo-advanced';
import { Chips, Entry, type IconName } from './nazmo-entry';
import { canPickOutput, headsetPrefs, useOutputs } from './nazmo-headset';
import { useReviews } from './nazmo-review';
import { setUsesSonic, usesSonic } from './nazmo-sonic';
import { isSwipeEnabled, setSwipeEnabled } from './nazmo-swipe';
import { NAZMO_ROUTES, RoundButton, SearchField } from './nazmo-ui';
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
    useLyricsSettings,
    usePlaybackSettings,
    useSettingsStoreActions,
} from '/@/renderer/store/settings.store';
import { hasFeature } from '/@/shared/api/utils';
import { Icon } from '/@/shared/components/icon/icon';
import { Switch } from '/@/shared/components/switch/switch';
import { toast } from '/@/shared/components/toast/toast';
import { ServerFeature } from '/@/shared/types/features-types';
import { PlayerStyle } from '/@/shared/types/types';

const QUALITIES = [
    { bitrate: undefined, label: 'Original' },
    { bitrate: 320, label: '320' },
    { bitrate: 192, label: '192' },
    { bitrate: 128, label: '128' },
];
const LEVELS: { label: string; value: 'album' | 'no' | 'track' }[] = [
    { label: 'No', value: 'no' },
    { label: 'Por canción', value: 'track' },
    { label: 'Por álbum', value: 'album' },
];
const FADES = [3, 5, 8, 12];
const LOTS = [5, 10, 20, 40];

const Source = () => {
    const queryClient = useQueryClient();
    const server = useCurrentServer();
    const { logout } = useAuthStoreActions();
    const { clearQueue } = usePlayerActions();
    const aurral = useAurralAvailable();
    const session = useAurralSession();

    const leave = async () => {
        clearQueue();
        await queryClient.cancelQueries();
        logoutAurral();
        logout();
        setTimeout(() => queryClient.clear(), 0);
    };

    return (
        <>
            <div className={styles.globe}>
                <Entry
                    color="#4a90e2"
                    icon="library"
                    subtitle={server?.username ? `Conectado como ${server.username}` : undefined}
                    title={server?.name || 'Navidrome'}
                />
                {aurral && (
                    <Entry
                        color="#26a69a"
                        icon="download"
                        subtitle={session ? `Conectado como ${session.username}` : 'Sin conectar'}
                        title="Aurral"
                    >
                        {session && (
                            <button className={styles.chip} onClick={logoutAurral} type="button">
                                Desconectar
                            </button>
                        )}
                    </Entry>
                )}
            </div>
            {aurral && !session && <AurralLogin />}
            <div className={styles.globe}>
                <Entry color="#c62828" icon="signOut" onClick={leave} title="Cerrar sesión" />
            </div>
        </>
    );
};

const Sound = () => {
    const { setSettings, setTranscodingConfig } = useSettingsStoreActions();
    const { audioFadeOnStatusChange, mpvProperties, transcode } = usePlaybackSettings();
    const { crossfadeDuration, transitionType } = usePlayerProperties();
    const { setCrossfadeDuration, setTransitionType } = usePlayerActions();
    const fade = transitionType === PlayerStyle.CROSSFADE;
    return (
        <>
            <div className={styles.globe}>
                <Entry
                    subtitle="En kbps. Con menos calidad se gastan menos datos"
                    title="Calidad"
                />
                <div className={styles.entry}>
                    <Chips
                        active={transcode.enabled ? transcode.bitrate : undefined}
                        items={QUALITIES.map((q) => ({ label: q.label, value: q.bitrate }))}
                        onPick={(bitrate) =>
                            setTranscodingConfig({
                                ...transcode,
                                bitrate,
                                enabled: bitrate !== undefined,
                                format: bitrate === undefined ? undefined : 'mp3',
                            })
                        }
                    />
                </div>
            </div>
            <div className={styles.globe}>
                <Entry
                    subtitle="Mezcla el final de una canción con el principio de la otra"
                    title="Fundidos"
                >
                    <Switch
                        aria-label="Fundidos"
                        checked={fade}
                        onChange={(event) =>
                            setTransitionType(
                                event.currentTarget.checked
                                    ? PlayerStyle.CROSSFADE
                                    : PlayerStyle.GAPLESS,
                            )
                        }
                    />
                </Entry>
                {fade && (
                    <div className={styles.entry}>
                        <Chips
                            active={crossfadeDuration}
                            items={FADES.map((s) => ({ label: `${s} s`, value: s }))}
                            onPick={setCrossfadeDuration}
                        />
                    </div>
                )}
                <Entry subtitle="Baja y sube el volumen poco a poco" title="Pausa suave">
                    <Switch
                        aria-label="Pausa suave"
                        checked={audioFadeOnStatusChange}
                        onChange={(event) =>
                            setSettings({
                                playback: { audioFadeOnStatusChange: event.currentTarget.checked },
                            })
                        }
                    />
                </Entry>
            </div>
            <div className={styles.globe}>
                <Entry
                    subtitle="Para que no haya canciones mucho más altas que otras. Solo si tu música trae ese dato (ReplayGain)"
                    title="Igualar volumen"
                />
                <div className={styles.entry}>
                    <Chips
                        active={mpvProperties.replayGainMode}
                        items={LEVELS}
                        onPick={(replayGainMode) =>
                            setSettings({ playback: { mpvProperties: { replayGainMode } } })
                        }
                    />
                </div>
            </div>
        </>
    );
};

const Radio = () => {
    const server = useCurrentServer();
    const hasSonic = hasFeature(server, ServerFeature.SONIC_SIMILARITY);
    const [sonic, setSonic] = useState(usesSonic);
    const { setSettings } = useSettingsStoreActions();
    const autoDJ = useAutoDJSettings();
    return (
        <div className={styles.globe}>
            <Entry
                subtitle="Al acabar una canción o una lista, la música sigue sola con canciones parecidas."
                title="Cola inteligente"
            >
                <Switch
                    aria-label="Cola inteligente"
                    checked={autoDJ.enabled}
                    onChange={(event) =>
                        setSettings({ autoDJ: { enabled: event.currentTarget.checked } })
                    }
                />
            </Entry>
            {autoDJ.enabled && (
                <>
                    <Entry title="Canciones que añade la cola inteligente" />
                    <div className={styles.entry}>
                        <Chips
                            active={autoDJ.itemCount}
                            items={LOTS.map((n) => ({ label: `${n}`, value: n }))}
                            onPick={(itemCount) => setSettings({ autoDJ: { itemCount } })}
                        />
                    </div>
                </>
            )}
            <Entry
                subtitle={
                    hasSonic
                        ? 'Radios, mixes y cola inteligente buscan primero canciones que suenan parecido.'
                        : 'Tu Navidrome no lo ofrece. Se usan sus canciones parecidas.'
                }
                title="AudioMuse"
            >
                {hasSonic && (
                    <Switch
                        aria-label="AudioMuse"
                        checked={sonic}
                        onChange={(event) => {
                            setUsesSonic(event.currentTarget.checked);
                            setSonic(event.currentTarget.checked);
                        }}
                    />
                )}
            </Entry>
        </div>
    );
};

const Player = () => {
    const { setSettings } = useSettingsStoreActions();
    const lyrics = useLyricsSettings();
    const [swipe, setSwipe] = useState(isSwipeEnabled);
    return (
        <div className={styles.globe}>
            <Entry
                subtitle="En el móvil: hacia la derecha añade a la cola. En la cola, derecha pone a continuación e izquierda quita."
                title="Acciones al deslizar"
            >
                <Switch
                    aria-label="Acciones al deslizar"
                    checked={swipe}
                    onChange={(event) => {
                        setSwipeEnabled(event.currentTarget.checked);
                        setSwipe(event.currentTarget.checked);
                    }}
                />
            </Entry>
            <Entry subtitle="La letra avanza sola con la canción" title="Seguir la letra">
                <Switch
                    aria-label="Seguir la letra"
                    checked={lyrics.follow}
                    onChange={(event) =>
                        setSettings({ lyrics: { follow: event.currentTarget.checked } })
                    }
                />
            </Entry>
        </div>
    );
};

const Headset = () => {
    const { setSettings } = useSettingsStoreActions();
    const playback = usePlaybackSettings();
    const { allow, outputs } = useOutputs();
    const [pause, setPause] = useState(headsetPrefs.pause);
    const [resume, setResume] = useState(headsetPrefs.resume);
    const active = playback.audioDeviceId || 'default';
    const search = () =>
        allow().catch(() =>
            toast.error({ message: 'Sin ese permiso no se pueden ver los dispositivos' }),
        );

    return (
        <>
            <div className={styles.globe}>
                <Entry
                    subtitle="Reproducir, pausa, siguiente y anterior funcionan desde los cascos y desde las teclas multimedia."
                    title="Botones de los cascos"
                />
            </div>
            {!canPickOutput() && (
                <p className={styles.muted}>
                    {window.isSecureContext
                        ? 'Este navegador no deja elegir por dónde suena: se cambia en el propio aparato.'
                        : 'Para elegir por dónde suena hay que entrar con https.'}
                </p>
            )}
            {canPickOutput() && outputs.length === 0 && (
                <div className={styles.globe}>
                    <Entry
                        subtitle="El navegador pide permiso para el micrófono para enseñar los nombres. No se graba nada."
                        title="Elegir por dónde suena"
                    >
                        <button className={styles.chip} onClick={search} type="button">
                            Buscar
                        </button>
                    </Entry>
                </div>
            )}
            {outputs.length > 0 && (
                <>
                    <div className={styles.globe}>
                        {outputs.map((device) => (
                            <Entry
                                icon="volumeNormal"
                                key={device.deviceId}
                                onClick={() =>
                                    setSettings({ playback: { audioDeviceId: device.deviceId } })
                                }
                                subtitle={device.deviceId === active ? 'Suena por aquí' : undefined}
                                title={device.label}
                            />
                        ))}
                    </div>
                    <div className={styles.globe}>
                        <Entry
                            subtitle="La música se para en vez de seguir por el altavoz"
                            title="Pausar al desconectar los cascos"
                        >
                            <Switch
                                aria-label="Pausar al desconectar los cascos"
                                checked={pause}
                                onChange={(event) => {
                                    headsetPrefs.setPause(event.currentTarget.checked);
                                    setPause(event.currentTarget.checked);
                                }}
                            />
                        </Entry>
                        <Entry
                            subtitle="Sigue por donde iba"
                            title="Reanudar al conectar los cascos"
                        >
                            <Switch
                                aria-label="Reanudar al conectar los cascos"
                                checked={resume}
                                onChange={(event) => {
                                    headsetPrefs.setResume(event.currentTarget.checked);
                                    setResume(event.currentTarget.checked);
                                }}
                            />
                        </Entry>
                    </div>
                </>
            )}
        </>
    );
};

const PAGES: Record<string, { content: () => ReactNode; title: string }> = {
    ajustes: { content: () => <Backup />, title: 'Copia de los ajustes' },
    cascos: { content: () => <Headset />, title: 'Dispositivos y cascos' },
    ecualizador: { content: () => <Equalizer />, title: 'Ecualizador' },
    fuente: { content: () => <Source />, title: 'Fuente' },
    radio: { content: () => <Radio />, title: 'Radio y mixes' },
    reproductor: { content: () => <Player />, title: 'Reproductor' },
    sonido: { content: () => <Sound />, title: 'Sonido' },
    teclas: { content: () => <Keys />, title: 'Atajos de teclado' },
};

interface MenuEntry {
    color: string;
    icon: IconName;
    open: (() => void) | string;
    subtitle: string;
    title: string;
    words: string;
}

const Settings = () => {
    const navigate = useNavigate();
    const server = useCurrentServer();
    const aurral = useAurralAvailable();
    const [params, setParams] = useSearchParams();
    const { data: reviews } = useReviews();
    const [query, setQuery] = useState('');
    const page = PAGES[params.get('p') ?? ''];

    if (page) {
        return (
            <div className={styles.page}>
                <div className={styles.header}>
                    <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                    <h1 className={styles.title}>{page.title}</h1>
                </div>
                {page.content()}
            </div>
        );
    }

    const groups: MenuEntry[][] = [
        [
            {
                color: '#4a90e2',
                icon: 'itemSong',
                open: 'fuente',
                subtitle: server?.name || 'Servidores y bibliotecas',
                title: 'Fuente',
                words: 'servidor navidrome aurral usuario cuenta cerrar sesion',
            },
        ],
        [
            {
                color: '#1db954',
                icon: 'volumeMax',
                open: 'sonido',
                subtitle: 'Calidad, fundidos y volumen',
                title: 'Sonido',
                words: 'original kbps datos fundido pausa suave igualar replaygain',
            },
            {
                color: '#d81b60',
                icon: 'settings2',
                open: 'ecualizador',
                subtitle: 'Graves, voces y agudos',
                title: 'Ecualizador',
                words: 'eq graves agudos bandas sonido',
            },
            {
                color: '#26a69a',
                icon: 'volumeNormal',
                open: 'cascos',
                subtitle: 'Por dónde suena y qué hacer al quitarlos',
                title: 'Dispositivos y cascos',
                words: 'altavoz bluetooth auriculares salida desconectar',
            },
        ],
        [
            {
                color: '#8e5bd6',
                icon: 'mediaPlay',
                open: 'reproductor',
                subtitle: 'Gestos y letra',
                title: 'Reproductor',
                words: 'deslizar gestos cola letra seguir',
            },
            {
                color: '#5c6bc0',
                icon: 'keyboard',
                open: 'teclas',
                subtitle: 'Para el ordenador',
                title: 'Atajos de teclado',
                words: 'teclas espacio pausa siguiente volumen',
            },
            {
                color: '#e67e22',
                icon: 'radio',
                open: 'radio',
                subtitle: 'Cola inteligente y AudioMuse',
                title: 'Radio y mixes',
                words: 'cola inteligente parecidas autoplay audiomuse',
            },
        ],
        [
            {
                color: '#757575',
                icon: 'download',
                open: 'ajustes',
                subtitle: 'Guardar, cargar o restablecer',
                title: 'Copia de los ajustes',
                words: 'exportar importar restablecer reiniciar avanzado',
            },
            {
                color: '#546e7a',
                icon: 'info',
                open: () => openNazmoAbout('Acerca de Nazmo'),
                subtitle: 'Hecho a partir de Feishin',
                title: 'Acerca de Nazmo',
                words: 'ayuda version creditos',
            },
        ],
    ];
    const words = normalize(query).split(' ').filter(Boolean);
    const hits = groups
        .map((group) =>
            group.filter((item) => {
                const text = normalize(`${item.title} ${item.subtitle} ${item.words}`);
                return words.every((word) => text.includes(word));
            }),
        )
        .filter((group) => group.length > 0);

    return (
        <div className={styles.page}>
            <div className={styles.tiles}>
                {(aurral || reviews) && (
                    <Link
                        className={styles.tile}
                        to={`${NAZMO_ROUTES.REQUESTS}${reviews?.pendientes ? '?ver=revisar' : ''}`}
                    >
                        <Icon icon="add" />
                        {`Solicitudes${reviews?.pendientes ? ` (${reviews.pendientes})` : ''}`}
                    </Link>
                )}
                <Link className={styles.tile} to={NAZMO_ROUTES.DOWNLOADS}>
                    <Icon icon="download" />
                    Descargas
                </Link>
            </div>
            <div className={styles.header}>
                <h1 className={styles.title}>Configuración</h1>
            </div>
            <SearchField onChange={setQuery} placeholder="Buscar en ajustes" value={query} />
            {hits.map((group) => (
                <div className={styles.globe} key={group[0].title}>
                    {group.map((item) => (
                        <Entry
                            color={item.color}
                            icon={item.icon}
                            key={item.title}
                            onClick={() =>
                                typeof item.open === 'string'
                                    ? setParams({ p: item.open })
                                    : item.open()
                            }
                            subtitle={item.subtitle}
                            title={item.title}
                        />
                    ))}
                </div>
            ))}
            {hits.length === 0 && (
                <p className={styles.muted}>No hay ningún ajuste con «{query}».</p>
            )}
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
