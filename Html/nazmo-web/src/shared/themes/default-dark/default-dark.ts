import { AppThemeConfiguration } from '/@/shared/themes/app-theme-types';

// Nazmo: mismos colores que la app de Android y PC (NaviampColors.Dark).
export const NAZMO_GREEN = 'rgb(29, 185, 84)';

export const defaultDark: AppThemeConfiguration = {
    app: {
        'scrollbar-handle-border-radius': '8px',
    },
    colors: {
        background: 'rgb(18, 18, 18)',
        'background-alternate': 'rgb(0, 0, 0)',
        foreground: 'rgb(255, 255, 255)',
        'foreground-muted': 'rgb(179, 179, 179)',
        primary: NAZMO_GREEN,
        'state-info': 'rgb(46, 119, 208)',
        'state-success': NAZMO_GREEN,
        surface: 'rgb(24, 24, 24)',
        'surface-foreground': 'rgb(255, 255, 255)',
    },
    mode: 'dark',
};
