package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Uni;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.DeadLetterOutboxEntry;
import tech.kayys.numou.crowdsource.application.port.OutboxDeadLetterRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxOperationsAuthorization;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;

/** Tenant-scoped operational use cases for inspecting and replaying dead-lettered events. */
public final class OutboxDeadLetterApplicationService {
    private final OutboxDeadLetterRepository repository;
    private final OutboxOperationsAuthorization authorization;
    private final ExecutionContextProvider executionContext;
    private final UnitOfWork unitOfWork;

    public OutboxDeadLetterApplicationService(OutboxDeadLetterRepository repository,
            OutboxOperationsAuthorization authorization, ExecutionContextProvider executionContext,
            UnitOfWork unitOfWork) {
        this.repository = Objects.requireNonNull(repository);
        this.authorization = Objects.requireNonNull(authorization);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<List<DeadLetterOutboxEntry>> list(int limit, Instant before) {
        if (limit < 1 || limit > 200)
            throw new IllegalArgumentException("limit must be between 1 and 200");
        return unitOfWork.execute(() -> {
            var tenantId = executionContext.requireTenant();
            return authorization.requireInspectPermission(tenantId)
                    .chain(() -> repository.findDeadLettered(tenantId, before, limit));
        });
    }

    public Uni<Void> replay(UUID eventId, Instant replayedAt) {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(replayedAt, "replayedAt");
        return unitOfWork.execute(() -> {
            var tenantId = executionContext.requireTenant();
            return authorization.requireReplayPermission(tenantId, eventId)
                    .onItem().transformToUni(operatorReference -> {
                        if (operatorReference == null || operatorReference.isBlank()
                                || operatorReference.length() > 160) {
                            return Uni.createFrom().failure(new IllegalStateException(
                                    "Authorization provider returned an invalid operator reference"));
                        }
                        return repository.replay(tenantId, eventId, operatorReference, replayedAt);
                    });
        });
    }
}
