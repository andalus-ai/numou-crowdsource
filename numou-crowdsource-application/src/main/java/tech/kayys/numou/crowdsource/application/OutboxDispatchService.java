package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tech.kayys.numou.crowdsource.application.port.OutboxDispatchRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxEventPublisher;
import tech.kayys.numou.crowdsource.application.port.OutboxMessage;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;

/**
 * At-least-once dispatcher. A host supplies the transport publisher and worker identity.
 * The database lease is committed before delivery, so transport calls never hold DB locks.
 */
public final class OutboxDispatchService {
    private static final int MAX_ATTEMPTS = 12;
    private static final long MAX_BACKOFF_SECONDS = 21_600L;

    private final OutboxDispatchRepository repository;
    private final OutboxEventPublisher publisher;
    private final ExecutionContextProvider executionContext;
    private final UnitOfWork unitOfWork;

    public OutboxDispatchService(OutboxDispatchRepository repository,
            OutboxEventPublisher publisher, ExecutionContextProvider executionContext, UnitOfWork unitOfWork) {
        this.repository = Objects.requireNonNull(repository);
        this.publisher = Objects.requireNonNull(publisher);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<Integer> dispatchBatch(String workerId, int limit, Instant now, Duration leaseDuration) {
        if (workerId == null || workerId.isBlank()) throw new IllegalArgumentException("workerId is required");
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(leaseDuration, "leaseDuration");
        if (leaseDuration.isZero() || leaseDuration.isNegative())
            throw new IllegalArgumentException("leaseDuration must be positive");

        return unitOfWork.execute(() -> repository.claimDue(
                        executionContext.requireTenant(), workerId, now, now.plus(leaseDuration), limit))
                .onItem().transformToUni(messages -> deliverSequentially(messages, workerId, now));
    }

    private Uni<Integer> deliverSequentially(List<OutboxMessage> messages, String workerId, Instant now) {
        return Multi.createFrom().iterable(messages)
                .onItem().transformToUniAndConcatenate(message ->
                        deliverOne(message, workerId, now).map(delivered -> delivered ? 1 : 0))
                .collect().with(results -> results.stream().mapToInt(Integer::intValue).sum());
    }

    private Uni<Boolean> deliverOne(OutboxMessage message, String workerId, Instant now) {
        return publisher.publish(message)
                .onItem().transformToUni(ignored -> unitOfWork.execute(() ->
                        repository.markPublished(message.tenantId(), message.id(), workerId, now)))
                .replaceWith(true)
                .onFailure().recoverWithUni(failure -> {
                    int nextAttempt = message.attemptCount() + 1;
                    boolean deadLetter = nextAttempt >= MAX_ATTEMPTS;
                    Instant nextAttemptAt = deadLetter ? now : now.plusSeconds(backoffSeconds(nextAttempt));
                    String error = safeError(failure);
                    return unitOfWork.execute(() -> repository.markFailed(
                                    message.tenantId(), message.id(), workerId, nextAttemptAt,
                                    error, deadLetter ? now : null))
                            .replaceWith(false);
                });
    }

    private static long backoffSeconds(int attempt) {
        int exponent = Math.min(Math.max(attempt - 1, 0), 10);
        return Math.min(MAX_BACKOFF_SECONDS, 15L * (1L << exponent));
    }

    private static String safeError(Throwable failure) {
        String message = failure.getMessage();
        String value = failure.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        return value.length() <= 2_000 ? value : value.substring(0, 2_000);
    }
}
