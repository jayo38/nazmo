import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';

import {
    aurralApi,
    AurralRequest,
    logoutAurral,
    useAurralAvailable,
    useAurralSession,
} from './aurral-api';
import { useSample } from './aurral-sample';
import { AurralCover, AurralLogin, REQUEST_LABEL, useAurralRequests } from './aurral-ui';
import { ReviewList, useReviews } from './nazmo-review';
import { RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
import { useCurrentServer } from '/@/renderer/store';
import { DropdownMenu } from '/@/shared/components/dropdown-menu/dropdown-menu';
import { toast } from '/@/shared/components/toast/toast';

const LIMITS = [10, 30, 50, 100];
const LIMIT_KEY = 'nazmo_solicitudes_limite';

const RequestRow = ({ request }: { request: AurralRequest }) => {
    const queryClient = useQueryClient();
    const { current, toggle } = useSample();
    const action = useMutation({
        mutationFn: (value: 'approve' | 'deny' | 'retry') =>
            aurralApi.requestAction(request.jobIds, value),
        onError: () => toast.error({ message: 'Aurral no ha podido hacerlo' }),
        onSettled: () => queryClient.invalidateQueries({ queryKey: ['aurral'] }),
        retry: false,
    });
    const canRetry = request.state === 'failed' && request.jobIds.length > 0;
    const isAdmin = Boolean(useCurrentServer()?.isAdmin);
    const canReview =
        isAdmin &&
        request.state === 'review' &&
        request.awaitingReview &&
        request.jobIds.length > 0;
    const listening = current.key === request.id && current.status === 'playing';
    const pill = (
        <button
            className={styles.pill}
            data-state={request.state}
            disabled={action.isPending || !(canRetry || canReview)}
            type="button"
        >
            {action.isPending ? '…' : REQUEST_LABEL[request.state]}
        </button>
    );

    return (
        <Row
            active={listening}
            cover={<AurralCover size={52} url={request.imageUrl} />}
            subtitle={request.artistName}
            title={request.title}
            trailing={
                canRetry || canReview ? (
                    <DropdownMenu position="bottom-end">
                        <DropdownMenu.Target>{pill}</DropdownMenu.Target>
                        <DropdownMenu.Dropdown>
                            {canRetry && (
                                <DropdownMenu.Item onClick={() => action.mutate('retry')}>
                                    Reintentar
                                </DropdownMenu.Item>
                            )}
                            {canReview && (
                                <>
                                    <DropdownMenu.Item
                                        onClick={() =>
                                            toggle(request.id, aurralApi.review(request.jobIds[0]))
                                        }
                                    >
                                        {listening ? 'Parar' : 'Escuchar lo que ha encontrado'}
                                    </DropdownMenu.Item>
                                    <DropdownMenu.Item onClick={() => action.mutate('approve')}>
                                        Me vale, guardar
                                    </DropdownMenu.Item>
                                    <DropdownMenu.Item onClick={() => action.mutate('deny')}>
                                        No es esta, buscar otra
                                    </DropdownMenu.Item>
                                </>
                            )}
                        </DropdownMenu.Dropdown>
                    </DropdownMenu>
                ) : (
                    pill
                )
            }
        />
    );
};

const Requests = () => {
    const navigate = useNavigate();
    const [params, setParams] = useSearchParams();
    const reviews = useReviews();
    const aurral = useAurralAvailable();
    const canReview = Boolean(reviews.data) || reviews.isError;
    const review = canReview && (params.get('ver') === 'revisar' || !aurral);
    const session = useAurralSession();
    const { isFetching, refetch } = useAurralRequests();
    const [limit, setLimit] = useState(() => Number(localStorage.getItem(LIMIT_KEY)) || 30);

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                <h1 className={styles.title}>Solicitudes</h1>
                <div className={styles.grow} />
                {review && (
                    <RoundButton
                        disabled={reviews.isFetching}
                        icon="refresh"
                        label="Actualizar"
                        onClick={() => reviews.refetch()}
                    />
                )}
                {!review && session && (
                    <>
                        <RoundButton
                            disabled={isFetching}
                            icon="refresh"
                            label="Actualizar"
                            onClick={() => refetch()}
                        />
                        <button className={styles.chip} onClick={logoutAurral} type="button">
                            Desconectar Aurral
                        </button>
                    </>
                )}
            </div>
            {canReview && aurral && (
                <div className={styles.chips}>
                    <button
                        className={styles.chip}
                        data-active={!review}
                        onClick={() => setParams({}, { replace: true })}
                        type="button"
                    >
                        Pedidas
                    </button>
                    <button
                        className={styles.chip}
                        data-active={review}
                        onClick={() => setParams({ ver: 'revisar' }, { replace: true })}
                        type="button"
                    >
                        {`Para revisar${reviews.data?.pendientes ? ` (${reviews.data.pendientes})` : ''}`}
                    </button>
                </div>
            )}
            {review ? <ReviewList /> : <Asked limit={limit} setLimit={setLimit} />}
        </div>
    );
};

const Asked = ({ limit, setLimit }: { limit: number; setLimit: (value: number) => void }) => {
    const session = useAurralSession();
    const { data, isError, isLoading } = useAurralRequests();
    return (
        <>
            {!session && <AurralLogin />}
            {session && (
                <div className={styles.chips}>
                    {LIMITS.map((value) => (
                        <button
                            className={styles.chip}
                            data-active={limit === value}
                            key={value}
                            onClick={() => {
                                setLimit(value);
                                localStorage.setItem(LIMIT_KEY, String(value));
                            }}
                            type="button"
                        >
                            {`Mostrar ${value}`}
                        </button>
                    ))}
                </div>
            )}
            {isLoading && <p className={styles.muted}>Cargando…</p>}
            {isError && <p className={styles.muted}>No se han podido cargar las solicitudes</p>}
            {data?.length === 0 && <p className={styles.muted}>Aún no has pedido nada</p>}
            <div>
                {data?.slice(0, limit).map((request) => (
                    <RequestRow key={request.id} request={request} />
                ))}
            </div>
        </>
    );
};

const AurralRequestsRoute = () => (
    <PageErrorBoundary>
        <AnimatedPage>
            <Requests />
        </AnimatedPage>
    </PageErrorBoundary>
);

export default AurralRequestsRoute;
