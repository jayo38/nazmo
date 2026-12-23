import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useNavigate } from 'react-router';

import { aurralApi, AurralRequest, logoutAurral, useAurralSession } from './aurral-api';
import { useSample } from './aurral-sample';
import { AurralCover, AurralLogin, REQUEST_LABEL, useAurralRequests } from './aurral-ui';
import { RoundButton, Row } from './nazmo-ui';
import styles from './nazmo.module.css';

import { AnimatedPage } from '/@/renderer/features/shared/components/animated-page';
import { PageErrorBoundary } from '/@/renderer/features/shared/components/page-error-boundary';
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
    });
    const canRetry = request.state === 'failed' && request.jobIds.length > 0;
    const canReview =
        request.state === 'review' && request.awaitingReview && request.jobIds.length > 0;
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
    const session = useAurralSession();
    const { data, isError, isFetching, isLoading, refetch } = useAurralRequests();
    const [limit, setLimit] = useState(() => Number(localStorage.getItem(LIMIT_KEY)) || 30);

    return (
        <div className={styles.page}>
            <div className={styles.header}>
                <RoundButton icon="arrowLeftS" label="Atrás" onClick={() => navigate(-1)} />
                <h1 className={styles.title}>Solicitudes</h1>
                <div className={styles.grow} />
                {session && (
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
        </div>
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
