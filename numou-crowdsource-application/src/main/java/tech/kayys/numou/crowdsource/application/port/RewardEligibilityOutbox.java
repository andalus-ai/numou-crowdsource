package tech.kayys.numou.crowdsource.application.port;

import java.time.Instant;
import java.util.UUID;

/**
 * Appends a versioned reward-eligibility event to the transactional outbox.
 * Implementations must participate in the same transaction as submission/assignment updates.
 * This records eligibility only; Finance independently creates and settles the payable.
 */
public interface RewardEligibilityOutbox {
    void appendApprovedSubmission(String tenantId, UUID submissionId, UUID taskId,
            String participantPartyId, String rewardPolicyId, Instant approvedAt);
}
