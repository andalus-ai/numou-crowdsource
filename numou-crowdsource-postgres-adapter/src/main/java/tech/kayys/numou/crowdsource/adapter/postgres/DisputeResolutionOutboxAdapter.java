package tech.kayys.numou.crowdsource.adapter.postgres;

import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.DisputeResolutionOutbox;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionDispute;

@ApplicationScoped
public class DisputeResolutionOutboxAdapter implements DisputeResolutionOutbox {
    private static final String OPENED_TYPE = "crowdsource.submission-dispute.opened";
    private static final String WITHDRAWN_TYPE = "crowdsource.submission-dispute.withdrawn";
    private static final String RESOLVED_TYPE = "crowdsource.submission-dispute.resolved";
    private final OutboxPanacheRepository repository;

    public DisputeResolutionOutboxAdapter(OutboxPanacheRepository repository) { this.repository = repository; }

    @Override
    public Uni<Void> appendOpened(CrowdSubmissionDispute dispute, Instant occurredAt) {
        String key = "crowdsource:submission-dispute:opened:" + dispute.id();
        UUID eventId = eventId(dispute, key);
        return repository.find("tenantId = ?1 and idempotencyKey = ?2",
                dispute.tenantId().value(), key).firstResult().onItem().transformToUni(existing -> {
            if (existing != null) {
                if (!existing.aggregateId.equals(dispute.id()) || !OPENED_TYPE.equals(existing.eventType))
                    return Uni.createFrom().failure(new IllegalStateException("Dispute-opened idempotency conflict"));
                return Uni.createFrom().voidItem();
            }
            OutboxEventEntity event = baseEvent(dispute, key, eventId, OPENED_TYPE, occurredAt);
            event.payload = Map.of("tenantId", dispute.tenantId().value().toString(),
                    "disputeId", dispute.id().toString(), "submissionId", dispute.submissionId().toString(),
                    "submissionRevision", dispute.submissionRevision(), "appellantPartyId", dispute.appellantPartyId(),
                    "originalReviewerPartyId", dispute.originalReviewerPartyId(), "reason", dispute.reason(),
                    "evidenceDocumentIds", dispute.evidenceDocumentIds(), "openedAt", dispute.openedAt().toString(),
                    "resolutionDeadline", dispute.resolutionDeadline().toString());
            return repository.persist(event).replaceWithVoid();
        });
    }

    @Override
    public Uni<Void> appendWithdrawn(CrowdSubmissionDispute dispute, String actorPartyId, Instant occurredAt) {
        String key = "crowdsource:submission-dispute:withdrawn:" + dispute.id();
        UUID eventId = eventId(dispute, key);
        return repository.find("tenantId = ?1 and idempotencyKey = ?2",
                dispute.tenantId().value(), key).firstResult().onItem().transformToUni(existing -> {
            if (existing != null) {
                if (!existing.aggregateId.equals(dispute.id()) || !WITHDRAWN_TYPE.equals(existing.eventType))
                    return Uni.createFrom().failure(new IllegalStateException("Dispute-withdrawn idempotency conflict"));
                return Uni.createFrom().voidItem();
            }
            OutboxEventEntity event = baseEvent(dispute, key, eventId, WITHDRAWN_TYPE, occurredAt);
            event.payload = Map.of("tenantId", dispute.tenantId().value().toString(),
                    "disputeId", dispute.id().toString(), "submissionId", dispute.submissionId().toString(),
                    "submissionRevision", dispute.submissionRevision(), "appellantPartyId", dispute.appellantPartyId(),
                    "withdrawnByPartyId", actorPartyId, "withdrawnAt", occurredAt.toString());
            return repository.persist(event).replaceWithVoid();
        });
    }

    @Override
    public Uni<Void> appendResolved(CrowdSubmissionDispute dispute, Instant occurredAt) {
        String key = "crowdsource:submission-dispute:resolved:" + dispute.id();
        UUID eventId = eventId(dispute, key);
        return repository.find("tenantId = ?1 and idempotencyKey = ?2",
                dispute.tenantId().value(), key).firstResult().onItem().transformToUni(existing -> {
            if (existing != null) {
                if (!existing.aggregateId.equals(dispute.id()) || !RESOLVED_TYPE.equals(existing.eventType))
                    return Uni.createFrom().failure(new IllegalStateException("Dispute-resolved idempotency conflict"));
                return Uni.createFrom().voidItem();
            }
            OutboxEventEntity event = baseEvent(dispute, key, eventId, RESOLVED_TYPE, occurredAt);
            event.payload = Map.of("tenantId", dispute.tenantId().value().toString(),
                    "disputeId", dispute.id().toString(), "submissionId", dispute.submissionId().toString(),
                    "submissionRevision", dispute.submissionRevision(), "appellantPartyId", dispute.appellantPartyId(),
                    "originalReviewerPartyId", dispute.originalReviewerPartyId(),
                    "adjudicatorPartyId", dispute.adjudicatorPartyId(), "outcome", dispute.outcome().name(),
                    "resolutionNote", dispute.resolutionNote(), "resolvedAt", dispute.resolvedAt().toString());
            return repository.persist(event).replaceWithVoid();
        });
    }

    private static OutboxEventEntity baseEvent(CrowdSubmissionDispute dispute, String key,
            UUID eventId, String eventType, Instant occurredAt) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.id = eventId;
        event.tenantId = dispute.tenantId().value();
        event.aggregateType = "CROWD_SUBMISSION_DISPUTE";
        event.aggregateId = dispute.id();
        event.eventType = eventType;
        event.eventVersion = 1;
        event.idempotencyKey = key;
        event.occurredAt = occurredAt;
        event.availableAt = occurredAt;
        event.attemptCount = 0;
        return event;
    }

    private static UUID eventId(CrowdSubmissionDispute dispute, String key) {
        return UUID.nameUUIDFromBytes((dispute.tenantId().value() + ":" + key).getBytes(StandardCharsets.UTF_8));
    }
}
