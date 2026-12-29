package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionRevision;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionReview;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository {
    Uni<Optional<CrowdSubmission>> findByTenantAndId(TenantId tenantId, UUID submissionId);

    /** Locks a tenant-scoped submission until the caller's UnitOfWork completes. */
    Uni<Optional<CrowdSubmission>> findForReviewByTenantAndId(TenantId tenantId, UUID submissionId);

    /** Returns immutable participant-content snapshots in ascending revision order. */
    Uni<List<CrowdSubmissionRevision>> findRevisionHistory(TenantId tenantId, UUID submissionId);

    /** Appends immutable review history; must share the caller's UnitOfWork transaction. */
    Uni<Void> appendReviewHistory(CrowdSubmissionReview review);

    /** Persists the current state and appends a content snapshot only for a new revision number. */
    Uni<CrowdSubmission> save(CrowdSubmission submission);
}
