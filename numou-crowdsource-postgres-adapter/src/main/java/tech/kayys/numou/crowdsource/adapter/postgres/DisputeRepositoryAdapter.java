package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.LockMode;
import tech.kayys.numou.crowdsource.application.port.DisputeRepository;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@ApplicationScoped
public class DisputeRepositoryAdapter implements DisputeRepository {
    private final DisputePanacheRepository disputes;

    public DisputeRepositoryAdapter(DisputePanacheRepository disputes) { this.disputes = disputes; }

    @Override
    public Uni<Optional<CrowdSubmission>> lockSubmission(TenantId tenantId, UUID submissionId) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.find(SubmissionEntity.class, key(tenantId, submissionId), LockMode.PESSIMISTIC_WRITE))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(DisputeRepositoryAdapter::submission));
    }

    @Override
    public Uni<Optional<CrowdSubmissionDispute>> findOpenBySubmission(TenantId tenantId, UUID submissionId) {
        return disputes.find("key.tenantId = ?1 and submissionId = ?2 and status in (?3, ?4)",
                tenantId.value(), submissionId, DisputeStatus.OPEN, DisputeStatus.UNDER_REVIEW)
                .firstResult().onItem().transform(entity ->
                        Optional.ofNullable(entity).map(DisputeRepositoryAdapter::domain));
    }

    @Override
    public Uni<Optional<CrowdSubmissionDispute>> lockDispute(TenantId tenantId, UUID disputeId) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.find(DisputeEntity.class, key(tenantId, disputeId), LockMode.PESSIMISTIC_WRITE))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(DisputeRepositoryAdapter::domain));
    }

    @Override
    public Uni<CrowdSubmissionDispute> save(CrowdSubmissionDispute dispute) {
        TenantScopedId id = key(dispute.tenantId(), dispute.id());
        return disputes.findById(id).onItem().transformToUni(existing -> {
            DisputeEntity entity = existing == null ? new DisputeEntity() : existing;
            entity.key = id;
            entity.submissionId = dispute.submissionId();
            entity.submissionRevision = dispute.submissionRevision();
            entity.appellantPartyId = dispute.appellantPartyId();
            entity.originalReviewerPartyId = dispute.originalReviewerPartyId();
            entity.reason = dispute.reason();
            entity.evidenceDocumentIds = dispute.evidenceDocumentIds();
            entity.openedAt = dispute.openedAt();
            entity.resolutionDeadline = dispute.resolutionDeadline();
            entity.status = dispute.status();
            entity.adjudicatorPartyId = dispute.adjudicatorPartyId();
            entity.outcome = dispute.outcome();
            entity.resolutionNote = dispute.resolutionNote();
            entity.resolvedAt = dispute.resolvedAt();
            if (existing == null) return disputes.persist(entity).replaceWith(dispute);
            return Uni.createFrom().item(dispute);
        });
    }

    private static TenantScopedId key(TenantId tenant, UUID id) { return new TenantScopedId(tenant.value(), id); }

    private static CrowdSubmission submission(SubmissionEntity e) {
        return new CrowdSubmission(e.key.id, TenantId.of(e.key.tenantId), e.taskId, e.participantPartyId,
                e.evidenceDocumentIds, e.responseText, e.submittedAt, e.updatedAt, e.status,
                e.reviewNote, e.reviewerPartyId, e.revisionNumber);
    }

    private static CrowdSubmissionDispute domain(DisputeEntity e) {
        return new CrowdSubmissionDispute(e.key.id, TenantId.of(e.key.tenantId), e.submissionId,
                e.submissionRevision, e.appellantPartyId, e.originalReviewerPartyId, e.reason,
                e.evidenceDocumentIds, e.openedAt, e.resolutionDeadline, e.status,
                e.adjudicatorPartyId, e.outcome, e.resolutionNote, e.resolvedAt);
    }
}
