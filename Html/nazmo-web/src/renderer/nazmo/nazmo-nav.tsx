import { Link, useLocation } from 'react-router';

import NazmoLogo from './nazmo-logo.png';
import styles from './nazmo.module.css';

import { AppMenu } from '/@/renderer/features/titlebar/components/app-menu';
import { AppRoute } from '/@/renderer/router/routes';
import { DropdownMenu } from '/@/shared/components/dropdown-menu/dropdown-menu';
import { Icon } from '/@/shared/components/icon/icon';

const HOME = { icon: 'nazmoHome', label: 'Inicio', to: AppRoute.HOME } as const;
const SEARCH = { icon: 'search', label: 'Buscar', to: '/search/song' } as const;
const LIBRARY = { icon: 'library', label: 'Biblioteca', to: AppRoute.PLAYLISTS } as const;
const SETTINGS = { icon: 'settings2', label: 'Ajustes', to: AppRoute.SETTINGS } as const;

const isActive = (to: string, pathname: string) => {
    if (to === AppRoute.HOME) return pathname === '/' || pathname.startsWith('/aurral');
    if (to === AppRoute.PLAYLISTS)
        return ['/favorites', '/library', '/playlists', '/radio'].some((p) =>
            pathname.startsWith(p),
        );
    return pathname.startsWith(to.split('/').slice(0, 2).join('/'));
};

const NavItem = ({
    icon,
    label,
    to,
}: typeof HOME | typeof LIBRARY | typeof SEARCH | typeof SETTINGS) => {
    const { pathname } = useLocation();
    return (
        <Link className={styles.navItem} data-active={isActive(to, pathname)} to={to}>
            <Icon icon={icon} />
            <span>{label}</span>
        </Link>
    );
};

export const NazmoRail = () => (
    <nav className={styles.rail} id="left-sidebar">
        <DropdownMenu position="right-start">
            <DropdownMenu.Target>
                <button
                    aria-label="Menú de Nazmo"
                    className={styles.logo}
                    title="Nazmo"
                    type="button"
                >
                    <img alt="Nazmo" height="44" src={NazmoLogo} width="44" />
                </button>
            </DropdownMenu.Target>
            <DropdownMenu.Dropdown>
                <AppMenu />
            </DropdownMenu.Dropdown>
        </DropdownMenu>
        <NavItem {...HOME} />
        <NavItem {...SEARCH} />
        <NavItem {...LIBRARY} />
        <div className={styles.spacer} />
        <NavItem {...SETTINGS} />
    </nav>
);

export const NazmoBottomBar = () => (
    <nav className={styles.bottomBar} id="nazmo-bottom-bar">
        <NavItem {...HOME} />
        <NavItem {...SEARCH} />
        <NavItem {...LIBRARY} />
        <NavItem {...SETTINGS} />
    </nav>
);
