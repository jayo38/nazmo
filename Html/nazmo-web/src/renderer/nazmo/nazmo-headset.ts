import { useEffect, useState } from 'react';

import { usePlayerActions, usePlayerStatus } from '/@/renderer/store';
import { PlayerStatus } from '/@/shared/types/types';

const PAUSE = 'nazmo_cascos_pausar';
const RESUME = 'nazmo_cascos_reanudar';

export const headsetPrefs = {
    pause: () => localStorage.getItem(PAUSE) !== '0',
    resume: () => localStorage.getItem(RESUME) === '1',
    setPause: (on: boolean) => localStorage.setItem(PAUSE, on ? '1' : '0'),
    setResume: (on: boolean) => localStorage.setItem(RESUME, on ? '1' : '0'),
};

/** El navegador solo deja elegir la salida en ordenador y entrando con https. */
export const canPickOutput = () =>
    Boolean(navigator.mediaDevices?.enumerateDevices) &&
    'AudioContext' in window &&
    'setSinkId' in AudioContext.prototype;

const listOutputs = async () =>
    (await navigator.mediaDevices.enumerateDevices()).filter(
        (device) => device.kind === 'audiooutput' && device.deviceId && device.label,
    );

/** Salidas de sonido con nombre. Vacío hasta que el navegador da permiso. */
export const useOutputs = () => {
    const [outputs, setOutputs] = useState<MediaDeviceInfo[]>([]);
    useEffect(() => {
        if (!canPickOutput()) return undefined;
        const refresh = () =>
            void listOutputs()
                .then(setOutputs)
                .catch(() => undefined);
        refresh();
        navigator.mediaDevices.addEventListener('devicechange', refresh);
        return () => navigator.mediaDevices.removeEventListener('devicechange', refresh);
    }, []);
    const allow = async () => {
        // Los nombres solo salen con el permiso del micrófono; se cierra al momento, no se graba nada.
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        stream.getTracks().forEach((track) => track.stop());
        setOutputs(await listOutputs());
    };
    return { allow, outputs };
};

/** Pausa al desconectar los cascos y, si se quiere, sigue al conectarlos. */
export const useHeadset = () => {
    const { mediaPause, mediaPlay } = usePlayerActions();
    const status = usePlayerStatus();
    const { outputs } = useOutputs();
    const [count, setCount] = useState(0);
    useEffect(() => {
        if (outputs.length === count) return;
        const before = count;
        setCount(outputs.length);
        if (before === 0) return;
        if (outputs.length < before && status === PlayerStatus.PLAYING && headsetPrefs.pause()) {
            mediaPause();
        }
        if (outputs.length > before && status !== PlayerStatus.PLAYING && headsetPrefs.resume()) {
            mediaPlay();
        }
    }, [count, mediaPause, mediaPlay, outputs.length, status]);
};
