import { Outlet } from 'react-router';

import { useServerAuthenticated } from '/@/renderer/hooks/use-server-authenticated';
import { useRememberSong } from '/@/renderer/nazmo/nazmo-continue';
import { useShareReview } from '/@/renderer/nazmo/nazmo-review';
import { useSessionLimit } from '/@/renderer/nazmo/nazmo-session';
import { Center } from '/@/shared/components/center/center';
import { Spinner } from '/@/shared/components/spinner/spinner';
import { AuthState } from '/@/shared/types/types';

export const AuthenticationOutlet = () => {
    useSessionLimit();
    useRememberSong();
    const authState = useServerAuthenticated();
    useShareReview(authState === AuthState.VALID);

    if (authState === AuthState.LOADING) {
        return (
            <Center h="100vh" w="100%">
                <Spinner container />
            </Center>
        );
    }

    return <Outlet />;
};
