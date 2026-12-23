import type { MouseEvent, ReactNode } from 'react';

import clsx from 'clsx';

import { useOfflineCover } from './nazmo-offline';
import styles from './nazmo.module.css';

import { ItemImage } from '/@/renderer/components/item-image/item-image';
import { AppIcon, Icon } from '/@/shared/components/icon/icon';
import { LibraryItem } from '/@/shared/types/domain-types';

export const NAZMO_ROUTES = {
    AURRAL_PLAYLIST: '/aurral/playlist/:provider/:id',
    DOWNLOADS: '/descargas',
    LIKED_OTHERS: '/favorites/otros',
    PLAYLIST_EDIT: '/playlists/:playlistId/editar',
    REQUESTS: '/aurral/solicitudes',
    SETTINGS_ADVANCED: '/settings/avanzados',
};

export const countLabel = (count: null | number | undefined) =>
    count == null ? '' : count === 1 ? '1 canción' : `${count} canciones`;

export const Cover = ({
    badge,
    children,
    size,
}: {
    badge?: boolean;
    children: ReactNode;
    size: number | string;
}) => (
    <div className={styles.cover} style={{ aspectRatio: 1, width: size }}>
        {children}
        {badge && <span className={styles.badge}>Aurral</span>}
    </div>
);

export const ItemCover = ({
    id,
    itemType,
    serverId,
    size,
}: {
    id: null | string;
    itemType: LibraryItem;
    serverId?: string;
    size: number | string;
}) => {
    const saved = useOfflineCover(serverId, id);
    return (
        <Cover size={size}>
            {saved ? (
                <img
                    alt=""
                    src={saved}
                    style={{ height: '100%', objectFit: 'cover', width: '100%' }}
                />
            ) : (
                <ItemImage
                    enableDebounce={false}
                    enableViewport={false}
                    id={id}
                    itemType={itemType}
                    serverId={serverId}
                    type="itemCard"
                />
            )}
        </Cover>
    );
};

export const LikedCover = ({ size }: { size: number | string }) => (
    <Cover size={size}>
        <div className={styles.liked}>
            <Icon icon="favorite" />
        </div>
    </Cover>
);

export const Row = ({
    active,
    cover,
    onClick,
    onContextMenu,
    subtitle,
    title,
    trailing,
}: {
    active?: boolean;
    cover: ReactNode;
    onClick?: () => void;
    onContextMenu?: (event: MouseEvent<HTMLDivElement>) => void;
    subtitle?: ReactNode;
    title: string;
    trailing?: ReactNode;
}) => (
    <div
        aria-label={title}
        className={styles.row}
        onClick={onClick}
        onContextMenu={onContextMenu}
        onKeyDown={(event) => {
            if (event.key === 'Enter' && event.target === event.currentTarget) onClick?.();
        }}
        role="button"
        tabIndex={0}
    >
        {cover}
        <div className={styles.rowText}>
            <div className={styles.rowTitle} data-active={active}>
                {title}
            </div>
            {subtitle && <div className={styles.muted}>{subtitle}</div>}
        </div>
        {trailing && <div onClick={(event) => event.stopPropagation()}>{trailing}</div>}
    </div>
);

export const RoundButton = ({
    disabled,
    icon,
    label,
    onClick,
    play,
}: {
    disabled?: boolean;
    icon: keyof typeof AppIcon;
    label: string;
    onClick: (event: MouseEvent<HTMLButtonElement>) => void;
    play?: boolean;
}) => (
    <button
        aria-label={label}
        className={clsx(styles.round, { [styles.play]: play })}
        disabled={disabled}
        onClick={onClick}
        title={label}
        type="button"
    >
        <Icon icon={icon} />
    </button>
);

export const SearchField = ({
    autoFocus,
    onChange,
    placeholder,
    value,
}: {
    autoFocus?: boolean;
    onChange: (value: string) => void;
    placeholder: string;
    value: string;
}) => (
    <div className={styles.search}>
        <Icon icon="search" />
        <input
            aria-label={placeholder}
            autoFocus={autoFocus}
            onChange={(event) => onChange(event.currentTarget.value)}
            placeholder={placeholder}
            value={value}
        />
        {value && <RoundButton icon="x" label="Borrar" onClick={() => onChange('')} />}
    </div>
);
