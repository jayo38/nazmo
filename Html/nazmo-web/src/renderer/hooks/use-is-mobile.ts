import { useMediaQuery } from '@mantine/hooks';

export const useIsMobile = () => {
    // Un móvil tumbado pasa de 768px de ancho. Se mira el tamaño del aparato y no el de la ventana,
    // porque al salir el teclado la ventana encoge también en una tableta.
    const isMobile = useMediaQuery(
        '(max-width: 768px), (max-device-width: 500px), (max-device-height: 500px)',
    );
    return isMobile;
};
