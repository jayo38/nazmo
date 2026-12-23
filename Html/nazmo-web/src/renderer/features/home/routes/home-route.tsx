import { Suspense } from 'react';

import { NativeScrollArea } from '/@/renderer/components/native-scroll-area/native-scroll-area';
import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { LibraryContainer } from '/@/renderer/features/shared/components/library-container';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { NazmoHome } from '/@/renderer/nazmo/nazmo-home';
import { Spinner } from '/@/shared/components/spinner/spinner';
import { Stack } from '/@/shared/components/stack/stack';

const HomeRoute = () => (
    <AnimatedPage>
        <NativeScrollArea noHeader>
            <LibraryContainer>
                <Stack gap="xl" mb="4rem" pt="1.25rem" px={{ base: '0.9rem', sm: '1.5rem' }}>
                    <NazmoHome />
                </Stack>
            </LibraryContainer>
        </NativeScrollArea>
    </AnimatedPage>
);

const HomeRouteWithBoundary = () => {
    return (
        <PageErrorBoundary>
            <Suspense fallback={<Spinner container />}>
                <HomeRoute />
            </Suspense>
        </PageErrorBoundary>
    );
};

export default HomeRouteWithBoundary;
