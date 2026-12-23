import { generateColors } from '@mantine/colors-generator';

export const EXACT_SHADE = 5;

/**
 * Nazmo: Mantine aclara u oscurece el color que se le da. Aquí el tono principal
 * queda exactamente igual al elegido (el verde de Nazmo es el verde de Nazmo).
 */
export const generatePrimaryScale = (color: string) => {
    const scale = [...generateColors(color)];
    scale[EXACT_SHADE] = color;
    return scale as unknown as ReturnType<typeof generateColors>;
};
