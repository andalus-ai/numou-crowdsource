package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.LockMode;
import tech.kayys.numou.crowdsource.application.port.SubmissionRepository;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionReview;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@ApplicationScoped
public class SubmissionRepositoryAdapter implements SubmissionRepository {
    private final SubmissionPanacheRepository repository;

    public SubmissionRepositoryAdapter(SubmissionPanacheRepository repository) {
        this.repository = repository;
    }

    @Override
    public Uni<Optional<CrowdSubmission>> findByTenantAndId(TenantId tenantId, UUID submissionId) {
        return repository.findById(key(tenantId, submissionId))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(SubmissionRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<Optional<CrowdSubmission>> findForReviewByTenantAndId(TenantId tenantId, UUID submissionId) {
        TenantScopedId id = key(tenantId, submissionId);
        return Panache.getSession()
                .onItem().transformToUni(session -> session.find(SubmissionEntity.class, id, LockMode.PESSIMISTIC_WRITE))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(SubmissionRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<Void> appendReviewHistory(CrowdSubmissionReview review) {
        SubmissionReviewEntity entity = new SubmissionReviewEntity();
        entity.id = review.id();
        entity.tenantId = review.tenantId().value();
        entity.submissionId = review.submissionId();
        entity.revisionNumber = review.revisionNumber();
        entity.decision = review.decision();
        entity.feedback = review.feedback();
        entity.reviewerPartyId = review.reviewerPartyId();
        entity.reviewedAt = review.reviewedAt();
        return Panache.getSession().onItem().transformToUni(session -> session.persist(entity));
    }

    @Override
    public Uni<CrowdSubmission> save(CrowdSubmission submission) {
        TenantScopedId key = key(submission.tenantId(), submission.id());
        return repository.findById(key).onItem().transformToUni(entity -> {
            boolean insert = entity == null;
            if (insert) {
                entity = new SubmissionEntity();
                entity.key = key;
            }
            entity.taskId = submission.taskId();
            entity.participantPartyId = submission.participantPartyId();
            entity.evidenceDocumentIds = submission.evidenceDocumentIds();
            entity.responseText = submission.responseText();
            entity.submittedAt = submission.submittedAt();
            entity.updatedAt = submission.updatedAt();
            entity.status = submission.status();
            entity.reviewNote = submission.reviewNote();
            entity.reviewerPartyId = submission.reviewerPartyId();
            entity.revisionNumber = submission.revisionNumber();
            if (insert) return repository.persist(entity).replaceWith(submission);
            return Uni.createFrom().item(submission);
        });
    }

    private static TenantScopedId key(TenantId tenantId, UUID id) {
        return new TenantScopedId(tenantId.value(), id);
    }

    private static CrowdSubmission toDomain(SubmissionEntity entity) {
        return new CrowdSubmission(entity.key.id, TenantId.of(entity.key.tenantId), entity.taskId,
                entity.participantPartyId, entity.evidenceDocumentIds, entity.responseText,
                entity.submittedAt, entity.updatedAt, entity.status, entity.reviewNote,
                entity.reviewerPartyId, entity.revisionNumber);
    }
}
