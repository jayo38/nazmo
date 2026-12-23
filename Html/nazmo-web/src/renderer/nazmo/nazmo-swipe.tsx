import type { PointerEvent, ReactNode } from 'react';

import { useRef } from 'react';

import styles from './nazmo.module.css';

import { AppIcon, Icon } from '/@/shared/components/icon/icon';

const KEY = 'nazmo_deslizar';
const TRIGGER = 72;
const LIMIT = 120;

export const isSwipeEnabled = () => localStorage.getItem(KEY) !== 'no';
export const setSwipeEnabled = (value: boolean) =>
    localStorage.setItem(KEY, value ? 'si' : 'no');

interface SwipeAction {
    danger?: boolean;
    icon: keyof typeof AppIcon;
    label: string;
    run: () => void;
}

/** Deslizar una fila con el dedo, como en la app. Con el ratón no hace nada. */
export const Swipe = ({
    children,
    left,
    right,
}: {
    children: ReactNode;
    left?: SwipeAction;
    right?: SwipeAction;
}) => {
    const rowRef = useRef<HTMLDivElement>(null);
    const boxRef = useRef<HTMLDivElement>(null);
    const drag = useRef({ active: false, id: -1, moved: false, offset: 0, x: 0, y: 0 });

    const paint = (offset: number, smooth: boolean) => {
        drag.current.offset = offset;
        if (rowRef.current) {
            rowRef.current.style.transition = smooth ? 'transform 180ms ease-out' : 'none';
            rowRef.current.style.transform = offset ? `translateX(${offset}px)` : '';
        }
        if (boxRef.current)
            boxRef.current.dataset.side = offset > 0 ? 'right' : offset < 0 ? 'left' : '';
    };

    const down = (event: PointerEvent) => {
        if (event.pointerType === 'mouse' || !isSwipeEnabled()) return;
        drag.current = {
            active: false,
            id: event.pointerId,
            moved: false,
            offset: 0,
            x: event.clientX,
            y: event.clientY,
        };
    };
    const move = (event: PointerEvent) => {
        const state = drag.current;
        if (state.id !== event.pointerId) return;
        const dx = event.clientX - state.x;
        const dy = event.clientY - state.y;
        if (!state.active) {
            if (Math.abs(dy) > 12 && Math.abs(dy) > Math.abs(dx)) state.id = -1;
            if (Math.abs(dx) < 12 || Math.abs(dx) <= Math.abs(dy)) return;
            state.active = true;
            state.moved = true;
            boxRef.current?.setPointerCapture(event.pointerId);
        }
        const allowed = (dx > 0 && right) || (dx < 0 && left);
        paint(allowed ? Math.max(-LIMIT, Math.min(LIMIT, dx)) : 0, false);
    };
    const end = (event: PointerEvent, cancelled = false) => {
        const state = drag.current;
        if (state.id !== event.pointerId) return;
        state.id = -1;
        if (!state.active) return;
        const { offset } = state;
        paint(0, true);
        if (cancelled || Math.abs(offset) < TRIGGER) return;
        (offset > 0 ? right : left)?.run();
    };

    return (
        <div
            className={styles.swipe}
            onClickCapture={(event) => {
                // Al soltar tras deslizar no cuenta como pulsar la canción.
                if (!drag.current.moved) return;
                drag.current.moved = false;
                event.preventDefault();
                event.stopPropagation();
            }}
            onPointerCancel={(event) => end(event, true)}
            onPointerDown={down}
            onPointerMove={move}
            onPointerUp={(event) => end(event)}
            ref={boxRef}
        >
            {right && (
                <div className={styles.swipeRight} data-danger={right.danger}>
                    <Icon icon={right.icon} /> {right.label}
                </div>
            )}
            {left && (
                <div className={styles.swipeLeft} data-danger={left.danger}>
                    {left.label} <Icon icon={left.icon} />
                </div>
            )}
            <div className={styles.swipeRow} ref={rowRef}>
                {children}
            </div>
        </div>
    );
};
