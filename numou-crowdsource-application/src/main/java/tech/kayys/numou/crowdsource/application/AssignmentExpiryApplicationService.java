package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import java.time.Instant;
import java.util.Objects;
import tech.kayys.numou.crowdsource.application.port.AssignmentRepository;
import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;

/**
 * Expires due, unsubmitted claims for the current tenant.
 * Submitted assignments are deliberately excluded until review resolves them.
 */
public final class AssignmentExpiryApplicationService {
    private final AssignmentRepository assignments;
    private final ExecutionContextProvider executionContext;
    private final UnitOfWork unitOfWork;

    public AssignmentExpiryApplicationService(AssignmentRepository assignments,
            ExecutionContextProvider executionContext, UnitOfWork unitOfWork) {
        this.assignments = Objects.requireNonNull(assignments);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<Integer> expireDue(int batchSize, Instant now) {
        if (batchSize < 1 || batchSize > 500)
            throw new IllegalArgumentException("batchSize must be between 1 and 500");
        Objects.requireNonNull(now, "now");
        return unitOfWork.execute(() -> {
            var tenantId = executionContext.requireTenant();
            return assignments.findExpiredClaims(tenantId, now, batchSize)
                    .onItem().transformToUni(expired -> Multi.createFrom().iterable(expired)
                            .onItem().transformToUniAndConcatenate(assignment ->
                                    assignments.save(assignment.expire(now)))
                            .collect().with(saved -> saved.size()));
        });
    }
}
