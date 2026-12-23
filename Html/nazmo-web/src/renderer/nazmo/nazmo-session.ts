import { useEffect } from 'react';

import { logoutAurral } from './aurral-api';

import { useAuthStoreActions } from '/@/renderer/store';
import { toast } from '/@/shared/components/toast/toast';

// Cada 30 días se vuelve a pedir la contraseña. Todo se guarda en el navegador, nada en el servidor.
const LOGIN_KEY = 'nazmo_entrada';
const AURRAL_KEY = 'nazmo_usa_aurral';
const MAX_MS = 30 * 24 * 60 * 60 * 1000;
const CHECK_MS = 60 * 60 * 1000;

export const markLogin = () => localStorage.setItem(LOGIN_KEY, String(Date.now()));

/** Lo dice settings.js al abrir, así el formulario no cambia mientras carga. */
export const hasAurral = () => window.AURRAL === 'true';
export const usesAurral = () => localStorage.getItem(AURRAL_KEY) === '1';
export const setUsesAurral = (on: boolean) => localStorage.setItem(AURRAL_KEY, on ? '1' : '0');

export const useSessionLimit = () => {
    const { logout } = useAuthStoreActions();
    useEffect(() => {
        const check = () => {
            const since = Number(localStorage.getItem(LOGIN_KEY));
            if (!since) {
                markLogin();
                return;
            }
            // Sin conexión no se cierra: no se podría volver a entrar ni oír lo descargado.
            if (Date.now() - since < MAX_MS || !navigator.onLine) return;
            localStorage.removeItem(LOGIN_KEY);
            logoutAurral();
            logout();
            toast.info({ message: 'Por seguridad, vuelve a escribir tu contraseña' });
        };
        check();
        const timer = setInterval(check, CHECK_MS);
        return () => clearInterval(timer);
    }, [logout]);
};
