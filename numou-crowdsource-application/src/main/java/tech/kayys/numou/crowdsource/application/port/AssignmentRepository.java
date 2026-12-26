package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Reactive persistence boundary for task claims.
 * claimAtomically must execute in the caller's active UnitOfWork transaction:
 * enforce unique (tenant, task, participant, active-status) and idempotency-key
 * constraints, lock/check task capacity, and return the prior assignment for a
 * repeated idempotency key. A count-then-insert implementation is not safe.
 */
public interface AssignmentRepository {
    Uni<Optional<CrowdTaskAssignment>> findByTenantAndId(TenantId tenantId, UUID assignmentId);

    /** Loads a tenant-scoped assignment under a write lock for lifecycle transitions. */
    Uni<Optional<CrowdTaskAssignment>> findForUpdateByTenantAndId(TenantId tenantId, UUID assignmentId);

    Uni<Optional<CrowdTaskAssignment>> findActiveByTenantTaskAndParticipant(
            TenantId tenantId, UUID taskId, String participantPartyId);
    Uni<CrowdTaskAssignment> claimAtomically(CrowdTaskAssignment proposed, int taskCapacity);
    Uni<CrowdTaskAssignment> save(CrowdTaskAssignment assignment);
    /** Locks and returns due CLAIMED assignments for this tenant; excludes submitted work. */
    Uni<List<CrowdTaskAssignment>> findExpiredClaims(TenantId tenantId, Instant now, int limit);
}
