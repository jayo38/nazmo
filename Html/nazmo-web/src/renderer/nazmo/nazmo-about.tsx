import { openModal } from '@mantine/modals';

import packageJson from '../../../package.json';
import NazmoLogo from './nazmo-logo.png';

import { Stack } from '/@/shared/components/stack/stack';
import { Text } from '/@/shared/components/text/text';

const FEISHIN_URL = 'https://github.com/jeffvli/feishin';

// El crédito a Feishin se queda siempre (licencia GPL-3.0).
const NazmoAbout = () => (
    <Stack align="center" gap="md" pb="md">
        <img alt="Nazmo" height="96" src={NazmoLogo} width="96" />
        <Text fw={700} size="xl">
            Nazmo Web
        </Text>
        <Text size="md" ta="center">
            Hecho a partir de{' '}
            <a
                href={FEISHIN_URL}
                rel="noreferrer"
                style={{ color: 'var(--theme-colors-primary)' }}
                target="_blank"
            >
                Feishin {packageJson.version}
            </a>
            , de jeffvli y sus colaboradores. ¡Gracias!
        </Text>
        <Text c="dimmed" size="sm" ta="center">
            Versión modificada. Software libre con licencia GPL-3.0, sin garantía.
        </Text>
    </Stack>
);

export const openNazmoAbout = (title: string) =>
    openModal({ children: <NazmoAbout />, size: 'sm', title });
