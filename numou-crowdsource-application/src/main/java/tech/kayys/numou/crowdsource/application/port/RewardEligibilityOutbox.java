package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.UUID;

/**
 * Appends a versioned reward-eligibility event to the transactional outbox.
 * The returned Uni must complete within the same active UnitOfWork transaction
 * as submission/assignment updates. This records eligibility only; Finance
 * independently creates and settles the payable.
 */
public interface RewardEligibilityOutbox {
    Uni<Void> appendApprovedSubmission(TenantId tenantId, UUID submissionId, UUID taskId,
            String participantPartyId, String rewardPolicyId, Instant approvedAt);
}
