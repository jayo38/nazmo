import type { ReactNode } from 'react';

import styles from './nazmo.module.css';

import { AppIcon, Icon } from '/@/shared/components/icon/icon';

export type IconName = keyof typeof AppIcon;

export const Entry = ({
    children,
    color,
    icon,
    onClick,
    subtitle,
    title,
}: {
    children?: ReactNode;
    color?: string;
    icon?: IconName;
    onClick?: () => void;
    subtitle?: string;
    title: string;
}) => {
    const content = (
        <>
            {icon && (
                <span className={styles.entryIcon} style={{ background: color ?? '#444' }}>
                    <Icon icon={icon} />
                </span>
            )}
            <div className={styles.settingText}>
                <div className={styles.rowTitle}>{title}</div>
                {subtitle && <div className={styles.muted}>{subtitle}</div>}
            </div>
            {children}
            {onClick && <Icon icon="arrowRightS" />}
        </>
    );
    return onClick ? (
        <button className={styles.entry} data-click onClick={onClick} type="button">
            {content}
        </button>
    ) : (
        <div className={styles.entry}>{content}</div>
    );
};

export const Chips = <T,>({
    active,
    items,
    onPick,
}: {
    active: T;
    items: { label: string; value: T }[];
    onPick: (value: T) => void;
}) => (
    <div className={styles.chips}>
        {items.map((item) => (
            <button
                className={styles.chip}
                data-active={active === item.value}
                key={item.label}
                onClick={() => onPick(item.value)}
                type="button"
            >
                {item.label}
            </button>
        ))}
    </div>
);
