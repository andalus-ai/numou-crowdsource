package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.LockMode;
import tech.kayys.numou.crowdsource.application.port.SubmissionRepository;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionRevision;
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
    public Uni<List<CrowdSubmissionRevision>> findRevisionHistory(TenantId tenantId, UUID submissionId) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.createQuery("""
                        from SubmissionRevisionEntity r
                         where r.tenantId = :tenantId and r.submissionId = :submissionId
                         order by r.revisionNumber asc
                        """, SubmissionRevisionEntity.class)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("submissionId", submissionId)
                        .getResultList())
                .onItem().transform(rows -> rows.stream().map(SubmissionRepositoryAdapter::toDomain).toList());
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
        return repository.findById(key).onItem().transformToUni(existing -> {
            boolean insert = existing == null;
            if (!insert && submission.revisionNumber() < existing.revisionNumber)
                return Uni.createFrom().failure(new IllegalStateException("Submission revision cannot move backwards"));

            SubmissionEntity entity = existing;
            if (insert) {
                entity = new SubmissionEntity();
                entity.key = key;
            }
            final SubmissionEntity target = entity;
            Uni<Void> snapshot;
            if (insert || submission.revisionNumber() > existing.revisionNumber) {
                snapshot = appendRevision(submission);
            } else {
                snapshot = Uni.createFrom().voidItem();
            }
            return snapshot.onItem().transformToUni(ignored -> {
                target.taskId = submission.taskId();
                target.participantPartyId = submission.participantPartyId();
                target.evidenceDocumentIds = submission.evidenceDocumentIds();
                target.responseText = submission.responseText();
                target.submittedAt = submission.submittedAt();
                target.updatedAt = submission.updatedAt();
                target.status = submission.status();
                target.reviewNote = submission.reviewNote();
                target.reviewerPartyId = submission.reviewerPartyId();
                target.revisionNumber = submission.revisionNumber();
                if (insert) return repository.persist(target).replaceWith(submission);
                return Uni.createFrom().item(submission);
            });
        });
    }

    private Uni<Void> appendRevision(CrowdSubmission submission) {
        SubmissionRevisionEntity revision = new SubmissionRevisionEntity();
        revision.id = UUID.randomUUID();
        revision.tenantId = submission.tenantId().value();
        revision.submissionId = submission.id();
        revision.revisionNumber = submission.revisionNumber();
        revision.evidenceDocumentIds = submission.evidenceDocumentIds();
        revision.responseText = submission.responseText();
        revision.submittedAt = submission.submittedAt();
        return Panache.getSession().onItem().transformToUni(session -> session.persist(revision));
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

    private static CrowdSubmissionRevision toDomain(SubmissionRevisionEntity entity) {
        return new CrowdSubmissionRevision(entity.id, TenantId.of(entity.tenantId), entity.submissionId,
                entity.revisionNumber, entity.evidenceDocumentIds, entity.responseText, entity.submittedAt);
    }
}
