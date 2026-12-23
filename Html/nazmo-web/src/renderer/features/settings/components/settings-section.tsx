import { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

import { SettingsOptions } from '/@/renderer/features/settings/components/settings-option';
import { useSettingSearchStore } from '/@/renderer/features/settings/store/search.store';
import { Stack } from '/@/shared/components/stack/stack';
import { TextTitle } from '/@/shared/components/text-title/text-title';

export type SettingOption = {
    control: ReactNode;
    description: ReactNode | string;
    indent?: boolean;
    isHidden?: boolean;
    note?: string;
    title: string;
};

// Ajustes de Feishin que en Nazmo no cambian nada (barra lateral, barra de abajo, cola lateral, portada).
const SIN_EFECTO = [
    'albumBackground',
    'albumBackgroundBlur',
    'artistBackground',
    'artistBackgroundBlur',
    'audioPlayer',
    'buttonSize',
    'followCurrentSong',
    'fullscreenAutoOpenTimeout',
    'homeFeature',
    'homeFeatureStyle',
    'playerbarOpenDrawer',
    'playerbarSlider',
    'playerbarWaveformAlign',
    'playerbarWaveformBarWidth',
    'playerbarWaveformGap',
    'playerbarWaveformRadius',
    'playerbarWaveformStretch',
    'showSkipButtons',
    'sidebarImageEnabled',
    'sidePlayQueueLayout',
    'sidePlayQueueStyle',
    'upNextQueue',
    'volumeWidth',
    'waveformLoadingDelay',
];

interface SettingsSectionProps {
    extra?: ReactNode;
    options: SettingOption[];
    title?: ReactNode;
}

export const SettingsSection = ({ extra, options, title }: SettingsSectionProps) => {
    const { search: keyword } = useSettingSearchStore();
    const { t } = useTranslation();
    const ocultos = new Set(SIN_EFECTO.map((key) => t(`setting.${key}`)));
    const hasKeyword = keyword !== '';

    const values = options.filter(
        (o) =>
            !o.isHidden &&
            !ocultos.has(o.title) &&
            (!hasKeyword || o.title.toLocaleLowerCase().includes(keyword)),
    );

    return (
        <>
            {title && (
                <TextTitle fw={600} order={4}>
                    {title}
                </TextTitle>
            )}
            <Stack gap="xl" px="xl">
                {values.map((option) => (
                    <SettingsOptions key={`option-${option.title}`} {...option} />
                ))}
                {extra}
            </Stack>
        </>
    );
};
