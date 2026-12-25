package tech.kayys.numou.crowdsource.adapter.postgres;

import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.RewardEligibilityOutbox;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/**
 * Appends Finance-facing eligibility facts only. Must run inside the caller's
 * Foundation UnitOfWork; this adapter deliberately does not create a transaction.
 */
@ApplicationScoped
public class RewardEligibilityOutboxAdapter implements RewardEligibilityOutbox {
    private static final String EVENT_TYPE = "crowdsource.reward-eligibility.approved";
    private static final int EVENT_VERSION = 1;
    private static final String AGGREGATE_TYPE = "CROWD_SUBMISSION";

    private final OutboxPanacheRepository repository;

    public RewardEligibilityOutboxAdapter(OutboxPanacheRepository repository) {
        this.repository = repository;
    }

    @Override
    public Uni<Void> appendApprovedSubmission(TenantId tenantId, UUID submissionId, UUID taskId,
            String participantPartyId, String rewardPolicyId, Instant approvedAt) {
        String idempotencyKey = "crowdsource:reward-eligibility:submission:" + submissionId;
        UUID eventId = UUID.nameUUIDFromBytes(
                (tenantId.value() + ":" + idempotencyKey).getBytes(StandardCharsets.UTF_8));
        return repository.find("tenantId = ?1 and idempotencyKey = ?2",
                tenantId.value(), idempotencyKey).firstResult()
                .onItem().transformToUni(existing -> {
                    if (existing != null) {
                        if (!existing.aggregateId.equals(submissionId) || !existing.eventType.equals(EVENT_TYPE)
                                || existing.eventVersion != EVENT_VERSION) {
                            return Uni.createFrom().failure(new IllegalStateException(
                                    "Reward eligibility idempotency key conflicts with an existing outbox event"));
                        }
                        return Uni.createFrom().voidItem();
                    }
                    OutboxEventEntity event = new OutboxEventEntity();
                    event.id = eventId;
                    event.tenantId = tenantId.value();
                    event.aggregateType = AGGREGATE_TYPE;
                    event.aggregateId = submissionId;
                    event.eventType = EVENT_TYPE;
                    event.eventVersion = EVENT_VERSION;
                    event.idempotencyKey = idempotencyKey;
                    event.payload = Map.of(
                            "tenantId", tenantId.value().toString(),
                            "submissionId", submissionId.toString(),
                            "taskId", taskId.toString(),
                            "participantPartyId", participantPartyId,
                            "rewardPolicyId", rewardPolicyId,
                            "approvedAt", approvedAt.toString());
                    event.occurredAt = approvedAt;
                    event.availableAt = approvedAt;
                    event.attemptCount = 0;
                    return repository.persist(event).replaceWithVoid();
                });
    }
}
