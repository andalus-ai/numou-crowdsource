package tech.kayys.numou.crowdsource.application.port;

import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for task claims.
 * claimAtomically must run in one database transaction: enforce unique (tenant, task,
 * participant, active-status) and idempotency-key constraints, lock/check task capacity,
 * and return the prior assignment for a repeated idempotency key.
 */
public interface AssignmentRepository {
    Optional<CrowdTaskAssignment> findByTenantAndId(TenantId tenantId, UUID assignmentId);
    Optional<CrowdTaskAssignment> findActiveByTenantTaskAndParticipant(TenantId tenantId, UUID taskId, String participantPartyId);
    CrowdTaskAssignment claimAtomically(CrowdTaskAssignment proposed, int taskCapacity);
    CrowdTaskAssignment save(CrowdTaskAssignment assignment);
}
