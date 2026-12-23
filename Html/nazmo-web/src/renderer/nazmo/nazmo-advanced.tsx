import type { KeyboardEvent } from 'react';

import { closeAllModals, openModal } from '@mantine/modals';
import { useContext, useRef, useState } from 'react';

import { Chips, Entry } from './nazmo-entry';
import styles from './nazmo.module.css';

import { WebAudioContext } from '/@/renderer/features/player/context/webaudio-context';
import {
    type BindingActions,
    migrateSettings,
    type SettingsState,
    useHotkeySettings,
    usePlaybackSettings,
    useSettingsForExport,
    useSettingsStoreActions,
    ValidationSettingsStateSchema,
} from '/@/renderer/store';
import { ConfirmModal } from '/@/shared/components/modal/modal';
import { Switch } from '/@/shared/components/switch/switch';
import { Text } from '/@/shared/components/text/text';
import { toast } from '/@/shared/components/toast/toast';
import {
    keyboardCodeToHotkeyKey,
    MODIFIER_KEY_CODES,
} from '/@/shared/utils/keyboard-code-to-hotkey';

const PRESETS = [
    { gains: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0], label: 'Plano' },
    { gains: [6, 5, 4, 2, 1, 0, 0, 0, 0, 0, 0, 0], label: 'Más graves' },
    { gains: [0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6], label: 'Más agudos' },
    { gains: [-1, 0, 1, 2, 3, 4, 4, 3, 2, 1, 0, -1], label: 'Voces' },
    { gains: [-1, 0, 2, 3, 3, 2, 0, -1, -1, 0, 0, 0], label: 'Pop' },
    { gains: [3, 2, 1, 0, -1, 0, 1, 2, 2, 2, 3, 3], label: 'Rock' },
    { gains: [4, 3, 1, 0, -1, 0, 1, 0, 0, 2, 3, 4], label: 'Electrónica' },
    { gains: [0, 0, 0, 0, 0, 0, -1, -1, 0, 0, 0, -3], label: 'Clásica' },
];

const hertz = (freq: number) => (freq >= 1000 ? `${freq / 1000} kHz` : `${freq} Hz`);

interface EqualizerNodes {
    eqFilters: BiquadFilterNode[];
    preampGain: GainNode;
}

const applyEqualizer = (
    dsp: EqualizerNodes | null | undefined,
    enabled: boolean,
    preamp: number,
    gains: number[],
) => {
    if (!dsp) return;
    dsp.preampGain.gain.value = enabled ? 10 ** (preamp / 20) : 1;
    dsp.eqFilters.forEach((filter, i) => {
        filter.gain.value = enabled ? (gains[i] ?? 0) : 0;
    });
};

export const Equalizer = () => {
    const { equalizer } = usePlaybackSettings();
    const { setSettings } = useSettingsStoreActions();
    const { webAudio } = useContext(WebAudioContext);
    const gains = equalizer.bands.map((band) => band.gain);
    const active = PRESETS.find((preset) => preset.gains.every((g, i) => g === gains[i]));

    const save = (enabled: boolean, next: number[]) => {
        const bands = equalizer.bands.map((band, i) => ({ ...band, gain: next[i] ?? 0 }));
        // Al subir bandas se baja un poco el total para que no distorsione.
        const preamp = -Math.max(0, ...next);
        setSettings({ playback: { equalizer: { bands, enabled, preamp } } });
        applyEqualizer(webAudio?.dsp, enabled, preamp, next);
    };

    return (
        <>
            <div className={styles.globe}>
                <Entry subtitle="Solo cambia el sonido en este navegador" title="Ecualizador">
                    <Switch
                        aria-label="Ecualizador"
                        checked={equalizer.enabled}
                        onChange={(event) => save(event.currentTarget.checked, gains)}
                    />
                </Entry>
                {equalizer.enabled && (
                    <div className={styles.entry}>
                        <Chips
                            active={active?.label}
                            items={PRESETS.map(({ label }) => ({ label, value: label }))}
                            onPick={(label) =>
                                save(true, PRESETS.find((p) => p.label === label)!.gains)
                            }
                        />
                    </div>
                )}
            </div>
            {equalizer.enabled && (
                <div className={styles.globe}>
                    {equalizer.bands.map((band, i) => (
                        <label className={styles.band} key={band.freq}>
                            <span>{hertz(band.freq)}</span>
                            <input
                                max={12}
                                min={-12}
                                onChange={(event) =>
                                    save(
                                        true,
                                        gains.map((gain, j) =>
                                            j === i ? Number(event.target.value) : gain,
                                        ),
                                    )
                                }
                                step={1}
                                type="range"
                                value={band.gain}
                            />
                            <span>{`${band.gain > 0 ? '+' : ''}${band.gain} dB`}</span>
                        </label>
                    ))}
                </div>
            )}
        </>
    );
};

const KEYS: { action: BindingActions; title: string }[] = [
    { action: 'playPause' as BindingActions, title: 'Reproducir o pausar' },
    { action: 'next' as BindingActions, title: 'Siguiente' },
    { action: 'previous' as BindingActions, title: 'Anterior' },
    { action: 'volumeUp' as BindingActions, title: 'Subir el volumen' },
    { action: 'volumeDown' as BindingActions, title: 'Bajar el volumen' },
    { action: 'volumeMute' as BindingActions, title: 'Silenciar' },
    { action: 'favoriteCurrentToggle' as BindingActions, title: 'Me gusta a la que suena' },
    { action: 'toggleShuffle' as BindingActions, title: 'Aleatorio' },
    { action: 'toggleRepeat' as BindingActions, title: 'Repetir' },
    { action: 'navigateHome' as BindingActions, title: 'Ir a Inicio' },
];

const KEY_NAMES: Record<string, string> = {
    alt: 'Alt',
    arrowdown: '↓',
    arrowleft: '←',
    arrowright: '→',
    arrowup: '↑',
    enter: 'Intro',
    equal: '=',
    minus: '-',
    mod: 'Ctrl',
    shift: 'Mayús',
    space: 'Espacio',
};

const keyLabel = (hotkey: string) =>
    hotkey
        .split('+')
        .map((key) => KEY_NAMES[key] ?? key.toUpperCase())
        .join(' + ');

export const Keys = () => {
    const { bindings } = useHotkeySettings();
    const { setSettings } = useSettingsStoreActions();
    const [picking, setPicking] = useState<BindingActions | null>(null);

    const save = (action: BindingActions, hotkey: string) => {
        const next = { ...bindings, [action]: { ...bindings[action], hotkey } };
        // Una tecla solo hace una cosa: se le quita a la acción que la tuviera.
        for (const key of Object.keys(next) as BindingActions[])
            if (hotkey && key !== action && next[key].hotkey === hotkey)
                next[key] = { ...next[key], hotkey: '' };
        setSettings({ hotkeys: { bindings: next } });
    };

    const press = (action: BindingActions, event: KeyboardEvent) => {
        if (picking !== action || event.code === 'Tab') return;
        event.preventDefault();
        event.stopPropagation();
        if (event.code === 'Escape') {
            setPicking(null);
            return;
        }
        const key = MODIFIER_KEY_CODES.has(event.code) ? null : keyboardCodeToHotkeyKey(event.code);
        if (!key) return;
        const held = [
            event.ctrlKey && 'mod',
            event.altKey && 'alt',
            event.shiftKey && 'shift',
            event.metaKey && 'meta',
        ].filter(Boolean);
        save(action, [...held, key].join('+'));
        setPicking(null);
    };

    return (
        <>
            <p className={styles.muted}>
                Pulsa el botón y después la tecla que quieras. Escape cancela.
            </p>
            <div className={styles.globe}>
                {KEYS.map(({ action, title }) => {
                    const { hotkey } = bindings[action];
                    return (
                        <Entry key={action} title={title}>
                            <button
                                aria-label={`Tecla para ${title}`}
                                className={styles.chip}
                                data-active={picking === action}
                                onBlur={() => setPicking(null)}
                                onClick={() => setPicking(action)}
                                onKeyDownCapture={(event) => press(action, event)}
                                type="button"
                            >
                                {picking === action
                                    ? 'Pulsa una tecla'
                                    : hotkey
                                      ? keyLabel(hotkey)
                                      : 'Ninguna'}
                            </button>
                            {hotkey && (
                                <button
                                    className={styles.chip}
                                    onClick={() => save(action, '')}
                                    type="button"
                                >
                                    Quitar
                                </button>
                            )}
                        </Entry>
                    );
                })}
            </div>
        </>
    );
};

const confirm = (title: string, text: string, label: string, onConfirm: () => void) =>
    openModal({
        children: (
            <ConfirmModal
                labels={{ cancel: 'Cancelar', confirm: label }}
                onConfirm={() => {
                    closeAllModals();
                    onConfirm();
                }}
            >
                <Text>{text}</Text>
            </ConfirmModal>
        ),
        title,
    });

const readCopy = (text: string): null | SettingsState => {
    try {
        const content = JSON.parse(text);
        const migrated = migrateSettings(content, content?.version || 0);
        if (!ValidationSettingsStateSchema.safeParse(migrated).success) return null;
        const settings = { ...(migrated as SettingsState & { version?: number }) };
        delete settings.version;
        return settings;
    } catch {
        return null;
    }
};

export const Backup = () => {
    const settings = useSettingsForExport();
    const { reset, setSettings } = useSettingsStoreActions();
    const fileRef = useRef<HTMLInputElement>(null);

    const save = () => {
        const url = URL.createObjectURL(
            new Blob([JSON.stringify(settings)], { type: 'application/json' }),
        );
        const link = document.createElement('a');
        link.href = url;
        link.download = 'nazmo-ajustes.json';
        link.click();
        URL.revokeObjectURL(url);
    };

    const load = async (file: File | undefined) => {
        if (!file) return;
        const next = readCopy(await file.text());
        if (!next) {
            toast.error({ message: 'Ese archivo no es una copia de los ajustes de Nazmo Web' });
            return;
        }
        confirm('Cargar copia', 'Se cambiarán los ajustes de este navegador.', 'Cargar', () => {
            setSettings(next);
            toast.success({ message: 'Ajustes cargados' });
        });
    };

    return (
        <div className={styles.globe}>
            <Entry
                icon="download"
                onClick={save}
                subtitle="Descarga un archivo con los ajustes de este navegador. No lleva contraseñas"
                title="Guardar una copia"
            />
            <Entry
                icon="library"
                onClick={() => fileRef.current?.click()}
                subtitle="Usa un archivo guardado antes"
                title="Cargar una copia"
            />
            <Entry
                icon="refresh"
                onClick={() =>
                    confirm(
                        'Restablecer ajustes',
                        'Los ajustes de este navegador vuelven a como vienen de serie. Tu música, playlists y descargas no se tocan.',
                        'Restablecer',
                        reset,
                    )
                }
                subtitle="Vuelve a dejarlos como al principio"
                title="Restablecer ajustes"
            />
            <input
                accept="application/json,.json"
                hidden
                onChange={(event) => {
                    void load(event.target.files?.[0]);
                    event.target.value = '';
                }}
                ref={fileRef}
                type="file"
            />
        </div>
    );
};
