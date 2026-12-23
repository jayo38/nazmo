import { useEffect } from 'react';

/**
 * Lo que se ve de verdad en el móvil, sin la barra del navegador ni el teclado. Con esto la barra de
 * abajo va siempre pegada, y encima del teclado, como en la app.
 */
export const useVisibleHeight = () => {
    useEffect(() => {
        const view = window.visualViewport;
        if (!view) {
            return undefined;
        }

        const { style } = document.documentElement;
        const fit = () => {
            // Si alguien amplía con la ayuda de accesibilidad, no se toca el tamaño.
            if (view.scale > 1.01) {
                return;
            }
            style.setProperty('--nazmo-height', `${view.height}px`);
            style.setProperty('--nazmo-top', `${view.offsetTop}px`);
        };

        fit();
        view.addEventListener('resize', fit);
        view.addEventListener('scroll', fit);
        return () => {
            view.removeEventListener('resize', fit);
            view.removeEventListener('scroll', fit);
            style.removeProperty('--nazmo-height');
            style.removeProperty('--nazmo-top');
        };
    }, []);
};
